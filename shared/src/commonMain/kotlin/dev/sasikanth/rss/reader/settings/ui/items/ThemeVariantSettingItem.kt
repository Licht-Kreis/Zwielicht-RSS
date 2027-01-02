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

package dev.sasikanth.rss.reader.settings.ui.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.sasikanth.rss.reader.components.HorizontalScrollbar
import dev.sasikanth.rss.reader.components.ThemeVariantIconButton
import dev.sasikanth.rss.reader.components.rememberScrollbarHoverState
import dev.sasikanth.rss.reader.components.trackScrollbarHover
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import dev.sasikanth.rss.reader.ui.AppTheme
import dev.sasikanth.rss.reader.ui.availableThemeVariants
import dev.sasikanth.rss.reader.ui.isAdaptiveSource
import dev.sasikanth.rss.reader.ui.isArchiveCustomMotion
import dev.sasikanth.rss.reader.ui.themeVariantListIndex
import dev.sasikanth.rss.reader.utils.rememberSelectionListState
import dev.sasikanth.rss.reader.utils.scrollOnMouseWheel

@Composable
internal fun ThemeVariantSettingItem(
  selectedThemeVariant: ThemeVariant,
  useDarkTheme: Boolean,
  onThemeVariantChange: (ThemeVariant) -> Unit,
  modifier: Modifier = Modifier,
  availableVariants: List<ThemeVariant> = remember { availableThemeVariants() },
) {
  val archiveVariants =
    remember(availableVariants) { availableVariants.filter { it.isArchiveCustomMotion } }
  val adaptiveVariants =
    remember(availableVariants) {
      availableVariants.filter { it.isAdaptiveSource() && !it.isArchiveCustomMotion }
    }
  val standardVariants =
    remember(availableVariants) {
      availableVariants.filter { !it.isAdaptiveSource() && !it.isArchiveCustomMotion }
    }
  val orderedVariants =
    remember(archiveVariants, adaptiveVariants, standardVariants) {
      archiveVariants + adaptiveVariants + standardVariants
    }
  val selectedIndex = themeVariantListIndex(orderedVariants, selectedThemeVariant)
  val themeVariantListState = rememberSelectionListState(selectedIndex)

  val scrollbarHoverState = rememberScrollbarHoverState()
  Column(
    modifier =
      modifier.fillMaxWidth().padding(vertical = 16.dp).trackScrollbarHover(scrollbarHoverState)
  ) {
    if (archiveVariants.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Archive · Custom motion",
          style = MaterialTheme.typography.labelMedium,
          color = AppTheme.colorScheme.primary,
        )
        Text(
          text = "Standard themes →",
          style = MaterialTheme.typography.labelSmall,
          color = AppTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    LazyRow(
      state = themeVariantListState,
      modifier = Modifier.fillMaxWidth().scrollOnMouseWheel(themeVariantListState),
      contentPadding = PaddingValues(horizontal = 24.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.Top,
    ) {
      items(
        items = archiveVariants,
        key = { it.name },
        contentType = { "theme-variant-archive" },
      ) { themeVariant ->
        ThemeVariantIconButton(
          themeVariant = themeVariant,
          selected = themeVariant == selectedThemeVariant,
          useDarkTheme = useDarkTheme,
          showLabel = true,
          onClick =
            remember(themeVariant, onThemeVariantChange) { { onThemeVariantChange(themeVariant) } },
        )
      }

      if (
        archiveVariants.isNotEmpty() &&
          (adaptiveVariants.isNotEmpty() || standardVariants.isNotEmpty())
      ) {
        item(key = "theme-variant-archive-divider", contentType = "theme-variant-divider") {
          Box(modifier = Modifier.height(96.dp), contentAlignment = Alignment.Center) {
            VerticalDivider(
              modifier = Modifier.height(64.dp),
              thickness = 2.dp,
              color = AppTheme.colorScheme.primary.copy(alpha = 0.45f),
            )
          }
        }
      }

      items(items = adaptiveVariants, key = { it.name }, contentType = { "theme-variant" }) {
        themeVariant ->
        ThemeVariantIconButton(
          themeVariant = themeVariant,
          selected = themeVariant == selectedThemeVariant,
          useDarkTheme = useDarkTheme,
          showLabel = true,
          onClick =
            remember(themeVariant, onThemeVariantChange) { { onThemeVariantChange(themeVariant) } },
        )
      }

      if (adaptiveVariants.isNotEmpty() && standardVariants.isNotEmpty()) {
        item(key = "theme-variant-divider", contentType = "theme-variant-divider") {
          Box(modifier = Modifier.height(96.dp), contentAlignment = Alignment.Center) {
            VerticalDivider(
              modifier = Modifier.height(56.dp),
              thickness = 1.dp,
              color = AppTheme.colorScheme.outlineVariant,
            )
          }
        }
      }

      items(items = standardVariants, key = { it.name }, contentType = { "theme-variant" }) {
        themeVariant ->
        ThemeVariantIconButton(
          themeVariant = themeVariant,
          selected = themeVariant == selectedThemeVariant,
          useDarkTheme = useDarkTheme,
          showLabel = true,
          onClick =
            remember(themeVariant, onThemeVariantChange) { { onThemeVariantChange(themeVariant) } },
        )
      }
    }

    HorizontalScrollbar(
      listState = themeVariantListState,
      hoverState = scrollbarHoverState,
      modifier = Modifier.fillMaxWidth().padding(start = 24.dp, top = 8.dp, end = 24.dp),
    )
  }
}
