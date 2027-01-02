/*
 * Copyright 2026 Sasikanth Miriyampalli
 *
 * Licensed under the GPL, Version 3.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.gnu.org/licenses/gpl-3.0.en.html
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

package dev.sasikanth.rss.reader.platform

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import dev.sasikanth.rss.reader.core.network.utils.UrlUtils
import dev.sasikanth.rss.reader.data.repository.BrowserType
import dev.sasikanth.rss.reader.data.repository.SettingsRepository
import dev.sasikanth.rss.reader.di.scopes.ActivityScope
import kotlinx.coroutines.flow.first
import me.tatarka.inject.annotations.Inject

@Inject
@ActivityScope
class AndroidLinkHandler(
  private val activity: ComponentActivity,
  private val settingsRepository: SettingsRepository,
) : LinkHandler {

  override val canCreateCalendarEvent: Boolean = true

  override fun createCalendarEvent(
    title: String,
    details: String,
    startMillis: Long,
    endMillis: Long,
    allDay: Boolean,
  ): Boolean {
    val intent =
      Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, title)
        .putExtra(CalendarContract.Events.DESCRIPTION, details)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
    return try {
      activity.startActivity(intent)
      true
    } catch (_: ActivityNotFoundException) {
      false
    } catch (_: SecurityException) {
      false
    }
  }

  override suspend fun openLink(link: String?, useInAppBrowser: Boolean) {
    if (link.isNullOrBlank()) return

    try {
      val resolvedLink = UrlUtils.normalizeYouTubeEmbedUrl(link)
      if (isDirectVideoLink(resolvedLink)) {
        activity.startActivity(VideoPlayerActivity.createIntent(activity, resolvedLink))
        return
      }
      if (UrlUtils.youTubeVideoId(resolvedLink) != null && openInExternalApp(resolvedLink)) return

      val browserType = settingsRepository.browserType.first()
      when (browserType) {
        BrowserType.Default -> {
          openDefaultBrowserIfExists(resolvedLink, useInAppBrowser)
        }
        BrowserType.InApp -> {
          openCustomTab(resolvedLink)
        }
      }
    } catch (e: Exception) {
      android.util.Log.w("AndroidLinkHandler", "Failed to open link", e)
    }
  }

  override suspend fun openExternalLink(link: String?) {
    if (link.isNullOrBlank()) return

    try {
      val resolvedLink = UrlUtils.normalizeYouTubeEmbedUrl(link)
      openDefaultBrowserIfExists(resolvedLink, useInAppBrowser = false)
    } catch (e: Exception) {
      android.util.Log.w("AndroidLinkHandler", "Failed to open link", e)
    }
  }

  override suspend fun close() {
    // no-op
  }

  private fun isDirectVideoLink(url: String): Boolean {
    val clean = url.substringBefore('#').substringBefore('?').lowercase()
    val ext = clean.substringAfterLast('.', "")
    return ext in DIRECT_VIDEO_EXTENSIONS || url.contains("video.twimg.com/", ignoreCase = true)
  }

  private fun openDefaultBrowserIfExists(link: String, useInAppBrowser: Boolean) {
    val packageManager = activity.packageManager
    val intent = Intent(Intent.ACTION_VIEW, link.toUri())
    if (intent.resolveActivity(packageManager) != null && !useInAppBrowser) {
      activity.startActivity(intent)
    } else {
      openCustomTab(link)
    }
  }

  private fun openInExternalApp(link: String): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false

    val intent =
      Intent(Intent.ACTION_VIEW, link.toUri()).addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)

    return try {
      activity.startActivity(intent)
      true
    } catch (e: ActivityNotFoundException) {
      false
    }
  }

  private fun openCustomTab(url: String) {
    val intent = CustomTabsIntent.Builder().build()
    intent.launchUrl(activity, url.toUri())
  }

  private companion object {
    val DIRECT_VIDEO_EXTENSIONS =
      setOf("mp4", "m4v", "webm", "mov", "mkv", "avi", "ogv", "ogg", "3gp", "m3u8", "mpd")
  }
}
