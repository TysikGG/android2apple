#!/system/bin/sh
# Safe RAM-only AirDrop runner for POCO X3 NFC (surya / WCN3990).
# Uses hybrid con_mode=4 (wlan0 monitor RX) + concurrent awdlndi0 (NDI TX).
# Pressing Ctrl-C cleanly restores stock Wi-Fi (con_mode=0).
set -eu

CHAN="${1:-6}"
NAME="${2:-POCO-X3-NFC}"
if [ -d /sdcard/Download ]; then
  DIR="/sdcard/Download/AirDrop"
else
  DIR="/data/local/tmp/awdl/inbox"
fi
OWLY="/data/local/tmp/owly"
AWDL_DIR="/data/local/tmp/awdl"

case "$CHAN" in
  6)  FREQ=2437 ;;
  44) FREQ=5220 ;;
  *)  echo "Usage: $0 [6|44] [device-name]"; exit 1 ;;
esac

if [ ! -r /sys/module/wlan/parameters/awdl_status ]; then
  echo "ERROR: AWDL kernel interface not found. Boot the patched kernel in RAM first."
  exit 2
fi
if [ ! -x "$OWLY" ]; then
  echo "ERROR: $OWLY not found or not executable."
  exit 3
fi

mkdir -p "$DIR" "$AWDL_DIR/home"

cleanup() {
  echo "[airdrop] restoring stock Wi-Fi..."
  kill "${RECV_PID:-}" "${AWDL_PID:-}" 2>/dev/null || true
  wait "${RECV_PID:-}" "${AWDL_PID:-}" 2>/dev/null || true
  echo 0 > /sys/module/wlan/parameters/awdl_enable 2>/dev/null || true
  ip link set wlan0 down 2>/dev/null || true
  echo 0 > /sys/module/wlan/parameters/con_mode 2>/dev/null || true
  svc wifi enable 2>/dev/null || true
  echo "[airdrop] done — Wi-Fi restored."
}
trap cleanup INT TERM EXIT

echo "[airdrop] switching wlan0 to monitor mode (ch $CHAN / $FREQ MHz)..."
svc wifi disable
sleep 1
echo 4 > /sys/module/wlan/parameters/con_mode
ip link set wlan0 up
iw dev wlan0 set freq "$FREQ"

echo "[airdrop] starting concurrent NDI vdev (awdlndi0) for TX + HW ACK..."
WLAN_MAC=$(cat /sys/class/net/wlan0/address)
echo "$WLAN_MAC" > /sys/module/wlan/parameters/awdl_mac
echo "$FREQ" > /sys/module/wlan/parameters/awdl_freq
echo 1 > /sys/module/wlan/parameters/awdl_enable
sleep 1
cat /sys/module/wlan/parameters/awdl_status

echo "[airdrop] launching owly standalone (awdl0 on wlan0 + awdlndi0 TX bridge)..."
"$OWLY" standalone --monitor wlan0 --tap awdl0 --channel "$CHAN" --name "$NAME" --presence fixed --peers-file "$AWDL_DIR/peers.txt" &
AWDL_PID=$!
sleep 2

echo "[airdrop] launching owly receive -> $DIR ..."
env HOME="$AWDL_DIR/home" XDG_CONFIG_HOME="$AWDL_DIR/home" XDG_DATA_HOME="$AWDL_DIR/home" \
  "$OWLY" receive --iface awdl0 --dir "$DIR" --name "$NAME" --accept &
RECV_PID=$!

echo "[airdrop] AirDrop active as '$NAME' on ch $CHAN ($FREQ MHz). Press Ctrl-C to stop and restore Wi-Fi."
wait "$AWDL_PID"
