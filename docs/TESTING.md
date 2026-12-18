# RC1 device checks

Record device, Android build, launcher, app package and version, theme, font size, brightness and power mode with each result. The desktop tests simulate Android views. Hardware blur, launcher sizing, notification timing, screen-off work and battery drain still require phones.

## Razr 40 and Fold 7

1. Upgrade a 0.15.0 preview without uninstalling. Verify settings, library, saved state, channels and history. Repeat the portable migration in [MIGRATION.md](MIGRATION.md) with the separately signed production build.
2. In the launcher inspect both picker previews. Add a Metro and a Fluent widget. Resize one from narrow to tall while leaving the other unchanged. Verify headline count, unread total, cached and missing images, tapping cards and tapping the header. At 336 × 468 dp with normal fonts and enough posts, expect two columns and five rows. Size reports vary by launcher. Recheck after rotation and a sync.
3. Open a post. Check for a single back arrow, bookmark, mark unread and share. Use both the visible back button and system Back. Repeat in Settings with Done and system Back. Try immediate back during an entry animation. Check for a blank frame, an obscured feed, stale touch targets or lost scroll position.
4. Scroll under the Fluent dock. Check moving content, text legibility, high contrast, reduced motion, TalkBack and large type. Compare Metro Skyline with Fluent Aurora and static Ink. Check both Fold screens and fold during video playback.
5. Test a failed sync, metered connection, Android battery saver, a quiet period and an unread notification. Inspect diagnostics after connectivity returns. Check the signed package separately from the preview.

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

Run `python scripts/profile-android.py --seconds 120` while opening and closing the same article and Settings repeatedly. Compare median and p95 frame times and reported deadlines with 0.15.0 under the same settings. Frame sampling can have gaps. Run this separately from the long battery trials.

For the synthetic Rust timeline benchmark use `cargo test --release --locked portable::tests::large_feed -- --ignored --nocapture`. This measures host-side assembly and serialization only.
