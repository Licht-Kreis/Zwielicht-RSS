// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.discovery.ui

import androidx.compose.runtime.Composable

internal const val REDEEMED_CODES_STORAGE_KEY = "redeemed_codes_v1"

internal interface ArchiveKvStore {
  fun read(key: String): String
  fun write(key: String, value: String)
}

@Composable internal expect fun rememberArchiveKvStore(): ArchiveKvStore

internal fun encodeArchiveStringSet(values: Set<String>): String {
  val escaped =
    values.sorted().joinToString(",") { item ->
      val safe =
        item
          .replace("\\", "\\\\")
          .replace("\"", "\\\"")
          .replace("\n", "\\n")
          .replace("\r", "\\r")
      "\"$safe\""
    }
  return "[$escaped]"
}

internal fun decodeArchiveStringSet(json: String): Set<String> {
  if (json.isBlank()) return emptySet()
  val result = linkedSetOf<String>()
  val regex = Regex("\"((?:\\\\.|[^\"\\\\])*)\"")
  regex.findAll(json).forEach { match ->
    val unescaped =
      match.groupValues[1]
        .replace("\\n", "\n")
        .replace("\\r", "\r")
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")
    if (unescaped.isNotBlank()) result.add(unescaped)
  }
  return result
}

internal fun exportArchiveStateJson(redeemed: Set<String>, updatedIso: String): String {
  val redeemedJson = encodeArchiveStringSet(redeemed)
  val safeUpdated = updatedIso.replace("\\", "\\\\").replace("\"", "\\\"")
  return """{"schema":1,"app":"zwielicht-rss","updated":"$safeUpdated","redeemed":$redeemedJson}"""
}

internal fun importArchiveStateJson(raw: String): Result<Set<String>> = runCatching {
  val trimmed = raw.trim()
  require(trimmed.isNotEmpty()) { "Paste exported JSON state first." }
  val match = Regex("\"redeemed\"\\s*:\\s*\\[(.*?)]", setOf(RegexOption.DOT_MATCHES_ALL)).find(trimmed)
  val arraySection =
    when {
      match != null -> "[${match.groupValues[1]}]"
      trimmed.startsWith("[") && trimmed.endsWith("]") -> trimmed
      else -> error("Could not find a \"redeemed\" array in the JSON.")
    }
  decodeArchiveStringSet(arraySection)
}
