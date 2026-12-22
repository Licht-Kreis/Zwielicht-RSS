# Zwielicht RSS privacy notice

**Applies to 1.1.0** · 22 December 2026

Zwielicht RSS runs without a user account. The app includes no advertising SDK, Firebase, analytics service or automatic crash reporting. Reading activity summaries are calculated locally.

## When the app connects

- By default the reader requests the Licht Kreis Intelligence Archive from `raw.githubusercontent.com/Licht-Kreis/licht-kreis.github.io/main/archive/feeds.json`. You can remove the subscription in Feeds.
- Subscriptions, discovery and manual or scheduled sync contact the sites you choose. Feed redirects, avatars, images, videos, thumbnail generation, notification pictures and downloads may contact additional hosts linked by a publisher, including Twitter media servers. Media can load while you scroll. Live tiles may request more photos or posters while a gallery card is visible. Disable **Rotate gallery covers** under **Settings → Live tiles** to prevent those extra requests.
- If you enable enrichment for supported third-party feeds, the app may send a public account name and post ID to `api.fxtwitter.com`. The default archive is fetched separately.
- A manual GitHub update check contacts `api.github.com` with the configured public repository name. Automatic checks are off by default. Enabling them permits an on-launch check at most once daily. Installing an update is manual.
- Opening an original post or sharing content passes the link or selected text to the browser or app you choose.

These services can receive your IP address, requested paths and query parameters, request times, user agent and cache validators. Each service controls its own logs and retention. A feed URL can contain credentials. Subscribe only to trusted sources.

## What stays on the device

The app stores subscriptions, preferences, groups, filters, favorites, cached posts, saved posts, read IDs, reading totals, notification history, media, download information and playback positions. It retains up to 10,000 recent read IDs, 90 active dates of reading totals and 100 notification history entries. Saved and prepared items can remain until you remove them. Browsing caches have configurable limits.

The last manual check stores the check time, elapsed time, totals and available archive publication time locally. Requests for a fresh copy of the default archive include a changing numeric query parameter to avoid cached responses.

Widgets can display headlines and cached images on the home screen. Notifications may display post text and media on the lock screen. Remove widgets or change Android notification privacy settings to limit visibility. Widget picker previews use examples.

## Backups and removal

Local snapshots preserve the current and previous reader configuration. Optional Android backup is off by default. Enabling it makes the portable settings snapshot, including subscription addresses, eligible for Android backup and device transfer according to system settings. The automatic snapshot excludes posts, history and offline media.

A manually exported backup is an **unencrypted ZIP**. It may contain subscription tokens, personal history and prepared media. The document provider you select may sync it to another device or cloud service. Keep exports private. Restoring a backup replaces the destination library.

Clear app storage or uninstall to remove the app's local library. Delete exported files, shared copies and public downloads separately. Manage any system backups through your Android backup provider.

## Permissions and diagnostics

Internet and network-state access support synchronization and media. Notification permission controls alerts. On Android 8 and 9 the app can request storage permission for public downloads. The optional developer profiling scripts run on your computer with ADB. Their reports remain where you run them and can contain device details.

For questions, use the [project issue tracker](https://github.com/Licht-Kreis/Zwielicht-RSS/issues) without posting personal data.
