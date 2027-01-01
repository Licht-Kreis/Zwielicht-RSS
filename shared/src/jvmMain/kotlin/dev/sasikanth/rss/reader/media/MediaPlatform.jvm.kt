// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import dev.sasikanth.rss.reader.core.model.local.ResolvedPost

internal actual val archiveRenderer: Boolean = false

@Composable
internal actual fun ArchiveSurface(metro: Boolean, motion: Boolean, modifier: Modifier) {}

@Composable
internal actual fun MediaTools(post: ResolvedPost?, media: List<Attachment>, index: Int) {}

@Composable internal actual fun MutedClip(url: String, modifier: Modifier) {}

@Composable
internal actual fun InlineVideoPlayer(
  url: String,
  modifier: Modifier,
  videoModifier: Modifier,
  rotationDegrees: Float,
  controlsVisible: Boolean,
  onFallback: () -> Unit,
) {
  LaunchedEffect(url) { onFallback() }
}
