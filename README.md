# Zwielicht RSS

A FOSS fork of [Twine](https://github.com/msasikanth/twine) maintained by [Reisbyfe](https://github.com/Reisbyfe) / [Licht-Kreis](https://github.com/Licht-Kreis), customized with **Metro** and **Fluent** UI modes, the **Intelligence Archive Planner**, and an inline gesture-enabled **lightbox media viewer**.

## Highlights

### Visual Design & Motion
- **Archive · Custom motion** theme group separating **Metro** (classic Windows Phone turnstile pivot and diagonal mosaic tile wave) and **Fluent** (drill-in and connected inset reveal) from standard theme variants.
- **Animated backdrop** rendered seamlessly across app screens including the **Planner** (with translucent scrim so motion remains visible).
- **Dual-pane adaptive layout** with `LazyVerticalStaggeredGrid` state keyed cleanly on explicit `laneCount` to prevent lane-switch crashes on foldables and tablets.
- Includes upstream Twine **Paper / E-Ink mode** and **Focus reading** (with FOSS paywall references stripped).

### Inline Lightbox & Video Playback
- **Autoplay inline video**: videos open and play immediately inside the lightbox using Media3 `ExoPlayer` on a GPU-composited `TextureView` — skipping the extra preview/play tap.
- **Full gesture support**: pinch-to-zoom (`0.5×–4×`), 1-finger pan while zoomed, double-tap to zoom or reset (zoom, pan, and rotation), and single-tap to toggle controls on both images and videos.
- **True 90°/270° rotation**: container bounds swap dynamically for rotated videos so frames fill the viewport without clipping, while playback controls stay upright and stationary at the bottom.
- **Smooth thumbnail cross-fade**: both feed cards (`MutedClip`) and lightbox videos (`InlineVideoPlayer`) hold the poster aligned with `ContentScale.Fit` underneath until `onRenderedFirstFrame()` fires, then fade in over `220ms` — eliminating black flashes and doubled edges on portrait (`9:16`) videos.
- **One-tap external open**: `LinkHandler.openExternalLink()` bypasses the in-app video interceptor so the lightbox globe button opens the default browser immediately.
- **Direct video URL routing**: direct MP4/M3U8/MPD/WebM links (including `video.twimg.com/` streams) route in-app with automatic fallback to `VideoPlayerActivity` (ExoPlayer + WebView fallback) on codec or playback errors.
- **Resume playback**: saves and restores video timestamps via `clip-positions` preferences and pauses/resumes cleanly with the Android lifecycle.

### Intelligence Archive Planner
- Integrated feed/event calendar, countdown timers, active banners, and redeem codes synced from [`licht-kreis.github.io/archive/`](https://licht-kreis.github.io/archive/).
- **Disk-persisted redeemed codes** via KMP `ArchiveKvStore` so redeemed state survives app restarts.
- **Archive utilities**: Feed health dialog, share-card export dialog, and state backup/restore JSON dialog.
- **Performance**: in-memory caching (`PlannerMemoryCache`) and off-main-thread JSON parsing (`Dispatchers.Default`).

### About & Branding
- Updated **About** screen featuring **Reisbyfe** and **Licht-Kreis** profiles, repository/archive links, and issue reporting pointed directly to [`Licht-Kreis/Zwielicht-RSS/issues`](https://github.com/Licht-Kreis/Zwielicht-RSS/issues).
- Preserves GPL-3.0 attribution to upstream **Twine** by Sasikanth Miriyampalli and Eduardo Pratti.

## Building & Release Signing (Android FOSS)

Build the FOSS release APKs from the repository root (signing credentials are kept outside the repository):

```powershell
.\gradlew.bat :androidApp:assembleFossRelease "-Ptwine.isFoss=true"
```

For signed builds, pass your own keystore configuration via a Gradle init script or local signing wrapper script kept outside version control.

APKs are output to `androidApp/build/outputs/apk/foss/release/` (`arm64-v8a`, `armeabi-v7a`, `x86_64`) and verified automatically with `apksigner`.

## Syncing with Upstream

To inspect and merge new upstream commits from `msasikanth/twine` into `archive-v2`:

```powershell
git fetch upstream
git log --oneline HEAD..upstream/main
git merge upstream/main
```

## Links

- **Website**: [licht-kreis.github.io](https://licht-kreis.github.io/)
- **Intelligence Archive**: [licht-kreis.github.io/archive](https://licht-kreis.github.io/archive/)
- **Issues**: [github.com/Licht-Kreis/Zwielicht-RSS/issues](https://github.com/Licht-Kreis/Zwielicht-RSS/issues)
- **Bluesky**: [@licht-kreis.github.io](https://bsky.app/profile/licht-kreis.github.io)
- **Upstream Twine**: [github.com/msasikanth/twine](https://github.com/msasikanth/twine)

## License

Licensed under the [GNU General Public License v3.0](LICENSE), preserving upstream copyright and license terms from [Twine](https://github.com/msasikanth/twine).
