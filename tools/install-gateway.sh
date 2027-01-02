#!/bin/sh
# Installs and starts the OpenHub hub gateway on a Linux x86_64 computer and prints its pairing JSON.
# It is the command a harness runs when the phone sets up a hub through that harness. Nothing else on
# the computer is changed: the binary, provider descriptors, state and logs live under one directory.
set -eu
VERSION="0.1.0"
BASE="${OPENHUB_GATEWAY_BASE:-https://github.com/aturzone/openhub/releases/download/hub-gateway-${VERSION}}"
HOME_DIR="${OPENHUB_GATEWAY_HOME:-$HOME/.local/share/openhub-gateway}"
PORT="${OPENHUB_PORT:-47800}"
NAME="${OPENHUB_NAME:-$(hostname 2>/dev/null || echo OpenHub-computer)}"
PB="${OPENHUB_PUBLIC_BASE:-}"
OT="${OPENHUB_OPENTUNNEL_PROFILE:-}"
OT_BIN="${OPENHUB_OPENTUNNEL_BIN:-}"
if [ -n "$PB" ] && [ -n "$OT" ]; then
  echo "openhubd setup: set OPENHUB_PUBLIC_BASE or OPENHUB_OPENTUNNEL_PROFILE, not both" >&2
  exit 1
fi
if [ -n "$OT" ] && ! printf '%s' "$OT" | grep -Eq '^[a-z0-9-]+$'; then
  echo "openhubd setup: OPENHUB_OPENTUNNEL_PROFILE must contain lowercase letters, numbers and hyphens" >&2
  exit 1
fi
OS="$(uname -s 2>/dev/null || echo unknown)"
ARCH="$(uname -m 2>/dev/null || echo unknown)"
case "$OS:$ARCH" in
  Linux:x86_64|Linux:amd64) ;;
  *) echo "openhubd setup: the prebuilt gateway needs Linux x86_64 (found $OS $ARCH)" >&2; exit 1 ;;
esac
command -v curl >/dev/null 2>&1 || { echo "openhubd setup: curl is required" >&2; exit 1; }
mkdir -p "$HOME_DIR/bin" "$HOME_DIR/harness"
BIN="$HOME_DIR/bin/openhubd"
PROVIDERS="$HOME_DIR/gateway-providers.json"
if [ ! -x "$BIN" ]; then
  curl -fsSL "$BASE/openhubd" -o "$BIN.tmp"
  chmod 700 "$BIN.tmp"
  mv "$BIN.tmp" "$BIN"
fi
if [ ! -f "$PROVIDERS" ]; then
  curl -fsSL "$BASE/gateway-providers.json" -o "$PROVIDERS.tmp"
  mv "$PROVIDERS.tmp" "$PROVIDERS"
fi
RUNNING=0
if [ -f "$HOME_DIR/gateway.pid" ] && kill -0 "$(cat "$HOME_DIR/gateway.pid")" 2>/dev/null; then
  RUNNING=1
fi
if [ "$RUNNING" = 0 ]; then
  if [ -n "$PB" ]; then
    nohup "$BIN" serve --bind 127.0.0.1 --port "$PORT" --name "$NAME" --providers "$PROVIDERS" --home "$HOME_DIR" --public-base "$PB" >"$HOME_DIR/gateway.log" 2>&1 &
  elif [ -n "$OT" ]; then
    nohup "$BIN" serve --bind 127.0.0.1 --port "$PORT" --name "$NAME" --providers "$PROVIDERS" --home "$HOME_DIR" --opentunnel-profile "$OT" ${OT_BIN:+--opentunnel-bin "$OT_BIN"} >"$HOME_DIR/gateway.log" 2>&1 &
  else
    nohup "$BIN" serve --bind 0.0.0.0 --port "$PORT" --name "$NAME" --providers "$PROVIDERS" --home "$HOME_DIR" >"$HOME_DIR/gateway.log" 2>&1 &
  fi
  echo $! > "$HOME_DIR/gateway.pid"
  i=0
  while [ "$i" -lt 60 ]; do
    grep -q "openhubd " "$HOME_DIR/gateway.log" 2>/dev/null && break
    kill -0 "$(cat "$HOME_DIR/gateway.pid")" 2>/dev/null || break
    i=$((i + 1))
    sleep 0.1
  done
fi
if ! kill -0 "$(cat "$HOME_DIR/gateway.pid")" 2>/dev/null; then
  echo "openhubd setup: the gateway did not start; its log follows:" >&2
  tail -n 20 "$HOME_DIR/gateway.log" >&2 || true
  exit 1
fi
if [ -n "$PB" ]; then
  "$BIN" pairing --bind 127.0.0.1 --port "$PORT" --name "$NAME" --home "$HOME_DIR" --public-base "$PB"
elif [ -n "$OT" ]; then
  "$BIN" pairing --bind 127.0.0.1 --port "$PORT" --name "$NAME" --home "$HOME_DIR" --opentunnel-profile "$OT" ${OT_BIN:+--opentunnel-bin "$OT_BIN"}
else
  LAN="$(hostname -I 2>/dev/null | awk '{print $1}')"
  [ -n "$LAN" ] || LAN=127.0.0.1
  "$BIN" pairing --bind "$LAN" --port "$PORT" --name "$NAME" --home "$HOME_DIR"
fi
