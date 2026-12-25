# Kernel Setup Guide — POCO X3 NFC (`surya` / `WCN3990`)

> **READ THIS BEFORE DOING ANYTHING.**
> This guide modifies the **Wi-Fi driver (`qcacld-3.0`)** in a custom kernel and boots it **strictly in RAM** via `fastboot boot`.
> It does **NOT** require flashing `/boot`, `/vendor`, `/system`, or wiping user data.

---

## Anti-Brick Safety Rules

Follow every single rule below without exception:

1. **NEVER run `fastboot flash boot`**, `fastboot flash dtbo`, `fastboot flash vbmeta`, or `fastboot -w`.
   - Always use **`fastboot boot <out_boot.img>`** (temporary RAM boot).
   - If anything goes wrong (bootloop, Wi-Fi crash, panic), **holding the Power button for ~10 seconds reboots straight back into your untouched stock kernel.**
2. **Always back up your OWN device's `boot.img` and `/proc/config.gz` first.**
   - Never use someone else's `boot.img` (different ROM, Magisk version, or security patch can fail to boot).
3. **Verify your `boot.img` format before repacking.**
   - `repack_boot_v2.py` supports **Android Boot Image v2 with 4096-byte pages only**. If `--verify` fails or reports another header version, **stop**.
4. **Keep `SELinux` in `Enforcing` mode** — this patchset does not require disabling SELinux.
5. **Confirm you actually have a POCO X3 NFC (`surya` / `M2007J20CG`, `WCN3990`).**
   - Do **not** boot a `surya` kernel on any other phone.

---

## Prerequisites

- Unlocked bootloader + root access (e.g., Magisk) on **POCO X3 NFC (`surya`)**
- `adb` and `fastboot` (Android Platform-Tools) on your computer
- **Docker** (used to build the kernel on a **case-sensitive** Linux ext4 volume — macOS/Windows case-insensitive filesystems break Linux kernel builds)
- Clean OEM `surya` kernel source tree (git repo containing `drivers/staging/qcacld-3.0`)
- Compiled `owly` ARM64 binary placed at `/data/local/tmp/owly` on the phone (from `omdrop-owl`)

---

## What Is Included in `patches/surya/`

| File | Purpose |
| :--- | :--- |
| `surya-awdl-edits.patch` | Minimal diff against `qcacld-3.0` (5 files: `target_if_p2p.c`, `wlan_hdd_main.c`, `wlan_hdd_nan_datapath.c`, `wma_data.c`, `wma_mgmt.c`) |
| `headers/wlan_awdl_api.h` | Cross-TU prototypes |
| `headers/wlan_hdd_awdl.h` | Sysfs controls (`awdl_enable`, `awdl_freq`, `awdl_mac`, `awdl_status`), `awdlndi0` lifecycle, and `netif_carrier_on` re-arm fix |
| `headers/wma_awdl_bridge.h` | Raw 802.11 TX bridge, WMI RX MAC filter (HW ACK), PHY/MIMO overrides, and multi-MSDU A-MSDU aggregation |
| `Dockerfile.kbuild` | Ubuntu 24.04 ARM64 builder image (`clang-19` / `lld-19` with fallback to distro `clang` / `lld`) |
| `build_surya_kernel.sh` | Idempotent Docker kernel build producing `out/Image.gz` |
| `repack_boot_v2.py` | Byte-exact Boot Image v2 kernel swapper preserving your stock ramdisk, Magisk, and DTB |
| `airdrop_run.sh` | Safe CLI runner on the phone (`Ctrl-C` cleanly restores stock Wi-Fi) |

---

## Step-by-Step Setup

### 1. Prepare your workspace & back up stock files

Create a working directory (outside this repo) and pull **your own** `config.gz` and `boot.img`:

```bash
export SURYA_WORKDIR="$HOME/surya-awdl-work"
mkdir -p "$SURYA_WORKDIR/stock" "$SURYA_WORKDIR/out"

# Confirm device codename before touching anything!
adb shell getprop ro.product.device
# MUST print: surya

# Dump running kernel config
adb shell 'su -c "cat /proc/config.gz"' > "$SURYA_WORKDIR/stock/config.gz"

# Find active boot slot (if A/B) or /dev/block/by-name/boot, then back it up
BOOT_DEV=$(adb shell 'su -c "readlink -f /dev/block/by-name/boot$(getprop ro.boot.slot_suffix)"' | tr -d '\r')
echo "Boot partition: $BOOT_DEV"
adb shell "su -c 'cat $BOOT_DEV'" > "$SURYA_WORKDIR/stock/stock_boot.img"
ls -lh "$SURYA_WORKDIR/stock/stock_boot.img" "$SURYA_WORKDIR/stock/config.gz"
```

Keep a safe second copy of `stock_boot.img`. Never skip this step.

### 2. Verify your `stock_boot.img` layout

```bash
python3 patches/surya/repack_boot_v2.py --verify "$SURYA_WORKDIR/stock/stock_boot.img"
```

Check the output before proceeding:
- `hdr_match_except_id=True`
- `exact_match=True`
- No errors about unsupported `header_version` or `page_size`.

### 3. Clone your clean `surya` kernel source

Place your clean OEM `surya` kernel git repository at `$SURYA_WORKDIR/kernel-surya`. (It must contain `Makefile` and `drivers/staging/qcacld-3.0/`.)

### 4. Build `Image.gz` in Docker

```bash
./patches/surya/build_surya_kernel.sh
```

The script automatically:
1. Builds the `surya-kbuild:24.04` Docker image (if missing).
2. Creates a case-sensitive Docker volume (`surya-ksrc`) and seeds `kernel-surya` via `git archive HEAD`.
3. Applies `patches/surya/surya-awdl-edits.patch` and copies the 3 headers from `patches/surya/headers/`.
4. Imports your `stock/config.gz` and compiles `Image.gz` into `$SURYA_WORKDIR/out/Image.gz`.

### 5. Repack the RAM-bootable test image

Pass positional arguments: `<stock_boot.img> <Image.gz> <out_boot.img>`.

```bash
python3 patches/surya/repack_boot_v2.py \
  "$SURYA_WORKDIR/stock/stock_boot.img" \
  "$SURYA_WORKDIR/out/Image.gz" \
  "$SURYA_WORKDIR/out/boot_awdl_test.img"
```

This keeps your stock **ramdisk (including Magisk)**, **recovery DTBO**, and **DTB** completely intact.

### 6. Boot strictly in RAM (`fastboot boot`)

```bash
adb reboot bootloader
fastboot boot "$SURYA_WORKDIR/out/boot_awdl_test.img"
```

Wait ~30–60 seconds for Android to boot, then verify:

```bash
adb shell 'su -c "cat /sys/module/wlan/parameters/awdl_status"'
# Expected: enabled=0 ndi_vdev=-1 freq=2437 mac=... tx_acc=0 ...
adb shell getenforce
# Expected: Enforcing
```

If the phone does not boot cleanly, **hold Power for ~10 seconds**. It will reboot back into your untouched stock kernel with all data intact.

### 7. Install `owly` and the Android apps

1. Push your compiled `owly` ARM64 binary to `/data/local/tmp/owly` and mark it executable (`chmod 755`).
2. Install `app-airdrop-debug.apk` (and optionally `app-proximity-debug.apk`) via `adb install -r`.
3. Grant **Magisk root** and **Bluetooth / Notifications / Files** permissions when prompted.

### 8. Optional CLI runner (without the app UI)

You can also test directly from `adb shell`:

```bash
adb push patches/surya/airdrop_run.sh /data/local/tmp/airdrop_run.sh
adb shell 'su -c "chmod 755 /data/local/tmp/airdrop_run.sh && /data/local/tmp/airdrop_run.sh 6 POCO-X3-NFC"'
```

Pressing `Ctrl-C` automatically stops `owly`, sets `awdl_enable=0`, resets `con_mode=0`, and re-enables stock Wi-Fi.

---

## Recovery & Uninstall

- **Revert kernel changes immediately:** just reboot the phone normally. Since nothing was flashed to `/boot`, a reboot restores 100% stock Wi-Fi and kernel.
- **Restore Wi-Fi manually after a killed session:**
  ```bash
  adb shell 'su -c "killall owly 2>/dev/null; echo 0 > /sys/module/wlan/parameters/awdl_enable; ip link set wlan0 down; echo 0 > /sys/module/wlan/parameters/con_mode; svc wifi enable"'
  ```
- **Remove on-device files:**
  ```bash
  adb shell 'su -c "rm -rf /data/local/tmp/owly /data/local/tmp/awdl /data/local/tmp/airdrop_run.sh /data/local/tmp/hci_probe"'
  ```

---

## Disclaimer

Even though `fastboot boot` does not overwrite `/boot`, you assume full responsibility for running custom kernel code on your hardware. Always verify device codename, back up your own `boot.img`, and never flash untested images.
