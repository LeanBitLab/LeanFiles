### 💖 Support Our Work

LeanFiles is open source and community-funded. If it is useful to you, please consider supporting it on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org).

## LeanFiles 0.1.0

---

### Added
- **Browsing**: Tabs, dual pane with drag and drop, breadcrumbs, bookmarks, a home page with a storage bar, and sort and filter.
- **File operations**: Copy, move, rename, batch rename with a live preview, delete with undo, a conflict dialog and a transfer queue with progress. A running transfer keeps going after you leave the app.
- **Archives**: Browse and extract ZIP, TAR, TAR.GZ and TAR.XZ, create ZIP, TAR and TAR.GZ, open password ZIP entries and large ZIP64 files. Extraction refuses symlinks that escape the destination.
- **Viewers**: Images with zoom, pan and EXIF details; a video and audio player with swipe seeking and brightness and volume gestures; PDF, text, hex, HTML and DOCX viewers.
- **Tools**: Storage analyzer with treemap and duplicate finder, grep across files, and file properties.
- **Trash**: Deleted files go to a trash on the same storage volume, with a setting to empty it after 7 days, 30 days or 2 months.
- **Storage access**: All-files access, plus folders you grant through the system picker.

### Changed
- **Small and offline**: A Zig core does the heavy work, so the arm64-v8a APK is about 1.8 MB and the app needs no internet permission.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-universal-release.apk`** | Works on any supported phone | arm64-v8a, armeabi-v7a, x86_64 |
| **`app-arm64-v8a-release.apk`** | Smaller download for most modern phones | arm64-v8a |
| **`app-armeabi-v7a-release.apk`** | Older 32-bit phones | armeabi-v7a |
| **`app-x86_64-release.apk`** | Emulators and x86 devices | x86_64 |

Requires Android 6.0 (API 23) or newer.
