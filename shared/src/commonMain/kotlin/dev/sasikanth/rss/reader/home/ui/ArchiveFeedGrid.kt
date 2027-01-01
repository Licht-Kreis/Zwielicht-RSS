// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.home.ui

import dev.sasikanth.rss.reader.data.repository.FeedLayoutMode

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed as staggeredItemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.sasikanth.rss.reader.media.GalleryPages
import dev.sasikanth.rss.reader.media.LiveTile
import dev.sasikanth.rss.reader.media.LocalInlineAutoplay
import dev.sasikanth.rss.reader.media.LocalInlineAutoplayEnabled
import dev.sasikanth.rss.reader.media.MutedClip
import dev.sasikanth.rss.reader.media.formatMediaBadgeLabel
import dev.sasikanth.rss.reader.media.formatMediaCounts
import dev.sasikanth.rss.reader.media.rememberAttachments
import dev.sasikanth.rss.reader.media.rememberTile
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.size.Size
import dev.sasikanth.rss.reader.components.DesktopScrollbarContentEndPadding
import dev.sasikanth.rss.reader.components.image.AsyncImage
import dev.sasikanth.rss.reader.core.model.local.ResolvedPost
import dev.sasikanth.rss.reader.media.LocalVisuals
import dev.sasikanth.rss.reader.platform.LocalLinkHandler
import dev.sasikanth.rss.reader.platform.LocalVideoPlayer
import dev.sasikanth.rss.reader.reader.resolvePostListImageUrl
import dev.sasikanth.rss.reader.resources.icons.Bookmark
import dev.sasikanth.rss.reader.resources.icons.Bookmarked
import dev.sasikanth.rss.reader.resources.icons.Play
import dev.sasikanth.rss.reader.resources.icons.TwineIcons
import dev.sasikanth.rss.reader.resources.icons.Visibility
import dev.sasikanth.rss.reader.resources.icons.VisibilityOff
import dev.sasikanth.rss.reader.resources.icons.Website
import dev.sasikanth.rss.reader.ui.AppTheme
import dev.sasikanth.rss.reader.utils.LocalBlockImage
import dev.sasikanth.rss.reader.utils.PINNED_SOURCES_BOTTOM_BAR_HEIGHT
import dev.sasikanth.rss.reader.utils.formatRelativeTime
import kotlinx.coroutines.launch

/**
 * Staggered multi-column masonry layout for the main RSS feed, mirroring the Masonry gallery
 * mode on `https://licht-kreis.github.io/archive/`.
 */
@Composable
internal fun PostsMasonryGrid(
  posts: List<ResolvedPost>,
  paddingValues: PaddingValues,
  headerContent: @Composable () -> Unit,
  toolbarContent: @Composable () -> Unit,
  activeReaderPostId: String?,
  hasActiveFilters: Boolean,
  onClearFilters: () -> Unit,
  onPostClick: (ResolvedPost, Int) -> Unit,
  onPostBookmarkClick: (ResolvedPost) -> Unit,
  onToggleRead: (String, Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val bottomPadding =
    PINNED_SOURCES_BOTTOM_BAR_HEIGHT + 120.dp + paddingValues.calculateBottomPadding()

  // Key grid + state on explicit laneCount so Compose never reuses a wider lane cache
  // (fixes ArrayIndexOutOfBoundsException when dual-pane/resize drops 3 -> 2 columns).
  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val availableWidth = maxWidth - 24.dp - DesktopScrollbarContentEndPadding
    val laneCount = (availableWidth / 178.dp).toInt().coerceAtLeast(1)
    key(laneCount) {
      val gridState = rememberLazyStaggeredGridState()
      LazyVerticalStaggeredGrid(
        state = gridState,
        columns = StaggeredGridCells.Fixed(laneCount),
        modifier = Modifier.fillMaxSize(),
    contentPadding =
      PaddingValues(
        start = 12.dp,
        end = 12.dp + DesktopScrollbarContentEndPadding,
        top = 0.dp,
        bottom = bottomPadding,
      ),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalItemSpacing = 10.dp,
  ) {
    item(key = FEATURED_SECTION_KEY, span = StaggeredGridItemSpan.FullLine) {
      headerContent()
    }
    item(key = ARCHIVE_TOOLBAR_KEY, span = StaggeredGridItemSpan.FullLine) {
      toolbarContent()
    }

    if (posts.isEmpty() && hasActiveFilters) {
      item(key = ARCHIVE_EMPTY_FILTER_KEY, span = StaggeredGridItemSpan.FullLine) {
        ArchiveFilteredEmptyState(onClearFilters = onClearFilters)
      }
    } else {
      staggeredItemsIndexed(
        items = posts,
        key = { _, post -> "masonry_${post.id}" },
        contentType = { _, _ -> "archive_masonry_card" },
      ) { index, post ->
        MasonryPostCard(
          post = post,
          index = index,
          highlighted = post.id == activeReaderPostId,
          onClick = { onPostClick(post, index) },
          onBookmarkClick = { onPostBookmarkClick(post) },
          onToggleRead = { onToggleRead(post.id, !post.read) },
        )
      }
    }
      }
    }
  }
}

/**
 * Uniform square-media multi-column grid layout for the main RSS feed, mirroring the Square
 * gallery mode on `https://licht-kreis.github.io/archive/`.
 */
@Composable
internal fun PostsSquareGrid(
  posts: List<ResolvedPost>,
  paddingValues: PaddingValues,
  headerContent: @Composable () -> Unit,
  toolbarContent: @Composable () -> Unit,
  activeReaderPostId: String?,
  hasActiveFilters: Boolean,
  onClearFilters: () -> Unit,
  onPostClick: (ResolvedPost, Int) -> Unit,
  onPostBookmarkClick: (ResolvedPost) -> Unit,
  onToggleRead: (String, Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val bottomPadding =
    PINNED_SOURCES_BOTTOM_BAR_HEIGHT + 120.dp + paddingValues.calculateBottomPadding()

  LazyVerticalGrid(
    columns = GridCells.Adaptive(minSize = 156.dp),
    modifier = modifier.fillMaxSize(),
    contentPadding =
      PaddingValues(
        start = 12.dp,
        end = 12.dp + DesktopScrollbarContentEndPadding,
        top = 0.dp,
        bottom = bottomPadding,
      ),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item(key = FEATURED_SECTION_KEY, span = { GridItemSpan(maxLineSpan) }) {
      headerContent()
    }
    item(key = ARCHIVE_TOOLBAR_KEY, span = { GridItemSpan(maxLineSpan) }) {
      toolbarContent()
    }

    if (posts.isEmpty() && hasActiveFilters) {
      item(key = ARCHIVE_EMPTY_FILTER_KEY, span = { GridItemSpan(maxLineSpan) }) {
        ArchiveFilteredEmptyState(onClearFilters = onClearFilters)
      }
    } else {
      gridItemsIndexed(
        items = posts,
        key = { _, post -> "square_${post.id}" },
        contentType = { _, _ -> "archive_square_card" },
      ) { index, post ->
        SquarePostCard(
          post = post,
          index = index,
          highlighted = post.id == activeReaderPostId,
          onClick = { onPostClick(post, index) },
          onBookmarkClick = { onPostBookmarkClick(post) },
          onToggleRead = { onToggleRead(post.id, !post.read) },
        )
      }
    }
  }
}

@Composable
private fun MasonryPostCard(
  post: ResolvedPost,
  index: Int,
  highlighted: Boolean,
  onClick: () -> Unit,
  onBookmarkClick: () -> Unit,
  onToggleRead: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = AppTheme.colorScheme
  val variant = LocalVisuals.current.variant
  val shape = feedCardShape(variant)
  val blockImages = LocalBlockImage.current
  val haptics = LocalHapticFeedback.current
  val linkHandler = LocalLinkHandler.current
  val videoPlayer = LocalVideoPlayer.current
  val scope = rememberCoroutineScope()

  val imageUrl =
    remember(post.imageUrl, post.audioUrl, post.feedCoverArtUrl) { post.resolvePostListImageUrl() }
  val attachments = rememberAttachments(post)
  val firstVideo = remember(attachments) { attachments.firstOrNull { it.video } }
  val firstPhoto = remember(attachments) { attachments.firstOrNull { !it.video } }
  val mediaCountText = remember(attachments) { formatMediaCounts(attachments) }
  val mediaBadgeLabel = remember(attachments) { formatMediaBadgeLabel(attachments) }
  val showImage = !blockImages && (!imageUrl.isNullOrBlank() || firstVideo != null || firstPhoto != null)
  val channelHandle = remember(post.feedName, post.link, post.feedHomepageLink) { resolveChannelHandle(post.feedName, post.link, post.feedHomepageLink) }
  val isVideo =
    firstVideo != null ||
      remember(post.link, post.description, post.imageUrl) { post.hasVideoHint() }
  val isAudio = remember(post.audioUrl) { post.hasAudioMedia() }
  val snippet = remember(post.description) { truncateSnippet(post.description, maxChars = 140) }
  val ratio = remember(post.id) { masonryImageAspectRatio(post) }
  val relativeTime = "${post.date.formatRelativeTime()} · ${formatCompactDateTime(post.date)}"
  val cardAlpha = if (post.read) 0.72f else 1f
  val tile = rememberTile(post)
  var showLightbox by remember(post.id) { mutableStateOf(false) }
  val autoplayCoordinator = LocalInlineAutoplay.current
  val autoplayEnabled = LocalInlineAutoplayEnabled.current
  val shouldPlayInlineVideo =
    autoplayEnabled &&
      firstVideo != null &&
      autoplayCoordinator?.activePostId == post.id

  DisposableEffect(post.id, firstVideo?.url, autoplayEnabled) {
    onDispose {
      if (firstVideo != null) {
        autoplayCoordinator?.setVisible(post.id, firstVideo.url, false)
      }
    }
  }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .subtleCardEntrance(index = index)
        .then(
          if (autoplayEnabled && firstVideo != null && autoplayCoordinator != null) {
            Modifier.onVisibilityChanged(minFractionVisible = 0.55f) { visible ->
              autoplayCoordinator.setVisible(post.id, firstVideo.url, visible)
            }
          } else {
            Modifier
          }
        )
        .graphicsLayer { alpha = cardAlpha }
        .clip(shape),
    shape = shape,
    color = if (highlighted) colors.surfaceContainerHighest else colors.surfaceContainer,
    border =
      BorderStroke(
        width = if (highlighted) 1.5.dp else 1.dp,
        color =
          if (highlighted) colors.primary else colors.outlineVariant.copy(alpha = 0.55f),
      ),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      if (showImage) {
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .aspectRatio(ratio)
              .clickable {
                tile.open()
                if (attachments.isNotEmpty()) {
                  showLightbox = true
                } else {
                  onClick()
                }
              }
        ) {
          val previewUrl = imageUrl ?: firstVideo?.preview ?: firstPhoto?.url
          if (shouldPlayInlineVideo) {
            Box(modifier = Modifier.matchParentSize().background(Color.Black))
          }
          if (!previewUrl.isNullOrBlank()) {
            AsyncImage(
              url = previewUrl,
              contentDescription = post.title,
              modifier = Modifier.fillMaxSize(),
              contentScale = if (shouldPlayInlineVideo) ContentScale.Fit else ContentScale.Crop,
              size = Size(540, 720),
            )
          }
          if (!shouldPlayInlineVideo) {
            LiveTile(
              face = tile,
              imageSize = Size(540, 720),
              precomputedAttachments = attachments,
              modifier = Modifier.matchParentSize(),
            )
          } else {
            MutedClip(url = firstVideo.url, modifier = Modifier.matchParentSize())
          }
          val photoCount = remember(attachments) { attachments.count { !it.video } }
          val videoCount = remember(attachments) { attachments.count { it.video } }
          if (photoCount > 1 || videoCount > 0) {
            MediaCountBadge(
              photos = photoCount,
              videos = videoCount,
              modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            )
          }
          if (isVideo || isAudio) {
            MediaTypeBadge(
              label = if (isVideo) "Video" else "Audio",
              modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            )
          }
          if (!post.read) {
            UnreadDot(modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
          }
        }
      }

      Column(
        modifier =
          Modifier.fillMaxWidth()
            .clickable {
              tile.open()
              onClick()
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (!showImage && !post.read) {
              UnreadDot()
            }
            FeedCardIcon(
              iconUrl = post.feedIcon,
              feedName = post.feedName,
              sizeDp = 15,
            )
            Text(
              text = post.feedName.ifBlank { "RSS" },
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = colors.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
          }
          val metaLine = if (channelHandle != null) "$channelHandle · $relativeTime" else relativeTime
          Text(
            text = metaLine,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        if (post.title.isNotBlank()) {
          Text(
            text = post.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
          )
        }

        if (snippet.isNotBlank() && (!showImage || post.title.length < 70)) {
          Text(
            text = snippet,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = if (showImage) 3 else 5,
            overflow = TextOverflow.Ellipsis,
          )
        }

        if (mediaCountText.isNotEmpty()) {
          Text(
            text = mediaCountText,
            style = MaterialTheme.typography.labelSmall,
            color = colors.primary,
            maxLines = 1,
          )
        }

        CardQuickActionsRow(
          bookmarked = post.bookmarked,
          read = post.read,
          onBookmarkClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onBookmarkClick()
          },
          onToggleRead = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggleRead()
          },
          onOpenOriginal = { scope.launch { linkHandler.openLink(post.link) } },
        )
      }
    }
  }

  if (showLightbox && attachments.isNotEmpty()) {
    Dialog(
      onDismissRequest = { showLightbox = false },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      GalleryPages(
        media = attachments,
        initial = 0,
        select = {},
        close = { showLightbox = false },
        play = { video -> videoPlayer.play(video.src) },
      )
    }
  }
}

@Composable
private fun SquarePostCard(
  post: ResolvedPost,
  index: Int,
  highlighted: Boolean,
  onClick: () -> Unit,
  onBookmarkClick: () -> Unit,
  onToggleRead: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = AppTheme.colorScheme
  val variant = LocalVisuals.current.variant
  val shape = feedCardShape(variant)
  val blockImages = LocalBlockImage.current
  val haptics = LocalHapticFeedback.current
  val linkHandler = LocalLinkHandler.current
  val videoPlayer = LocalVideoPlayer.current
  val scope = rememberCoroutineScope()

  val imageUrl =
    remember(post.imageUrl, post.audioUrl, post.feedCoverArtUrl) { post.resolvePostListImageUrl() }
  val attachments = rememberAttachments(post)
  val firstVideo = remember(attachments) { attachments.firstOrNull { it.video } }
  val firstPhoto = remember(attachments) { attachments.firstOrNull { !it.video } }
  val mediaBadgeLabel = remember(attachments) { formatMediaBadgeLabel(attachments) }
  val showImage = !blockImages && (!imageUrl.isNullOrBlank() || firstVideo != null || firstPhoto != null)
  val channelHandle = remember(post.feedName, post.link, post.feedHomepageLink) { resolveChannelHandle(post.feedName, post.link, post.feedHomepageLink) }
  val isVideo =
    firstVideo != null ||
      remember(post.link, post.description, post.imageUrl) { post.hasVideoHint() }
  val isAudio = remember(post.audioUrl) { post.hasAudioMedia() }
  val relativeTime = "${post.date.formatRelativeTime()} · ${formatCompactDateTime(post.date)}"
  val cardAlpha = if (post.read) 0.72f else 1f
  val tile = rememberTile(post)
  var showLightbox by remember(post.id) { mutableStateOf(false) }
  val autoplayCoordinator = LocalInlineAutoplay.current
  val autoplayEnabled = LocalInlineAutoplayEnabled.current
  val shouldPlayInlineVideo =
    autoplayEnabled &&
      firstVideo != null &&
      autoplayCoordinator?.activePostId == post.id

  DisposableEffect(post.id, firstVideo?.url, autoplayEnabled) {
    onDispose {
      if (firstVideo != null) {
        autoplayCoordinator?.setVisible(post.id, firstVideo.url, false)
      }
    }
  }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .subtleCardEntrance(index = index)
        .then(
          if (autoplayEnabled && firstVideo != null && autoplayCoordinator != null) {
            Modifier.onVisibilityChanged(minFractionVisible = 0.55f) { visible ->
              autoplayCoordinator.setVisible(post.id, firstVideo.url, visible)
            }
          } else {
            Modifier
          }
        )
        .graphicsLayer { alpha = cardAlpha }
        .clip(shape),
    shape = shape,
    color = if (highlighted) colors.surfaceContainerHighest else colors.surfaceContainer,
    border =
      BorderStroke(
        width = if (highlighted) 1.5.dp else 1.dp,
        color =
          if (highlighted) colors.primary else colors.outlineVariant.copy(alpha = 0.55f),
      ),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .aspectRatio(1f)
            .clickable {
              tile.open()
              if (showImage && attachments.isNotEmpty()) {
                showLightbox = true
              } else {
                onClick()
              }
            }
      ) {
        if (showImage) {
          val previewUrl = imageUrl ?: firstVideo?.preview ?: firstPhoto?.url
          if (shouldPlayInlineVideo) {
            Box(modifier = Modifier.matchParentSize().background(Color.Black))
          }
          if (!previewUrl.isNullOrBlank()) {
            AsyncImage(
              url = previewUrl,
              contentDescription = post.title,
              modifier = Modifier.fillMaxSize(),
              contentScale = if (shouldPlayInlineVideo) ContentScale.Fit else ContentScale.Crop,
              size = Size(480, 480),
            )
          }
          if (!shouldPlayInlineVideo) {
            LiveTile(
              face = tile,
              imageSize = Size(480, 480),
              precomputedAttachments = attachments,
              modifier = Modifier.matchParentSize(),
            )
          } else {
            MutedClip(url = firstVideo.url, modifier = Modifier.matchParentSize())
          }
          Box(
            modifier =
              Modifier.fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    colors =
                      listOf(
                        Color.Black.copy(alpha = 0.10f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.78f),
                      )
                  )
                )
          )
          Column(
            modifier =
              Modifier.align(Alignment.BottomStart)
                .fillMaxWidth()
                .clickable {
                  tile.open()
                  onClick()
                }
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              FeedCardIcon(iconUrl = post.feedIcon, feedName = post.feedName, sizeDp = 14)
              Text(
                text = post.feedName.ifBlank { "RSS" },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Text(
              text = post.title,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = Color.White,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        } else {
          Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              FeedCardIcon(iconUrl = post.feedIcon, feedName = post.feedName, sizeDp = 15)
              Text(
                text = post.feedName.ifBlank { "RSS" },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Text(
              text = post.title.ifBlank { truncateSnippet(post.description, 80) },
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = colors.onSurface,
              maxLines = 4,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = if (channelHandle != null) "$channelHandle · $relativeTime" else relativeTime,
              style = MaterialTheme.typography.labelSmall,
              color = colors.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        if (!post.read) {
          UnreadDot(modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
        }
        val photoCount = remember(attachments) { attachments.count { !it.video } }
        val videoCount = remember(attachments) { attachments.count { it.video } }
        if (photoCount > 1 || videoCount > 0) {
          MediaCountBadge(
            photos = photoCount,
            videos = videoCount,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
          )
        } else if (isVideo || isAudio) {
          MediaTypeBadge(
            label = if (isVideo) "Video" else "Audio",
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
          )
        }
      }

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .clickable {
              tile.open()
              onClick()
            }
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = relativeTime,
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
          maxLines = 1,
          modifier = Modifier.weight(1f).padding(start = 6.dp),
        )
        CardQuickActionsRow(
          bookmarked = post.bookmarked,
          read = post.read,
          compact = true,
          onBookmarkClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onBookmarkClick()
          },
          onToggleRead = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggleRead()
          },
          onOpenOriginal = { scope.launch { linkHandler.openLink(post.link) } },
        )
      }
    }
  }

  if (showLightbox && attachments.isNotEmpty()) {
    Dialog(
      onDismissRequest = { showLightbox = false },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      GalleryPages(
        media = attachments,
        initial = 0,
        select = {},
        close = { showLightbox = false },
        play = { video -> videoPlayer.play(video.src) },
      )
    }
  }
}

@Composable
private fun CardQuickActionsRow(
  bookmarked: Boolean,
  read: Boolean,
  onBookmarkClick: () -> Unit,
  onToggleRead: () -> Unit,
  onOpenOriginal: () -> Unit,
  compact: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val colors = AppTheme.colorScheme
  val iconSize = if (compact) 16.dp else 17.dp
  val buttonSize = if (compact) 30.dp else 32.dp

  Row(
    modifier = modifier.let { if (compact) it else it.fillMaxWidth() },
    horizontalArrangement = if (compact) Arrangement.End else Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = onBookmarkClick, modifier = Modifier.size(buttonSize)) {
      Icon(
        imageVector = if (bookmarked) TwineIcons.Bookmarked else TwineIcons.Bookmark,
        contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark",
        tint = if (bookmarked) colors.primary else colors.onSurfaceVariant,
        modifier = Modifier.size(iconSize),
      )
    }
    IconButton(onClick = onToggleRead, modifier = Modifier.size(buttonSize)) {
      Icon(
        imageVector = if (read) TwineIcons.VisibilityOff else TwineIcons.Visibility,
        contentDescription = if (read) "Mark unread" else "Mark read",
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(iconSize),
      )
    }
    IconButton(onClick = onOpenOriginal, modifier = Modifier.size(buttonSize)) {
      Icon(
        imageVector = TwineIcons.Website,
        contentDescription = "Open original",
        tint = colors.onSurfaceVariant,
        modifier = Modifier.size(iconSize),
      )
    }
  }
}

@Composable
private fun UnreadDot(modifier: Modifier = Modifier) {
  Box(
    modifier =
      modifier
        .size(9.dp)
        .clip(CircleShape)
        .background(AppTheme.colorScheme.primary)
  )
}

@Composable
private fun MediaCountBadge(photos: Int, videos: Int, modifier: Modifier = Modifier) {
  Surface(
    modifier = modifier,
    shape = CircleShape,
    color = Color.Black.copy(alpha = 0.78f),
    contentColor = Color.White,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      if (photos > 0) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Canvas(modifier = Modifier.size(11.dp)) {
            val w = size.width
            val h = size.height
            drawRoundRect(
              color = Color.White,
              topLeft = Offset(0.5.dp.toPx(), 1.dp.toPx()),
              size = ComposeSize(w - 1.dp.toPx(), h - 2.dp.toPx()),
              cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
              style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
              color = Color.White,
              radius = 1.1.dp.toPx(),
              center = Offset(w * 0.32f, h * 0.38f),
            )
            val m = Path().apply {
              moveTo(w * 0.16f, h * 0.80f)
              lineTo(w * 0.48f, h * 0.48f)
              lineTo(w * 0.68f, h * 0.66f)
              lineTo(w * 0.84f, h * 0.50f)
              lineTo(w * 0.88f, h * 0.80f)
              close()
            }
            drawPath(m, color = Color.White)
          }
          Text(
            text = photos.toString(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
          )
        }
      }
      if (videos > 0) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Icon(
            imageVector = TwineIcons.Play,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(11.dp),
          )
          Text(
            text = videos.toString(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
          )
        }
      }
    }
  }
}

@Composable
private fun MediaTypeBadge(label: String, modifier: Modifier = Modifier) {
  Surface(
    modifier = modifier,
    shape = CircleShape,
    color = Color.Black.copy(alpha = 0.70f),
    contentColor = Color.White,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = TwineIcons.Play,
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(11.dp),
      )
      Spacer(Modifier.width(3.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
      )
    }
  }
}

@Composable
internal fun ArchiveFilteredEmptyState(
  onClearFilters: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = AppTheme.colorScheme
  Column(
    modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = "No matching transmissions",
      style = MaterialTheme.typography.titleMedium,
      color = colors.onSurface,
    )
    Text(
      text = "No loaded posts match the active archive filters.",
      style = MaterialTheme.typography.bodySmall,
      color = colors.onSurfaceVariant,
    )
    Spacer(Modifier.height(4.dp))
    TextButton(onClick = onClearFilters) {
      Text("Clear filters", color = colors.primary)
    }
  }
}

/**
 * Subtle fade + small upward slide entrance animation, intentionally capped at the first
 * [MAX_SUBTLE_ENTRANCE_CARDS] cards per Zwielicht-RSS UI preferences.
 */
private var archiveEntrancePlayed = false

@Composable
private fun Modifier.subtleCardEntrance(index: Int): Modifier {
  if (archiveEntrancePlayed || index >= MAX_SUBTLE_ENTRANCE_CARDS) return this
  val progress = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    progress.animateTo(
      targetValue = 1f,
      animationSpec = tween(durationMillis = 200, delayMillis = index * 22),
    )
    if (index == 0) {
      archiveEntrancePlayed = true
    }
  }
  return this.graphicsLayer {
    val p = progress.value
    if (p < 0.999f) {
      alpha = 0.35f + (0.65f * p)
      translationY = (1f - p) * 10f
    }
  }
}


@Composable
private fun FeedCardIcon(iconUrl: String, feedName: String, sizeDp: Int = 15) {
  val isMetro = LocalVisuals.current.variant == ThemeVariant.Metro
  val shape = if (isMetro) RoundedCornerShape(0.dp) else RoundedCornerShape(4.dp)
  if (iconUrl.isNotBlank() && !LocalBlockImage.current) {
    AsyncImage(
      url = iconUrl,
      contentDescription = feedName,
      modifier = Modifier.size(sizeDp.dp).clip(shape),
      contentScale = ContentScale.Crop,
      size = Size(64, 64),
    )
  } else {
    Box(
      modifier = Modifier.size(sizeDp.dp).clip(shape).background(AppTheme.colorScheme.primaryContainer),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = feedName.take(1).uppercase().ifBlank { "R" },
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = AppTheme.colorScheme.onPrimaryContainer,
        maxLines = 1,
      )
    }
  }
}


internal fun resolveChannelHandle(
  feedName: String,
  postLink: String? = null,
  feedHomepageLink: String? = null,
): String? {
  val xRegex = Regex("""(?:x\.com|twitter\.com|xitter\.cf)/([A-Za-z0-9_]{2,30})""", RegexOption.IGNORE_CASE)
  for (candidate in listOf(feedHomepageLink, postLink)) {
    val url = candidate?.trim().orEmpty()
    if (url.isNotEmpty()) {
      val match = xRegex.find(url)
      val handle = match?.groupValues?.getOrNull(1)
      if (!handle.isNullOrBlank() && handle.lowercase() !in setOf("i", "home", "intent", "search", "share")) {
        return "@$handle"
      }
    }
  }
  val name = feedName.trim().lowercase()
  return when {
    name.contains("neverness") || name == "nte" -> "@NTE_GL"
    name.contains("ananta") -> "@Ananta_EN"
    name.contains("silver palace") || name.contains("silverpalace") -> "@SilverPalace_EN"
    name.contains("myriasands") || name.contains("myria sands") -> "@MyriaSands"
    name.contains("miresi") -> "@MIRESI_EN"
    name.contains("burnnorblaze") || name.contains("burn nor blaze") || name.contains("burn nor") -> "@BurnNorBlaze"
    name.contains("rewinding cadence") || name.contains("recadence") -> "@ReCadence"
    else -> null
  }
}
