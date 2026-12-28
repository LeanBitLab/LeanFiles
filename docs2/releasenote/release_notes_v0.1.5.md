### 💖 Support Our Work

LeanFiles is open source and community-funded. If it is useful to you, please consider supporting it on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org).

## LeanFiles 0.1.5

---

### Added
- **Browse during transfers**: Folders open while a copy, extraction or checksum runs.
- **Folders added with "Add folder" (#11)**: New folder, rename and delete now work inside them. Delete is permanent there, without Undo.
- **Cancel more tasks**: Checksums, folder size and PDF unlocking can be cancelled.

### Changed
- **Transfer queue**: Pause stops the running file. Cancelling a paused transfer leaves the others paused. If storage is full, the file stays queued so you can resume it.
- **Copy and move**: Copies keep the file date, and moves within the same storage are faster.
- **Undo**: One Undo restores everything a delete moved to the trash.
- **Colours**: Transfer progress and action buttons follow the app's accent colours.

### Fixed
- **Crash when moving a folder (#11)**: Moving a folder with many files could close the app.
- **Settings (#11)**: Tapping beside the close button no longer opens the search and keyboard behind the page.
- **Blank documents**: HTML and Word files that opened blank or lost text now show it. Very large ones show the part that was read.
- **Text editor**: It asks before another file replaces unsaved text, keeps your text if saving fails, and does not edit files that are not UTF-8, so they are not damaged.
- **Right file, right folder**: Selections stay on the same file after a refresh, and the image you tap is the one that opens.
- **Tabs and dual pane**: Saved tabs keep their folder after a restart, and each pane has its own Back history.
- **Sorting**: The date order in Recent no longer carries over to other folders.
- **Search**: A subfolder that cannot be read no longer ends the search.
- **Rename**: Names that differ only in upper or lower case are detected, and batch rename reports failures.
- **Archives**: Extracting to a folder that cannot be written no longer asks for a password.

### Maintenance
- **README**: Corrected the Obtainium link (#4) and listed L2TvLauncher (#2).
- **Release posts**: New stable versions are announced on Telegram and Discord automatically.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-universal-release.apk`** | Works on any supported phone | arm64-v8a, armeabi-v7a, x86_64 |
| **`app-arm64-v8a-release.apk`** | Smaller download for most modern phones | arm64-v8a |
| **`app-armeabi-v7a-release.apk`** | Older 32-bit phones | armeabi-v7a |
| **`app-x86_64-release.apk`** | Emulators and x86 devices | x86_64 |

Requires Android 6.0 (API 23) or newer.
