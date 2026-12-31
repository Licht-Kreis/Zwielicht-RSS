// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.core.network.zwielicht

import dev.sasikanth.rss.reader.core.model.DiscoveryFeed
import dev.sasikanth.rss.reader.core.model.DiscoveryGroup
import dev.sasikanth.rss.reader.core.model.remote.FeedPayload
import dev.sasikanth.rss.reader.core.model.remote.PostPayload
import dev.sasikanth.rss.reader.core.network.utils.readBytesWithLimit
import dev.sasikanth.rss.reader.util.dateStringToEpochMillis
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

const val ARCHIVE_NAME = "Licht Kreis Intelligence Archive"
const val ARCHIVE_SITE = "https://licht-kreis.github.io/archive/"
const val ARCHIVE_SOURCE =
  "https://raw.githubusercontent.com/Licht-Kreis/licht-kreis.github.io/main/archive/"
private const val FEED = ARCHIVE_SOURCE + "feeds.json"
private const val PREFIX = FEED + "?channel="

fun archiveLink(link: String) =
  link == FEED ||
    link.startsWith(PREFIX) ||
    link == ARCHIVE_SITE + "feeds.json" ||
    link.trimEnd('/') == ARCHIVE_SITE.trimEnd('/')

internal fun JsonObject.str(key: String) =
  (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

internal fun JsonObject.objects(key: String) =
  (this[key] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

internal fun String.secureLink(): String? {
  if (!startsWith("https://") || any { it.isWhitespace() || it in "<>\"'\\" || it.isISOControl() })
    return null
  return runCatching { Url(this) }
    .getOrNull()
    ?.takeIf {
      it.protocol == URLProtocol.HTTPS &&
        it.host.isNotBlank() &&
        it.user == null &&
        it.password == null
    }
    ?.toString()
}

internal fun publication(key: String) =
  when (key) {
    "NTE" -> "Neverness to Everness"
    "ReCadence" -> "Rewinding Cadence"
    "Miresi" -> "MIRESI: Invisible Future"
    "SilverPalace" -> "Silver Palace"
    else -> key
  }

private fun String.html() =
  replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&#39;")

private fun String.linesHtml() = html().replace("\n", "<br>")

class IntelligenceArchive
private constructor(
  private val channels: Map<String, String>,
  private val entries: List<JsonObject>,
) {
  val group =
    DiscoveryGroup(
      ARCHIVE_NAME,
      channels.keys
        .sortedBy { publication(it).lowercase() }
        .map { name ->
          val handle = entries.firstOrNull { it.str("channel") == name }?.str("author").orEmpty()
          DiscoveryFeed(
            name = publication(name),
            link = PREFIX + name.encodeURLParameter(),
            description =
              listOf(handle, ARCHIVE_NAME).filter { it.isNotBlank() }.joinToString(" · "),
            homepageLink = ARCHIVE_SITE,
            icon = channels.getValue(name),
            useFeedIcon = true,
          )
        },
    )

  fun payload(url: String): FeedPayload {
    require(archiveLink(url))
    val channel =
      if (url.startsWith(PREFIX))
        requireNotNull(channels.keys.firstOrNull { PREFIX + it.encodeURLParameter() == url }) {
          "Unknown archive publication"
        }
      else null
    val subset = entries.filter { channel == null || it.str("channel") == channel }
    val posts =
      subset.mapNotNull { it.post() }.distinctBy { it.link }.sortedByDescending { it.date }
    require(subset.isEmpty() || posts.isNotEmpty())
    return FeedPayload(
      channel?.let(::publication) ?: ARCHIVE_NAME,
      channels[channel].orEmpty(),
      ARCHIVE_NAME,
      ARCHIVE_SITE,
      url,
      posts.asFlow(),
    )
  }

  companion object {
    fun parse(text: String): IntelligenceArchive {
      val root = Json.parseToJsonElement(text).jsonObject
      require(root["posts"] is JsonArray)
      val entries = root.objects("posts")
      val declared = (root["channels"] as? JsonObject).orEmpty()
      val keys =
        (declared.keys + entries.map { it.str("channel") })
          .map { it.trim() }
          .filter { it.isNotEmpty() && it.length <= 128 }
          .distinct()
      require(keys.isNotEmpty())
      val avatars = entries.associateBy { it.str("channel") }
      return IntelligenceArchive(
        keys.associateWith { key ->
          (declared[key] as? JsonObject)?.str("avatar")?.secureLink()
            ?: avatars[key]?.str("avatar")?.secureLink().orEmpty()
        },
        entries,
      )
    }
  }
}

private fun JsonObject.post(): PostPayload? {
  val name = str("channel")
  if (name.isBlank()) return null
  val id = str("tweet_id").takeIf { it.length in 1..22 && it.all { c -> c in '0'..'9' } }
  val link =
    if (id != null) "https://x.com/i/status/" + id else str("link").secureLink() ?: return null
  val body = str("text").ifBlank { str("title") }
  val author = str("author")
  val heading = str("title").ifBlank { body }.substringBefore('\n').ifBlank { publication(name) }
  val media = objects("media").distinctBy { it.str("url") }
  val date = str("date")
  val timestamp =
    date.dateStringToEpochMillis()
      ?: runCatching { kotlin.time.Instant.parse(date).toEpochMilliseconds() }.getOrNull()
  val content = buildString {
    append(
      "<p><strong>" +
        publication(name).html() +
        "</strong> " +
        author.html() +
        "<br>" +
        date.html() +
        "</p><p>" +
        body.linesHtml() +
        "</p>"
    )
    appendMedia(media)
    for (q in objects("quotes")) {
      append(
        "<blockquote>" +
          q.str("author").html() +
          "<br>" +
          q.str("text").linesHtml() +
          "</blockquote>"
      )
      appendMedia(q.objects("media"))
    }
    for (l in objects("links")) {
      val src = l.str("url").secureLink()?.html() ?: continue
      append("<p><a href=\"" + src + "\">" + src + "</a></p>")
    }
    val metrics = this@post["metrics"] as? JsonObject
    val counts =
      listOf("likes", "replies", "retweets", "quotes", "views").mapNotNull { k ->
        metrics?.str(k)?.toLongOrNull()?.let { it.toString() + " " + k }
      }
    if (counts.isNotEmpty()) append("<p>" + counts.joinToString(" · ") + "</p>")
  }
  return PostPayload(
    title = PostPayload.truncatePreviewDescription(heading, 110),
    link = link,
    description = body.removePrefix(heading).trim().ifBlank { author },
    rawContent = content,
    fullContent = content,
    imageUrl =
      media.firstNotNullOfOrNull {
        if (it.video()) it.str("poster").secureLink() else it.str("url").secureLink()
      },
    date = timestamp ?: 0L,
    commentsLink = link,
    isDateParsedCorrectly = timestamp != null,
    authors = listOf(author.ifBlank { publication(name) }),
    guid = id ?: str("id"),
  )
}

private fun JsonObject.video() =
  str("type") in listOf("video", "gif", "animated_gif") ||
    str("url").substringBefore('?').endsWith(".mp4", true)

private fun StringBuilder.appendMedia(items: List<JsonObject>) {
  for (item in items.take(16)) {
    val src = item.str("url").secureLink()?.html() ?: continue
    if (item.video()) {
      val poster =
        item.str("poster").secureLink()?.let { " poster=\"" + it.html() + "\"" }.orEmpty()
      append(
        "<video controls src=\"" +
          src +
          "\"" +
          poster +
          "></video><p><a href=\"" +
          src +
          "\">Open video</a></p>"
      )
    } else append("<p><img src=\"" + src + "\" alt=\"" + item.str("alt").html() + "\"></p>")
  }
}

internal suspend fun HttpClient.archiveDocument(path: String): String =
  prepareGet(ARCHIVE_SOURCE + path).execute { response ->
    check(response.status.isSuccess()) { "Licht Kreis HTTP " + response.status.value }
    response.bodyAsChannel().readBytesWithLimit(6L * 1024 * 1024).decodeToString()
  }

internal class ArchiveFetch(private val http: HttpClient) {
  private val mutex = Mutex()
  private var loadedAt = TimeSource.Monotonic.markNow()
  private var latest: IntelligenceArchive? = null
  private val served = mutableSetOf<String>()

  suspend fun recent(): IntelligenceArchive? =
    mutex.withLock { latest?.takeIf { loadedAt.elapsedNow() < 90.seconds } }

  suspend fun load(key: String): IntelligenceArchive =
    mutex.withLock {
      val current = latest
      if (current != null && loadedAt.elapsedNow() < 30.seconds && served.add(key))
        return@withLock current
      val result = IntelligenceArchive.parse(http.archiveDocument("feeds.json"))
      latest = result
      loadedAt = TimeSource.Monotonic.markNow()
      served.clear()
      served.add(key)
      result
    }
}
