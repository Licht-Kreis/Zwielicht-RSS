# Install and migrate

**Zwielicht RSS 1.1.0** uses version code 24. A production build signed with the original key updates 1.0.0 in place. Existing tile intervals, on/off settings and leftward motion are preserved. The default direction is now Random. Choose Up to restore a fixed upward slide. The optional 1.1.0 preview APK updates the existing preview package `org.lichtkreis.rss.preview` in place. Keep the existing installation if Android reports a certificate mismatch. The production package `org.lichtkreis.rss` uses separate storage. Both show the label **Zwielicht RSS**. You can select a different launcher icon on each installation.

1. In the source installation choose **Settings → Library → Portable backup → Export**. Keep the ZIP private. It is unencrypted and may contain feed credentials, cached posts, images and personal history.
2. In the destination installation, export any library you wish to keep. Choose **Portable backup → Restore**. The app validates the archive in private staging storage and shows the totals. Cancel if the numbers look wrong.
3. Choose **Replace** to overwrite the destination library. The app journals the old files and settings to recover from an interruption. Allow free space for a second copy of the uncompressed archive plus 64 MiB. Keep the ZIP and the original installation until you have verified the result.
4. Check a saved article, read status, reading activity, groups, collections, offline gallery and video position. Check notification permission, power restrictions, launcher icon and update settings separately on each installation.

If both copies stay installed, turn off the background schedule in the preview to prevent duplicate alerts. Store the backup securely or delete it once you have verified the migration.

The archive includes subscriptions, groups, favorites, filters, smart collections, portable preferences, feed snapshots, saved posts, the retained read IDs and daily activity, notification history, playback positions and prepared offline files. Existing retention rules still apply, including 10,000 recent read IDs and 100 alerts. The app cannot reconstruct unsaved posts that have disappeared from the feed. Public Downloads, transient browsing caches, active jobs, Android permissions, widgets, launcher selections and update consent are device-local. Automatic backup remains a separate settings-only feature.

## Reading and media

- Fluent uses sentence case for interface labels and a floating acrylic dock. Cards scroll underneath and the final card can clear the dock. Metro retains its typography. Choose **High contrast** to use opaque surfaces. **Extra large** sets the reading size to 23 sp. Motion controls and the Android animator setting also apply to media transitions.
- **Settings → Library → Downloads** shows Android Download Manager entries. Tap an in-progress job to cancel with confirmation, a failure to retry, or a completed item to open it. Files opens the system downloads view. Expired links may require refreshing the source post.
- **Offline & storage → Prepare saved posts** downloads supported items. Enable **Include direct videos** there for full clips. **Library → Offline gallery** shows locally available media for saved posts. A poster alone appears as an image. The grid opens nearby items in groups of 24 to limit thumbnail memory. Retry in the viewer repeats a failed request.
- **Dusk** and **Fjord** add eight colors. **App icon** offers Classic, Signal and Orbit. Some launchers take time to refresh shortcuts.
- **Feeds → Diagnostics** reports scheduled run time, unchanged feeds, skipped work, failures, notification errors and charging state. Network errors and temporary HTTP failures get up to two retries with exponential backoff. Cached feeds remain readable. Image notifications can fall back to text. Android controls scheduling and delivery.
