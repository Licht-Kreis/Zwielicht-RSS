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

package dev.sasikanth.rss.reader.core.network.parser.json

import co.touchlab.kermit.Logger
import dev.sasikanth.rss.reader.core.model.local.normalizePostAuthors
import dev.sasikanth.rss.reader.core.model.remote.FeedPayload
import dev.sasikanth.rss.reader.core.model.remote.PostPayload
import dev.sasikanth.rss.reader.core.network.parser.common.ArticleHtmlParser
import dev.sasikanth.rss.reader.core.network.utils.UrlUtils
import dev.sasikanth.rss.reader.util.DispatchersProvider
import dev.sasikanth.rss.reader.util.dateStringToEpochMillis
import dev.sasikanth.rss.reader.util.decodeHTMLString
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.io.Source
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.io.decodeFromSource
import me.tatarka.inject.annotations.Inject

@Inject
class JsonFeedParser(
  private val dispatchersProvider: DispatchersProvider,
  private val articleHtmlParser: ArticleHtmlParser,
) {

  private val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
  }

  @OptIn(ExperimentalSerializationApi::class)
  suspend fun parse(content: Source, feedUrl: String): FeedPayload {
    return try {
      withContext(dispatchersProvider.io) {
        val jsonFeedPayload = json.decodeFromSource<JsonFeedPayload>(content)

        // Native support for Licht-Kreis Intelligence Archive snapshot format (`posts` +
        // `channels`)
        if (jsonFeedPayload.items.isEmpty() && jsonFeedPayload.posts.isNotEmpty()) {
          return@withContext buildArchiveFeedPayload(jsonFeedPayload, feedUrl)
        }

        val host =
          UrlUtils.extractHost(
            urlString = jsonFeedPayload.homePageUrl ?: jsonFeedPayload.url ?: feedUrl
          )
        val feedAuthors =
          normalizePostAuthors(
            (jsonFeedPayload.authors.map { it.name } + listOf(jsonFeedPayload.author?.name)).map {
              it?.decodeHTMLString()
            }
          )

        val posts = flow {
          jsonFeedPayload.items.forEach { jsonFeedPost ->
            val postPublishedAt = jsonFeedPost.publishedAt?.dateStringToEpochMillis()

            val htmlContent = articleHtmlParser.parse(jsonFeedPost.contentHtml.orEmpty())
            val image = htmlContent?.heroImage

            val description =
              jsonFeedPost.summary
                .let {
                  if (it.isNullOrBlank()) {
                    jsonFeedPost.contentText ?: htmlContent?.textContent
                  } else {
                    it
                  }
                }
                .orEmpty()
            val rawContent =
              htmlContent?.cleanedHtml ?: jsonFeedPost.contentText ?: jsonFeedPost.contentHtml
            val audioAttachment =
              jsonFeedPost.attachments.firstOrNull {
                it.mimeType.startsWith("audio/", ignoreCase = true) && it.url.isNotBlank()
              }
            val audioUrl = audioAttachment?.url ?: htmlContent?.audioUrl
            val audioDuration =
              audioAttachment
                ?.durationInSeconds
                ?.takeIf { it.isFinite() && it > 0.0 }
                ?.let { (it * 1000.0).toLong() }
                ?.takeIf { it > 0L } ?: 0L
            val imageAttachment =
              jsonFeedPost.attachments
                .firstOrNull { it.mimeType.startsWith("image/", ignoreCase = true) }
                ?.url
                ?.ifBlank { null }
            val chaptersUrl =
              jsonFeedPost.attachments
                .firstOrNull { it.mimeType.equals("application/json+chapters", ignoreCase = true) }
                ?.url
                ?.trim()
                ?.ifBlank { null }
                ?.let { UrlUtils.safeUrl(host, it) }
            val itemAuthors =
              normalizePostAuthors(
                  (jsonFeedPost.authors.map { it.name } + listOf(jsonFeedPost.author?.name)).map {
                    it?.decodeHTMLString()
                  }
                )
                .ifEmpty { feedAuthors }

            val postLink = jsonFeedPost.url?.trim().orEmpty()
            val cleanGuid = jsonFeedPost.id.trim().ifBlank { null }
            if (postLink.isBlank() && cleanGuid == null) {
              return@forEach
            }
            emit(
              PostPayload(
                title = jsonFeedPost.title.orEmpty(),
                link = postLink,
                description = description,
                rawContent = rawContent,
                fullContent = null,
                imageUrl =
                  jsonFeedPost.imageUrl?.ifBlank { null }
                    ?: jsonFeedPost.bannerImage?.ifBlank { null }
                    ?: imageAttachment
                    ?: image
                    ?: jsonFeedPost.url?.let { UrlUtils.youTubeThumbnail(it) },
                audioUrl = audioUrl,
                audioDuration = audioDuration,
                date = postPublishedAt ?: Clock.System.now().toEpochMilliseconds(),
                commentsLink = null,
                isDateParsedCorrectly = postPublishedAt != null,
                chaptersUrl = chaptersUrl,
                authors = itemAuthors,
                guid = cleanGuid,
              )
            )
          }
        }

        val coverArtUrl = jsonFeedPayload.icon?.trim()?.ifBlank { null }
        val resolvedTitle =
          jsonFeedPayload.title?.trim()?.ifBlank { null } ?: host.ifBlank { "RSS Feed" }
        val feedPayload =
          FeedPayload(
            name = resolvedTitle,
            icon =
              coverArtUrl
                ?: jsonFeedPayload.favIcon?.trim()?.ifBlank { null }
                ?: UrlUtils.fallbackFeedIcon(host),
            description = jsonFeedPayload.description.orEmpty(),
            homepageLink = jsonFeedPayload.homePageUrl ?: feedUrl,
            link = jsonFeedPayload.url ?: feedUrl,
            posts = posts,
            coverArtUrl = coverArtUrl,
          )

        return@withContext feedPayload
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Logger.e(throwable = e) { "Failed to parse the feed" }
      throw IllegalStateException(e.stackTraceToString())
    }
  }
}

@Serializable
private data class JsonFeedPayload(
  val title: String? = null,
  val description: String? = null,
  @SerialName("home_page_url") val homePageUrl: String? = null,
  @SerialName("feed_url") val url: String? = null,
  val icon: String? = null,
  @SerialName("favicon") val favIcon: String? = null,
  val authors: List<Author> = emptyList(),
  val author: Author? = null,
  val items: List<Post> = emptyList(),
  val posts: List<ArchivePost> = emptyList(),
  val channels: Map<String, ArchiveChannel> = emptyMap(),
) {

  @Serializable data class ArchiveChannel(val avatar: String? = null)

  @Serializable
  data class ArchiveMedia(
    val url: String = "",
    val type: String = "image",
    val poster: String? = null,
  )

  @Serializable
  data class ArchivePost(
    val id: String = "",
    val channel: String = "",
    val title: String? = null,
    val link: String? = null,
    val date: String? = null,
    val author: String? = null,
    val text: String? = null,
    val media: List<ArchiveMedia> = emptyList(),
    val avatar: String? = null,
  )

  @Serializable
  data class Author(val name: String? = null, val url: String? = null, val avatar: String? = null)

  @Serializable
  data class Post(
    val id: String = "",
    val title: String? = null,
    @SerialName("content_text") val contentText: String? = null,
    @SerialName("content_html") val contentHtml: String? = null,
    val summary: String? = null,
    @SerialName("image") val imageUrl: String? = null,
    @SerialName("banner_image") val bannerImage: String? = null,
    @SerialName("date_published") val publishedAt: String? = null,
    val url: String? = null,
    val authors: List<Author> = emptyList(),
    val author: Author? = null,
    val attachments: List<Attachment> = emptyList(),
  )

  @Serializable
  data class Attachment(
    val url: String = "",
    @SerialName("mime_type") val mimeType: String = "",
    @SerialName("duration_in_seconds") val durationInSeconds: Double? = null,
  )
}

private fun buildArchiveFeedPayload(payload: JsonFeedPayload, feedUrl: String): FeedPayload {
  val requestedChannel = extractQueryParam(feedUrl, "channel")
  val filteredPosts =
    if (!requestedChannel.isNullOrBlank()) {
      payload.posts.filter { it.channel.equals(requestedChannel, ignoreCase = true) }
    } else {
      payload.posts
    }

  val canonicalKey =
    if (!requestedChannel.isNullOrBlank()) {
      payload.channels.keys.firstOrNull { it.equals(requestedChannel, ignoreCase = true) }
        ?: requestedChannel
    } else {
      null
    }

  val feedName =
    canonicalKey?.let { archiveChannelDisplayName(it) } ?: "Licht-Kreis Intelligence Archive"

  val channelAvatar =
    canonicalKey?.let { payload.channels[it]?.avatar?.trim()?.ifBlank { null } }
      ?: filteredPosts.firstNotNullOfOrNull { it.avatar?.trim()?.ifBlank { null } }
      ?: "https://licht-kreis.github.io/branding/licht-kreis-mark.svg"

  val postsFlow = flow {
    filteredPosts.forEach { post ->
      val postLink = post.link?.trim().orEmpty()
      val cleanGuid = post.id.trim().ifBlank { null }
      if (postLink.isBlank() && cleanGuid == null) return@forEach

      val publishedAt = post.date?.dateStringToEpochMillis()
      val bodyText = post.text?.trim().orEmpty()
      val cleanTitle =
        post.title?.trim()?.ifBlank { null }
          ?: bodyText.lineSequence().firstOrNull { it.isNotBlank() }?.take(120)
          ?: post.channel

      val firstImage =
        post.media
          .firstOrNull { it.type.equals("image", ignoreCase = true) && it.url.isNotBlank() }
          ?.url
      val firstVideoPoster =
        post.media
          .firstOrNull { it.type.equals("video", ignoreCase = true) && !it.poster.isNullOrBlank() }
          ?.poster
      val firstAnyMedia = post.media.firstOrNull { it.url.isNotBlank() }?.url
      val heroImage = firstImage ?: firstVideoPoster ?: firstAnyMedia

      val html = buildString {
        if (bodyText.isNotEmpty()) {
          bodyText.split("\n\n").forEach { para ->
            val trimmed = para.trim()
            if (trimmed.isNotEmpty()) {
              append("<p>")
              append(escapeHtmlBasic(trimmed).replace("\n", "<br/>"))
              append("</p>")
            }
          }
        }
        post.media.forEach { m ->
          val u = m.url.trim()
          if (u.isEmpty()) return@forEach
          if (m.type.equals("video", ignoreCase = true)) {
            val posterAttr =
              m.poster
                ?.trim()
                ?.ifBlank { null }
                ?.let { " poster=\"${escapeHtmlBasic(it)}\"" }
                .orEmpty()
            append("<p><video controls src=\"${escapeHtmlBasic(u)}\"$posterAttr></video></p>")
          } else {
            append("<p><img src=\"${escapeHtmlBasic(u)}\" alt=\"\"/></p>")
          }
        }
      }

      emit(
        PostPayload(
          title = cleanTitle,
          link = postLink,
          description = bodyText.ifBlank { cleanTitle },
          rawContent = html.ifBlank { null },
          fullContent = null,
          imageUrl = heroImage,
          audioUrl = null,
          audioDuration = 0L,
          date = publishedAt ?: Clock.System.now().toEpochMilliseconds(),
          commentsLink = null,
          isDateParsedCorrectly = publishedAt != null,
          chaptersUrl = null,
          authors = listOfNotNull(post.author?.trim()?.ifBlank { null }),
          guid = cleanGuid,
        )
      )
    }
  }

  return FeedPayload(
    name = feedName,
    icon = channelAvatar,
    description = "Licht-Kreis Intelligence Archive",
    homepageLink = "https://licht-kreis.github.io/archive/",
    link = feedUrl,
    posts = postsFlow,
    coverArtUrl = channelAvatar,
  )
}

private fun extractQueryParam(url: String, name: String): String? {
  val query = url.substringAfter('?', missingDelimiterValue = "")
  if (query.isEmpty()) return null
  val prefix = "$name="
  for (part in query.substringBefore('#').split('&')) {
    if (part.startsWith(prefix, ignoreCase = true)) {
      val raw = part.substring(prefix.length).trim()
      if (raw.isNotEmpty()) return raw.replace("+", " ")
    }
  }
  return null
}

private fun archiveChannelDisplayName(key: String): String =
  when (key.lowercase()) {
    "ananta" -> "Ananta"
    "burnnorblaze" -> "Burn Nor Blaze"
    "miresi" -> "Miresi: Invisible Future"
    "myriasands" -> "MyriaSands"
    "nte" -> "Neverness to Everness"
    "recadence" -> "Rewinding Cadence"
    "silverpalace" -> "Silver Palace"
    else -> key
  }

private fun escapeHtmlBasic(value: String): String =
  value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
