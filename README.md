# android2apple

An Android monorepo for native interoperability between **POCO X3 NFC (`surya` / Qualcomm `WCN3990`)** and the Apple ecosystem (**AirDrop over AWDL** and **BLE Continuity popups**) on a shared Kotlin core.

> **Testing status & hardware coupling:** All tests were performed exclusively on a rooted **POCO X3 NFC (`surya`, `M2007J20CG`, Qualcomm `WCN3990`, Android 15, `SELinux: Enforcing`)**, and the project is currently tightly coupled to its architecture (kernel `qcacld-3.0` interface, `WCN3990` radio quirks, and QTI Bluetooth HAL). We warmly welcome contributors who would like to help abstract and adapt it for other Android devices and Wi-Fi/BT chipsets!

> **Required first step:** Before using `app-airdrop`, you **must patch and boot your phone's kernel first** (strictly **in RAM** via `fastboot boot` — do **not** flash `/boot`). Installing the APK alone on a stock kernel will not enable AWDL/AirDrop. Follow the **[Complete Setup Guide](#complete-setup-guide-poco-x3-nfc)** below using the patchset in **[`patches/surya/`](patches/surya/)**.

---

## Table of Contents

- [Complete Setup Guide (POCO X3 NFC)](#complete-setup-guide-poco-x3-nfc)
- [Features](#features)
- [Architecture](#architecture)
- [How It Works](#how-it-works)
  - [1. AirDrop Receive & Send Pipeline (`app-airdrop`)](#1-airdrop-receive--send-pipeline-app-airdrop)
  - [2. Apple BLE Continuity & Wake-Up (`core-continuity` + `core-ble`)](#2-apple-ble-continuity--wake-up-core-continuity--core-ble)
  - [3. Raw HCI TX Power Boost (`hci_probe`)](#3-raw-hci-tx-power-boost-hci_probe)
  - [4. Kernel-Level AWDL & A-MSDU Support (`kernel-surya`)](#4-kernel-level-awdl--a-msdu-support-kernel-surya)
  - [5. Cross-Process Radio Coordination (`RadioLock`)](#5-cross-process-radio-coordination-radiolock)
- [Problems Encountered & How We Solved Them](#problems-encountered--how-we-solved-them)
- [Benchmarks (POCO X3 NFC, 2.4 GHz Ch 6)](#benchmarks-poco-x3-nfc-24-ghz-ch-6)
- [Build & Test](#build--test)
- [CI (GitHub Actions)](#ci-github-actions)
- [Known Limitations & Roadmap](#known-limitations--roadmap)
- [Credits & License](#credits--license)

---

## Complete Setup Guide (POCO X3 NFC)

> **Anti-brick safety rules — read before running any command:**
> 1. **NEVER run `fastboot flash boot`**, `fastboot flash dtbo`, `fastboot flash vbmeta`, or `fastboot -w`. Always boot test kernels **strictly in RAM** with `fastboot boot <out_boot.img>`. Holding the **Power button for ~10 seconds** always reboots back into your untouched stock kernel.
> 2. **Always back up your OWN device's `stock_boot.img` and `/proc/config.gz`.** Never use someone else's `boot.img`.
> 3. **Verify your `boot.img` format** with `repack_boot_v2.py --verify`. Only Android Boot Image **v2** with **4096-byte** pages is supported — if verification fails, stop.
> 4. **Keep `SELinux` in `Enforcing` mode.**
> 5. **Confirm your device is `surya`** (`POCO X3 NFC`, `M2007J20CG`, `WCN3990`). Never boot a `surya` kernel on another phone.

### Step 0 — Download everything you need

This repo contains the Android apps, shared core, sanitized `hci_probe`, and the `surya` kernel patchset/scripts. Everything else is downloaded directly from its official source:

| Item | Required for | Official link |
| :--- | :--- | :--- |
| **Magisk** (root) | Root access (`su`) on your unlocked POCO X3 NFC | [github.com/topjohnwu/Magisk](https://github.com/topjohnwu/Magisk) |
| **Android Platform-Tools** (`adb`, `fastboot`) | Talking to the phone & RAM-booting the kernel | [developer.android.com/tools/releases/platform-tools](https://developer.android.com/tools/releases/platform-tools) |
| **Docker** | Building the Linux kernel on a case-sensitive ext4 volume | [docs.docker.com/get-docker](https://docs.docker.com/get-docker/) |
| **`LineageOS/android_kernel_xiaomi_surya`** (`lineage-22.2`) | Clean OEM/Lineage kernel tree to patch | [github.com/LineageOS/android_kernel_xiaomi_surya](https://github.com/LineageOS/android_kernel_xiaomi_surya) |
| **`t4t5/omdrop-owl`** (`main`) | AWDL / AirDrop userspace binary (`owly`) | [github.com/t4t5/omdrop-owl](https://github.com/t4t5/omdrop-owl) |
| **Rust (`rustup`)** | Building `owly` for `aarch64` (skip if you already have a binary) | [rustup.rs](https://rustup.rs/) |
| **Temurin JDK 17** | Building the Android APKs locally (optional — CI builds them too) | [adoptium.net (JDK 17)](https://adoptium.net/temurin/releases/?version=17) |
| **Android SDK Command-Line Tools** | API 35 SDK for building the APKs locally | [developer.android.com/studio#command-line-tools-only](https://developer.android.com/studio#command-line-tools-only) |
| **Gradle 8.11.1** | Building the APKs locally | [gradle.org/releases](https://gradle.org/releases/) |

> **Shortcut for APKs:** If you don't want to install JDK/SDK/Gradle locally, you can download prebuilt `app-airdrop-debug.apk` and `app-proximity-debug.apk` directly from the latest green run in this repo's **Actions → CI → Artifacts** tab on GitHub.

### Files in `patches/surya/`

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

### Step 1 — Clone this repo & the `surya` kernel source

Create a clean working directory for the kernel build and clone the repositories:

```bash
export SURYA_WORKDIR="$HOME/surya-awdl-work"
mkdir -p "$SURYA_WORKDIR/stock" "$SURYA_WORKDIR/out"

# 1. Clone android2apple
git clone https://github.com/TysikGG/android2apple.git
cd android2apple

# 2. Clone the clean surya kernel source tree (shallow clone saves time & disk)
git clone --depth 1 --branch lineage-22.2 \
  https://github.com/LineageOS/android_kernel_xiaomi_surya.git \
  "$SURYA_WORKDIR/kernel-surya"
```

*(Reference note: our `qcacld-3.0` A-MSDU aggregation port originates from [`Th0rgal/qualcomm-airdrop`](https://github.com/Th0rgal/qualcomm-airdrop).)*

### Step 2 — Back up your own stock `config.gz` and `boot.img`

Connect your rooted **POCO X3 NFC** with USB debugging enabled and accept the authorization prompt on the phone, then run:

```bash
# Confirm device codename BEFORE doing anything else
adb shell getprop ro.product.device
# MUST print: surya  (if not, STOP!)

# Verify root access works
adb shell 'su -c id'
# MUST print: uid=0(root)

# Dump running kernel config
adb shell 'su -c "cat /proc/config.gz"' > "$SURYA_WORKDIR/stock/config.gz"

# Find and back up your active boot partition
BOOT_DEV=$(adb shell 'su -c "readlink -f /dev/block/by-name/boot$(getprop ro.boot.slot_suffix)"' | tr -d '\r')
echo "Boot partition: $BOOT_DEV"
adb shell "su -c 'cat $BOOT_DEV'" > "$SURYA_WORKDIR/stock/stock_boot.img"
ls -lh "$SURYA_WORKDIR/stock/stock_boot.img" "$SURYA_WORKDIR/stock/config.gz"
```

Keep a second copy of `stock_boot.img` somewhere safe.

### Step 3 — Verify `stock_boot.img` layout

```bash
python3 patches/surya/repack_boot_v2.py --verify "$SURYA_WORKDIR/stock/stock_boot.img"
```

Confirm the output prints:
- `hdr_match_except_id=True`
- `exact_match=True`

If it reports an unsupported `header_version` or `page_size`, **stop here** and do not attempt to repack.

### Step 4 — Build the patched `Image.gz` in Docker

Make sure Docker is running, then execute from the `android2apple` directory:

```bash
./patches/surya/build_surya_kernel.sh
```

The script automatically builds the `surya-kbuild:24.04` Docker image (if missing), seeds `$SURYA_WORKDIR/kernel-surya` into a case-sensitive Docker volume (`surya-ksrc`), applies `surya-awdl-edits.patch` and the 3 headers from `patches/surya/headers/`, imports your `stock/config.gz`, and writes `$SURYA_WORKDIR/out/Image.gz`.

### Step 5 — Repack the RAM-bootable image

```bash
python3 patches/surya/repack_boot_v2.py \
  "$SURYA_WORKDIR/stock/stock_boot.img" \
  "$SURYA_WORKDIR/out/Image.gz" \
  "$SURYA_WORKDIR/out/boot_awdl_test.img"
```

This keeps your stock **ramdisk (including Magisk)**, **recovery DTBO**, and **DTB** completely intact.

### Step 6 — Boot strictly in RAM (`fastboot boot`)

```bash
adb reboot bootloader
# Wait until fastboot detects the phone:
fastboot devices

# RAM-ONLY boot (NEVER use 'fastboot flash boot'!)
fastboot boot "$SURYA_WORKDIR/out/boot_awdl_test.img"
```

Wait ~30–60 seconds for Android to finish booting, then verify:

```bash
adb shell 'su -c "cat /sys/module/wlan/parameters/awdl_status"'
# Expected: enabled=0 ndi_vdev=-1 freq=2437 mac=... tx_acc=0 ...

adb shell getenforce
# Expected: Enforcing
```

If anything goes wrong or the phone hangs during boot, **hold the Power button for ~10 seconds** — it reboots straight back into your untouched stock kernel.

### Step 7 — Build & push `owly` to `/data/local/tmp/owly`

Clone [`t4t5/omdrop-owl`](https://github.com/t4t5/omdrop-owl) and build a static ARM64 (`aarch64`) binary for Android/Linux, then push it to the phone:

```bash
git clone --depth 1 https://github.com/t4t5/omdrop-owl.git "$SURYA_WORKDIR/omdrop-owl"
# Build owly for aarch64 (see t4t5/omdrop-owl README for Android/musl build notes),
# then push the resulting binary to the phone:
adb push /path/to/owly-aarch64 /data/local/tmp/owly
adb shell 'su -c "chmod 755 /data/local/tmp/owly && /data/local/tmp/owly --help | head -n 5"'
```

### Step 8 — Install the APKs & grant permissions

1. Either grab the prebuilt APKs from **GitHub Actions → CI → Artifacts**, or build them locally (see [Build & Test](#build--test)).
2. Install both apps:
   ```bash
   adb install -r app-airdrop/build/outputs/apk/debug/app-airdrop-debug.apk
   adb install -r app-proximity/build/outputs/apk/debug/app-proximity-debug.apk
   ```
3. Open **AirDrop** (`com.poco.airdrop`) and grant:
   - **Magisk superuser (root)** permission
   - **Nearby devices / Bluetooth** permission
   - **Notifications** permission (for the BLE wake-up foreground service)
   - **All files access** (for instant thumbnails and opening received files in `Download/AirDrop`)
4. Make sure **Bluetooth** is turned ON on both your phone and the target Apple device (with AirDrop set to **Everyone for 10 Minutes**).
5. Tap **Запустить AirDrop** (Start AirDrop) and send/receive files!

### Step 9 — Optional CLI runner (without the app UI)

```bash
adb push patches/surya/airdrop_run.sh /data/local/tmp/airdrop_run.sh
adb shell 'su -c "chmod 755 /data/local/tmp/airdrop_run.sh && /data/local/tmp/airdrop_run.sh 6 POCO-X3-NFC"'
```

Pressing `Ctrl-C` stops `owly`, sets `awdl_enable=0`, resets `con_mode=0`, and restores stock Wi-Fi.

### Troubleshooting & Recovery

- **Phone didn't boot after `fastboot boot`:** hold **Power for ~10 seconds**. Nothing was flashed to `/boot`, so it returns to your stock kernel immediately.
- **App says `awdl_status` not found:** you rebooted back into the stock kernel. Repeat Step 6 (`fastboot boot`).
- **Wi-Fi stays off after a crashed/killed session:**
  ```bash
  adb shell 'su -c "killall owly 2>/dev/null; echo 0 > /sys/module/wlan/parameters/awdl_enable; ip link set wlan0 down; echo 0 > /sys/module/wlan/parameters/con_mode; svc wifi enable"'
  ```
- **Clean up on-device files completely:**
  ```bash
  adb shell 'su -c "rm -rf /data/local/tmp/owly /data/local/tmp/awdl /data/local/tmp/airdrop_run.sh /data/local/tmp/hci_probe"'
  ```

---

## Features

### `app-airdrop` (`com.poco.airdrop`)
- Controls AWDL mode and bidirectional AirDrop transfers via `owly` (`standalone`, `receive`, `send`, `browse`).
- Supports sending files and URLs from the built-in picker or the Android Share Sheet (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`).
- Two-stage send pipeline (**Fast-Path + Auto-Wake**): tries an immediate send if port `8770` is already awake, otherwise pauses `wlan0`, emits a BLE AirDrop wake-up pulse, re-arms the carrier/TX queues, and retries.
- Quick Settings Tile and foreground service for the Apple AirDrop BLE wake-up beacon (`0x004C`, Type `0x05`, v1/v2/v3).
- Live kernel telemetry (`tx_acc`, `tx_sub`, `tx_cmp`, `tx_drop`, `tx_pend`, `tx_amsdu`, `rx_flt`), channel/rate switching, runtime PHY/MIMO profiles (`OFDM`, `HT MCS7 1×1`, `HT MCS7 2×2`, `VHT MCS7 2×2`), and A-MSDU aggregation controls.
- Automatic peer name resolution from `receive.log`, `owly send`, and `owly browse` using EUI-64 link-local IPv6→MAC conversion and Unicode space unescaping (`\u{00A0}`, `\u{202F}`), cached in `SharedPreferences`.

### `app-proximity` (`com.poco.proximitypopup`)
- Builds and broadcasts Apple Continuity BLE payloads (`Company ID 0x004C`):
  - **Proximity Pairing (`0x07`)** — AirPods, Beats, and Powerbeats (25 models, color presets, per-bud/case battery percentages, charging flags, `lidCounter`, `caseByteOverride`).
  - **Nearby Action (`0x0F`)** — 34 action presets.
  - **Continuity Beacons** — Find My (`0x12`), AirDrop (`0x05`), AirPlay Target (`0x09`), Instant Hotspot (`0x0C`), Nearby Info (`0x10`).
- Lab sweep runner across `0x0F` action/flags spaces (256 / 2,048 / 65,536), `0x07` model/status/prefix spaces (256 each), and top-level Continuity types (`0x00..0xFF`), with persistent hit recording.
- GATT responder for handling incoming connections.

---

## Architecture

```text
android2apple/
├── .github/workflows/ci.yml       # GitHub Actions: privacy scan, unit tests, debug APK builds
├── .editorconfig                  # Shared formatting rules
├── patches/surya/                 # Kernel patch, headers, Docker builder, Boot v2 repacker & CLI runner
├── gradle/libs.versions.toml      # Centralized version catalog (AGP 8.7.3, Kotlin 2.0.21, Compose BOM, JUnit 4)
├── local.properties.example       # Template for local Android SDK configuration
├── core/
│   ├── core-root/                 # RootShell (timeouts, shell quoting), AssetBinaryInstaller, RadioLock (flock)
│   ├── core-continuity/           # Pure Kotlin/JVM: Apple 0x004C TLV builders (AirDrop, Proximity Pairing, Nearby Action, AdDataBuilder)
│   └── core-ble/                  # BleEnvironment, RawHciBooster + assets/hci_probe (AArch64 ELF, +14 dBm / 20 ms)
├── app-airdrop/                   # Standalone APK: com.poco.airdrop
└── app-proximity/                 # Standalone APK: com.poco.proximitypopup
```

Heavy native and kernel trees (`kernel-surya`, `omdrop-owl`, `qualcomm-airdrop`) intentionally remain outside this Gradle monorepo. All Gradle dependencies are fetched from Google Maven and Maven Central — no third-party libraries are vendored.

---

## How It Works

### 1. AirDrop Receive & Send Pipeline (`app-airdrop`)

End-to-end native AirDrop runs over Apple's AWDL link using the `owly` userspace daemon paired with a patched `qcacld-3.0` kernel driver:

```text
┌────────────────────────────────────────────────────────────────────────────┐
│  Android App (com.poco.airdrop) : Share Sheet, QS Tile, UI, BLE Wake       │
├────────────────────────────────────────────────────────────────────────────┤
│  owly (standalone / receive / send) : awdl0 TAP + mDNS + HTTPS/TLS :8770/1 │
├────────────────────────────────────────────────────────────────────────────┤
│  Patched qcacld-3.0 (in RAM) : wlan0 monitor/NDI + raw TX + A-MSDU + sysfs │
├────────────────────────────────────────────────────────────────────────────┤
│  Stock WCN3990 Wi-Fi/BT Combo Firmware (unmodified)                        │
└────────────────────────────────────────────────────────────────────────────┘
```

- **Receive (`iOS/macOS → POCO X3 NFC`):** `owly standalone` creates `awdl0` over `/dev/net/tun` with Android IPv6 policy routing (`table 250`), while `owly receive` listens for Bonjour `_airdrop._tcp.local`, handles `/Discover`, `/Ask`, and `/Upload`, and saves incoming files to `/sdcard/Download/AirDrop/`.
- **Send (`POCO X3 NFC → iOS/macOS`):**
  1. **Fast-Path:** Attempts `owly send --seconds 4` first. If the peer's AirDrop listener (port `8770`) is already open, transfer starts immediately with zero wake delay.
  2. **Auto-Wake:** If the peer is sleeping, pauses `wlan0` (`ip link set wlan0 down`, keeping `con_mode=4` and `awdl_enable=1` intact to avoid driver SSR), broadcasts BLE Continuity AirDrop wake-up beacons for `~3.0 s`, brings `wlan0` back up, re-arms carrier/TX queues via `1 > awdl_enable`, polls up to `6 s` for `awdl0` + IPv6 rule `lookup 250` + non-empty `peers.txt`, and sends with `--seconds 45` (`timeoutSec = 180L` for large files).

### 2. Apple BLE Continuity & Wake-Up (`core-continuity` + `core-ble`)

`core-continuity` is a pure Kotlin/JVM module implementing Apple Manufacturer Specific Data (`Company ID 0x004C`, little-endian `4C 00`) wrapped inside legacy 31-byte BLE AD frames via `AdDataBuilder`:

| Type | Byte | Length | Purpose |
| :--- | :--- | :--- | :--- |
| AirDrop | `0x05` | `0x12` (20 B) | Wake-up beacon (`v3`, `v2`, `v1`). Modern iOS/macOS expects `v3` (`05 12 40 <tag:3> 00*4 03 <hashes:8> 00`) |
| Proximity Pairing | `0x07` | `0x19` (27 B) | AirPods/Beats/Powerbeats popup (model ID, status, battery nibbles, charging flags, lid counter, color, 16 B tail) |
| AirPlay Target | `0x09` | `0x06` (8 B) | Continuity AirPlay beacon |
| Instant Hotspot | `0x0C` | `0x0E` (16 B) | Continuity Hotspot beacon |
| Nearby Action | `0x0F` | `0x05` (11 B) | System setup/action sheets (`flags`, `action`, 3 B auth tag, trailing `10 02 0B 0C`) |
| Nearby Info | `0x10` | `0x05` (7 B) | Activity/status beacon |
| Find My | `0x12` | `0x02` / `0x19` | Unpaired / offline-finding beacons |

`AdDataBuilder` automatically includes Flags (`0x01`) and Tx Power Level (`0x0A`) AD structures only when the final frame remains `<= 31` bytes (e.g., 27-byte Proximity Pairing frames take the full `4 + 27 = 31` bytes with no optional headers).

### 3. Raw HCI TX Power Boost (`hci_probe`)

Android's Bluetooth stack caps BLE advertising TX power around `+1 dBm` and enforces a `100 ms` minimum advertising interval. For short high-reliability bursts, `RawHciBooster` runs a bundled static AArch64 ELF helper (`core/core-ble/src/main/assets/hci_probe`, sanitized of build paths) as root against `android.hardware.bluetooth@1.0-service-qti` to issue `LE Set Extended Advertising Parameters (0x2036)` at up to `+14 dBm` and `20 ms` interval on handle `1`.

### 4. Kernel-Level AWDL & A-MSDU Support (`kernel-surya`)

The companion `qcacld-3.0` modifications (loaded strictly into RAM via `fastboot boot`, never flashing `/boot`) expose runtime sysfs tunables under `/sys/module/wlan/parameters/`:
- `awdl_enable` — enables AWDL; writing `1` while already active re-arms `netif_carrier_on()` and `netif_tx_wake_all_queues()` on `wlan0`.
- `awdl_phy` (`0=OFDM`, `2=HT`, `3=VHT`), `awdl_mcs` (`0..9`), `awdl_nss` (`1..2`), `awdl_bw` (`2=20 MHz`, `3=40 MHz`, `4=80 MHz`) — runtime `tx_send_params` overrides.
- `awdl_amsdu` (`0=off`, `1=single-wrap`, `2=multi-MSDU`), `awdl_amsdu_max=5`, `awdl_amsdu_bytes=7935`, `awdl_collect_us` (`hrtimer` coalescing window) — multi-MSDU A-MSDU aggregation ported from `qualcomm-airdrop`, reporting `tx_amsdu` in `awdl_status`.

### 5. Cross-Process Radio Coordination (`RadioLock`)

Because `app-airdrop` and `app-proximity` are separate APKs sharing a single `WCN3990` Wi-Fi/BT combo chip, `RadioLock` wraps sensitive root commands with `flock` on `/data/local/tmp/poco_wcn3990.lock` (with automatic fallback if `flock` is unavailable).

---

## Problems Encountered & How We Solved Them

Every major blocker we hit on `POCO X3 NFC (surya / WCN3990)` and its root-cause fix:

| Problem | Root Cause | Solution |
| :--- | :--- | :--- |
| **BLE wake-up never woke iOS / macOS** | Three simultaneous issues: (1) sending only legacy `v1` instead of `v3`/`v2`, (2) `setConnectable(false)` instead of `ADV_IND`, and (3) **hardware coexistence conflict on `WCN3990`**: while `wlan0` is `UP` in `con_mode=4` (even with `awdl_enable=0`), the combo chip silently drops BLE TX even though HCI commands (`0x2035`/`0x2037`/`0x2038`/`0x2039`) report `status=0x00`! | Verified via `btsnooz_hci.log` and macOS `bluetoothd` unified logs (`wlan0 UP`: 0 hits; `wlan0 down`: hits received; `con_mode=0`: 27 hits). Switched `AirDropBleWake` to broadcast `v3` + `v2` + `v1` simultaneously as connectable `ADV_IND` (`100 ms`, `+1 dBm`) while temporarily pausing `wlan0 down` during the wake burst. |
| **macOS user-space scanners didn't show `0x05` AirDrop TLV** | `CoreBluetooth` intentionally filters Apple Continuity `0x05` AirDrop advertisements from user-space apps. | Diagnosed directly with `/usr/bin/log show --info --predicate 'process == "bluetoothd"'` (noting that bare `log` in `zsh` is a shell builtin). |
| **`tx_acc` froze after `wlan0 down → up`** | On Android 15, bringing `wlan0` back `UP` leaves it in `<NO-CARRIER>`, causing the qdisc to silently drop `PF_PACKET` TX frames. | Patched `wlan_hdd_awdl.h` so re-writing `1 > /sys/module/wlan/parameters/awdl_enable` while active calls `netif_carrier_on(mon->dev)` + `netif_tx_wake_all_queues(mon->dev)`, restoring `UP,LOWER_UP`. |
| **UI hung on "Applying…", then `WLAN0_MISSING`** | Unbounded `runRoot()` calls, toggling `awdl_enable 0→1` in a live session, and `qcacld-3.0` SSR (`__hdd_soc_recovery_reinit`) triggered by aggressive teardown. | Added explicit timeouts and threaded stdout/stderr draining in `RootShell`, prevented redundant `0→1` cycling, added a `1 s` settle delay on stop, and added self-recovery (`echo 0 > con_mode; sleep 2; svc wifi enable`) if `wlan0` disappears. |
| **Double-tapping Send killed an active transfer** | Concurrent `sendUris` calls triggered `killall owly` during BLE wake pause. | Added `sendMutex` in `MainActivity.kt` and updated `pauseWlanForBleWake()` to skip killing active `owly send` processes. |
| **`owly: awdl0: ENODEV` right after resume** | Race between `wlan0` resume and `owly standalone` recreating `awdl0` and IPv6 routing rules. | `resumeWlanAfterBleWake()` polls for up to `6 s` until `awdl0`, `ip -6 rule show \| grep "lookup 250"`, and non-empty `peers.txt` are ready. |
| **60 s timeout on 5+ MB files** | Default `runRoot()` timeout was too short for larger transfers over 2.4 GHz. | Increased `timeoutSec` in `sendFiles()` to `180L`. |
| **Slow unaggregated TX (`~165 KB/s` at 2.4 GHz)** | Every 1450-byte packet went out as a standalone WMI TX with no A-MSDU aggregation or Block-Ack; raising OFDM to `54 Mbps` with `attempts=3` stalled near the tail. | Ported **multi-MSDU A-MSDU** (`awdl_amsdu=2`, `max=5`, `bytes=7935`, `collect_us=1000`) and **VHT MCS7 2×2** (`phy=3 mcs=7 nss=2 bw=2`) into `wma_awdl_bridge.h`, cutting WMI TX submissions by **41%**. |
| **Malformed `FIND_MY_LOST` TLV length** | Caught by our new unit test suite: `ContinuityBeaconModel.FIND_MY_LOST` declared TLV length `0x19` (25 bytes) while carrying only 23 value bytes. | Extended the payload to the full valid 27-byte `0x12 0x19` structure. |

---

## Benchmarks (POCO X3 NFC, 2.4 GHz Ch 6)

### `ping6` over `awdl0` (to macOS host, `2437 MHz`)

| Profile | Delivery | RTT |
| :--- | :--- | :--- |
| `HT MCS7 1×1` | 3/3 (0% loss) | `455–542 ms` |
| `HT MCS7 2×2` | 1/3 | `4.6 ms` |
| **`VHT MCS7 2×2` (`phy=3 mcs=7 nss=2 bw=2`)** | **3/3 (0% loss)** | **`64.7 / 110.4 / 156.7 ms`** |

### File transfer (`owly send`, `2437 MHz` → macOS host)

| Payload size | Mode | Result | Duration | Kernel telemetry |
| :--- | :--- | :--- | :--- | :--- |
| `594 KB` | `OFDM 54 Mbps`, `attempts=3` | delivered (tail stall) | `1m 09.66s` | retries exhausted on high OFDM |
| `594 KB` | `OFDM 24 Mbps`, `attempts=7` | `delivered` | `20.57s` | stable |
| **`2.10 MB`** | **`VHT MCS7 2×2` + `A-MSDU=2` (`collect_us=1000`)** | **`delivered`** | **`39.21s`** | `tx_acc +3138`, `tx_sub +1861` (**−41% WMI TX**), **`tx_amsdu +385`**, `tx_drop=0`, `tx_st=0` |
| `2.10 MB` | `VHT MCS7 2×2` + `A-MSDU=0` | stalled at 84% (`1.76 / 2.10 MB`) | `> 1m 25s` (cancelled) | `tx_amsdu=0`, `tx_drop=0` |

---

## Safety Invariants

All device testing followed strict rules:
- No data wipes (`fastboot -w` / factory reset).
- No flashing `/boot`, `/vendor`, `/system`, or Wi-Fi firmware — test kernels are booted **strictly in RAM** via `fastboot boot`.
- `SELinux` remains in `Enforcing` mode at all times.

---

## Build & Test

### Requirements
- **JDK 17**
- **Android SDK** (`compileSdk = 35`, `minSdk = 31`, `targetSdk = 35`)
- **Gradle 8.11.1**

Configure the SDK path (gitignored):

```bash
cp local.properties.example local.properties
# Edit local.properties: sdk.dir=/path/to/android-sdk
```

### Assemble debug APKs

```bash
export JAVA_HOME="/path/to/jdk17"
export ANDROID_HOME="/path/to/android-sdk"

gradle --no-daemon \
  :app-airdrop:assembleDebug \
  :app-proximity:assembleDebug
```

Outputs:
- `app-airdrop/build/outputs/apk/debug/app-airdrop-debug.apk`
- `app-proximity/build/outputs/apk/debug/app-proximity-debug.apk`

### Run unit tests

76 unit tests across all 5 modules (including exhaustive sweeps over payload sizes, battery percentages, action/flag matrices, TLV lengths, EUI-64 conversions, and binary hygiene):

```bash
gradle --no-daemon \
  :core:core-continuity:test \
  :core:core-root:testDebugUnitTest \
  :core:core-ble:testDebugUnitTest \
  :app-airdrop:testDebugUnitTest \
  :app-proximity:testDebugUnitTest
```

### External on-device requirements for `app-airdrop`
- Root access (`su`).
- Patched kernel booted **strictly in RAM** via `fastboot boot` exposing `/sys/module/wlan/parameters/awdl_*` — see **[Complete Setup Guide (POCO X3 NFC)](#complete-setup-guide-poco-x3-nfc)** and **[`patches/surya/`](patches/surya/)**.
- `/data/local/tmp/owly` executable.

---

## CI (GitHub Actions)

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) runs on `push` (`main` / `master`), `pull_request`, and manual `workflow_dispatch`:

1. **`privacy-check`** — scans source files and `hci_probe` for leaked host paths (`/Users/`, `/home/`, `C:\Users\`) and private IP ranges.
2. **`unit-tests`** — runs all unit tests, publishes a summary table to `GITHUB_STEP_SUMMARY`, and uploads JUnit XML reports as artifacts.
3. **`build-apks`** — assembles both debug APKs after checks and tests succeed, and uploads them as artifacts.

---

## Known Limitations & Roadmap

- **5 GHz benchmarking (`Ch 44`, `5220 MHz`):** allowed in `WCN3990` regdb (`23.0 dBm`, `no IR`; `Ch 149` disabled). Next step is benchmarking `VHT MCS7 2×2` + `A-MSDU=2` and `40/80 MHz` (`awdl_bw=3`/`4`) against 2.4 GHz.
- **Coalescing window tuning:** compare `awdl_collect_us` values (`200` / `400` / `600` / `1000 µs`) and `awdl_amsdu=1` vs `2`.
- **Peer name persistence:** `fetchStatus()` currently scans `tail -n 80` of `receive.log`; extending log parsing and persisting names seeded from outgoing history will improve cache retention.
- **Concurrent Wi-Fi STA:** unlike newer dual-band DBS Qualcomm chips, `WCN3990` runs `wlan0` in monitor mode (`con_mode=4`) during AWDL sessions and pauses `wlan0` briefly during BLE wake-up pulses.

---

## Credits & License

- AWDL / AirDrop userspace builds on concepts from **[`t4t5/omdrop-owl`](https://github.com/t4t5/omdrop-owl)** (MIT) and **[`seemoo-lab/owl`](https://github.com/seemoo-lab/owl)** / [Open Wireless Link](https://owlink.org/).
- Reference `qcacld-3.0` A-MSDU aggregation work draws from `qualcomm-airdrop`.
- **License:** **GNU General Public License v3.0 or later (GPL-3.0-or-later)** — see [LICENSE](LICENSE). Anyone distributing modified versions or derivative works must share their changes under the same GPLv3 license.
- **Responsible use:** Intended strictly for research, interoperability debugging, and testing on devices you own.
- Apple, AirDrop, AirPods, Beats, and AWDL are trademarks of Apple Inc. Independent interoperability project, unaffiliated with Apple, Qualcomm, or Xiaomi/POCO.
