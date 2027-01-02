package dev.sasikanth.rss.reader.core.network.zwielicht

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class PlannerTab {
  Events,
  Codes,
  Banners,
}

data class PlannerWindow(val startMillis: Long, val endMillis: Long, val allDay: Boolean)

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
    val ref =
      (if (tab == PlannerTab.Codes) expires else end.ifBlank { start }).ifBlank {
        return false
      }
    return runCatching {
        val parsed = if (ref.length == 10) Instant.parse("${ref}T23:59:59Z") else Instant.parse(ref)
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
    reward.split(Regex("""\s+·\s+""")).map { it.trim() }.filter { it.isNotEmpty() }
}

data class BannerRegionWindow(val start: String = "", val end: String = "")

data class BannerEntry(
  val id: String,
  val game: String,
  val name: String,
  val title: String = "",
  val version: String = "",
  val phase: String = "",
  val rerun: Boolean = false,
  val start: String = "",
  val end: String = "",
  val certainty: String = "",
  val url: String? = null,
  val portrait: String? = null,
  val poster: String? = null,
  val post: String? = null,
  val element: String = "",
  val gear: String = "",
  val lineup: String = "",
  val kind: String = "character",
  val character: String = "",
  val windows: Map<String, BannerRegionWindow> = emptyMap(),
) {
  val isEquipment: Boolean
    get() = kind.equals("equipment", ignoreCase = true)

  val displayArt: String?
    get() = poster?.takeIf { it.isNotBlank() } ?: portrait?.takeIf { it.isNotBlank() }

  fun windowFor(region: String): BannerRegionWindow {
    val normalized = region.lowercase()
    val regional =
      windows[normalized]
        ?: when (normalized) {
          "sea" -> windows["hmt"] ?: windows["asia"]
          "hmt" -> windows["sea"] ?: windows["asia"]
          else -> null
        }
        ?: windows["america"]
    return BannerRegionWindow(
      start = regional?.start?.ifBlank { null } ?: start,
      end = regional?.end?.ifBlank { null } ?: end,
    )
  }

  fun startInstant(region: String): Instant? =
    windowFor(region).start.takeIf { it.isNotBlank() }?.let { parseFlexInstant(it) }

  fun endInstant(region: String): Instant? {
    val raw =
      windowFor(region).end.ifBlank {
        return null
      }
    return runCatching {
        if (raw.length == 10) Instant.parse("${raw}T23:59:59Z") else Instant.parse(raw)
      }
      .getOrNull()
  }

  fun isEnded(now: Instant, region: String): Boolean = endInstant(region)?.let { it < now } ?: false

  fun isUpcoming(now: Instant, region: String): Boolean =
    startInstant(region)?.let { it > now } ?: false
}

data class ServerResetConfig(
  val game: String,
  val hour: Int,
  val offsets: Map<String, Int>,
  val source: String? = null,
) {
  fun offsetFor(region: String): Int {
    val r = region.lowercase()
    return offsets[r]
      ?: when (r) {
        "sea" -> offsets["hmt"] ?: offsets["asia"] ?: 8
        "hmt" -> offsets["sea"] ?: offsets["asia"] ?: 8
        "europe" -> 1
        "asia" -> 8
        else -> -5
      }
  }

  fun resetUtcHour(region: String): Int {
    val raw = hour - offsetFor(region)
    return ((raw % 24) + 24) % 24
  }
}

data class BannerSchedule(
  val schema: Int = 2,
  val banners: List<BannerEntry> = emptyList(),
  val servers: Map<String, ServerResetConfig> = DEFAULT_SERVER_RESETS,
  val checked: String = "",
)

val DEFAULT_SERVER_RESETS: Map<String, ServerResetConfig> =
  mapOf(
    "NTE" to
      ServerResetConfig(
        game = "NTE",
        hour = 5,
        offsets = mapOf("america" to -5, "europe" to 1, "asia" to 8, "sea" to 8),
        source = "https://ntequicktools.pages.dev/guides/nte-server-reset-time/",
      ),
    "SilverPalace" to
      ServerResetConfig(
        game = "SilverPalace",
        hour = 4,
        offsets = mapOf("america" to -5, "europe" to 1, "asia" to 8, "hmt" to 8),
        source = "https://spcompanion.com/guides/daily-reset-times/",
      ),
  )

private fun parseFlexInstant(value: String): Instant? =
  runCatching {
      if (value.length == 10) Instant.parse("${value}T00:00:00Z") else Instant.parse(value)
    }
    .getOrNull()

private fun resolveBannerArt(raw: String): String? {
  val trimmed = raw.trim()
  if (trimmed.isEmpty()) return null
  if (trimmed.startsWith("https://", ignoreCase = true)) return trimmed
  if (trimmed.startsWith("http://", ignoreCase = true)) return trimmed.secureLink()
  val clean = trimmed.removePrefix("/").removePrefix("banners/")
  return "${ARCHIVE_SOURCE}banners/$clean"
}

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

suspend fun fetchBannersData(httpClient: HttpClient): String =
  httpClient.archiveDocument("banners/schedule.json")

suspend fun fetchBannersDataDefault(): String {
  val client = HttpClient()
  return try {
    client.get(ARCHIVE_SOURCE + "banners/schedule.json").bodyAsText()
  } finally {
    client.close()
  }
}

fun plannerUpdatedDate(data: String): String =
  runCatching { Json.parseToJsonElement(data).jsonObject.str("updated") }.getOrDefault("")

fun parseBannerSchedule(data: String): BannerSchedule {
  if (data.isBlank()) return BannerSchedule()
  return runCatching {
      val root = Json.parseToJsonElement(data).jsonObject
      val schema = root["schema"]?.jsonPrimitive?.intOrNull ?: 2
      val sourcesObj = root["sources"] as? JsonObject
      val checked =
        sourcesObj
          ?.entries
          ?.mapNotNull { (_, value) ->
            (value as? JsonObject)?.str("checked")?.takeIf { it.isNotBlank() }
          }
          ?.maxOrNull()
          .orEmpty()

      val serversObj = root["servers"] as? JsonObject
      val servers =
        if (serversObj != null && serversObj.isNotEmpty()) {
          buildMap {
            serversObj.forEach { (game, value) ->
              val cfg = value as? JsonObject ?: return@forEach
              val hour =
                cfg["hour"]?.jsonPrimitive?.intOrNull ?: DEFAULT_SERVER_RESETS[game]?.hour ?: 5
              val offsetsObj = cfg["offsets"] as? JsonObject
              val offsets =
                if (offsetsObj != null) {
                  buildMap {
                    offsetsObj.forEach { (region, offVal) ->
                      offVal.jsonPrimitive.intOrNull?.let { put(region.lowercase(), it) }
                    }
                  }
                } else {
                  DEFAULT_SERVER_RESETS[game]?.offsets
                    ?: mapOf("america" to -5, "europe" to 1, "asia" to 8)
                }
              put(
                game,
                ServerResetConfig(
                  game = game,
                  hour = hour,
                  offsets = offsets,
                  source = cfg.str("source").secureLink(),
                ),
              )
            }
          }
        } else {
          DEFAULT_SERVER_RESETS
        }

      val banners =
        root.objects("banners").mapNotNull { obj ->
          val id = obj.str("id").ifBlank { obj.str("name") }
          val name = obj.str("name").ifBlank { obj.str("title") }
          if (id.isBlank() && name.isBlank()) return@mapNotNull null
          val windowsObj = obj["windows"] as? JsonObject
          val windows =
            if (windowsObj != null) {
              buildMap {
                windowsObj.forEach { (region, winVal) ->
                  val winObj = winVal as? JsonObject ?: return@forEach
                  put(
                    region.lowercase(),
                    BannerRegionWindow(start = winObj.str("start"), end = winObj.str("end")),
                  )
                }
              }
            } else {
              emptyMap()
            }
          val rerun =
            runCatching {
                obj["rerun"]?.jsonPrimitive?.content?.equals("true", ignoreCase = true) == true
              }
              .getOrDefault(false)
          val kind = obj.str("kind").ifBlank { "character" }
          BannerEntry(
            id = id,
            game = obj.str("game").ifBlank { "Archive" },
            name = name,
            title = obj.str("title"),
            version = obj.str("version"),
            phase = obj.str("phase"),
            rerun = rerun,
            start = obj.str("start"),
            end = obj.str("end"),
            certainty = obj.str("certainty"),
            url = obj.str("url").secureLink(),
            portrait = resolveBannerArt(obj.str("portrait")),
            poster = resolveBannerArt(obj.str("poster")),
            post = obj.str("post").secureLink(),
            element = obj.str("element"),
            gear = obj.str("gear"),
            lineup = obj.str("lineup"),
            kind = kind,
            character = obj.str("character"),
            windows = windows,
          )
        }

      BannerSchedule(schema = schema, banners = banners, servers = servers, checked = checked)
    }
    .getOrDefault(BannerSchedule())
}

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
          if (
            kind.contains("banner") ||
              type.contains("banner") ||
              obj.str("title").contains("banner", ignoreCase = true)
          ) {
            add(item.copy(tab = PlannerTab.Banners))
          }
        }
        root.objects("codes").forEach { obj -> add(obj.toCodeItem()) }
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
