// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.discovery.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSUserDefaults

@Composable
internal actual fun rememberArchiveKvStore(): ArchiveKvStore = remember {
  val defaults = NSUserDefaults.standardUserDefaults()
  object : ArchiveKvStore {
    override fun read(key: String): String = defaults.stringForKey(key).orEmpty()

    override fun write(key: String, value: String) {
      defaults.setObject(value, forKey = key)
    }
  }
}
