// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.changelog

import dev.sasikanth.rss.reader.app.AppPlatform
import java.io.File

// A plain Android host test has no AssetManager. Use the same changelog inputs as the asset task.
internal actual suspend fun loadBundledChangelog(platform: AppPlatform): String =
  ChangelogLoader.load(platform) { path ->
    File("src/commonMain/composeResources", path).readText()
  }
