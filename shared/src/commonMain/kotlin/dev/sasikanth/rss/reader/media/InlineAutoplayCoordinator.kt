// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.delay

/**
 * Coordinates inline muted video autoplay across the main feed so at most ONE video clip
 * plays at a time (mirroring `inline.js` from `https://licht-kreis.github.io/archive/`).
 */
internal class InlineAutoplayCoordinator {
  private val visibleCandidates = mutableStateMapOf<String, String>()
  var activePostId by mutableStateOf<String?>(null)
    private set

  fun setVisible(postId: String, videoUrl: String, isVisible: Boolean) {
    if (isVisible) {
      visibleCandidates[postId] = videoUrl
      if (activePostId == null) {
        activePostId = postId
      }
    } else {
      visibleCandidates.remove(postId)
      if (activePostId == postId) {
        activePostId = visibleCandidates.keys.firstOrNull()
      }
    }
  }

  fun advanceToNext(currentId: String? = activePostId) {
    val keys = visibleCandidates.keys.toList()
    if (keys.isEmpty()) {
      activePostId = null
      return
    }
    if (keys.size == 1) {
      activePostId = keys.first()
      return
    }
    val idx = if (currentId != null) keys.indexOf(currentId) else -1
    activePostId = keys[(idx + 1) % keys.size]
  }

  val candidateCount: Int
    get() = visibleCandidates.size

  fun clear() {
    visibleCandidates.clear()
    activePostId = null
  }
}

internal const val INLINE_AUTOPLAY_LIMIT_MS = 15_000L

internal val LocalInlineAutoplay =
  staticCompositionLocalOf<InlineAutoplayCoordinator?> { null }

internal val LocalInlineAutoplayEnabled = staticCompositionLocalOf { false }

/**
 * Returns compact human-readable media count text matching the website cards
 * (e.g. "3 photos", "1 video", "2 photos · 1 video").
 */
internal fun formatMediaCounts(attachments: List<Attachment>): String {
  if (attachments.isEmpty()) return ""
  val photos = attachments.count { !it.video }
  val videos = attachments.count { it.video }
  val parts = mutableListOf<String>()
  if (photos > 0) parts += if (photos == 1) "1 photo" else "$photos photos"
  if (videos > 0) parts += if (videos == 1) "1 video" else "$videos videos"
  return parts.joinToString(" · ")
}

/**
 * Compact badge label for thumbnails (e.g. "4", "▶ 1", "3 · ▶ 1").
 */
internal fun formatMediaBadgeLabel(attachments: List<Attachment>): String {
  if (attachments.isEmpty()) return ""
  val photos = attachments.count { !it.video }
  val videos = attachments.count { it.video }
  return when {
    photos > 0 && videos > 0 -> "$photos · ▶ $videos"
    videos > 0 -> "▶ $videos"
    photos > 1 -> "$photos"
    else -> ""
  }
}
