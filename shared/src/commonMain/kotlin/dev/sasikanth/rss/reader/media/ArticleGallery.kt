// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import dev.sasikanth.rss.reader.platform.LocalLinkHandler
import dev.sasikanth.rss.reader.resources.icons.ArrowDown
import dev.sasikanth.rss.reader.resources.icons.Bookmark
import dev.sasikanth.rss.reader.resources.icons.Bookmarked
import dev.sasikanth.rss.reader.resources.icons.Close
import dev.sasikanth.rss.reader.resources.icons.CopyLink
import dev.sasikanth.rss.reader.resources.icons.Refresh
import dev.sasikanth.rss.reader.resources.icons.Website
import dev.sasikanth.rss.reader.utils.toClipEntry
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.size.Size
import dev.sasikanth.rss.reader.components.image.AsyncImage
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import dev.sasikanth.rss.reader.markdown.MarkdownVideo
import dev.sasikanth.rss.reader.reader.ui.ImageViewerScreen
import dev.sasikanth.rss.reader.resources.icons.ArrowBack
import dev.sasikanth.rss.reader.resources.icons.ExpandContent
import dev.sasikanth.rss.reader.resources.icons.Play
import dev.sasikanth.rss.reader.resources.icons.TwineIcons
import dev.sasikanth.rss.reader.ui.AppTheme
import dev.sasikanth.rss.reader.ui.LocalPostSharedTransitionState
import dev.sasikanth.rss.reader.ui.LocalSharedTransitionScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import twine.shared.generated.resources.*

@Composable
internal fun ArticleGallery(
  post: dev.sasikanth.rss.reader.core.model.local.ResolvedPost,
  media: List<Attachment>,
  play: (MarkdownVideo) -> Unit,
  modifier: Modifier = Modifier,
) {
  val postId = post.id
  val library = LocalLibrary.current
  val face = remember(postId) { library?.openedFace?.takeIf { it.first == postId } }
  LaunchedEffect(face) {
    if (face != null && library?.openedFace == face) library.openedFace = null
  }
  var selectedUrl by
    rememberSaveable(postId) {
      mutableStateOf(
        media.firstOrNull { face != null && it.preview == face.second }?.url ?: media.first().url
      )
    }
  var full by rememberSaveable(postId) { mutableStateOf(false) }
  val index = media.indexOfFirst { it.url == selectedUrl }.coerceAtLeast(0)
  val current = media[index]
  Column(
    modifier.padding(horizontal = 16.dp).fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(Modifier.fillMaxWidth().heightIn(max = 380.dp).aspectRatio(1.35f).clip(galleryShape())) {
      Preview(current, index, media.size, Modifier.fillMaxSize()) {
        if (current.video) play(current.asVideo()) else full = true
      }
      if (media.size > 1 && current.video)
        IconButton(
          onClick = { full = true },
          modifier =
            Modifier.align(Alignment.TopEnd)
              .padding(6.dp)
              .background(Color.Black.copy(.64f), CircleShape),
        ) {
          Icon(TwineIcons.ExpandContent, stringResource(Res.string.galleryOpen), tint = Color.White)
        }
    }
    if (media.size > 1) {
      Spacer(Modifier.height(8.dp))
      Filmstrip(media, index, side = false) { selectedUrl = media[it].url }
    }
    MediaTools(post, media, index)
    Spacer(Modifier.height(12.dp))
  }
  if (full) {
    Dialog(
      onDismissRequest = { full = false },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      CompositionLocalProvider(
        LocalSharedTransitionScope provides null,
        LocalPostSharedTransitionState provides null,
      ) {
        GalleryPages(media, index, { selectedUrl = media[it].url }, { full = false }, play)
      }
    }
  }
}

@Composable
internal fun GalleryPages(
  media: List<Attachment>,
  initial: Int,
  select: (Int) -> Unit,
  close: () -> Unit,
  play: (MarkdownVideo) -> Unit,
  autoplay: Boolean = false,
  onZoom: (Boolean) -> Unit = {},
) {
  val pager = rememberPagerState(initialPage = initial) { media.size }
  val scope = rememberCoroutineScope()
  val clipboard = LocalClipboard.current
  val links = LocalLinkHandler.current
  val current = pager.currentPage.coerceIn(media.indices)
  val activeEntry = media[current]
  val zoomed = remember { mutableStateMapOf<Int, Boolean>() }
  var viewerZoom by remember(pager.settledPage) { mutableFloatStateOf(1f) }
  var viewerAngle by remember(pager.settledPage) { mutableFloatStateOf(0f) }
  var feedback by remember { mutableStateOf<String?>(null) }
  val favorites = remember { mutableStateMapOf<String, Boolean>() }
  val isFav = favorites[activeEntry.url] == true

  LaunchedEffect(feedback) {
    if (feedback != null) {
      delay(2200)
      feedback = null
    }
  }

  val isMetro = LocalVisuals.current.variant == ThemeVariant.Metro
  val openProgress = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    openProgress.animateTo(
      targetValue = 1f,
      animationSpec =
        if (isMetro) tween(durationMillis = 265, easing = CubicBezierEasing(0.13f, 0.76f, 0.19f, 1f))
        else tween(durationMillis = 360, easing = CubicBezierEasing(0.13f, 0.76f, 0.19f, 1f)),
    )
  }
  val animZoom by
    animateFloatAsState(
      targetValue = viewerZoom,
      animationSpec =
        if (isMetro) tween(durationMillis = 210, easing = CubicBezierEasing(0.13f, 0.76f, 0.19f, 1f))
        else spring(dampingRatio = 0.78f, stiffness = 360f),
      label = "lightboxZoom",
    )
  val animAngle by
    animateFloatAsState(
      targetValue = viewerAngle,
      animationSpec =
        if (isMetro) tween(durationMillis = 220, easing = CubicBezierEasing(0.13f, 0.76f, 0.19f, 1f))
        else spring(dampingRatio = 0.80f, stiffness = 320f),
      label = "lightboxAngle",
    )

  val isTransformed = viewerZoom > 1.01f || viewerAngle % 360f != 0f
  LaunchedEffect(current, zoomed[current], isTransformed) {
    onZoom(zoomed[current] == true || isTransformed)
  }
  val currentSelect by rememberUpdatedState(select)
  LaunchedEffect(pager.settledPage) { currentSelect(pager.settledPage.coerceIn(media.indices)) }
  BoxWithConstraints(
    Modifier.fillMaxSize()
      .background(Color.Black.copy(alpha = openProgress.value))
      .graphicsLayer {
        val p = openProgress.value
        alpha = p
        if (isMetro) {
          cameraDistance = 14f * density
          rotationY = (1f - p) * -14f
          scaleX = 0.92f + 0.08f * p
          scaleY = 0.92f + 0.08f * p
        } else {
          val lift = (1f - p) * 28f * density
          translationY = lift
          scaleX = 0.88f + 0.12f * p
          scaleY = 0.88f + 0.12f * p
        }
      }
      .safeDrawingPadding()
  ) {
    val side = useSideStrip(maxWidth.value, maxHeight.value)
    val strip = if (media.size > 1) 76.dp else 0.dp
    val bottomChrome = strip + 56.dp
    HorizontalPager(
      state = pager,
      key = { media[it].url },
      beyondViewportPageCount = 1,
      flingBehavior =
        PagerDefaults.flingBehavior(
          state = pager,
          pagerSnapDistance = PagerSnapDistance.atMost(1),
        ),
      userScrollEnabled = zoomed[current] != true && viewerZoom <= 1.01f,
      modifier =
        Modifier.fillMaxSize()
          .padding(
            top = 56.dp,
            end = if (side) strip else 0.dp,
            bottom = if (side) 56.dp else bottomChrome,
          ),
    ) { page ->
      val entry = media[page]
      val transformMod =
        if (page == current) {
          Modifier.graphicsLayer {
            scaleX = animZoom
            scaleY = animZoom
            rotationZ = animAngle
            if (isMetro) {
              cameraDistance = 16f * density
            }
          }
        } else {
          Modifier
        }
      if (entry.video) {
        Box(Modifier.fillMaxSize().then(transformMod)) {
          Preview(entry, page, media.size, Modifier.fillMaxSize()) { play(entry.asVideo()) }
          if (autoplay && page == pager.settledPage && !pager.isScrollInProgress) {
            MutedClip(entry.url, Modifier.fillMaxSize().clickable { play(entry.asVideo()) })
          }
        }
      } else {
        DisposableEffect(page) { onDispose { zoomed.remove(page) } }
        Box(Modifier.fillMaxSize().then(transformMod)) {
          ImageViewerScreen(
            imageUrl = entry.url,
            onBack = close,
            onZoomChange = { zoomed[page] = it },
            imageDescription = entry.alt.ifBlank { mediaLabel(entry, page, media.size) },
          )
        }
      }
    }

    // Top Lightbox Toolbar (viewer.js parity: counter, info, copy URL, open original, close)
    Row(
      modifier =
        Modifier.align(Alignment.TopCenter)
          .fillMaxWidth()
          .padding(end = if (side) strip else 0.dp)
          .background(Color.Black.copy(alpha = 0.72f))
          .padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      IconButton(onClick = close) {
        Icon(TwineIcons.ArrowBack, stringResource(Res.string.buttonGoBack), tint = Color.White)
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = activeEntry.alt.ifBlank { mediaLabel(activeEntry, current, media.size) },
          color = Color.White,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            buildString {
              append("${current + 1} / ${media.size} · ${if (activeEntry.video) "Video" else "Image"}")
              val angle = ((viewerAngle % 360f) + 360f) % 360f
              if (angle > 0.5f) append(" · ${angle.toInt()}°")
            },
          color = Color.White.copy(alpha = 0.75f),
          maxLines = 1,
        )
      }
      IconButton(
        onClick = {
          val next = !isFav
          if (next) favorites[activeEntry.url] = true else favorites.remove(activeEntry.url)
          feedback = if (next) "Saved to media favorites" else "Removed from media favorites"
        }
      ) {
        Icon(
          imageVector = if (isFav) TwineIcons.Bookmarked else TwineIcons.Bookmark,
          contentDescription = if (isFav) "Remove favorite" else "Favorite media",
          tint = if (isFav) Color(0xFFFFD68D) else Color.White,
        )
      }
      IconButton(
        onClick = {
          scope.launch {
            clipboard.setClipEntry(activeEntry.url.toClipEntry())
            feedback = "Media link copied"
          }
        }
      ) {
        Icon(TwineIcons.CopyLink, "Copy link", tint = Color.White)
      }
      IconButton(onClick = { scope.launch { links.openLink(activeEntry.url) } }) {
        Icon(TwineIcons.Website, "Open original", tint = Color.White)
      }
    }

    // Inline feedback toast (viewer.js #light-feedback parity)
    feedback?.let { message ->
      Text(
        text = message,
        color = Color.White,
        modifier =
          Modifier.align(Alignment.TopCenter)
            .padding(top = 64.dp, end = if (side) strip else 0.dp)
            .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(999.dp))
            .padding(horizontal = 14.dp, vertical = 7.dp),
      )
    }

    // Bottom Lightbox Controls (viewer.js parity: Prev / - / Zoom% Reset / + / Rotate / Next)
    Row(
      modifier =
        Modifier.align(Alignment.BottomCenter)
          .fillMaxWidth()
          .padding(
            end = if (side) strip else 0.dp,
            bottom = if (side) 0.dp else strip,
          )
          .background(Color.Black.copy(alpha = 0.72f))
          .padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      IconButton(
        enabled = current > 0 && !pager.isScrollInProgress,
        onClick = {
          val target = (pager.settledPage - 1).coerceIn(0, media.lastIndex)
          scope.launch { pager.animateScrollToPage(target) }
        },
      ) {
        Icon(
          TwineIcons.ArrowBack,
          "Previous",
          tint = if (current > 0) Color.White else Color.White.copy(alpha = 0.35f),
        )
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = "−",
          color = if (viewerZoom > 0.5f) Color.White else Color.White.copy(alpha = 0.35f),
          fontWeight = FontWeight.Bold,
          modifier =
            Modifier.clip(CircleShape)
              .clickable(enabled = viewerZoom > 0.5f) {
                viewerZoom = (viewerZoom - 0.5f).coerceAtLeast(0.5f)
              }
              .padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Text(
          text = "${(viewerZoom * 100f).toInt()}%",
          color = Color.White,
          fontWeight = FontWeight.SemiBold,
          modifier =
            Modifier.clip(RoundedCornerShape(999.dp))
              .background(Color.White.copy(alpha = 0.14f))
              .clickable {
                viewerZoom = 1f
                viewerAngle = 0f
              }
              .padding(horizontal = 10.dp, vertical = 5.dp),
        )
        Text(
          text = "+",
          color = if (viewerZoom < 4f) Color.White else Color.White.copy(alpha = 0.35f),
          fontWeight = FontWeight.Bold,
          modifier =
            Modifier.clip(CircleShape)
              .clickable(enabled = viewerZoom < 4f) {
                viewerZoom = (viewerZoom + 0.5f).coerceAtMost(4f)
              }
              .padding(horizontal = 12.dp, vertical = 6.dp),
        )
        IconButton(onClick = { viewerAngle = (viewerAngle + 90f) % 360f }) {
          Icon(TwineIcons.Refresh, "Rotate 90°", tint = Color.White)
        }
      }
      IconButton(
        enabled = current < media.lastIndex && !pager.isScrollInProgress,
        onClick = {
          val target = (pager.settledPage + 1).coerceIn(0, media.lastIndex)
          scope.launch { pager.animateScrollToPage(target) }
        },
      ) {
        Icon(
          TwineIcons.ExpandContent,
          "Next",
          tint = if (current < media.lastIndex) Color.White else Color.White.copy(alpha = 0.35f),
        )
      }
    }

    if (media.size > 1)
      Filmstrip(
        media,
        current,
        side,
        Modifier.align(if (side) Alignment.CenterEnd else Alignment.BottomCenter),
      ) {
        scope.launch { pager.scrollToPage(it) }
      }
  }
}

@Composable
private fun Preview(
  entry: Attachment,
  index: Int,
  count: Int,
  modifier: Modifier = Modifier,
  open: () -> Unit,
) {
  val preview = entry.preview
  var loading by remember(preview) { mutableStateOf(preview != null) }
  var failed by remember(preview) { mutableStateOf(false) }
  val action = stringResource(if (entry.video) Res.string.galleryWatch else Res.string.galleryOpen)
  Box(
    modifier.background(Color(0xff10131a)).clickable(onClickLabel = action, onClick = open),
    contentAlignment = Alignment.Center,
  ) {
    if (preview != null) {
      AsyncImage(
        url = preview,
        contentDescription = entry.alt.ifBlank { mediaLabel(entry, index, count) },
        modifier = Modifier.fillMaxSize(),
        size = Size(1440, 1440),
        contentScale = ContentScale.Fit,
        onSuccess = {
          loading = false
          failed = false
        },
        onError = {
          loading = false
          failed = true
        },
      )
    }
    if (loading) CircularProgressIndicator(modifier = Modifier.size(28.dp), color = Color.White)
    else if (entry.video) PlayIcon(Modifier.size(60.dp))
    else if (failed) Text(stringResource(Res.string.galleryFailure), color = Color.White)
    if (count > 1)
      Text(
        text = "${index+1} / $count",
        color = Color.White,
        modifier =
          Modifier.align(Alignment.BottomEnd)
            .padding(10.dp)
            .background(Color.Black.copy(.72f), galleryShape())
            .padding(horizontal = 10.dp, vertical = 5.dp),
      )
  }
}

@Composable
private fun Filmstrip(
  media: List<Attachment>,
  current: Int,
  side: Boolean,
  modifier: Modifier = Modifier,
  select: (Int) -> Unit,
) {
  val state = rememberLazyListState()
  LaunchedEffect(current, side) {
    if (
      state.layoutInfo.visibleItemsInfo.none {
        it.index == current &&
          it.offset >= 0 &&
          it.offset + it.size <= state.layoutInfo.viewportEndOffset
      }
    )
      state.scrollToItem(current)
  }
  val shape = galleryShape()
  val cells: LazyListScope.() -> Unit = {
    itemsIndexed(media, key = { _, item -> item.url }) { i, entry ->
      val active = i == current
      val label = mediaLabel(entry, i, media.size)
      Box(
        Modifier.size(60.dp)
          .clip(shape)
          .background(Color(0xff1b202a))
          .border(
            if (active) 3.dp else 1.dp,
            if (active) AppTheme.colorScheme.primary else Color.Gray.copy(.45f),
            shape,
          )
          .clickable(role = Role.Button) { select(i) }
          .semantics {
            selected = active
            contentDescription = label
          }
          .padding(if (active) 5.dp else 1.dp),
        contentAlignment = Alignment.Center,
      ) {
        entry.preview?.let {
          AsyncImage(
            url = it,
            contentDescription = null,
            modifier = Modifier.fillMaxSize().clip(shape),
            size = Size(160, 160),
            contentScale = ContentScale.Crop,
          )
        }
        if (entry.video) PlayIcon(Modifier.size(30.dp))
      }
    }
  }
  if (side)
    LazyColumn(
      modifier.width(76.dp).fillMaxHeight(),
      state = state,
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
      content = cells,
    )
  else
    LazyRow(
      modifier.fillMaxWidth().height(72.dp),
      state = state,
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
      content = cells,
    )
}

@Composable
private fun PlayIcon(modifier: Modifier = Modifier) {
  Icon(
    TwineIcons.Play,
    stringResource(Res.string.galleryWatch),
    tint = Color.White,
    modifier = modifier.background(Color.Black.copy(.65f), CircleShape).padding(6.dp),
  )
}

@Composable
private fun galleryShape() =
  RoundedCornerShape(if (LocalVisuals.current.variant == ThemeVariant.Metro) 0.dp else 12.dp)

@Composable
private fun mediaLabel(item: Attachment, index: Int, count: Int) =
  stringResource(
    if (item.video) Res.string.galleryClip else Res.string.galleryPhoto,
    index + 1,
    count,
  )

private fun Attachment.asVideo() = MarkdownVideo(src = url, poster = poster, isDirect = true)
