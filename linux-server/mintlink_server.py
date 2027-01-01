#!/usr/bin/env python3
"""
MintLink Linux Mint Server (FastAPI + WebSocket)
Ringan untuk Linux Mint 27 Xfce (Acer Aspire E5-521) & pasangan kepada aplikasi Android MintLink.
"""

from __future__ import annotations

import argparse
import asyncio
import html
import io
import json
import os
import platform
import re
import secrets
import shutil
import socket
import subprocess
import time
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Any, Optional

import qrcode
import qrcode.image.svg
import uvicorn
from fastapi import (
    Depends,
    FastAPI,
    File,
    Header,
    HTTPException,
    Query,
    Request,
    UploadFile,
    WebSocket,
    WebSocketDisconnect,
)
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse
from pydantic import BaseModel

APP_VERSION = "1.0.0"
CONFIG_DIR = Path.home() / ".config" / "mintlink"
CONFIG_FILE = CONFIG_DIR / "config.json"
DOWNLOAD_DIR = Path.home() / "Downloads" / "MintLink"
OUTBOX_DIR = DOWNLOAD_DIR / "Outbox"
NOTES_FILE = DOWNLOAD_DIR / "mintlink_notes.txt"

MAX_COMMAND_OUTPUT_CHARS = 32768
COMMAND_TIMEOUT_SEC = 20

# State runtime
active_sockets: set[WebSocket] = set()
recent_events: list[dict[str, Any]] = []
last_clipboard_text: str = ""
last_remote_clip_text: str = ""
last_remote_clip_ts: float = 0.0
server_config: dict[str, Any] = {}


def load_or_create_config(port_override: Optional[int] = None) -> dict[str, Any]:
    CONFIG_DIR.mkdir(parents=True, exist_ok=True)
    DOWNLOAD_DIR.mkdir(parents=True, exist_ok=True)
    OUTBOX_DIR.mkdir(parents=True, exist_ok=True)

    cfg: dict[str, Any] = {}
    if CONFIG_FILE.exists():
        try:
            cfg = json.loads(CONFIG_FILE.read_text(encoding="utf-8"))
        except Exception:
            cfg = {}

    changed = False
    if not cfg.get("token"):
        cfg["token"] = secrets.token_urlsafe(12)
        changed = True
    if not cfg.get("port"):
        cfg["port"] = 8765
        changed = True
    if port_override is not None and port_override != cfg.get("port"):
        cfg["port"] = int(port_override)
        changed = True

    if changed or not CONFIG_FILE.exists():
        CONFIG_FILE.write_text(json.dumps(cfg, indent=2) + "\n", encoding="utf-8")
        try:
            os.chmod(CONFIG_FILE, 0o600)
        except Exception:
            pass
    return cfg


def add_event(kind: str, title: str, detail: str = "") -> None:
    recent_events.insert(
        0,
        {
            "time": time.strftime("%H:%M:%S"),
            "kind": kind,
            "title": title,
            "detail": detail[:240],
        },
    )
    del recent_events[30:]


def get_lan_ip() -> str:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            ip = s.getsockname()[0]
            if ip and not ip.startswith("127."):
                return ip
    except Exception:
        pass
    try:
        out = subprocess.check_output(["hostname", "-I"], text=True, timeout=2).strip()
        for part in out.split():
            if "." in part and not part.startswith("127."):
                return part
    except Exception:
        pass
    return "127.0.0.1"


def get_os_pretty_name() -> str:
    os_release = Path("/etc/os-release")
    if os_release.exists():
        for line in os_release.read_text(encoding="utf-8", errors="ignore").splitlines():
            if line.startswith("PRETTY_NAME="):
                return line.split("=", 1)[1].strip().strip('"')
    return f"{platform.system()} {platform.release()}"


def get_cpu_temp() -> str:
    # Cuba baca thermal_zone atau hwmon (sangat ringan, tiada subproses)
    try:
        for base in (Path("/sys/class/hwmon"), Path("/sys/class/thermal")):
            if not base.exists():
                continue
            for p in sorted(base.glob("**/temp*_input")) + sorted(base.glob("thermal_zone*/temp")):
                try:
                    raw = int(p.read_text(encoding="utf-8").strip())
                    if 5000 <= raw <= 125000:
                        return f"{raw / 1000.0:.1f} °C"
                except Exception:
                    continue
    except Exception:
        pass
    return "-"


def get_uptime_short() -> str:
    try:
        secs = float(Path("/proc/uptime").read_text(encoding="utf-8").split()[0])
        mins = int(secs // 60)
        hours, mins = divmod(mins, 60)
        days, hours = divmod(hours, 24)
        if days > 0:
            return f"{days}d {hours}h"
        if hours > 0:
            return f"{hours}h {mins}m"
        return f"{mins}m"
    except Exception:
        return "-"


def notify_desktop(title: str, body: str) -> None:
    if shutil.which("notify-send"):
        try:
            subprocess.Popen(
                ["notify-send", "-a", "MintLink", "-i", "mintlink", title, body[:200]],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
        except Exception:
            pass


def read_system_clipboard() -> str:
    env = os.environ.copy()
    env.setdefault("DISPLAY", ":0")
    commands = [
        ["xclip", "-o", "-selection", "clipboard"],
        ["xsel", "-ob"],
        ["wl-paste", "--no-newline"],
    ]
    for cmd in commands:
        if not shutil.which(cmd[0]):
            continue
        try:
            res = subprocess.run(
                cmd,
                capture_output=True,
                text=True,
                timeout=1.5,
                env=env,
            )
            if res.returncode == 0:
                return res.stdout
        except Exception:
            continue
    return ""


def write_system_clipboard(text: str) -> bool:
    env = os.environ.copy()
    env.setdefault("DISPLAY", ":0")
    commands = [
        ["xclip", "-i", "-selection", "clipboard"],
        ["xsel", "-ib"],
        ["wl-copy"],
    ]
    for cmd in commands:
        if not shutil.which(cmd[0]):
            continue
        try:
            proc = subprocess.Popen(
                cmd,
                stdin=subprocess.PIPE,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                env=env,
            )
            assert proc.stdin is not None
            proc.stdin.write(text.encode("utf-8"))
            proc.stdin.close()
            # Jangan tunggu xclip kekal memegang selection terlalu lama
            try:
                proc.wait(timeout=0.4)
            except subprocess.TimeoutExpired:
                pass
            return True
        except Exception:
            continue
    return False


def sanitize_filename(name: str) -> str:
    base = os.path.basename(name or "").strip()
    base = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", base)
    if not base or base in (".", ".."):
        return f"mintlink_{int(time.time())}.bin"
    return base


def unique_dest_path(folder: Path, filename: str) -> Path:
    folder.mkdir(parents=True, exist_ok=True)
    candidate = folder / filename
    if not candidate.exists():
        return candidate
    stem = candidate.stem
    suffix = candidate.suffix
    idx = 1
    while True:
        alt = folder / f"{stem}_{idx}{suffix}"
        if not alt.exists():
            return alt
        idx += 1


def build_qr_payload() -> str:
    payload = {
        "host": get_lan_ip(),
        "port": int(server_config.get("port", 8765)),
        "token": server_config.get("token", ""),
        "hostname": socket.gethostname(),
    }
    return json.dumps(payload, separators=(",", ":"))


def build_qr_svg(data: str) -> str:
    factory = qrcode.image.svg.SvgPathImage
    qr = qrcode.QRCode(
        version=None,
        error_correction=qrcode.constants.ERROR_CORRECT_M,
        box_size=8,
        border=2,
    )
    qr.add_data(data)
    qr.make(fit=True)
    img = qr.make_image(image_factory=factory)
    buf = io.BytesIO()
    img.save(buf)
    svg = buf.getvalue().decode("utf-8")
    # Warnakan laluan QR supaya kontras pada latar putih kemas
    return svg


async def broadcast_ws(payload: dict[str, Any]) -> int:
    if not active_sockets:
        return 0
    raw = json.dumps(payload, ensure_ascii=False)
    dead: list[WebSocket] = []
    sent = 0
    for ws in list(active_sockets):
        try:
            await ws.send_text(raw)
            sent += 1
        except Exception:
            dead.append(ws)
    for ws in dead:
        active_sockets.discard(ws)
    return sent


async def clipboard_watcher_loop() -> None:
    global last_clipboard_text
    last_clipboard_text = await asyncio.to_thread(read_system_clipboard)
    while True:
        await asyncio.sleep(1.5)
        if not active_sockets:
            continue
        current = await asyncio.to_thread(read_system_clipboard)
        if not current or current == last_clipboard_text:
            continue
        # Elak gelung gema jika teks baru sahaja diterima daripada telefon
        if current == last_remote_clip_text and (time.time() - last_remote_clip_ts) < 3.0:
            last_clipboard_text = current
            continue
        last_clipboard_text = current
        await broadcast_ws({"type": "clipboard", "text": current})
        add_event("clipboard", "Papan keratan dihantar ke telefon", current[:80])


@asynccontextmanager
async def lifespan(_app: FastAPI):
    watcher = asyncio.create_task(clipboard_watcher_loop())
    try:
        yield
    finally:
        watcher.cancel()
        try:
            await watcher
        except asyncio.CancelledError:
            pass


app = FastAPI(title="MintLink Linux Mint Server", version=APP_VERSION, lifespan=lifespan)


def verify_token(x_mintlink_token: Optional[str] = Header(default=None, alias="X-MintLink-Token")) -> None:
    expected = server_config.get("token", "")
    if not expected or not x_mintlink_token or not secrets.compare_digest(x_mintlink_token.strip(), expected):
        raise HTTPException(status_code=401, detail="Token MintLink tidak sah")


def verify_localhost_or_token(
    request: Request,
    x_mintlink_token: Optional[str] = Header(default=None, alias="X-MintLink-Token"),
) -> None:
    client_host = request.client.host if request.client else ""
    if client_host in ("127.0.0.1", "::1", "localhost"):
        return
    verify_token(x_mintlink_token)


class TextPayload(BaseModel):
    text: str


class ActionPayload(BaseModel):
    action: str


class CommandPayload(BaseModel):
    command: str


@app.get("/api/ping", dependencies=[Depends(verify_token)])
async def api_ping() -> dict[str, Any]:
    return {
        "hostname": socket.gethostname(),
        "os": get_os_pretty_name(),
        "cpu_temp": get_cpu_temp(),
        "uptime": get_uptime_short(),
        "version": APP_VERSION,
    }


@app.post("/api/text", dependencies=[Depends(verify_token)])
async def api_receive_text(payload: TextPayload) -> dict[str, Any]:
    text = payload.text.strip()
    if not text:
        raise HTTPException(status_code=400, detail="Teks kosong")
    DOWNLOAD_DIR.mkdir(parents=True, exist_ok=True)
    stamp = time.strftime("%Y-%m-%d %H:%M:%S")
    with NOTES_FILE.open("a", encoding="utf-8") as f:
        f.write(f"[{stamp}] {text}\n")
    notify_desktop("MintLink - Teks Diterima", text)
    add_event("text", "Teks diterima dari telefon", text)
    return {"status": "ok", "message": "Teks disimpan & dipaparkan"}


@app.post("/api/upload", dependencies=[Depends(verify_token)])
async def api_upload_file(file: UploadFile = File(...)) -> dict[str, Any]:
    safe_name = sanitize_filename(file.filename or "")
    dest = unique_dest_path(DOWNLOAD_DIR, safe_name)
    total_size = 0
    try:
        with dest.open("wb") as out:
            while True:
                chunk = await file.read(64 * 1024)
                if not chunk:
                    break
                out.write(chunk)
                total_size += len(chunk)
    finally:
        await file.close()

    notify_desktop("MintLink - Fail Diterima", f"{dest.name} disimpan di Downloads/MintLink")
    add_event("file", f"Fail diterima: {dest.name}", f"{total_size} bytes")
    return {
        "status": "ok",
        "filename": dest.name,
        "size": total_size,
        "path": str(dest),
    }


@app.get("/api/clipboard", dependencies=[Depends(verify_token)])
async def api_get_clipboard() -> dict[str, Any]:
    text = await asyncio.to_thread(read_system_clipboard)
    return {"text": text}


@app.post("/api/clipboard", dependencies=[Depends(verify_token)])
async def api_set_clipboard(payload: TextPayload) -> dict[str, Any]:
    global last_clipboard_text, last_remote_clip_text, last_remote_clip_ts
    text = payload.text
    if not text:
        raise HTTPException(status_code=400, detail="Papan keratan kosong")
    last_remote_clip_text = text
    last_remote_clip_ts = time.time()
    last_clipboard_text = text
    ok = await asyncio.to_thread(write_system_clipboard, text)
    add_event("clipboard", "Papan keratan dikemaskini dari telefon", text[:80])
    return {"status": "ok", "applied": ok}


def execute_quick_action(action: str) -> str:
    env = os.environ.copy()
    env.setdefault("DISPLAY", ":0")

    def run_first(candidates: list[list[str]]) -> bool:
        for cmd in candidates:
            if shutil.which(cmd[0]):
                try:
                    subprocess.Popen(
                        cmd,
                        stdout=subprocess.DEVNULL,
                        stderr=subprocess.DEVNULL,
                        env=env,
                    )
                    return True
                except Exception:
                    continue
        return False

    if action == "vol_up":
        run_first([
            ["pactl", "set-sink-volume", "@DEFAULT_SINK@", "+5%"],
            ["amixer", "-D", "pulse", "sset", "Master", "5%+"],
        ])
        return "Volum +5%"
    if action == "vol_down":
        run_first([
            ["pactl", "set-sink-volume", "@DEFAULT_SINK@", "-5%"],
            ["amixer", "-D", "pulse", "sset", "Master", "5%-"],
        ])
        return "Volum -5%"
    if action == "mute":
        run_first([
            ["pactl", "set-sink-mute", "@DEFAULT_SINK@", "toggle"],
            ["amixer", "-D", "pulse", "sset", "Master", "toggle"],
        ])
        return "Tukar status senyap"
    if action == "media_play_pause":
        ok = run_first([
            ["playerctl", "play-pause"],
            ["xdotool", "key", "XF86AudioPlay"],
        ])
        return "Main/Jeda dihantar" if ok else "Pasang playerctl untuk kawalan media"
    if action == "lock":
        run_first([
            ["light-locker-command", "-l"],
            ["xflock4"],
            ["dm-tool", "lock"],
            ["loginctl", "lock-session"],
        ])
        return "Skrin dikunci"
    if action == "suspend":
        run_first([["systemctl", "suspend"]])
        return "Laptop ditidurkan"

    raise HTTPException(status_code=400, detail=f"Tindakan tidak dikenali: {action}")


@app.post("/api/action", dependencies=[Depends(verify_token)])
async def api_action(payload: ActionPayload) -> dict[str, Any]:
    msg = await asyncio.to_thread(execute_quick_action, payload.action.strip())
    add_event("action", f"Tindakan pantas: {payload.action}", msg)
    return {"status": "ok", "message": msg}


@app.post("/api/command", dependencies=[Depends(verify_token)])
async def api_command(payload: CommandPayload) -> dict[str, Any]:
    cmd = payload.command.strip()
    if not cmd:
        raise HTTPException(status_code=400, detail="Arahan kosong")

    env = os.environ.copy()
    env.setdefault("DISPLAY", ":0")

    def _run() -> dict[str, Any]:
        try:
            proc = subprocess.run(
                cmd,
                shell=True,
                capture_output=True,
                text=True,
                timeout=COMMAND_TIMEOUT_SEC,
                cwd=str(Path.home()),
                env=env,
            )
            return {
                "stdout": proc.stdout[:MAX_COMMAND_OUTPUT_CHARS],
                "stderr": proc.stderr[:MAX_COMMAND_OUTPUT_CHARS],
                "exit_code": proc.returncode,
            }
        except subprocess.TimeoutExpired:
            return {
                "stdout": "",
                "stderr": f"Had masa tamat ({COMMAND_TIMEOUT_SEC}s)",
                "exit_code": 124,
            }

    res = await asyncio.to_thread(_run)
    add_event("command", f"$ {cmd}", f"exit={res['exit_code']}")
    return res


@app.get("/api/files/{filename}", dependencies=[Depends(verify_token)])
async def api_download_shared_file(filename: str) -> FileResponse:
    safe_name = os.path.basename(filename)
    candidate = OUTBOX_DIR / safe_name
    if not candidate.exists() or not candidate.is_file():
        raise HTTPException(status_code=404, detail="Fail tidak ditemui")
    return FileResponse(path=str(candidate), filename=safe_name)


@app.websocket("/ws")
async def websocket_endpoint(
    websocket: WebSocket,
    token: Optional[str] = Query(default=None),
) -> None:
    header_token = websocket.headers.get("x-mintlink-token")
    provided = (token or header_token or "").strip()
    expected = server_config.get("token", "")
    if not expected or not provided or not secrets.compare_digest(provided, expected):
        await websocket.close(code=1008)
        return

    await websocket.accept()
    active_sockets.add(websocket)
    add_event("connect", "Telefon disambung (WebSocket)", f"Klien aktif: {len(active_sockets)}")

    try:
        while True:
            raw = await websocket.receive_text()
            try:
                msg = json.loads(raw)
            except Exception:
                continue
            msg_type = msg.get("type", "")
            if msg_type == "clipboard":
                text = str(msg.get("text", ""))
                if text:
                    global last_clipboard_text, last_remote_clip_text, last_remote_clip_ts
                    last_remote_clip_text = text
                    last_remote_clip_ts = time.time()
                    last_clipboard_text = text
                    await asyncio.to_thread(write_system_clipboard, text)
                    add_event("clipboard", "Sync papan keratan (WS)", text[:80])
    except WebSocketDisconnect:
        pass
    finally:
        active_sockets.discard(websocket)
        add_event("disconnect", "Telefon terputus", f"Klien aktif: {len(active_sockets)}")


# ==============================================================================
# Papan Pemuka Tempatan Linux Mint (Localhost 127.0.0.1 sahaja - AMOLED Dark Tonal)
# ==============================================================================

@app.post("/local/send-text", dependencies=[Depends(verify_localhost_or_token)])
async def local_send_text(payload: TextPayload) -> JSONResponse:
    text = payload.text.strip()
    if not text:
        raise HTTPException(status_code=400, detail="Teks kosong")
    count = await broadcast_ws({"type": "text", "text": text})
    add_event("text", "Teks dihantar ke telefon", text)
    return JSONResponse({"sent_clients": count})


@app.post("/local/send-file", dependencies=[Depends(verify_localhost_or_token)])
async def local_send_file(file: UploadFile = File(...)) -> JSONResponse:
    safe_name = sanitize_filename(file.filename or "")
    dest = unique_dest_path(OUTBOX_DIR, safe_name)
    try:
        with dest.open("wb") as out:
            while True:
                chunk = await file.read(64 * 1024)
                if not chunk:
                    break
                out.write(chunk)
    finally:
        await file.close()
    count = await broadcast_ws({"type": "file_ready", "filename": dest.name})
    add_event("file", f"Fail dihantar ke telefon: {dest.name}", f"Klien: {count}")
    return JSONResponse({"filename": dest.name, "sent_clients": count})


@app.post("/local/rotate-token", dependencies=[Depends(verify_localhost_or_token)])
async def local_rotate_token() -> JSONResponse:
    server_config["token"] = secrets.token_urlsafe(12)
    CONFIG_FILE.write_text(json.dumps(server_config, indent=2) + "\n", encoding="utf-8")
    add_event("security", "Token keselamatan ditukar baharu", "Imbas semula kod QR di telefon")
    return JSONResponse({"status": "ok"})


@app.get("/", response_class=HTMLResponse, dependencies=[Depends(verify_localhost_or_token)])
async def local_dashboard() -> HTMLResponse:
    lan_ip = get_lan_ip()
    port = int(server_config.get("port", 8765))
    token = server_config.get("token", "")
    qr_svg = build_qr_svg(build_qr_payload())
    client_count = len(active_sockets)
    status_badge = "AKTIF" if client_count > 0 else "MENUNGGU"
    badge_color = "#00E676" if client_count > 0 else "#00E5FF"

    events_html = ""
    if not recent_events:
        events_html = '<div class="muted">Tiada aktiviti lagi. Imbas kod QR di telefon MintLink.</div>'
    else:
        for ev in recent_events[:12]:
            events_html += (
                '<div class="ev-row">'
                f'<span class="ev-time">{html.escape(ev["time"])}</span>'
                f'<span class="ev-title">{html.escape(ev["title"])}</span>'
                f'<span class="ev-detail">{html.escape(ev["detail"])}</span>'
                '</div>'
            )

    page = f"""<!DOCTYPE html>
<html lang="ms">
<head>
  <meta charset="utf-8"/>
  <meta name="viewport" content="width=device-width,initial-scale=1"/>
  <title>MintLink — Linux Mint Control</title>
  <style>
    :root {{
      --bg:#000000; --surface:#0D1117; --elev:#161B22; --outline:#262C36;
      --cyan:#00E5FF; --green:#00E676; --amber:#FFAB00; --red:#FF5252;
      --text:#F0F6FC; --muted:#8B949E;
    }}
    * {{ box-sizing:border-box; }}
    body {{
      margin:0; padding:20px; background:var(--bg); color:var(--text);
      font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;
    }}
    .wrap {{ max-width:900px; margin:0 auto; display:grid; gap:14px; }}
    .head {{ display:flex; align-items:center; justify-content:space-between; gap:12px; }}
    h1 {{ margin:0; font-size:22px; letter-spacing:-0.3px; }}
    .pill {{
      display:inline-flex; align-items:center; gap:7px; padding:5px 12px; border-radius:999px;
      font-size:12px; font-weight:700; color:{badge_color};
      background:{badge_color}22; border:1px solid {badge_color}66;
    }}
    .dot {{ width:8px; height:8px; border-radius:50%; background:{badge_color}; }}
    .grid {{ display:grid; grid-template-columns:repeat(auto-fit,minmax(300px,1fr)); gap:14px; }}
    .card {{
      background:linear-gradient(155deg, rgba(0,229,255,0.08), var(--surface) 55%);
      border:1px solid var(--outline); border-radius:16px; padding:16px;
    }}
    .card h2 {{ margin:0 0 10px 0; font-size:15px; color:var(--text); }}
    .qr-box {{
      background:#FFFFFF; padding:12px; border-radius:14px; width:210px; height:210px;
      display:flex; align-items:center; justify-content:center; margin:8px 0 12px 0;
    }}
    .qr-box svg {{ width:100%; height:100%; }}
    .kv {{ font-size:13px; color:var(--muted); margin:4px 0; }}
    .kv b {{ color:var(--text); font-family:monospace; }}
    textarea, input[type=file] {{
      width:100%; background:var(--bg); color:var(--text); border:1px solid var(--outline);
      border-radius:12px; padding:10px; font-size:13px; outline:none;
    }}
    textarea:focus {{ border-color:var(--cyan); }}
    .btn-row {{ display:flex; gap:10px; margin-top:10px; flex-wrap:wrap; }}
    button {{
      border:none; border-radius:12px; padding:10px 16px; font-weight:700; font-size:13px;
      cursor:pointer;
    }}
    .btn-primary {{
      background:linear-gradient(90deg,var(--cyan),var(--green)); color:#000000;
    }}
    .btn-outline {{
      background:rgba(0,229,255,0.10); color:var(--cyan); border:1px solid rgba(0,229,255,0.4);
    }}
    .ev-row {{
      display:grid; grid-template-columns:72px 1fr; gap:4px 10px;
      padding:8px 0; border-bottom:1px solid var(--outline); font-size:12.5px;
    }}
    .ev-row:last-child {{ border-bottom:none; }}
    .ev-time {{ color:var(--cyan); font-family:monospace; }}
    .ev-title {{ font-weight:600; color:var(--text); }}
    .ev-detail {{ grid-column:2; color:var(--muted); word-break:break-word; }}
    .muted {{ color:var(--muted); font-size:13px; }}
  </style>
</head>
<body>
  <div class="wrap">
    <div class="head">
      <div>
        <h1>MintLink • {html.escape(socket.gethostname())}</h1>
        <div class="muted">{html.escape(get_os_pretty_name())} • Suhu CPU: {html.escape(get_cpu_temp())} • Uptime: {html.escape(get_uptime_short())}</div>
      </div>
      <span class="pill"><span class="dot"></span>{status_badge} ({client_count})</span>
    </div>

    <div class="grid">
      <div class="card">
        <h2>Imbas QR di Telefon (Pair Pantas)</h2>
        <div class="qr-box">{qr_svg}</div>
        <div class="kv">IP LAN: <b>{html.escape(lan_ip)}</b></div>
        <div class="kv">Port: <b>{port}</b></div>
        <div class="kv">Token: <b>{html.escape(token)}</b></div>
        <div class="kv">Folder Terima: <b>~/Downloads/MintLink</b></div>
        <div class="btn-row">
          <button class="btn-outline" onclick="rotateToken()">Tukar Token</button>
          <button class="btn-outline" onclick="location.reload()">Segar Semula</button>
        </div>
      </div>

      <div class="card">
        <h2>Hantar ke Telefon (Realme 9i)</h2>
        <textarea id="noteTxt" rows="3" placeholder="Taip teks atau pautan untuk dihantar terus ke telefon..."></textarea>
        <div class="btn-row">
          <button class="btn-primary" onclick="sendNote()">Hantar Teks</button>
        </div>
        <hr style="border:none;border-top:1px solid var(--outline);margin:14px 0;"/>
        <input id="fileInp" type="file"/>
        <div class="btn-row">
          <button class="btn-primary" onclick="sendFile()">Hantar Fail</button>
        </div>
        <div id="statusMsg" class="muted" style="margin-top:10px;"></div>
      </div>
    </div>

    <div class="card">
      <h2>Log Aktiviti Semasa</h2>
      {events_html}
    </div>
  </div>
  <script>
    async function sendNote() {{
      const txt = document.getElementById('noteTxt').value.trim();
      if (!txt) return;
      const r = await fetch('/local/send-text', {{
        method:'POST', headers:{{'Content-Type':'application/json'}},
        body:JSON.stringify({{text:txt}})
      }});
      const d = await r.json();
      document.getElementById('noteTxt').value = '';
      document.getElementById('statusMsg').textContent = 'Teks dihantar ke ' + d.sent_clients + ' peranti.';
    }}
    async function sendFile() {{
      const inp = document.getElementById('fileInp');
      if (!inp.files.length) return;
      const fd = new FormData();
      fd.append('file', inp.files[0]);
      document.getElementById('statusMsg').textContent = 'Menghantar fail...';
      const r = await fetch('/local/send-file', {{ method:'POST', body:fd }});
      const d = await r.json();
      inp.value = '';
      document.getElementById('statusMsg').textContent = 'Fail ' + d.filename + ' dihantar (' + d.sent_clients + ' peranti).';
    }}
    async function rotateToken() {{
      if (!confirm('Tukar token keselamatan baharu? Anda perlu imbas semula QR di telefon.')) return;
      await fetch('/local/rotate-token', {{ method:'POST' }});
      location.reload();
    }}
  </script>
</body>
</html>"""
    return HTMLResponse(page)


def print_terminal_banner() -> None:
    lan_ip = get_lan_ip()
    port = int(server_config.get("port", 8765))
    token = server_config.get("token", "")
    print("=" * 62)
    print(f" MintLink Server v{APP_VERSION} — {socket.gethostname()}")
    print("=" * 62)
    print(f" IP LAN     : {lan_ip}")
    print(f" Port       : {port}")
    print(f" Token      : {token}")
    print(f" Dashboard  : http://127.0.0.1:{port}")
    print(f" Fail Terima: {DOWNLOAD_DIR}")
    print("-" * 62)
    qr = qrcode.QRCode(border=1)
    qr.add_data(build_qr_payload())
    qr.make(fit=True)
    qr.print_ascii(invert=True)
    print("=" * 62)


def main() -> None:
    global server_config
    parser = argparse.ArgumentParser(description="MintLink Wireless Bridge Server untuk Linux Mint")
    parser.add_argument("--host", default="0.0.0.0", help="Alamat bind (lalai: 0.0.0.0)")
    parser.add_argument("--port", type=int, default=None, help="Port server (lalai: 8765)")
    parser.add_argument("--no-qr", action="store_true", help="Jangan cetak QR di terminal")
    args = parser.parse_args()

    server_config = load_or_create_config(port_override=args.port)
    if not args.no_qr:
        print_terminal_banner()

    uvicorn.run(
        app,
        host=args.host,
        port=int(server_config["port"]),
        log_level="warning",
        access_log=False,
    )


if __name__ == "__main__":
    main()
