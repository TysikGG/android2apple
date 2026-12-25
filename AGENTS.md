# AGENTS.md

Guidelines for AI coding agents working in **android2apple**.

## Project Overview

Android monorepo (Kotlin, Jetpack Compose Material 3, Gradle version catalog) for native interoperability between rooted Android devices and the Apple ecosystem (AirDrop over AWDL and BLE Continuity).

Currently tested exclusively on **POCO X3 NFC (`surya` / Qualcomm `WCN3990`, Android 15, `SELinux: Enforcing`)**.

```text
core/core-root/          # RootShell, AssetBinaryInstaller, RadioLock (flock)
core/core-continuity/    # Pure Kotlin/JVM Apple 0x004C TLV packet builders
core/core-ble/           # BleEnvironment, RawHciBooster + assets/hci_probe
app-airdrop/             # com.poco.airdrop (AWDL/owly, Share Sheet, QS Tile, BLE wake)
app-proximity/           # com.poco.proximitypopup (Proximity Pairing, Nearby Action, Lab/Sweep, GATT)
patches/surya/           # qcacld-3.0 patch, headers, Docker kbuild, Boot v2 repacker, CLI runner
```

## Non-Negotiable Rules

1. **Privacy & secrets:**
   - Never commit personal names, device nicknames, serial numbers, real MAC addresses, link-local IPv6 addresses, private IPs, API keys, or absolute host filesystem paths (e.g., user home directories).
   - Use synthetic RFC-safe examples in docs and tests (e.g., `fe80::0011:22ff:fe33:4455`, `02:11:22:33:44:55`).
   - Keep `local.properties`, APKs, caches, and build outputs untracked (`.gitignore`).
   - Prebuilt binaries (e.g., `core/core-ble/src/main/assets/hci_probe`) must never contain developer machine paths.

2. **Hardware safety:**
   - Never instruct or script `fastboot flash boot`, `fastboot flash dtbo`, `fastboot flash vbmeta`, or `fastboot -w`.
   - Always use RAM-only `fastboot boot <image>`.
   - Keep `SELinux` in `Enforcing` mode.
   - Preserve `RadioLock` (`flock`) coordination when touching `wlan0` or the Bluetooth HAL across APKs.

3. **Language & style:**
   - Write **all** documentation, commit messages, PR descriptions, and code comments in **English**.
   - Follow `kotlin.code.style=official` and `.editorconfig`.
   - Keep platform-independent protocol builders in `:core:core-continuity` (pure JVM, zero Android imports).
   - Keep UI clean and Material Design 3 compliant — hide developer/diagnostic controls inside collapsible sections.

4. **Licensing:**
   - Everything in this repo is licensed under **GPL-3.0-or-later** (`LICENSE`).
   - Do not vendor third-party compiled libraries (`.jar`, `.aar`, `.so`, `.a`). Resolve dependencies via `gradle/libs.versions.toml` from Google Maven / Maven Central.

5. **Testing & verification:**
   - Add or update unit tests for every logic change, parser, packet builder, or script.
   - Run the relevant checks before finishing:
     - **Kotlin/Android unit tests:**
       ```bash
       gradle --no-daemon \
         :core:core-continuity:test \
         :core:core-root:testDebugUnitTest \
         :core:core-ble:testDebugUnitTest \
         :app-airdrop:testDebugUnitTest \
         :app-proximity:testDebugUnitTest
       ```
     - **Patch/script tests & syntax checks:**
       ```bash
       python3 -m unittest discover -s patches/surya/tests -v
       bash -n patches/surya/build_surya_kernel.sh
       sh -n patches/surya/airdrop_run.sh
       ```
     - **APK build check:**
       ```bash
       gradle --no-daemon :app-airdrop:assembleDebug :app-proximity:assembleDebug
       ```

6. **Scope discipline:**
   - Make minimal, focused edits directly related to the task.
   - Do not modify `app-proximity` intent extra contracts (`auto_send`, `model`, `action`, `beacon`, `raw_hex`, `boost`, `tx_dbm`, `interval_units`, etc.) without explicit request.
   - Do not run destructive git commands or push to remotes unless explicitly asked.
