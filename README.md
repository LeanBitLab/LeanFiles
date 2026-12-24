# LeanFiles

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs2/images/leanfiles_banner_dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs2/images/leanfiles_banner_light.svg">
  <img alt="LeanFiles" src="docs2/images/leanfiles_banner_light.svg">
</picture>

<div align="center">

[![Release](docs2/badges/release.svg)](https://github.com/LeanBitLab/LeanFiles/releases/latest)
[![Downloads](docs2/badges/downloads.svg)](https://github.com/LeanBitLab/LeanFiles/releases)
[![Stars](docs2/badges/stars.svg)](https://github.com/LeanBitLab/LeanFiles/stargazers)
[![CI](https://img.shields.io/github/actions/workflow/status/LeanBitLab/LeanFiles/ci.yml?style=flat-square&label=CI)](https://github.com/LeanBitLab/LeanFiles/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square)](LICENSE)
[![Donate on Open Collective](https://img.shields.io/badge/Donate-Open_Collective-1f6feb?style=flat-square&logo=opencollective&logoColor=white)](https://opencollective.com/leanbitlab-org)

**A fast, ultra-lightweight offline file manager for Android: dual pane + archives + image viewer + video & music player + PDF & doc viewer + text/hex editor + storage analyzer + grep, all under 1.8 MB.**<br>
**Powered by a native Zig core**, with a Kotlin and Jetpack Compose interface.

[Features](#features) • [Build](#build) • [More LeanBitLab apps](#more-leanbitlab-apps) • [Support](#support)

</div>

<p align="center">
  <img src="docs2/images/home.png" width="15%" alt="Home with storage and categories"/>
  <img src="docs2/images/side-panel.png" width="15%" alt="Side panel with storage volumes, bookmarks and tools"/>
  <img src="docs2/images/file-list.png" width="15%" alt="Files in list mode"/>
  <img src="docs2/images/dual-panel.png" width="15%" alt="Dual panel with two folders side by side"/>
  <img src="docs2/images/video-player.png" width="15%" alt="Video player"/>
  <img src="docs2/images/analyzer.png" width="15%" alt="Storage analyzer"/>
</p>

## Why LeanFiles

- **Fast native Zig core**: heavy operations (directory listing, sorting, copy and move, trash, search, hashing, archive handling, HTML and DOCX parsing and PDF decryption) run in compiled Zig off the UI thread, so the interface stays responsive under load.
- **Ultra-lightweight**: everything below fits in under 1.8 MB for arm64-v8a (about 2.7 MB for the universal APK).
- **Strictly offline**: no internet permission, no analytics, no trackers. A build gate checks the manifest, and links in Settings open in your own browser.
- **Everything built in**: image, video, audio, PDF, text and hex, HTML and DOCX viewers, archive tools, a storage analyzer and grep, with no plugin or extra download.
- **Safe by default**: deletes go to a trash you can undo, and copying or moving a folder never destroys the source.

## Download

<table border="0">
  <tr>
    <td align="center"><a href="https://github.com/LeanBitLab/LeanFiles/releases/latest"><img alt="Get it on GitHub" src="docs2/images/get-it-on-github.png" height="70"></a></td>
    <td align="center"><a href="https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/LeanBitLab/LeanFiles"><img alt="Get it on Obtainium" src="docs2/images/get-it-on-obtainium.png" height="48"></a></td>
  </tr>
</table>

Android 6.0 (API 23) or newer.

| APK | Use it on |
| :--- | :--- |
| `app-arm64-v8a-release.apk` | Most modern phones (about 1.8 MB) |
| `app-armeabi-v7a-release.apk` | Older 32-bit phones |
| `app-x86_64-release.apk` | Emulators and x86 devices |
| `app-universal-release.apk` | Any of the above, larger (about 2.7 MB) |

> [!IMPORTANT]
> Play Protect may warn about or block the install: the app is new with few installs, and asks for all-files access and permission to install APKs. This should stop as more people install it. A Play Protect scan after install shows no issues, or you can [build it from source](#build).

## Features

| Area | Highlights |
| :--- | :--- |
| Browsing | Tabs, side-by-side dual pane with drag and drop (landscape and tablets), breadcrumbs, bookmarks, home page with storage bar, sort and filter |
| Storage access | All-files access, plus folders you grant through the system picker (SAF) |
| File operations | Copy, move, rename, batch rename, delete with undo, conflict dialog, transfer queue with progress |
| Archives | Browse and extract ZIP, TAR, TAR.GZ and TAR.XZ; create ZIP, TAR and TAR.GZ; password ZIP entries; ZIP64; extraction refuses symlinks below the destination |
| Images | Zoom and pan, EXIF details, animated images |
| Video and audio | Swipe to seek, brightness and volume gestures, next and previous, mute, rotation lock, fit or fill |
| Documents | PDF viewer with password unlock, text viewer and editor with hex mode, HTML and DOCX viewer |
| Tools | Storage analyzer with treemap and duplicate finder, grep across files, properties |

## Build

You need JDK 21, the Android SDK, and Zig 0.17.1 or newer.

```sh
zig build -Doptimize=ReleaseFast   # native core, three ABIs (run before the release build)
./gradlew assembleRelease          # needs signing.properties, which is not in the repo
```

`make verify` runs every gate (budgets, tests, screenshots, and checks on a connected phone). `zig build test` runs the core tests.

## More LeanBitLab apps

| App | What it is |
| :--- | :--- |
| [L2TvLauncher](https://github.com/LeanBitLab/L2TvLauncher) | Ultra-lightweight Android TV launcher, fully in Kotlin |
| [LeanType](https://github.com/LeanBitLab/LeanType) | Private, smart and customizable keyboard with AI, voice and offline options |
| [LtvLauncher](https://github.com/leanbitlab-org/LtvLauncher) | Fast, private and ad-free launcher for Android TV |
| [Lwidget](https://github.com/LeanBitLab/Lwidget) | Material You information widget with no internet permission |
| [RdTube](https://github.com/LeanBitLab/RdTube) | Private, fast video client for Reddit |

See [all LeanBitLab projects](https://github.com/LeanBitLab#-android-apps).

## Community

<p align="center">
  <a href="https://discord.gg/StrXS7PZqm"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-discord.svg" alt="Discord"></a>
  &nbsp;
  <a href="https://t.me/LeanBitLab"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-telegram.svg" alt="Telegram"></a>
  &nbsp;
  <a href="https://www.youtube.com/@LeanBitLab"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-youtube.svg" alt="YouTube"></a>
  &nbsp;
  <a href="https://www.reddit.com/r/LeanBitLab_/"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-reddit.svg" alt="Reddit"></a>
  &nbsp;
  <a href="https://x.com/LeanBitLab"><picture><source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-x-dark.svg"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-x-light.svg" alt="X (Twitter)"></picture></a>
</p>

## Support

LeanFiles is community-funded. If it is useful to you, consider backing it on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org), or share it with a friend.

## Credits and license

Built with Kotlin, Jetpack Compose and the Zig standard library.

Licensed under [GPL-3.0](LICENSE).
