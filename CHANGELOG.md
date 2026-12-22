# Release notes

## 1.1.0 · Live tiles in both themes

- Choose Slide, Turnstile or Shuffle independently of page motion. Pick a fixed direction or let each card choose a different edge on every change.
- Metro has a continuous text pivot and flat tiles. Fluent has a shared command surface and an accent indicator in the dock. The theme changes extend to settings, feeds, profiles, dialogs and widgets.
- Portable backups include the new tile preferences. [Read the release notes](docs/1.1.0.md).

## 1.0.0 · 20 December 2026

The first stable release promotes the tested RC4 reader with version code 23. It includes the Rust feed engine, automatic archive channel discovery, Metro and Fluent layouts, scheduled sync, manual refresh diagnostics, media galleries, offline reading, home-screen widgets and portable backups.

The production package uses its own library. See the [installation notes](docs/1.0.0.md) and [preview migration guide](docs/MIGRATION.md).

## 1.0.0-rc.4

- Manual sync requests a fresh archive on every check, including consecutive taps in the same minute. Background and startup checks can revalidate saved copies with an ETag.
- Use **Sync again** in Feeds while a check is running. Repeated taps queue one follow-up. The reader refreshes the archive view as soon as the snapshot is saved, before notification pictures finish loading.
- **Feeds → Diagnostics** shows the last manual check, post totals and available archive publication time separately from background activity.
- The reader keeps the newer local copy if the default archive returns an earlier publication timestamp. Failed requests leave the cached posts available for an immediate retry.

## 1.0.0-rc.3

- Groups & channels, Feeds and the Channels tab now share the archive’s channel directory. New channels such as MyriaSands appear on sync, including while the picker is open.
- Metro and Fluent show indented feeds and channels under each group. Channel rows include post totals. A checkmark marks the current selection in the picker.
- The archive follows changes to its assigned group. Existing caches work offline. A search or media filter can reduce a channel’s matching count to zero without switching the selection to All.

## 1.0.0-rc.2

- Article, gallery and feed actions adapt to available width and font size. Compact controls have accessible names and long-press labels.
- Jump to sections in Settings, recover from empty searches and filters, and see active bookmarks and favorites in the accent color.
- Both themes have clearer form labels, storage information, download progress, notification history and offline gallery spacing. Narrow widgets keep the unread total visible.
- RSS and Atom entries retain distinct headlines and more article formatting. Search, mute rules, alerts and widgets use the headline. Older linkless entries keep their RC1 fallback IDs.
- Refreshes reuse a post index and preserve the cooldown for failed metadata lookups. Widget resizes share queued work. Unchanged background checks skip widget rebuilds.
- No new permissions, storage migration or signing changes. See [device checks](docs/TESTING.md) before distribution.

## 1.0.0-rc.1

- Resize either home-screen widget to see up to 24 mini cards. Each card opens its own source and post. Both themes have launcher previews.
- Article controls now have a single back arrow and a single bookmark icon.
- Cards, panels and commands share a diffused wallpaper layer. Supported Android devices blur the moving content behind the Fluent dock.
- Metro uses shorter page turns and reveals the feed as the outgoing page closes. The feed refresh follows the transition.
- The stable update checker recognizes the final 1.0.0 release as newer than RC1.
- Includes migration coverage using a synthetic library exported from 0.15.0.

Preview users should export a portable backup before installing the production package. Launcher appearance and animated effects can vary by device.
