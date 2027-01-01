// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import dev.sasikanth.rss.reader.core.model.local.ResolvedPost

internal val LocalBrowsePosts =
  staticCompositionLocalOf<() -> List<ResolvedPost>> { { emptyList() } }
internal expect val archiveRenderer: Boolean

@Composable internal expect fun ArchiveSurface(metro: Boolean, motion: Boolean, modifier: Modifier)

@Composable internal expect fun MediaTools(post: ResolvedPost?, media: List<Attachment>, index: Int)

@Composable internal expect fun MutedClip(url: String, modifier: Modifier)

@Composable
internal expect fun InlineVideoPlayer(
  url: String,
  modifier: Modifier = Modifier,
  videoModifier: Modifier = Modifier,
  rotationDegrees: Float = 0f,
  controlsVisible: Boolean = true,
  onFallback: () -> Unit = {},
)
