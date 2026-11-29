# douyin-tv

[简体中文](README.md) · **English**

Watch Douyin on Android TV with your remote. Browse videos in full screen, switch channels, search, or watch live streams. The side panel gives you quick access to comments, favorites, and playback quality.

[**Download APK**](https://github.com/jueming0731/douyin-tv-jueming/releases/latest/download/douyin-tv.apk) · [Release notes](https://github.com/jueming0731/douyin-tv-jueming/releases) · [How to update](#updates)

![Video playback with the side panel open](docs/ui-reference/v5-previews/v5-video-panel.png)

*Interface preview with sample video and data.*

## Install

1. Download `douyin-tv.apk` from Releases or get a copy from the maintainer. GitHub downloads require access to this private repository.
2. Transfer the APK to your TV and open it with the system installer. The APK is already signed and ready to install.
3. Open **抖音电视版** from your TV's app list. You can install it over an earlier build with the same package name and signing certificate.

Your TV must support 32-bit ARM apps (`armeabi-v7a`).

## Remote controls

| While watching, press | What it does |
| --- | --- |
| ↑ / ↓ | Previous / next video |
| ← / → | Skip 10 seconds back / forward |
| OK | Pause / resume |
| Menu | Open the side panel for comments, creator videos, or playback quality |
| Back | Open the channel list from the main feed or go back from other screens |

## Updates

Open **Settings (设置) → Software update (软件更新)** and add a read-only GitHub token for this repository. The app checks for official releases while it is in the foreground. Download an available update in Settings, then confirm installation in Android. You can also upgrade manually with a newer signed APK. [Update and token setup guide (Chinese)](docs/发布与更新.md)

**1.0.0 is the first distribution release.** The APK build, signature, and offline UI checks passed. Installation, continuous playback, and video transitions still need testing on a TV. [Project status (Chinese)](docs/项目状态.md)

## Build and release

This project adapts Douyin's in-car Android app for TV remotes and uses its original player and data interfaces. [Build guide](docs/构建与验证.md) · [Release process](docs/发布与更新.md) · [Remote control design](docs/电视端交互设计.md) · [Project history](docs/历史材料索引.md)

## Disclaimer

douyin-tv is an independently maintained third-party adaptation. Douyin and ByteDance have no affiliation with or endorsement of this project. Names, marks, original components, and platform content are the property of their respective owners. Use and share this project within the bounds of applicable law, platform terms, and permissions granted by the rights holders. [Full disclaimer (Chinese)](docs/免责声明.md)
