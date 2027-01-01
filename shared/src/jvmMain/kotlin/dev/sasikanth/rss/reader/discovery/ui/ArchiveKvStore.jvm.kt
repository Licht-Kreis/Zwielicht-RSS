// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.discovery.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.util.prefs.Preferences

@Composable
internal actual fun rememberArchiveKvStore(): ArchiveKvStore = remember {
  val prefs = Preferences.userRoot().node("org/lichtkreis/zwielicht/archive")
  object : ArchiveKvStore {
    override fun read(key: String): String = prefs.get(key, "")

    override fun write(key: String, value: String) {
      prefs.put(key, value)
      runCatching { prefs.flush() }
    }
  }
}
