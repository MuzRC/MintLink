#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
INSTALL_DIR="$HOME/.local/share/mintlink"
BIN_DIR="$HOME/.local/bin"
APP_DIR="$HOME/.local/share/applications"
ICON_DIR="$HOME/.local/share/icons/hicolor/scalable/apps"
AUTOSTART_DIR="$HOME/.config/autostart"

echo "============================================================"
echo " Pemasangan MintLink untuk Linux Mint 27 Xfce"
echo "============================================================"

echo "[1/5] Menyemak pakej sokongan sistem (python3-venv, xclip, libnotify, playerctl)..."
MISSING_PKGS=()
for pkg in python3-venv xclip libnotify-bin playerctl curl; do
  if ! dpkg -s "$pkg" >/dev/null 2>&1; then
    MISSING_PKGS+=("$pkg")
  fi
done

if [ "${#MISSING_PKGS[@]}" -gt 0 ]; then
  echo "Memasang pakej: ${MISSING_PKGS[*]}"
  sudo apt update && sudo apt install -y "${MISSING_PKGS[@]}"
else
  echo "Semua pakej sokongan sistem sudah tersedia."
fi

echo "[2/5] Menyalin fail aplikasi ke $INSTALL_DIR..."
mkdir -p "$INSTALL_DIR" "$BIN_DIR" "$APP_DIR" "$ICON_DIR" "$AUTOSTART_DIR"
cp "$SCRIPT_DIR/mintlink_server.py" "$INSTALL_DIR/mintlink_server.py"
cp "$SCRIPT_DIR/requirements.txt" "$INSTALL_DIR/requirements.txt"
cp "$SCRIPT_DIR/mintlink_launcher.sh" "$INSTALL_DIR/mintlink_launcher.sh"
chmod +x "$INSTALL_DIR/mintlink_server.py" "$INSTALL_DIR/mintlink_launcher.sh"

echo "[3/5] Menyediakan persekitaran Python (.venv) & pakej ringan..."
if [ ! -d "$INSTALL_DIR/.venv" ]; then
  python3 -m venv "$INSTALL_DIR/.venv"
fi
"$INSTALL_DIR/.venv/bin/pip" install   --resume-retries 5   --retries 10   --timeout 60   --prefer-binary   -r "$INSTALL_DIR/requirements.txt"

echo "[4/5] Memasang ikon AMOLED, pintasan menu Xfce & arahan CLI 'mintlink'..."
ln -sf "$INSTALL_DIR/mintlink_launcher.sh" "$BIN_DIR/mintlink"
cp "$SCRIPT_DIR/mintlink.svg" "$ICON_DIR/mintlink.svg"

sed "s|%h|$HOME|g" "$SCRIPT_DIR/mintlink.desktop" >"$APP_DIR/mintlink.desktop"
chmod +x "$APP_DIR/mintlink.desktop"

cat >"$AUTOSTART_DIR/mintlink-autostart.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=MintLink Background Bridge
Comment=Jalankan server MintLink di latar belakang semasa log masuk
Exec=$HOME/.local/bin/mintlink autostart
Icon=mintlink
Terminal=false
X-GNOME-Autostart-enabled=true
EOF

if command -v update-desktop-database >/dev/null 2>&1; then
  update-desktop-database "$APP_DIR" >/dev/null 2>&1 || true
fi
if command -v gtk-update-icon-cache >/dev/null 2>&1; then
  gtk-update-icon-cache -f -t "$HOME/.local/share/icons/hicolor" >/dev/null 2>&1 || true
fi

echo "[5/5] Menyemak firewall (ufw) untuk port 8765 (LAN sahaja)..."
if command -v ufw >/dev/null 2>&1; then
  if sudo ufw status 2>/dev/null | grep -qi "Status: active"; then
    echo "UFW aktif — membenarkan port 8765/tcp pada rangkaian tempatan (LAN)..."
    sudo ufw allow proto tcp from 192.168.0.0/16 to any port 8765 comment "MintLink LAN" || true
    sudo ufw allow proto tcp from 10.0.0.0/8 to any port 8765 comment "MintLink LAN" || true
    sudo ufw allow proto tcp from 172.16.0.0/12 to any port 8765 comment "MintLink LAN" || true
  fi
fi

echo ""
echo "Pemasangan selesai!"
echo " - Buka melalui Menu Aplikasi Xfce -> cari 'MintLink' (terus buka dashboard QR)"
echo " - Atau jalankan di Terminal: ~/.local/bin/mintlink cli  (papar QR di terminal)"
echo " - Semak status server      : ~/.local/bin/mintlink status"
echo " - Hentikan server          : ~/.local/bin/mintlink stop"
