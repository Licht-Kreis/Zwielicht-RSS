// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.home.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.sasikanth.rss.reader.components.ModalSheet
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import dev.sasikanth.rss.reader.data.repository.FeedLayoutMode
import dev.sasikanth.rss.reader.media.LocalVisuals
import dev.sasikanth.rss.reader.resources.icons.Bookmark
import dev.sasikanth.rss.reader.resources.icons.Bookmarked
import dev.sasikanth.rss.reader.resources.icons.Newsstand
import dev.sasikanth.rss.reader.resources.icons.TwineIcons
import dev.sasikanth.rss.reader.ui.AppTheme

/**
 * Compact single-row grouped toolbar for the main feed (no horizontal scrolling required).
 * Groups media filters, saved toggle, and inline autoplay inside a clean Filters sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArchiveFeedToolbar(
  layoutMode: FeedLayoutMode,
  mediaFilter: FeedMediaFilter,
  savedOnly: Boolean,
  inlineAutoplay: Boolean,
  counts: ArchiveFilterCounts,
  onLayoutModeChange: (FeedLayoutMode) -> Unit,
  onMediaFilterChange: (FeedMediaFilter) -> Unit,
  onToggleSavedOnly: () -> Unit,
  onToggleInlineAutoplay: () -> Unit,
  onOpenActivity: () -> Unit,
  modifier: Modifier = Modifier,
  contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
  val variant = LocalVisuals.current.variant
  val haptics = LocalHapticFeedback.current
  val colors = AppTheme.colorScheme
  val chipShape = feedChipShape(variant)
  var showFiltersSheet by remember { mutableStateOf(false) }

  val activeFilterCount =
    (if (mediaFilter != FeedMediaFilter.All) 1 else 0) +
      (if (savedOnly) 1 else 0) +
      (if (inlineAutoplay) 1 else 0)

  Row(
    modifier = modifier.fillMaxWidth().padding(contentPadding).padding(vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Left: Segmented layout switcher (List / Masonry / Square)
    LayoutModeSwitcher(
      layoutMode = layoutMode,
      variant = variant,
      onSelect = { mode ->
        if (mode != layoutMode) {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onLayoutModeChange(mode)
        }
      },
    )

    Spacer(Modifier.weight(1f))

    // Grouped Filters button (opens categorized bottom sheet)
    ArchivePillChip(
      label = if (activeFilterCount > 0) "Filters ($activeFilterCount)" else "Filters",
      selected = activeFilterCount > 0,
      shape = chipShape,
      leadingIcon = {
        if (activeFilterCount > 0) {
          Box(
            modifier =
              Modifier.size(7.dp)
                .clip(CircleShape)
                .background(colors.primary)
          )
        }
      },
      onClick = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        showFiltersSheet = true
      },
    )

    // Activity & Health trigger
    ArchivePillChip(
      label = "Stats",
      selected = false,
      shape = chipShape,
      leadingIcon = {
        Icon(
          imageVector = TwineIcons.Newsstand,
          contentDescription = null,
          modifier = Modifier.size(14.dp),
        )
      },
      onClick = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onOpenActivity()
      },
    )
  }

  if (showFiltersSheet) {
    ModalSheet(
      onDismissRequest = { showFiltersSheet = false },
      containerColor = colors.surfaceContainerLow,
      contentColor = colors.onSurface,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Feed filters & options",
            style = MaterialTheme.typography.titleLarge,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
          )
          if (mediaFilter != FeedMediaFilter.All || savedOnly) {
            TextButton(
              onClick = {
                onMediaFilterChange(FeedMediaFilter.All)
                if (savedOnly) onToggleSavedOnly()
              }
            ) {
              Text("Reset", color = colors.onSurfaceVariant)
            }
          }
          TextButton(onClick = { showFiltersSheet = false }) {
            Text("Done", color = colors.primary)
          }
        }

        // Group 1: Media Type
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Media type",
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceVariant,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FeedMediaFilter.entries.forEach { filter ->
              val count = counts.countFor(filter)
              val label =
                if (filter != FeedMediaFilter.All && count > 0) "${filter.label} · $count"
                else filter.label
              ArchivePillChip(
                label = label,
                selected = mediaFilter == filter,
                shape = chipShape,
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onMediaFilterChange(filter)
                },
              )
            }
          }
        }

        // Group 2: Collection & Playback
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Collection & playback",
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceVariant,
          )
          Surface(
            shape = feedCardShape(variant),
            color = colors.surfaceContainer,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
          ) {
            Column {
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .clickable {
                      haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      onToggleSavedOnly()
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = if (savedOnly) TwineIcons.Bookmarked else TwineIcons.Bookmark,
                  contentDescription = null,
                  tint = if (savedOnly) colors.primary else colors.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Saved only",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                  )
                  Text(
                    text =
                      if (counts.saved > 0) "${counts.saved} bookmarked in loaded posts"
                      else "Show only bookmarked transmissions",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = savedOnly,
                  onCheckedChange = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleSavedOnly()
                  },
                )
              }

              Box(
                modifier =
                  Modifier.fillMaxWidth()
                    .height(1.dp)
                    .padding(horizontal = 14.dp)
                    .background(colors.outlineVariant.copy(alpha = 0.4f))
              )

              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .clickable {
                      haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      onToggleInlineAutoplay()
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Inline video autoplay",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                  )
                  Text(
                    text = "Mute-play one visible clip while scrolling",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = inlineAutoplay,
                  onCheckedChange = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleInlineAutoplay()
                  },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LayoutModeSwitcher(
  layoutMode: FeedLayoutMode,
  variant: ThemeVariant,
  onSelect: (FeedLayoutMode) -> Unit,
) {
  val colors = AppTheme.colorScheme
  val outerShape = feedChipShape(variant)
  val innerShape =
    if (variant == ThemeVariant.Metro) feedChipShape(ThemeVariant.Metro)
    else feedChipShape(variant)

  Surface(
    shape = outerShape,
    color = colors.surfaceContainer,
    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
  ) {
    Row(
      modifier = Modifier.padding(3.dp),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FeedLayoutMode.entries.forEach { mode ->
        val selected = mode == layoutMode
        Box(
          modifier =
            Modifier.clip(innerShape)
              .background(if (selected) colors.primaryContainer else Color.Transparent)
              .clickable { onSelect(mode) }
              .padding(horizontal = 10.dp, vertical = 6.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text =
              when (mode) {
                FeedLayoutMode.List -> "List"
                FeedLayoutMode.Masonry -> "Masonry"
                FeedLayoutMode.Square -> "Square"
              },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun ArchivePillChip(
  label: String,
  selected: Boolean,
  shape: Shape,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  leadingIcon: (@Composable () -> Unit)? = null,
) {
  val colors = AppTheme.colorScheme
  Surface(
    modifier = modifier.clip(shape).clickable(onClick = onClick),
    shape = shape,
    color = if (selected) colors.primaryContainer else colors.surfaceContainer,
    contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
    border =
      BorderStroke(
        width = 1.dp,
        color = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.65f),
      ),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      leadingIcon?.invoke()
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
      )
    }
  }
}
