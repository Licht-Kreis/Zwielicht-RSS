# Zwielicht RSS release checks

## 1.1.0 visual checks

1. Install the preview over the 1.0.0 preview. Check existing saved posts and the previous tile interval. Leave the production installation in place.
2. In **Settings → Live tiles**, choose a 4-second interval. Open a gallery post in Masonry, then Square grid. Try both themes. Check Slide, Turnstile, Shuffle, all fixed directions and Random. Verify that two consecutive random changes use different edges.
3. Tap the cover early and late in the turn. The opened attachment must match the visible face and number. Swipe away, scroll quickly, then return. Look for tilted cards, stale covers or an incorrect attachment counter.
4. Check that still cards, the list layout, vertical video playback and the launcher widgets remain independent of tile rotation. Check that backgrounding the app, selecting posts, reduced motion and Battery Saver pause rotation.
5. Test cover to unfolded and back on a Fold. Check the first and last pivot labels, the dock over bright images, dark backgrounds, TalkBack focus, and 200% text size. Confirm that the selected page, post position and layout are preserved.
6. Export a portable backup with Shuffle and a fixed direction, change both and restore. Verify the two values and try importing a 1.0.0 backup.

## 1.0.0 release checks

Record device, Android build, launcher, app package and version, theme, font size, brightness and power mode with each result. The desktop tests simulate Android views. Hardware blur, launcher sizing, notification timing, screen-off work and battery drain still require phones.

## Razr 40 and Fold 7

1. Upgrade the supplied RC4 preview to the 1.0.0 preview without uninstalling. Verify settings, library, saved state, channels and history. Repeat the portable migration in [MIGRATION.md](MIGRATION.md) with the separately signed production build.
2. In the launcher inspect both picker previews. Add a Metro and a Fluent widget. Resize one from narrow to tall while leaving the other unchanged. Verify headline count, unread total, cached and missing images, tapping cards and tapping the header. At 336 × 468 dp with normal fonts and enough posts, expect two columns and five rows. Size reports vary by launcher. Recheck after rotation and a sync.
3. Open a post. Check for a single back arrow, bookmark, mark unread and share. Use both the visible back button and system Back. Repeat in Settings with Done and system Back. Try immediate back during an entry animation. Check for a blank frame, an obscured feed, stale touch targets or lost scroll position.
4. Scroll under the Fluent dock. Check moving content, text legibility, high contrast, reduced motion, TalkBack and large type. Compare Metro Skyline with Fluent Aurora and static Ink. Check both Fold screens and fold during video playback.
5. Test a failed sync, metered connection, Android battery saver, a quiet period and an unread notification. Inspect diagnostics after connectivity returns. Check the signed package separately from the preview.

## Manual sync checks

1. Before upgrading, keep a known older copy on the phone. Confirm a new channel or post has reached the published archive. Disable the background schedule and turn off Sync on launch to isolate the button.
2. Install the 1.0.0 preview over RC4. Tap **Sync** once on the main screen. Check the new post in an unfiltered Latest view, the channel in Feeds and the **Last manual sync** result in Diagnostics. Confirm Last background run did not change.
3. Repeat the tap within a minute. An identical response should report zero new posts and cause no repeat alerts. Compare the local publication time in Diagnostics with the archive’s top-level updated time.
4. Enable Sync on launch. On a slow connection, open Feeds during startup and tap **Sync again**. The button should show **Queued**, then return to **Sync** after the follow-up. Test the home button and the single-subscription action as well.
5. Try offline, then reconnect and retry immediately. A failure should preserve the last good posts and channel list. Check that the issue clears after the retry. Restore your preferred schedule and verify a later background check.
6. If a publication still appears late, record the local tap time, Last manual sync, Archive published, Last background run, any feed issue and whether the post was already in the published archive. Redact private URLs and tokens.

## RC4 automated checks

All 47 Rust and 96 Android JVM tests passed. The Android tests use local HTTPS responses through the real Rust JNI bridge. They cover a launch check held open while tapping Sync, collapsed follow-up requests, updating an open Feeds panel and timeline, HTTP 503 followed by an immediate retry, unchanged responses, custom feed queries, a disabled schedule and the 15-minute due check. Rust tests cover older archive timestamps and counting new posts independently from notification limits.

A separate desktop check reused one snapshot across the RC2, RC3 and RC4 native libraries. It started with the 167-post fixture plus 13 synthetic MyriaSands posts. RC4 added the sixth test channel and its post on the first manual response, with zero new posts on repeat. A simulated URL-keyed cache served the old five-channel result twice with RC3’s request code. The RC4 code retrieved the six-channel result on the second request within the same minute. These are controlled tests. They cannot establish which response the live service returned to a phone during the original incident.

## RC3 archive checks

1. Upgrade with an existing archive that includes MyriaSands. Open the reader offline and check the picker, Feeds and Channels. The same channel must appear in all three.
2. Sync a snapshot containing an additional channel. Confirm the new child row appears, the cached count updates and selecting the row shows only posts from that publication. Repeat with a repost from another author.
3. Apply a search that matches nothing. Confirm the selected channel remains visible with zero matches in Channels, and that clearing the search restores its posts.
4. Move the archive into a custom group. Add an independent subscription in a different group and verify both folder headers and individual entries open the correct scope. Test both themes on cover and unfolded displays.
5. An unsuccessful sync should retain the previous directory. A channel omitted from both metadata and posts on a successful replacement should disappear.

## RC3 automated checks

All 46 Rust and 92 Android JVM tests passed. The directory tests use synthetic channel changes and render both themes in Robolectric. A separate desktop JNI check created an RC2 cache from the 167-post archive fixture plus 13 synthetic MyriaSands posts. RC3 found all five channels offline, retained them under an empty search and kept all 180 post IDs on re-sync with zero duplicate alerts. This was a local simulation. Launcher behavior and rendering on physical phones remain device checks.

## RC2 regression checks

- In both themes, open an image with all five actions. Resize without leaving the viewer. Check that each command stays reachable and that a video or offline item removes only unsupported actions. Repeat with 200% text and TalkBack.
- Open **Settings → Sections → Media**. Try a second jump with reduced motion enabled. Toggle quiet hours and check that both time selectors follow the toggle.
- Search for a missing term and use **Clear search**. Choose an empty media type and use **All posts**. Verify that the active source and any saved collection remain selected.
- Read an RSS story with a distinct headline, search by headline and save it. Check offline access, a second refresh and the read status of older entries without a permalink. Cached RC1 snapshots gain new title data when the source is fetched again.
- Follow a download through progress, failure and retry. Check offline thumbnails and play a saved file without a connection. Resize a narrow widget during a refresh and check that the unread count remains visible.

## Long battery runs

Use wireless ADB with one unplugged phone. Start with the same feed cache, network, brightness, refresh rate and battery range. Let the device cool between runs. Set the indicated mode manually before starting each command. Keep the same screen state and workload across each comparison. The script labels and measures a trial without changing phone settings. It queries battery and package statistics at the two endpoints. Keep the computer awake and connected.

```powershell
python scripts/battery-run.py static --minutes 60
python scripts/battery-run.py aurora --minutes 60
python scripts/battery-run.py ribbons --minutes 60
python scripts/battery-run.py sync-off --minutes 480
python scripts/battery-run.py sync-on --minutes 480
```

Use the first three with the reader visible and identical content. For the last two turn the screen off, first with sync disabled and then with the same 15-minute schedule on both devices. Check completed jobs and sync failures alongside discharge. Repeat trials in reverse order. Record median discharge per hour across at least three comparable runs. Avoid conclusions from a single run. The charge counter covers the whole phone. Results are invalid if power is connected or the workload changes mid-trial.

Use `--production` for the production package or `--adb "C:\path\to\adb.exe"` for a nonstandard SDK installation. Reports remain under local `profile-*` folders. Keep device reports private.

## Frame pacing

Run `python scripts/profile-android.py --seconds 120` while opening and closing the same article and Settings repeatedly. Compare median and p95 frame times and reported deadlines with RC1 under the same settings. Frame sampling can have gaps. Run this separately from the long battery trials.

For the synthetic Rust timeline benchmark use `cargo test --release --locked portable::tests::large_feed -- --ignored --nocapture`. This measures host-side assembly and serialization only.

## RC2 desktop results

The release-mode Rust suite passed 44 tests, including a 167-post archive fixture with 42 videos and 22 multi-attachment posts. Android JVM tests passed 89 checks. The native graphics tests exercise Android views under Robolectric. The screenshots in the README use sample text.

| Host workload | RC1 median | RC2 median |
| --- | ---: | ---: |
| Refresh 500 posts with cached Twitter metadata | 5.57 ms | 2.36 ms |
| Assemble and serialize 1,000 timeline entries | — | 3 ms |
| Assemble and serialize 5,000 timeline entries | — | 28 ms |
| Assemble and serialize 10,000 timeline entries | — | 69 ms |

The comparison used release-mode Linux x86-64 binaries. For each version, the refresh fixture ran 10 times per process after three warm-ups. Five repetitions in RC1, RC2, RC2, RC1 order gave 100 measurements per version. The fixture asserts reuse of all 500 metric records and zero new lookups or alerts. The timeline benchmark used five measurements per size. These are isolated host measurements. They exclude network requests, JNI, screen rendering, storage latency and battery usage.

To repeat the refresh comparison, extract the two sources into disposable directories and append the RC2 fixture to each copy of the Rust library. From a shell with both directories at the same level, run the following. Use a new copy for each setup.

```bash
for directory in rc1 rc2; do
  cat rc2/scripts/refresh-benchmark.rs >> "$directory/src/lib.rs"
  (cd "$directory" && cargo test --locked --release --lib cached_refresh_timing -- --nocapture)
done
```

Each output line beginning with `sample_us` contains a single refresh duration in microseconds. For comparisons on a different machine, keep the toolchain and system load consistent.
