### 💖 Support Our Work

LeanFiles is open source and community-funded. If it is useful to you, please consider supporting it on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org).

## LeanFiles 0.1.6

---

### Added
- **Bookmarks (#14)**: Long-press a folder and tap the bookmark icon to add it. In the menu, tap the cross of a bookmark and then the tick to remove it. Removed default places stay removed.
- **Remove an added folder (#14)**: Folders from "Add folder" get the same cross and tick in the menu. Only the entry goes: your files stay, and LeanFiles gives up its access to the folder.

### Changed
- **Bottom bar (#16)**: The folder path is now part of the bar. Menus, notices, Undo, paste, extract and transfer progress open out of it.
- **Easier to read**: Sizes, dates and labels use the system font.

### Fixed
- **Copy and move with added folders (#11)**: Pasting into or out of a folder from "Add folder" failed. It now works for folders on phone storage and SD cards. Other folders, such as cloud apps, show a clear notice.
- **File dates**: Dates follow the phone's time zone, so a file saved early in the morning no longer shows the day before.
- **New folder and rename**: If one fails, a notice appears and the file list stays on screen.
- **Home**: Added folders no longer show an empty storage bar.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-universal-release.apk`** | Works on any supported phone | arm64-v8a, armeabi-v7a, x86_64 |
| **`app-arm64-v8a-release.apk`** | Smaller download for most modern phones | arm64-v8a |
| **`app-armeabi-v7a-release.apk`** | Older 32-bit phones | armeabi-v7a |
| **`app-x86_64-release.apk`** | Emulators and x86 devices | x86_64 |

Requires Android 6.0 (API 23) or newer.
