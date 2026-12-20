# LeanFiles

<div align="center">

[![Release](https://img.shields.io/github/v/release/LeanBitLab/LeanFiles?style=flat-square&label=Release)](https://github.com/LeanBitLab/LeanFiles/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/LeanBitLab/LeanFiles/total?style=flat-square&label=Downloads)](https://github.com/LeanBitLab/LeanFiles/releases)
[![Stars](https://img.shields.io/github/stars/LeanBitLab/LeanFiles?style=flat-square&label=Stars)](https://github.com/LeanBitLab/LeanFiles/stargazers)
[![CI](https://img.shields.io/github/actions/workflow/status/LeanBitLab/LeanFiles/ci.yml?style=flat-square&label=CI)](https://github.com/LeanBitLab/LeanFiles/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square)](LICENSE)
[![Donate on Open Collective](https://img.shields.io/badge/Donate-Open_Collective-1f6feb?style=flat-square&logo=opencollective&logoColor=white)](https://opencollective.com/leanbitlab-org)

**A complete file manager that works fully offline, in about 2.6 MB.**<br>
A Zig core does the heavy work; Kotlin and Jetpack Compose draw a plain black-and-white "Paper and Ink" interface.

[Features](#features) • [Build](#build) • [More LeanBitLab apps](#more-leanbitlab-apps) • [Support](#support)

</div>

<p align="center">
  <img src="docs2/images/home.png" width="13%" alt="Home with storage and categories"/>
  <img src="docs2/images/side-panel.png" width="13%" alt="Side panel with storage volumes, bookmarks and tools"/>
  <img src="docs2/images/file-list.png" width="13%" alt="Files in list mode"/>
  <img src="docs2/images/dual-panel.png" width="13%" alt="Dual panel with two folders side by side"/>
  <img src="docs2/images/image-viewer.png" width="13%" alt="Image viewer"/>
  <img src="docs2/images/video-player.png" width="13%" alt="Video player"/>
  <img src="docs2/images/analyzer.png" width="13%" alt="Storage analyzer"/>
</p>

## Why LeanFiles

- **Completely offline**: no internet permission, no analytics, no trackers. A build gate checks the manifest, and links in Settings open in your own browser.
- **Lightweight**: everything below fits in a universal APK of about 2.6 MB.
- **Zig core**: listing, sorting, copy and move, trash, search, hashing, archives, HTML and DOCX parsing and PDF decryption run in native Zig code, off the UI thread.
- **Everything built in**: image, video, audio, PDF, text and hex, HTML and DOCX viewers, archive tools, a storage analyzer and grep, with no plugin or extra download.
- **Safe by default**: deletes go to a trash you can undo, and copying or moving a folder never destroys the source.

## Download

No release is published yet. Build it from source (see [Build](#build)). Android 6.0 (API 23) or newer; arm64-v8a, armeabi-v7a and x86_64.

## Features

| Area | Highlights |
| :--- | :--- |
| Browsing | Tabs, dual pane with drag and drop, breadcrumbs, bookmarks, home page with storage bar, sort and filter |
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
