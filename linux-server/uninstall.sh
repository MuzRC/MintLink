#!/usr/bin/env bash
set -euo pipefail

if [ -x "$HOME/.local/bin/mintlink" ]; then
  "$HOME/.local/bin/mintlink" stop || true
fi

rm -rf "$HOME/.local/share/mintlink"
rm -f "$HOME/.local/bin/mintlink"
rm -f "$HOME/.local/share/applications/mintlink.desktop"
rm -f "$HOME/.config/autostart/mintlink-autostart.desktop"
rm -f "$HOME/.local/share/icons/hicolor/scalable/apps/mintlink.svg"

echo "MintLink telah dibuang dari Linux Mint (fail di ~/Downloads/MintLink dikekalkan)."
