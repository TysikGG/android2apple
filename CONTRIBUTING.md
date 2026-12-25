# Contributing to android2apple

Thank you for helping improve **android2apple**! We especially welcome contributors helping abstract and port this project beyond **POCO X3 NFC (`surya` / `WCN3990`)** to other Android devices and Wi-Fi/Bluetooth chipsets.

## Ways to Contribute

- **Device ports & hardware abstraction:** adapt `qcacld-3.0` / radio / BT HAL hooks under `patches/<codename>/`.
- **Protocol & core logic:** improve packet builders, parsers, and helpers in `core/`.
- **UI & UX:** refine Material Design 3 screens, accessibility, and localization.
- **Tests & CI:** expand unit test coverage and automated checks.
- **Documentation:** clarify setup steps, troubleshooting, and chipset notes.

## Development Workflow

1. Fork the repository and create a branch from `main` (e.g., `feat/port-xyz`, `fix/ble-wake-retry`, `docs/setup-notes`).
2. Keep pull requests focused on one logical change.
3. Follow `.editorconfig` and official Kotlin formatting (`kotlin.code.style=official`).
4. Write all **documentation, code comments, PR titles, and commit messages in English**.
5. Keep platform-independent protocol code in `:core:core-continuity` (no Android SDK imports).
6. Add unit tests for any new logic, parser, packet builder, or script.
7. Never vendor third-party JARs/AARs/SOs — declare dependencies in `gradle/libs.versions.toml`.

## Required Local Checks

Before opening a pull request, run:

```bash
# 1. All Kotlin/Android unit tests
gradle --no-daemon \
  :core:core-continuity:test \
  :core:core-root:testDebugUnitTest \
  :core:core-ble:testDebugUnitTest \
  :app-airdrop:testDebugUnitTest \
  :app-proximity:testDebugUnitTest

# 2. Patch scripts syntax & Python unit tests
bash -n patches/surya/build_surya_kernel.sh
sh -n patches/surya/airdrop_run.sh
python3 -m unittest discover -s patches/surya/tests -v

# 3. Debug APK builds
gradle --no-daemon \
  :app-airdrop:assembleDebug \
  :app-proximity:assembleDebug
```

## Hardware Safety & Device Porting Rules

- Never recommend or script `fastboot flash boot`, `fastboot flash dtbo`, `fastboot flash vbmeta`, or `fastboot -w`.
- Always test custom kernels **strictly in RAM** via `fastboot boot`.
- Keep `SELinux` in `Enforcing` mode.
- Put device-specific kernel patches and scripts in their own `patches/<codename>/` directory.

## Privacy & Hygiene

- Never commit personal names, device nicknames, serial numbers, real MAC addresses, link-local IPv6 addresses, private IPs, `adb` logs, or host paths.
- Never commit `local.properties`, keystores, or build artifacts.
- Keep prebuilt binaries free of embedded developer machine paths.
- Automated checks in `.github/workflows/ci.yml` verify these rules on every PR.

## Pull Request Checklist

- Code builds cleanly with no new warnings.
- Unit tests pass and cover your changes.
- Scripts pass syntax checks and `patches/surya/tests`.
- Privacy scan passes with zero leaked identifiers or paths.
- Documentation is updated if behavior, setup steps, or requirements changed.

## Code of Conduct & License

- Please be respectful and constructive — see [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
- By contributing, you agree that your contributions are licensed under the **GNU General Public License v3.0 or later (GPL-3.0-or-later)** (see [LICENSE](LICENSE)).
