<h1 align="center">Zwielicht RSS</h1>

<p align="center">
  A visual RSS and Atom reader for Android, built with Rust and native Android views.<br>
  <strong>Live gallery tiles</strong> &nbsp;·&nbsp; <strong>Fluent acrylic</strong> &nbsp;·&nbsp; <strong>Offline galleries</strong>
</p>

<p align="center">
  <a href="https://github.com/Licht-Kreis/Zwielicht-RSS/releases/latest"><strong>Download for Android</strong></a>
  &nbsp; · &nbsp; <a href="CHANGELOG.md">Changelog</a>
  &nbsp; · &nbsp; <a href="PRIVACY.md">Privacy</a>
  &nbsp; · &nbsp; <a href="#build-from-source">Build from source</a>
</p>

<p align="center">
  <a href="docs/screens/metro-latest.jpg"><img src="docs/screens/metro-latest.jpg" width="31%" alt="Metro Latest feed with gold controls and Neverness to Everness and Miresi posts"></a>
  <a href="docs/screens/fluent-ananta.jpg"><img src="docs/screens/fluent-ananta.jpg" width="31%" alt="Fluent Channels view with Ananta selected and two posts introducing Hendrick"></a>
  <a href="docs/screens/myriasands-gallery.jpg"><img src="docs/screens/myriasands-gallery.jpg" width="31%" alt="First of six MyriaSands portraits in the media viewer, with a thumbnail filmstrip"></a>
</p>

<p align="center"><em>Metro · Latest &nbsp;&nbsp; / &nbsp;&nbsp; Fluent · Channels &nbsp;&nbsp; / &nbsp;&nbsp; MyriaSands · Gallery</em></p>

## Start reading

**[Stable release](https://github.com/Licht-Kreis/Zwielicht-RSS/releases/latest)** &nbsp;·&nbsp; Android 8.0 or newer &nbsp;·&nbsp; ARM64 &nbsp;·&nbsp; No account required

1. Get the **ARM64 APK** from [Releases](https://github.com/Licht-Kreis/Zwielicht-RSS/releases/latest). Check the SHA-256 digest against the accompanying checksum before installing.
2. Open **Latest** for a mix of posts from the [Licht Kreis Intelligence Archive](https://licht-kreis.github.io/archive/). In **Channels**, tap a publication to see just its posts. New publications appear automatically after sync.
3. Make the library yours in **Feeds**. Add an HTTPS feed, discover feeds from a website, import an OPML file or remove the default archive.

> **Coming from a preview build?** The production app uses separate storage. [Export a portable backup](docs/MIGRATION.md) and keep the preview installed until you have checked the restored library.

## From a cover screen to a full spread

Choose **Masonry** for photos in their original proportions, **Square grid** for uniform tiles or **List** for a text-first view. The reader remembers separate column counts and spacing for compact and wide screens.

<p align="center">
  <a href="docs/screens/fluent-channels-wide.jpg"><img src="docs/screens/fluent-channels-wide.jpg" width="600" alt="Fluent Channels on an unfolded layout with three columns of posts from across the archive"></a>
</p>

<p align="center"><em>Fluent on a wide display · All channels in a three-column layout</em></p>

The feed screenshots show version 1.1.0 rendered with Robolectric using the December 22, 2026 archive snapshot of 250 posts across seven publications. The gallery shows version 1.0.0 with the December 20 snapshot. Images and posts belong to their respective creators. Select any screenshot to see it at full resolution.

## Live tiles in Metro and Fluent

In **Settings → Live tiles**, turn on **Rotate gallery covers** for masonry and square cards. Choose **Slide** for a continuous push, **Turnstile** for a hinged 3D turn, or **Shuffle** for a mix of both. Use **Random** to vary the direction or lock it to one of four edges. Page transitions have a separate setting.

Gallery photos and video posters advance in order. Tap a card’s cover to open the visible item. Scrolling, Battery Saver and reduced motion pause rotation. You can turn it off to limit media requests.

## Make the feed yours

| Feature | What you can do |
| --- | --- |
| **Reading** | Pin feeds, group subscriptions, mute keywords or authors, and build smart collections. Filter by media type or jump straight to unread and saved posts. |
| **Media** | Swipe through galleries, jump between thumbnails or resume a video. Supported Twitter-derived feeds can include author handles and engagement counts. |
| **Offline** | Save a post, then use **Offline & storage → Prepare saved posts**. Enable **Include direct videos** for clips. Open **Library → Offline gallery** to browse downloaded media. |
| **Notifications** | Set per-feed schedules, account alerts and quiet hours. Android schedules background checks, so delivery times vary. |
| **Appearance** | Choose Metro or Fluent, pick an accent and wallpaper, or switch launcher icons. Use **Settings → Sections** for reading size, contrast and motion. |

Reading history stays on your device. The app has no ads, analytics SDK or Firebase dependency. Feed and media requests reach the publishers’ servers. See the [privacy notice](PRIVACY.md) for details about network requests, backups and update checks.

<details>
<summary><strong>How archive counts and manual sync work</strong></summary>

The archive is one subscription with multiple channels. **Groups & channels** and **Feeds** show totals from the cached archive. **Channels** counts posts matching the active filters, so a publication may show zero when you select videos. Reposts stay with the publication that shared them.

Tap **Sync** to request a fresh copy even if background checks are off. During a check, **Sync again** queues one more pass. The first download establishes a baseline. Subsequent new-post totals count all checked subscriptions before filters and notification limits.

In **Feeds → Diagnostics**, compare the last manual check and the last background run with **Archive published**. A post can appear only after the publisher includes it in the archive.

</details>

<details>
<summary><strong>Metro and Fluent home-screen widgets</strong></summary>

| Metro | Fluent |
| :---: | :---: |
| ![Metro widget picker preview](app/src/main/res/drawable-xhdpi/preview_metro.png) | ![Fluent widget picker preview](app/src/main/res/drawable-xhdpi/preview_fluent.png) |

These launcher previews use sample headlines. Resize either widget to change the grid. Tap a card to read the post or the heading to open the reader. Cards use cached thumbnails when available.

</details>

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
