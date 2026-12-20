# Zwielicht RSS

A private-by-default reading library for Android, with a Rust feed engine, Metro and Fluent themes, and a layout that adapts from a phone cover display to a tablet.

**1.0.0 Stable** · Android 8.0 or newer · ARM64 · No account required

[Releases](https://github.com/Licht-Kreis/Zwielicht-RSS/releases) · [Privacy](PRIVACY.md) · [Migration](docs/MIGRATION.md) · [Release notes](CHANGELOG.md)

| Metro | Fluent |
| :--: | :--: |
| <img src="docs/screens/article-metro.png" width="270" alt="Metro article with a single back control and square glass panels"> | <img src="docs/screens/article-fluent.png" width="270" alt="Fluent article with rounded acrylic controls"> |

## Start reading

1. Download **Zwielicht-RSS-1.0.0-arm64.apk** from the [1.0.0 release](https://github.com/Licht-Kreis/Zwielicht-RSS/releases/tag/v1.0.0). Compare the file with the SHA-256 checksum alongside it before installing.
2. On first launch the reader connects to the [Licht Kreis Intelligence Archive](https://licht-kreis.github.io/archive/). Open **Channels** to follow one publication at a time. **Groups & channels** and **Feeds** show each publication under its group. New archive channels appear automatically after sync.
3. Open **Feeds** to add an HTTPS feed, discover a feed from a website, import OPML or remove the default subscription.
4. Choose **Masonry**, **Square grid** or **List**. Use the **Sections** button beside **Done** in Settings to jump to reading size, contrast, motion or layout. Compact and wide layouts remember separate preferences.

Coming from a preview build? The production app uses separate storage. Export a portable backup before switching and keep the preview until you have checked the restored library. See [Install and migrate](docs/MIGRATION.md).

## What you can do

- **Organize subscriptions** with groups, pins, favorite accounts, keyword mutes, smart collections and duplicate detection.
- **Browse visual feeds** with image galleries, video playback, filmstrips and optional muted previews. Supported Twitter-derived feeds can include account names, handles and engagement counts when the source provides them.
- **Read offline** by saving posts and preparing their media. Export a portable backup to move settings, saved items, reading history and prepared files.
- **Choose how to catch up** with per-feed schedules, quiet hours, account alerts and notification actions. Android schedules background work, so delivery times vary.
- **Customize the interface** with Metro live tiles, Fluent acrylic, static or moving wallpapers, accent palettes and alternate icons.

## Archive channels

The archive is one subscription that contains multiple channels. Select the group heading to browse the group or tap an indented channel to see its posts. The picker and feed manager count posts in the cached archive. The Channels tab counts posts matching your current filters. For example, selecting videos can leave a channel visible with zero matching posts.

Channel identities come from the archive’s channel keys and post sources. New publications need no app update. The reader can also reconstruct the directory offline from an older snapshot. A repost stays with the publication that shared it.

## Checking for new posts

Tap **Sync** on the main screen or in **Feeds**. This requests a fresh copy even if background sync is off. While a check is running, **Sync again** queues one more pass. Your filters and reading position stay in place.

**Feeds → Diagnostics** shows the last manual check separately from the last background run. Compare the check time with **Archive published**, the time recorded inside the downloaded archive when available. The new post count covers all subscriptions checked before filters and notification limits. The first download establishes a baseline. A check cannot retrieve a post until the archive publisher makes it available.

## Home screen

| Metro | Fluent |
| :--: | :--: |
| ![Metro widget with four sample posts](app/src/main/res/drawable-xhdpi/preview_metro.png) | ![Fluent widget with four sample posts](app/src/main/res/drawable-xhdpi/preview_fluent.png) |

Resize either widget to change the grid. Tap a card to read the post or tap the heading to open the reader. Cards use cached thumbnails when space and local data allow. Narrow widgets keep the unread total in the header. Picker previews use sample headlines.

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
