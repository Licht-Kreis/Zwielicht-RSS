// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.home.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp
import dev.sasikanth.rss.reader.core.model.local.ResolvedPost
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import dev.sasikanth.rss.reader.data.repository.FeedLayoutMode
import dev.sasikanth.rss.reader.reader.resolvePostListImageUrl
import dev.sasikanth.rss.reader.ui.SmoothRoundedCornerShape
import kotlin.math.abs

/**
 * Main-feed media-type filters mirroring `#types` / `matchesKind()` in `archive/reader.js`,
 * extended with [Audio] for RSS podcast feeds.
 */
enum class FeedMediaFilter(val label: String) {
  All("All"),
  Image("Images"),
  Video("Video"),
  Audio("Audio"),
  Text("Text"),
}

@Immutable
internal data class ArchiveFilterCounts(
  val all: Int = 0,
  val image: Int = 0,
  val video: Int = 0,
  val audio: Int = 0,
  val text: Int = 0,
  val unread: Int = 0,
  val saved: Int = 0,
) {
  fun countFor(filter: FeedMediaFilter): Int =
    when (filter) {
      FeedMediaFilter.All -> all
      FeedMediaFilter.Image -> image
      FeedMediaFilter.Video -> video
      FeedMediaFilter.Audio -> audio
      FeedMediaFilter.Text -> text
    }
}

private val VIDEO_URL_HINTS =
  listOf(
    ".m3u8",
    ".mp4",
    ".webm",
    "youtube.com/watch",
    "youtube.com/shorts",
    "youtu.be/",
    "vimeo.com/",
    "amplify_video",
    "ext_tw_video",
    "tweet_video",
    "video.twimg.com",
  )

internal fun ResolvedPost.hasVideoHint(): Boolean {
  val lowerLink = link.lowercase()
  if (VIDEO_URL_HINTS.any { lowerLink.contains(it) }) return true
  val lowerDesc = description.lowercase()
  if (lowerDesc.contains("<video") || VIDEO_URL_HINTS.any { lowerDesc.contains(it) }) return true
  val lowerImage = imageUrl?.lowercase().orEmpty()
  return VIDEO_URL_HINTS.any { lowerImage.contains(it) }
}

internal fun ResolvedPost.hasAudioMedia(): Boolean = !audioUrl.isNullOrBlank()

internal fun ResolvedPost.hasVisualImage(): Boolean =
  !resolvePostListImageUrl().isNullOrBlank() || !imageUrl.isNullOrBlank()

internal fun ResolvedPost.matchesMediaFilter(filter: FeedMediaFilter): Boolean =
  when (filter) {
    FeedMediaFilter.All -> true
    FeedMediaFilter.Video -> hasVideoHint()
    FeedMediaFilter.Audio -> hasAudioMedia()
    FeedMediaFilter.Image -> hasVisualImage() && !hasVideoHint()
    FeedMediaFilter.Text -> !hasVisualImage() && !hasVideoHint() && !hasAudioMedia()
  }

internal fun ResolvedPost.matchesArchiveFilters(
  mediaFilter: FeedMediaFilter,
  savedOnly: Boolean,
): Boolean {
  if (savedOnly && !bookmarked) return false
  return matchesMediaFilter(mediaFilter)
}

internal fun computeArchiveFilterCounts(posts: List<ResolvedPost>): ArchiveFilterCounts {
  var image = 0
  var video = 0
  var audio = 0
  var text = 0
  var unread = 0
  var saved = 0
  for (post in posts) {
    if (!post.read) unread++
    if (post.bookmarked) saved++
    val isVideo = post.hasVideoHint()
    val isAudio = post.hasAudioMedia()
    val isImage = post.hasVisualImage() && !isVideo
    if (isVideo) video++
    if (isAudio) audio++
    if (isImage) image++
    if (!isImage && !isVideo && !isAudio) text++
  }
  return ArchiveFilterCounts(
    all = posts.size,
    image = image,
    video = video,
    audio = audio,
    text = text,
    unread = unread,
    saved = saved,
  )
}

/**
 * Deterministic aspect ratio for masonry cards so the staggered waterfall has authentic
 * visual rhythm without jumping/reflowing during scrolling.
 */
internal fun masonryImageAspectRatio(post: ResolvedPost): Float {
  val buckets = floatArrayOf(0.85f, 1.0f, 1.25f, 1.5f, 0.78f, 1.33f)
  val index = abs(post.id.hashCode()) % buckets.size
  return buckets[index]
}

internal fun feedCardShape(variant: ThemeVariant) =
  when (variant) {
    ThemeVariant.Metro -> RoundedCornerShape(2.dp)
    ThemeVariant.Fluent -> SmoothRoundedCornerShape(12.dp)
    else -> SmoothRoundedCornerShape(14.dp)
  }

internal fun feedChipShape(variant: ThemeVariant) =
  when (variant) {
    ThemeVariant.Metro -> RoundedCornerShape(2.dp)
    else -> RoundedCornerShape(999.dp)
  }

internal fun truncateSnippet(raw: String, maxChars: Int = 180): String {
  val cleaned = raw.replace(Regex("\\s+"), " ").trim()
  if (cleaned.length <= maxChars) return cleaned
  return cleaned.take(maxChars - 1).trimEnd() + "…"
}

internal const val ARCHIVE_TOOLBAR_KEY = "archive_feed_toolbar"
internal const val ARCHIVE_EMPTY_FILTER_KEY = "archive_empty_filter"
internal const val FEATURED_SECTION_KEY = "featured_items"
internal const val MAX_SUBTLE_ENTRANCE_CARDS = 6
