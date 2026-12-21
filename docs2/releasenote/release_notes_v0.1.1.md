### 💖 Support Our Work

LeanFiles is open source and community-funded. If it is useful to you, please consider supporting it on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org).

## LeanFiles 0.1.1

---

### Added
- **Crash report sharing**: If the app crashes while open, the next launch offers to share the report. Nothing is sent on its own.
- **Share log**: Settings, About can share the app's recent log for bugs that do not crash.

### Fixed
- **Crash at startup on older Android (#1)**: Removed a system call that Android 10 and older do not allow.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-universal-release.apk`** | Works on any supported phone | arm64-v8a, armeabi-v7a, x86_64 |
| **`app-arm64-v8a-release.apk`** | Smaller download for most modern phones | arm64-v8a |
| **`app-armeabi-v7a-release.apk`** | Older 32-bit phones | armeabi-v7a |
| **`app-x86_64-release.apk`** | Emulators and x86 devices | x86_64 |

Requires Android 6.0 (API 23) or newer.
