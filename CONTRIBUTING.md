# Contributing

Thank you for contributing to **android2apple**!

## Requirements

- JDK 17
- Android SDK (API 35)
- Gradle 8.11.1

## Local checks

Before opening a pull request, make sure all unit tests and debug APK builds succeed:

```bash
gradle --no-daemon \
  :core:core-continuity:test \
  :core:core-root:testDebugUnitTest \
  :core:core-ble:testDebugUnitTest \
  :app-airdrop:testDebugUnitTest \
  :app-proximity:testDebugUnitTest

gradle --no-daemon \
  :app-airdrop:assembleDebug \
  :app-proximity:assembleDebug
```

## Privacy and hygiene

- Never commit real MAC addresses, link-local IPv6 addresses, serial numbers, `adb` logs, or personal device names.
- Never commit `local.properties`, keystores, or compiled APKs.
- Keep prebuilt binaries free of absolute build paths.
- Automated privacy checks run on every push and pull request in `.github/workflows/ci.yml`.

## Code style

- Follow the official Kotlin code style (`kotlin.code.style=official`) and `.editorconfig`.
- Write all documentation and code comments in English.
- Add unit tests for new logic and parsers.
- Keep platform-independent protocol logic inside `:core:core-continuity`.

## Licensing

By contributing to this repository, you agree that your contributions will be licensed under the **GNU General Public License v3.0 or later (GPL-3.0-or-later)** (see [LICENSE](LICENSE)).
