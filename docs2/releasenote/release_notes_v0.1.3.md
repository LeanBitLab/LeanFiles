### 💖 Support Our Work

LeanFiles is open source and community-funded. If it is useful to you, please consider supporting it on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org).

## LeanFiles 0.1.3

---

### Added
- **Name check for new archives**: If the chosen name is taken, you are asked to replace it, keep both or cancel.
- **Confirmation before purging**: Emptying or purging the trash now asks first.

### Changed
- **Dialogs**: Buttons wrap on narrow screens and large fonts, so no choice is pushed off screen.

### Fixed
- **Files could be lost**: A failed or cancelled archive no longer damages an existing one, and "Apply to all" stays with the transfer it was chosen for.
- **Archives**: Cut-off TAR and short encrypted ZIP entries are reported as errors, half-written files are removed, a full disk is reported as such, and linked folders can be archived.
- **Home categories**: Delete, rename, copy, move, info and archive now work in Images, Videos and the other lists.
- **Transfers and trash**: Transfers interrupted by a restart can be resumed, and restoring several items asks about every name clash.
- **Security**: Removed a launch option that let another app open a shared storage file through LeanFiles.
- **Smaller fixes**: Properties in picked folders, "Loose files" in the analyzer, tabs after dual pane, copying to some storage, and less work on the screen thread.

### Maintenance
- Removed an unused crash journal, and releases now run tests before publishing.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-universal-release.apk`** | Works on any supported phone | arm64-v8a, armeabi-v7a, x86_64 |
| **`app-arm64-v8a-release.apk`** | Smaller download for most modern phones | arm64-v8a |
| **`app-armeabi-v7a-release.apk`** | Older 32-bit phones | armeabi-v7a |
| **`app-x86_64-release.apk`** | Emulators and x86 devices | x86_64 |

Requires Android 6.0 (API 23) or newer.
