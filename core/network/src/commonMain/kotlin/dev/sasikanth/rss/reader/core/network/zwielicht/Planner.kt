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

package dev.sasikanth.rss.reader.core.network.zwielicht

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

enum class PlannerTab {
  Events,
  Codes,
  Banners,
}

data class PlannerWindow(
  val startMillis: Long,
  val endMillis: Long,
  val allDay: Boolean,
)

data class PlannerItem(
  val tab: PlannerTab,
  val game: String,
  val title: String,
  val start: String = "",
  val end: String = "",
  val detail: String = "",
  val picture: String? = null,
  val link: String? = null,
  val status: String = "active",
  val reward: String = "",
  val checked: String = "",
  val expires: String = "",
) {
  val key: String
    get() = "$game:${title.uppercase()}"

  fun ended(now: Instant): Boolean {
    val ref = (if (tab == PlannerTab.Codes) expires else end.ifBlank { start }).ifBlank { return false }
    return runCatching {
        val parsed =
          if (ref.length == 10) Instant.parse("${ref}T23:59:59Z") else Instant.parse(ref)
        parsed < now
      }
      .getOrDefault(false)
  }

  fun calendarWindow(): PlannerWindow? {
    val startInstant = start.takeIf { it.isNotBlank() }?.let { parseFlexInstant(it) }
    val endInstant = end.takeIf { it.isNotBlank() }?.let { parseFlexInstant(it) }
    val s = startInstant ?: endInstant ?: return null
    val e = endInstant ?: s
    val startMs = s.toEpochMilliseconds()
    val endMs = maxOf(e.toEpochMilliseconds(), startMs + 3_600_000L)
    val allDay = !start.contains('T') && !end.contains('T')
    return PlannerWindow(startMillis = startMs, endMillis = endMs, allDay = allDay)
  }

  fun parsedRewards(): List<String> =
    reward
      .split(Regex("\s+·\s+"))
      .map { it.trim() }
      .filter { it.isNotEmpty() }
}

private fun parseFlexInstant(value: String): Instant? =
  runCatching {
      if (value.length == 10) Instant.parse("${value}T00:00:00Z") else Instant.parse(value)
    }
    .getOrNull()

suspend fun fetchPlannerData(httpClient: HttpClient): String =
  httpClient.archiveDocument("planner.json")

suspend fun fetchPlannerDataDefault(): String {
  val client = HttpClient()
  return try {
    client.get(ARCHIVE_SOURCE + "planner.json").bodyAsText()
  } finally {
    client.close()
  }
}

fun plannerUpdatedDate(data: String): String =
  runCatching { Json.parseToJsonElement(data).jsonObject.str("updated") }.getOrDefault("")

fun plannerItems(data: String, region: String = "america"): List<PlannerItem> {
  if (data.isBlank()) return emptyList()
  return runCatching {
      val root = Json.parseToJsonElement(data).jsonObject
      buildList {
        root.objects("events").forEach { obj ->
          val item = obj.toPlannerItem(PlannerTab.Events, region)
          add(item)
          val kind = obj.str("kind").lowercase()
          val type = obj.str("type").lowercase()
          if (kind.contains("banner") || type.contains("banner") || obj.str("title").contains("banner", ignoreCase = true)) {
            add(item.copy(tab = PlannerTab.Banners))
          }
        }
        root.objects("codes").forEach { obj ->
          add(obj.toCodeItem())
        }
        root.objects("banners").forEach { obj ->
          add(obj.toPlannerItem(PlannerTab.Banners, region))
        }
      }
    }
    .getOrDefault(emptyList())
}

private fun JsonObject.toCodeItem(): PlannerItem {
  val code = str("code").ifBlank { str("title") }
  val expires = str("expires").ifBlank { str("end") }
  val checked = str("checked")
  val status = str("status").ifBlank { "active" }
  return PlannerItem(
    tab = PlannerTab.Codes,
    game = str("game").ifBlank { "Archive" },
    title = code,
    end = expires,
    detail = str("reward").ifBlank { str("detail") },
    link = str("url").ifBlank { str("link") }.secureLink(),
    status = status,
    reward = str("reward"),
    checked = checked,
    expires = expires,
  )
}

private fun JsonObject.toPlannerItem(tab: PlannerTab, region: String): PlannerItem {
  val regionObj = (this[region] as? JsonObject) ?: (this["america"] as? JsonObject)
  val start = regionObj?.str("start")?.ifBlank { null } ?: str("start")
  val end = regionObj?.str("end")?.ifBlank { null } ?: str("end")
  return PlannerItem(
    tab = tab,
    game = str("game").ifBlank { "Archive" },
    title = str("title").ifBlank { str("code") },
    start = start,
    end = end,
    detail = str("detail").ifBlank { str("description") },
    picture = str("picture").ifBlank { str("image") }.secureLink(),
    link = str("url").ifBlank { str("link") }.secureLink(),
    status = str("status").ifBlank { "active" },
  )
}
