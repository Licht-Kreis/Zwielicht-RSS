// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.discovery.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun rememberArchiveKvStore(): ArchiveKvStore {
  val appContext = LocalContext.current.applicationContext
  return remember(appContext) {
    val prefs = appContext.getSharedPreferences("zwielicht_archive_state", Context.MODE_PRIVATE)
    object : ArchiveKvStore {
      override fun read(key: String): String = prefs.getString(key, "").orEmpty()

      override fun write(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
      }
    }
  }
}
