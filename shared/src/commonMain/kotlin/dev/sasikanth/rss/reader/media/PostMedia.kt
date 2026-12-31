// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import com.fleeksoft.ksoup.Ksoup
import io.ktor.http.Url

internal data class Attachment(
  val url: String,
  val video: Boolean = false,
  val poster: String? = null,
  val alt: String = "",
) {
  val preview: String?
    get() = if (video) poster else url
}

internal fun parseAttachments(html: String?, cover: String?): List<Attachment> {
  if (
    html.isNullOrBlank() ||
      html.length > 1_000_000 ||
      (!html.contains("<img", true) && !html.contains("<video", true))
  )
    return emptyList()
  val media = linkedMapOf<String, Attachment>()
  for (node in Ksoup.parse(html).select("img,video")) {
    val video = node.tagName().equals("video", true)
    if (!video && listOf("width", "height").any { (node.attr(it).toIntOrNull() ?: 10) <= 2 })
      continue
    val src =
      node.attr("src").safeUrl()
        ?: (if (video) node.selectFirst("source[src]")?.attr("src") else node.attr("data-src"))
          ?.safeUrl()
        ?: continue
    if (src in media) continue
    val poster = if (video) node.attr("poster").safeUrl() else null
    media[src] = Attachment(src, video, poster, node.attr(if (video) "title" else "alt").take(240))
    if (media.size == 16) break
  }
  val posters = media.values.mapNotNull { it.poster }.toSet()
  val items = media.values.filter { it.video || it.url !in posters }
  if (items.isEmpty()) return emptyList()
  val lead = cover?.safeUrl()
  return if (lead != null && items.none { it.url == lead || it.preview == lead })
    listOf(Attachment(lead)) + items.take(15)
  else items
}

private fun String.safeUrl(): String? {
  val value = trim()
  if (
    value.length !in 10..8192 ||
      !value.startsWith("https://", true) ||
      value.any { it.isWhitespace() || it.isISOControl() || it in "<>\"'\\" }
  )
    return null
  val parsed =
    try {
      Url(value)
    } catch (_: Exception) {
      return null
    }
  return value.takeIf { parsed.host.isNotBlank() && parsed.user == null && parsed.password == null }
}

internal fun tileDirection(previous: Int, draw: Int): Int =
  if (previous >= 0 && draw >= previous) draw + 1 else draw

internal fun useSideStrip(width: Float, height: Float): Boolean =
  (width >= 700f && height >= 520f) || (width >= 540f && width >= 1.35f * height)

internal fun resumePoint(position: Long, duration: Long): Long =
  if (position >= 1000 && duration - position > 3000) position else 0L

internal fun offlineVariant(url: String, original: Boolean): String {
  if (!url.startsWith("https://pbs.twimg.com/media/")) return url
  val base = url.substringBefore('?')
  val params = url.substringAfter('?', "").split('&').filter { it.isNotBlank() }
  if ('#' in url || params.any { it.substringBefore('=') !in setOf("format", "name") }) return url
  val quality = if (original) "orig" else "medium"
  return base +
    "?" +
    (params.filterNot { it.startsWith("name=") } + "name=$quality").joinToString("&")
}
