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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.sasikanth.rss.reader.components.InverseButton
import dev.sasikanth.rss.reader.components.TranslucentButton
import dev.sasikanth.rss.reader.data.opml.OpmlResult
import dev.sasikanth.rss.reader.ui.AppTheme
import org.jetbrains.compose.resources.stringResource
import twine.shared.generated.resources.Res
import twine.shared.generated.resources.settingsHeaderOpml
import twine.shared.generated.resources.settingsOpmlCancel
import twine.shared.generated.resources.settingsOpmlExport
import twine.shared.generated.resources.settingsOpmlExporting
import twine.shared.generated.resources.settingsOpmlImport
import twine.shared.generated.resources.settingsOpmlImporting

@Composable
internal fun OPMLSettingItem(
  opmlResult: OpmlResult?,
  onImportClick: () -> Unit,
  onExportClick: () -> Unit,
  onCancelClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.padding(vertical = 16.dp).padding(start = 16.dp, end = 24.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
      text = stringResource(Res.string.settingsHeaderOpml),
      style = MaterialTheme.typography.titleMedium,
      color = AppTheme.colorScheme.onSurface,
    )

    when (opmlResult) {
      is OpmlResult.InProgress.Importing,
      is OpmlResult.InProgress.Exporting -> {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          val string =
            when (opmlResult) {
              is OpmlResult.InProgress.Importing -> {
                stringResource(Res.string.settingsOpmlImporting, opmlResult.progress)
              }

              is OpmlResult.InProgress.Exporting -> {
                stringResource(Res.string.settingsOpmlExporting, opmlResult.progress)
              }
            }

          TranslucentButton(
            text = string,
            onClick = {
              // no-op
            },
          )

          InverseButton(
            text = stringResource(Res.string.settingsOpmlCancel),
            onClick = onCancelClick,
          )
        }
      }

      // TODO: Handle error states
      OpmlResult.Idle,
      OpmlResult.Error.NoContentInOpmlFile,
      is OpmlResult.Error.UnknownFailure -> {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          TranslucentButton(
            text = stringResource(Res.string.settingsOpmlImport),
            onClick = onImportClick,
          )

          TranslucentButton(
            text = stringResource(Res.string.settingsOpmlExport),
            onClick = onExportClick,
          )
        }
      }

      null -> {
        Box(Modifier.requiredHeight(40.dp))
      }
    }
  }
}
