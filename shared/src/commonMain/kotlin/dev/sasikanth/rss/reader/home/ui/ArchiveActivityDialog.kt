// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.home.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.sasikanth.rss.reader.components.ModalSheet
import dev.sasikanth.rss.reader.core.model.local.ResolvedPost
import dev.sasikanth.rss.reader.media.LocalVisuals
import dev.sasikanth.rss.reader.ui.AppTheme

/**
 * Port of `renderActivity()` from `https://licht-kreis.github.io/archive/reader.js`. Displays
 * personal reading metrics, overall completion, per-channel breakdown, and per-media-type progress
 * for the currently loaded feed posts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArchiveActivityDialog(
  posts: List<ResolvedPost>,
  visits: Int,
  opens: Int,
  distinctOpenedCount: Int,
  onSelectMediaFilter: (FeedMediaFilter) -> Unit,
  onResetActivity: (() -> Unit)? = null,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = AppTheme.colorScheme
  val variant = LocalVisuals.current.variant
  val cardShape = feedCardShape(variant)

  val counts = remember(posts) { computeArchiveFilterCounts(posts) }
  val total = posts.size
  val readCount = total - counts.unread

  val byChannel =
    remember(posts) {
      posts
        .groupBy { it.feedName.ifBlank { "Unknown" } }
        .entries
        .map { (name, items) ->
          val chRead = items.count { it.read }
          val chSaved = items.count { it.bookmarked }
          ChannelProgress(name = name, total = items.size, read = chRead, saved = chSaved)
        }
        .sortedByDescending { it.total }
    }

  val byType =
    remember(posts) {
      listOf(
          FeedMediaFilter.Image,
          FeedMediaFilter.Video,
          FeedMediaFilter.Audio,
          FeedMediaFilter.Text,
        )
        .map { filter ->
          val matching = posts.filter { it.matchesMediaFilter(filter) }
          TypeProgress(
            filter = filter,
            total = matching.size,
            read = matching.count { it.read },
            saved = matching.count { it.bookmarked },
          )
        }
    }

  ModalSheet(
    onDismissRequest = onDismiss,
    modifier = modifier,
    containerColor = colors.surfaceContainerLow,
    contentColor = colors.onSurface,
  ) {
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.86f).padding(horizontal = 20.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Archive activity",
            style = MaterialTheme.typography.headlineSmall,
            color = colors.onSurface,
          )
          Text(
            text = "Reading stats across loaded transmissions",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
          )
        }
        TextButton(onClick = onDismiss) { Text("Done", color = colors.primary) }
      }

      var showHealthTab by remember { mutableStateOf(false) }
      Spacer(Modifier.height(10.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val activeShape = feedChipShape(variant)
        Surface(
          shape = activeShape,
          color = if (!showHealthTab) colors.primaryContainer else colors.surfaceContainer,
          contentColor = if (!showHealthTab) colors.onPrimaryContainer else colors.onSurfaceVariant,
          border =
            BorderStroke(
              1.dp,
              if (!showHealthTab) colors.primary else colors.outlineVariant.copy(alpha = 0.5f),
            ),
          modifier = Modifier.weight(1f).clip(activeShape).clickable { showHealthTab = false },
        ) {
          Text(
            text = "Activity",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(vertical = 8.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
          )
        }
        Surface(
          shape = activeShape,
          color = if (showHealthTab) colors.primaryContainer else colors.surfaceContainer,
          contentColor = if (showHealthTab) colors.onPrimaryContainer else colors.onSurfaceVariant,
          border =
            BorderStroke(
              1.dp,
              if (showHealthTab) colors.primary else colors.outlineVariant.copy(alpha = 0.5f),
            ),
          modifier = Modifier.weight(1f).clip(activeShape).clickable { showHealthTab = true },
        ) {
          Text(
            text = "Health",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(vertical = 8.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
          )
        }
      }

      Spacer(Modifier.height(12.dp))

      if (showHealthTab) {
        val readPct = if (total > 0) (readCount * 100 / total) else 0
        val savedPct = if (total > 0) (counts.saved * 100 / total) else 0
        val mediaTotal =
          counts.countFor(FeedMediaFilter.Image) +
            counts.countFor(FeedMediaFilter.Video) +
            counts.countFor(FeedMediaFilter.Audio)
        val mediaPct = if (total > 0) (mediaTotal * 100 / total) else 0
        val healthStatus =
          when {
            total == 0 -> "Empty"
            byChannel.size >= 3 && mediaTotal > 0 -> "Healthy"
            else -> "Partial"
          }
        LazyColumn(
          contentPadding = PaddingValues(bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          item(key = "health_summary") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                ActivityStatTile("Status", healthStatus, cardShape, Modifier.weight(1f))
                ActivityStatTile(
                  "Channels",
                  byChannel.size.toString(),
                  cardShape,
                  Modifier.weight(1f),
                )
                ActivityStatTile("Media", "${mediaPct}%", cardShape, Modifier.weight(1f))
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                ActivityStatTile("Read rate", "${readPct}%", cardShape, Modifier.weight(1f))
                ActivityStatTile("Saved rate", "${savedPct}%", cardShape, Modifier.weight(1f))
                ActivityStatTile("Unread", counts.unread.toString(), cardShape, Modifier.weight(1f))
              }
            }
          }
          item(key = "health_media_header") {
            Text(
              text = "Media coverage",
              style = MaterialTheme.typography.titleSmall,
              color = colors.onSurfaceVariant,
              modifier = Modifier.padding(top = 6.dp),
            )
          }
          items(items = byType, key = { "health_type_${it.filter.name}" }) { entry ->
            ActivityProgressRow(
              label = "${entry.filter.label} (${entry.total})",
              read = entry.read,
              total = entry.total,
              saved = entry.saved,
              cardShape = cardShape,
              onClick = {
                onSelectMediaFilter(entry.filter)
                onDismiss()
              },
            )
          }
          item(key = "health_note") {
            Text(
              text =
                "Counts reflect all currently loaded posts in memory across ${byChannel.size} active channels.",
              style = MaterialTheme.typography.bodySmall,
              color = colors.onSurfaceVariant,
              modifier = Modifier.padding(top = 4.dp),
            )
          }
        }
      } else
        LazyColumn(
          contentPadding = PaddingValues(bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item(key = "kpi_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                ActivityStatTile("Loaded", total.toString(), cardShape, Modifier.weight(1f))
                ActivityStatTile("Read", readCount.toString(), cardShape, Modifier.weight(1f))
                ActivityStatTile("Unread", counts.unread.toString(), cardShape, Modifier.weight(1f))
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                ActivityStatTile("Saved", counts.saved.toString(), cardShape, Modifier.weight(1f))
                ActivityStatTile("Visits", visits.toString(), cardShape, Modifier.weight(1f))
                ActivityStatTile("Opens", opens.toString(), cardShape, Modifier.weight(1f))
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                ActivityStatTile(
                  "Distinct opened",
                  distinctOpenedCount.toString(),
                  cardShape,
                  Modifier.weight(1f),
                )
                if (onResetActivity != null) {
                  TextButton(
                    onClick = onResetActivity,
                    modifier = Modifier.align(Alignment.CenterVertically),
                  ) {
                    Text("Reset stats", color = colors.onSurfaceVariant)
                  }
                }
              }
            }
          }

          item(key = "overall_progress") {
            ActivityProgressRow(
              label = "All transmissions",
              read = readCount,
              total = total,
              saved = counts.saved,
              cardShape = cardShape,
            )
          }

          item(key = "by_type_header") {
            Text(
              text = "By media type",
              style = MaterialTheme.typography.titleSmall,
              color = colors.onSurfaceVariant,
              modifier = Modifier.padding(top = 6.dp),
            )
          }

          items(items = byType, key = { "type_${it.filter.name}" }) { entry ->
            ActivityProgressRow(
              label = entry.filter.label,
              read = entry.read,
              total = entry.total,
              saved = entry.saved,
              cardShape = cardShape,
              onClick = {
                onSelectMediaFilter(entry.filter)
                onDismiss()
              },
            )
          }

          if (byChannel.isNotEmpty()) {
            item(key = "by_channel_header") {
              Text(
                text = "By channel",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
              )
            }

            items(items = byChannel, key = { "channel_${it.name}" }) { ch ->
              ActivityProgressRow(
                label = ch.name,
                read = ch.read,
                total = ch.total,
                saved = ch.saved,
                cardShape = cardShape,
              )
            }
          }
        }
    }
  }
}

private data class ChannelProgress(val name: String, val total: Int, val read: Int, val saved: Int)

private data class TypeProgress(
  val filter: FeedMediaFilter,
  val total: Int,
  val read: Int,
  val saved: Int,
)

@Composable
private fun ActivityStatTile(
  label: String,
  value: String,
  shape: androidx.compose.ui.graphics.Shape,
  modifier: Modifier = Modifier,
) {
  val colors = AppTheme.colorScheme
  Surface(
    modifier = modifier,
    shape = shape,
    color = colors.surfaceContainer,
    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = colors.onSurface,
      )
    }
  }
}

@Composable
private fun ActivityProgressRow(
  label: String,
  read: Int,
  total: Int,
  saved: Int,
  cardShape: androidx.compose.ui.graphics.Shape,
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
) {
  val colors = AppTheme.colorScheme
  val ratio = if (total > 0) read.toFloat() / total.toFloat() else 0f
  val pct = (ratio * 100f).toInt()
  val unread = (total - read).coerceAtLeast(0)

  Surface(
    modifier = modifier.fillMaxWidth().clip(cardShape),
    shape = cardShape,
    color = colors.surfaceContainer,
    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
    onClick = onClick ?: {},
    enabled = onClick != null,
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = label,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = "$read / $total",
          style = MaterialTheme.typography.labelMedium,
          color = colors.onSurfaceVariant,
        )
      }
      LinearProgressIndicator(
        progress = { ratio.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(5.dp).clip(cardShape),
        color = colors.primary,
        trackColor = colors.surfaceContainerHighest,
      )
      Text(
        text = "$unread unread · $saved saved · $pct%",
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant,
      )
    }
  }
}
