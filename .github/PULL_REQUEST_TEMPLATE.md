## Summary

<!-- Briefly describe what this PR changes and why. -->

## Type of Change

- [ ] Bug fix
- [ ] New feature
- [ ] Device port / hardware abstraction
- [ ] Refactor / cleanup
- [ ] Tests / CI
- [ ] Documentation

## Tested On

- **Device / codename:** <!-- e.g. POCO X3 NFC (surya / WCN3990) or "JVM / CI only" -->
- **Android version:** <!-- e.g. Android 15 -->
- **SELinux status:** <!-- Enforcing / N/A -->

## Checklist

- [ ] All documentation, code comments, and commit messages are in English
- [ ] No private data, serials, real MAC/IPs, or local host paths committed
- [ ] No build artifacts, `local.properties`, or vendored third-party binaries committed
- [ ] Any kernel instructions use RAM-only `fastboot boot` (never `fastboot flash boot`)
- [ ] Unit tests added/updated and passing locally
- [ ] Debug APKs build cleanly (`:app-airdrop:assembleDebug :app-proximity:assembleDebug`)
