// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.discovery.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import dev.sasikanth.rss.reader.core.network.zwielicht.BannerSchedule
import dev.sasikanth.rss.reader.core.network.zwielicht.PlannerItem
import dev.sasikanth.rss.reader.core.network.zwielicht.PlannerTab
import dev.sasikanth.rss.reader.media.LocalVisuals
import dev.sasikanth.rss.reader.ui.AppTheme
import dev.sasikanth.rss.reader.utils.toClipEntry
import kotlinx.coroutines.launch

@Composable
internal fun ArchiveHealthDialog(
  plannerUpdated: String,
  plannerFailed: Boolean,
  bannersFailed: Boolean,
  entries: List<PlannerItem>,
  bannerSchedule: BannerSchedule,
  redeemedCount: Int,
  onRecheck: () -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = AppTheme.colorScheme
  val isMetro = LocalVisuals.current.variant == ThemeVariant.Metro
  val cardShape = if (isMetro) RoundedCornerShape(0.dp) else RoundedCornerShape(10.dp)
  val eventCount = remember(entries) { entries.count { it.tab == PlannerTab.Events } }
  val codeCount = remember(entries) { entries.count { it.tab == PlannerTab.Codes } }
  val games =
    remember(entries, bannerSchedule) {
      (entries.map { it.game } + bannerSchedule.banners.map { it.game })
        .filter { it.isNotBlank() }
        .distinct()
        .sorted()
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = cardShape,
    containerColor = colors.surfaceContainerLow,
    title = { Text("Archive Health", fontWeight = FontWeight.SemiBold) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        HealthStatusRow(
          label = "Planner feed (planner.json)",
          status = if (plannerFailed) "Error" else if (entries.isEmpty()) "Pending" else "OK",
          detail =
            buildString {
              append("$eventCount events · $codeCount codes")
              if (plannerUpdated.isNotBlank()) append("\nUpdated $plannerUpdated")
            },
          isError = plannerFailed,
          cardShape = cardShape,
        )
        HealthStatusRow(
          label = "Banners (schedule.json)",
          status =
            if (bannersFailed) "Error"
            else if (bannerSchedule.banners.isEmpty()) "Pending"
            else "OK",
          detail = "${bannerSchedule.banners.size} banners across ${bannerSchedule.banners.map { it.game }.distinct().size} games",
          isError = bannersFailed,
          cardShape = cardShape,
        )
        HealthStatusRow(
          label = "Saved local state",
          status = "OK",
          detail = "$redeemedCount redeemed code(s) persisted on device",
          isError = false,
          cardShape = cardShape,
        )

        if (games.isNotEmpty()) {
          HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
          Text(
            text = "Tracked games (${games.size})",
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceVariant,
          )
          games.forEach { game ->
            val gEvents = entries.count { it.game == game && it.tab == PlannerTab.Events }
            val gCodes = entries.count { it.game == game && it.tab == PlannerTab.Codes }
            val gBanners = bannerSchedule.banners.count { it.game == game }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = game,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
              )
              Text(
                text = "${gEvents}E · ${gCodes}C · ${gBanners}B",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onRecheck()
          onDismiss()
        },
        shape = cardShape,
      ) {
        Text("Re-check")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}

@Composable
private fun HealthStatusRow(
  label: String,
  status: String,
  detail: String,
  isError: Boolean,
  cardShape: RoundedCornerShape,
) {
  val colors = AppTheme.colorScheme
  val badgeColor =
    when {
      isError -> colors.error
      status == "OK" -> colors.primary
      else -> colors.onSurfaceVariant
    }
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = cardShape,
    color = colors.surfaceContainer,
    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = status,
          style = MaterialTheme.typography.labelMedium,
          color = badgeColor,
          fontWeight = FontWeight.Bold,
        )
      }
      Text(
        text = detail,
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
      )
    }
  }
}

@Composable
internal fun ArchiveShareCardDialog(
  selectedGame: String,
  tab: PlannerTab,
  plannerUpdated: String,
  entries: List<PlannerItem>,
  bannerSchedule: BannerSchedule,
  onDismiss: () -> Unit,
) {
  val colors = AppTheme.colorScheme
  val clipboard = LocalClipboard.current
  val scope = rememberCoroutineScope()
  val isMetro = LocalVisuals.current.variant == ThemeVariant.Metro
  val cardShape = if (isMetro) RoundedCornerShape(0.dp) else RoundedCornerShape(10.dp)
  var fullMode by remember { mutableStateOf(false) }
  var copied by remember { mutableStateOf(false) }

  val shareText =
    remember(selectedGame, tab, plannerUpdated, entries, bannerSchedule, fullMode) {
      val header =
        buildString {
          append("Zwielicht Archive · ${tab.name}")
          if (selectedGame.isNotBlank()) append(" · $selectedGame")
          if (plannerUpdated.isNotBlank()) append("\nUpdated $plannerUpdated")
        }
      val limit = if (fullMode) 12 else 4
      val body =
        when (tab) {
          PlannerTab.Banners ->
            bannerSchedule.banners
              .filter { selectedGame.isEmpty() || it.game == selectedGame }
              .take(limit)
              .joinToString("\n") { "• [${it.game}] ${it.title}" }
          PlannerTab.Codes ->
            entries
              .filter {
                it.tab == PlannerTab.Codes && (selectedGame.isEmpty() || it.game == selectedGame)
              }
              .take(limit)
              .joinToString("\n") { "• [${it.game}] ${it.title}" }
          PlannerTab.Events ->
            entries
              .filter {
                it.tab == PlannerTab.Events && (selectedGame.isEmpty() || it.game == selectedGame)
              }
              .take(limit)
              .joinToString("\n") { item ->
                val range = listOf(item.start.take(10), item.end.take(10)).filter { it.isNotBlank() }.joinToString(" – ")
                if (range.isNotBlank()) "• [${item.game}] ${item.title} ($range)"
                else "• [${item.game}] ${item.title}"
              }
        }
      buildString {
        append(header)
        if (body.isNotBlank()) {
          append("\n\n")
          append(body)
        }
        append("\n\nhttps://licht-kreis.github.io/archive/")
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = cardShape,
    containerColor = colors.surfaceContainerLow,
    title = { Text("Share Card", fontWeight = FontWeight.SemiBold) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TextButton(onClick = { fullMode = false }) {
            Text("Compact", color = if (!fullMode) colors.primary else colors.onSurfaceVariant)
          }
          TextButton(onClick = { fullMode = true }) {
            Text("Full", color = if (fullMode) colors.primary else colors.onSurfaceVariant)
          }
        }
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = cardShape,
          color = colors.surfaceContainer,
          border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
        ) {
          Text(
            text = shareText,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurface,
            modifier = Modifier.padding(12.dp),
          )
        }
        if (copied) {
          Text(
            text = "Copied share card to clipboard.",
            style = MaterialTheme.typography.labelMedium,
            color = colors.primary,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          scope.launch {
            clipboard.setClipEntry(shareText.toClipEntry())
            copied = true
          }
        },
        shape = cardShape,
      ) {
        Text(if (copied) "Copied" else "Copy Card")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}

@Composable
internal fun ArchiveStateBackupDialog(
  redeemedCodes: Set<String>,
  updatedIso: String,
  onImportCodes: (Set<String>) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = AppTheme.colorScheme
  val clipboard = LocalClipboard.current
  val scope = rememberCoroutineScope()
  val isMetro = LocalVisuals.current.variant == ThemeVariant.Metro
  val cardShape = if (isMetro) RoundedCornerShape(0.dp) else RoundedCornerShape(10.dp)
  val exportedJson =
    remember(redeemedCodes, updatedIso) { exportArchiveStateJson(redeemedCodes, updatedIso) }
  var importDraft by remember { mutableStateOf("") }
  var statusMessage by remember { mutableStateOf("") }
  var isError by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = cardShape,
    containerColor = colors.surfaceContainerLow,
    title = { Text("Backup & Import State", fontWeight = FontWeight.SemiBold) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Export (${redeemedCodes.size} redeemed codes)",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = cardShape,
          color = colors.surfaceContainer,
          border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
        ) {
          Text(
            text = exportedJson,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.padding(10.dp),
            maxLines = 5,
          )
        }
        Button(
          onClick = {
            scope.launch {
              clipboard.setClipEntry(exportedJson.toClipEntry())
              statusMessage = "Copied backup JSON to clipboard."
              isError = false
            }
          },
          shape = cardShape,
        ) {
          Text("Copy Export JSON")
        }

        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

        Text(
          text = "Import JSON",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )
        OutlinedTextField(
          value = importDraft,
          onValueChange = { importDraft = it },
          modifier = Modifier.fillMaxWidth().height(110.dp),
          placeholder = { Text("Paste exported JSON here...") },
          textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        )
        if (statusMessage.isNotBlank()) {
          Text(
            text = statusMessage,
            style = MaterialTheme.typography.labelMedium,
            color = if (isError) colors.error else colors.primary,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          importArchiveStateJson(importDraft)
            .onSuccess { imported ->
              onImportCodes(imported)
              statusMessage = "Imported ${imported.size} redeemed code(s)."
              isError = false
            }
            .onFailure { err ->
              statusMessage = err.message ?: "Invalid JSON state."
              isError = true
            }
        },
        shape = cardShape,
      ) {
        Text("Import")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}
