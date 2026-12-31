// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.changelog

import dev.sasikanth.rss.reader.app.AppPlatform

internal actual suspend fun loadBundledChangelog(platform: AppPlatform): String =
  ChangelogLoader.load(platform)
