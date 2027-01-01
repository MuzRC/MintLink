#!/usr/bin/env bash
set -euo pipefail

INSTALL_DIR="$HOME/.local/share/mintlink"
VENV_PY="$INSTALL_DIR/.venv/bin/python"
SERVER_SCRIPT="$INSTALL_DIR/mintlink_server.py"
PID_FILE="$HOME/.config/mintlink/server.pid"
LOG_FILE="$HOME/.config/mintlink/server.log"
CONFIG_FILE="$HOME/.config/mintlink/config.json"

mkdir -p "$HOME/.config/mintlink"

get_port() {
  if [ -f "$CONFIG_FILE" ]; then
    python3 -c 'import json,sys; print(json.load(open(sys.argv[1])).get("port", 8765))' "$CONFIG_FILE" 2>/dev/null || echo 8765
  else
    echo 8765
  fi
}

is_running() {
  if [ -f "$PID_FILE" ]; then
    PID=$(cat "$PID_FILE" 2>/dev/null || true)
    if [ -n "$PID" ] && kill -0 "$PID" 2>/dev/null; then
      return 0
    fi
  fi
  return 1
}

start_background() {
  if is_running; then
    return 0
  fi
  nohup "$VENV_PY" "$SERVER_SCRIPT" --no-qr >>"$LOG_FILE" 2>&1 &
  echo $! >"$PID_FILE"
  PORT=$(get_port)
  for _ in $(seq 1 25); do
    if curl -fsS "http://127.0.0.1:${PORT}/" >/dev/null 2>&1; then
      break
    fi
    sleep 0.2
  done
}

stop_background() {
  if is_running; then
    PID=$(cat "$PID_FILE")
    kill "$PID" 2>/dev/null || true
    rm -f "$PID_FILE"
    echo "MintLink server dihentikan (PID $PID)."
  else
    echo "MintLink server tidak sedang berjalan."
  fi
}

case "${1:-gui}" in
  stop|--stop)
    stop_background
    ;;
  status|--status)
    PORT=$(get_port)
    if is_running; then
      echo "MintLink AKTIF (PID $(cat "$PID_FILE"), http://127.0.0.1:${PORT})"
    else
      echo "MintLink TIDAK AKTIF"
    fi
    ;;
  cli|--cli)
    stop_background >/dev/null 2>&1 || true
    exec "$VENV_PY" "$SERVER_SCRIPT"
    ;;
  autostart|--autostart)
    start_background
    ;;
  gui|--gui|*)
    start_background
    PORT=$(get_port)
    if command -v xdg-open >/dev/null 2>&1; then
      xdg-open "http://127.0.0.1:${PORT}/" >/dev/null 2>&1 &
    fi
    ;;
esac
