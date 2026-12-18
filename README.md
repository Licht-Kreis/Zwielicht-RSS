# Zwielicht RSS

A private-by-default reading library for Android, with a Rust feed engine, Metro and Fluent themes, and a layout that adapts from a phone cover display to a tablet.

**1.0.0 RC1** · Android 8.0 or newer · ARM64 · No account required

[Releases](https://github.com/Licht-Kreis/Zwielicht-RSS/releases) · [Privacy](PRIVACY.md) · [Migration](docs/MIGRATION.md) · [Release notes](CHANGELOG.md)

| Metro | Fluent |
| :--: | :--: |
| <img src="docs/screens/article-metro.png" width="270" alt="Metro article with a single back control and square glass panels"> | <img src="docs/screens/article-fluent.png" width="270" alt="Fluent article with rounded acrylic controls"> |

## Start reading

1. Choose the ARM64 APK for the version you want on the Releases page. RC1 is a prerelease. Compare the file with the SHA-256 checksum alongside it.
2. On first launch the reader connects to the [Licht Kreis Intelligence Archive](https://licht-kreis.github.io/archive/). Use **Channels** to follow Ananta, Miresi, Neverness to Everness or Rewinding Cadence individually.
3. Open **Feeds** to add an HTTPS feed, discover a feed from a website, import OPML or remove the default subscription.
4. Choose **Masonry**, **Square grid** or **List**. Reading size, contrast, motion and layout controls are in **Settings**. Compact and wide layouts remember separate preferences.

Coming from a preview build? The production app uses separate storage. Export a portable backup before switching and keep the preview until you have checked the restored library. See [Install and migrate](docs/MIGRATION.md).

## What you can do

- **Organize subscriptions** with groups, pins, favorite accounts, keyword mutes, smart collections and duplicate detection.
- **Browse visual feeds** with image galleries, video playback, filmstrips and optional muted previews. Supported Twitter-derived feeds can include account names, handles and engagement counts when the source provides them.
- **Read offline** by saving posts and preparing their media. Export a portable backup to move settings, saved items, reading history and prepared files.
- **Choose how to catch up** with per-feed schedules, quiet hours, account alerts and notification actions. Android schedules background work, so delivery times vary.
- **Customize the interface** with Metro live tiles, Fluent acrylic, static or moving wallpapers, accent palettes and alternate icons.

## Home screen

| Metro | Fluent |
| :--: | :--: |
| ![Metro widget with four sample posts](app/src/main/res/drawable-xhdpi/preview_metro.png) | ![Fluent widget with four sample posts](app/src/main/res/drawable-xhdpi/preview_fluent.png) |

Resize either widget to change the grid. Tap a card to read the post or tap the heading to open the reader. Cards use cached thumbnails when space and local data allow. Picker previews use sample headlines.

## Build from source

Install JDK 17, the Android SDK with platform 35 and Build Tools 35.0.0, NDK r27c (27.2.12479018), and stable Rust through rustup. Set `JAVA_HOME`, `ANDROID_HOME` and `ANDROID_NDK_HOME`. The scripts build the ARM64 Rust library before starting Gradle. The desktop Rust library runs the JNI tests.

### Windows PowerShell

```powershell
.\scripts\build-android.ps1
cargo build --locked
cargo test --locked
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease
```

### Linux

```bash
chmod +x gradlew
bash scripts/build-linux.sh
cargo build --locked
cargo test --locked
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

The scripts produce a debug APK in `app/build/outputs/apk/debug/`. Use `-PpreviewInstall` on Gradle tasks for the separate preview package. A local debug certificate can differ from a distributed preview certificate. Release APKs require production signing before installation.

## Project structure

- [Rust core](src/) handles feed parsing, media metadata, filtering, reading state, archive validation and widget data.
- [Android app](app/src/main/) supplies native Android views, media playback, notifications, widgets and WorkManager synchronization.
- [Device tests](docs/TESTING.md) cover fold transitions, battery use and launcher behavior.
- [Maintainer guide](docs/RELEASE.md) covers repository setup, signing and tagged releases.

## Reporting problems

Include the app version, Android version, device, theme, screen mode and steps to reproduce. Remove private URLs, tokens and personal content from screenshots and logs. Never attach a portable backup to an issue.
