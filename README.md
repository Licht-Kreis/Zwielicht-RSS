# Zwielicht RSS

An independent Android-first fork of [Twine](https://github.com/msasikanth/Twine) by Sasikanth Miriyampalli. This edition keeps Twine’s reader, navigation, layouts, accounts and adaptive themes. Feed imports, sync options, widgets, icons and appearance settings are available without an in-app purchase. External providers still require their own accounts and service configuration.

## Start reading

1. Choose a **local account** for the Licht Kreis archive. This client understands the archive JSON format. Third-party feed services may reject these URLs.
2. Open **Discover** and select **Licht Kreis Intelligence Archive**. Choose individual publications or add the full collection to include new channels during future syncs. Removing a followed channel stops automatic additions. Each publication works as a separate feed inside a shared group.
3. Open **Event calendar, codes & banners** in Discover to filter by game, choose a banner region, copy a code or send an event to your Android calendar for confirmation. The most recent successful schedule is available offline.
4. Keep the default appearance or select **Metro** or **Fluent** in the theme picker. Both follow the existing light and dark controls.

## Photos, videos and appearance

Open a post with several photos or videos and tap a thumbnail to change the preview. Tap a photo to expand it. Swipe between attachments, pinch to zoom, or use the filmstrip to jump to an item. On wide screens the strip moves to the side. Tap a video to open the existing player. The gallery collects up to 16 distinct HTTPS attachments per post from embedded images and videos. The full article remains available below.

Under **Settings → Appearance**, the following options are off by default.

- **Live tiles** rotate photos and video covers on visible feed cards with several previews. Tap a rotating card to open the post on the visible attachment. Leave **Turnstile transitions** off for sliding motion or turn it on for flips. Both choose different directions on successive transitions. Loading additional previews can use more data.
- **Licht Kreis background** adds Panorama in Metro or Silk in Fluent. Enable **Animate background** for motion. In dark mode the AMOLED theme takes priority over the artwork.

## Moving from the original Zwielicht RSS

The Android application ID is `org.lichtkreis.zwielicht.rss` with a `.debug` suffix for debug builds. Keep the previous installation and its backup. Export subscriptions as OPML and import ordinary feeds into this app. Use Discover for archive channels to avoid importing the same archive twice. OPML does not transfer reading history, saved articles or media files. This project cannot restore the old Rust app’s database.

## Build a preview

Use JDK 21 and Android SDK 37.1. In Android Studio’s terminal on Windows run

```powershell
.\gradlew.bat :androidApp:assembleFossDebug "-Ptwine.isFoss=true"
```

The APKs are under `androidApp/build/outputs/apk/foss/debug/`. Choose arm64-v8a for recent Android phones. The manual **Zwielicht Android preview** workflow runs selected tests and creates debug artifacts without publishing a release or using production credentials.

## Archive data

Opening Discover can fetch the public channel directory and posts from the [Licht Kreis website repository](https://github.com/Licht-Kreis/licht-kreis.github.io/tree/main/archive). The planner refreshes when opened. The client stores the last successful catalog and planner locally, and loads article media from their original hosts according to reader settings. The archive adapter builds articles from structured fields including available author handles, media, quotes and engagement counts. Channels share a download during refresh.

## Features ✨

- Supports **RDF**, **RSS**, **Atom**, and **JSON** feeds
- **Smart feed fetching & Discover**: Find feeds from any website homepage, browse curated starter collections, preview feeds before subscribing, and organize with pins and collapsible groups
- **Feed Health**: Monitor failing, inactive, or paused feeds with quick retry and URL editing
- **Reader view**: Fetch full articles with customizable fonts, text scaling, and layouts, plus in-app video playback and YouTube support
- **Listen to Articles (On-device TTS)**: Offline text-to-speech across Android, iOS, and Desktop with selectable voices, playback speed control, and live sentence highlighting with auto-scroll
- **Podcast & audio player**: Built-in audio player for podcast feeds and HTML audio with chapters, offline episode downloads (with auto-delete), custom skip intervals, sleep timer, and an expandable Now Playing bar
- **Adaptive & Desktop UX**: Multi-pane layouts for tablets, foldables, and desktop, customizable navigation drawer/rail, home bottom bar for pinned feeds, Command Palette (`Cmd+K` / `Ctrl+K`), keyboard shortcuts, and a native macOS menu bar
- **Bookmarks, Search & Saved Searches**: Save posts to read later, search posts, save and sync searches, and filter content with blocked words
- **Reading Insights**: Reading streaks, daily reading goals, activity heatmap, active hours, and top feeds
- **Cloud sync**: Sync with **FreshRSS (GReader)**, **Miniflux**, **BazQux Reader**, **Nextcloud News**, **Google Drive**, and **Dropbox**, with background sync and support for self-hosted CA certificates
- **OPML & Widgets**: Import/export feeds with OPML and home screen widgets
- **Theming & App Icons**: Content and System adaptive themes alongside presets, light/dark/AMOLED modes, and custom app icons (including macOS)

## Project Structure 🏗️

The project follows a modular Kotlin Multiplatform structure:

- `androidApp`: Android-specific application code, widgets, and entry point (`full` and `foss` flavors).
- `iosApp`: iOS-specific application code (Swift/Xcode project).
- `desktopApp`: Compose for Desktop entry point and native packaging (macOS, Windows, Linux).
- `shared`: Core UI built with Compose Multiplatform, ViewModels (using `kotlin-inject`), and shared presentation logic.
- `feature/tts`: Android dynamic feature module for Play Feature Delivery of the on-device TTS runtime (FOSS builds exclude this dynamic feature and bundle TTS directly).
- `core/`:
    - `base`: Base utilities, common interfaces, and platform abstractions.
    - `data`: Data layer containing repositories, local database (SQLDelight), offline audio storage, and cloud sync logic.
    - `model`: Domain models used across the project.
    - `network`: Network layer using Ktor for fetching, parsing, and full-article extraction.
- `resources/icons`: Shared icon resources.

## Tech Stack 📚

- [Kotlin Multiplatform](https://kotlinlang.org/lp/multiplatform/)
- [Compose Multiplatform](https://www.jetbrains.com/lp/compose-multiplatform/)
- [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines)
- [Ktor](https://ktor.io/)
- [SQLDelight](https://sqldelight.github.io/sqldelight/)
- [Kotlin-inject](https://github.com/evant/kotlin-inject)
- [Coil](https://coil-kt.github.io/coil/)
- [Multiplatform Markdown Renderer](https://github.com/mikepenz/multiplatform-markdown-renderer)
- [Navigation 3](https://developer.android.com/guide/navigation/navigation-3)
- [Material Kolor](https://github.com/jordond/MaterialKolor)
- [Media3](https://developer.android.com/media/media3) / [FFmpeg](https://github.com/bytedeco/javacpp-presets/tree/master/ffmpeg)
- [Sherpa-ONNX](https://github.com/k2-fsa/sherpa-onnx) (on-device text-to-speech)
- [Jetpack Glance](https://developer.android.com/develop/ui/compose/glance)
- [Jetpack Libraries](https://developer.android.com/kotlin/multiplatform)

For full list of dependencies used, please take a look at the [catalog](/gradle/libs.versions.toml) file.

## Development 🛠️

You can clone the repo and build it locally without requiring any changes.

The project requires JDK 21+. Use an Android Studio version compatible with the AGP version in [`libs.versions.toml`](/gradle/libs.versions.toml) (and Xcode to build `iosApp`).

```bash
# Android (Full and FOSS debug APKs)
./gradlew :androidApp:assembleFullDebug
./gradlew :androidApp:assembleFossDebug -Ptwine.isFoss=true

# Desktop
./gradlew :desktopApp:run

# iOS shared framework (or open iosApp/ in Xcode)
./gradlew :shared:linkDebugFrameworkIosArm64

# Formatting, tests, and DB migration check
./gradlew spotlessApply
./gradlew jvmTest testAndroidHostTest -x :shared:testAndroidHostTest
./gradlew verifySqlDelightMigration
```

## Contributing 🛠️

You can contribute bug fixes to the project via PRs, for anything else open an issue to start a conversation.

This project uses ktfmt, provided via the spotless gradle plugin, and the bundled project IntelliJ codestyle. Run
`./gradlew spotlessApply` to format the code before raising a PR.

### Translations

You can help translate project on [Crowdin](https://crowdin.com/project/twine-rss-reader). We use Compose resources
for strings, you can read more about it [here](https://www.jetbrains.com/help/kotlin-multiplatform-dev/compose-multiplatform-resources-usage.html#strings).

## Privacy Policy 🔒

The [upstream privacy policy](https://www.sasikanth.dev/reader-privacy-policy/) describes Twine. See Archive data above for this fork’s additional requests.

## Made with 💖 by

- [Sasikanth Miriyampalli](https://www.sasikanth.dev) / Development
- [Eduardo Pratti](https://twitter.com/edpratti) / Design

## Error Reporting by

<a href="https://www.bugsnag.com/">
  <img src="readme_images/bugsnag.png" width="250" alt="bugsnag logo"/>
</a>

## License

[![GNU GPLv3 Image](https://www.gnu.org/graphics/gplv3-127x51.png)](https://github.com/msasikanth/twine/blob/main/LICENSE.txt)
