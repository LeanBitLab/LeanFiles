### 💖 Support Our Work

LeanFiles is open source and community-funded. If it is useful to you, please consider supporting it on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org).

## LeanFiles 0.1.2

---

### Fixed
- **Files could be lost**: Renaming onto an existing name is now refused, a failed read no longer opens an empty text editor, and saving no longer overwrites a neighbouring .tmp file.
- **Archives**: A damaged ZIP entry is reported instead of extracted as good, and extracting into a picker-granted folder reports files it could not write.
- **Crashes**: Fixed for damaged trash records, malformed PDF and 7z files, seeking in media of unknown length, very large selections and large GIFs.
- **Out-of-date screens**: Folder lists, search results, photo details and recent files no longer show old results.
- **Smaller fixes**: Photo rotation on older Android, pausing transfers, search highlight, Discard in the editor, video gestures, the storage card and the sidebar highlight.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-universal-release.apk`** | Works on any supported phone | arm64-v8a, armeabi-v7a, x86_64 |
| **`app-arm64-v8a-release.apk`** | Smaller download for most modern phones | arm64-v8a |
| **`app-armeabi-v7a-release.apk`** | Older 32-bit phones | armeabi-v7a |
| **`app-x86_64-release.apk`** | Emulators and x86 devices | x86_64 |

Requires Android 6.0 (API 23) or newer.
