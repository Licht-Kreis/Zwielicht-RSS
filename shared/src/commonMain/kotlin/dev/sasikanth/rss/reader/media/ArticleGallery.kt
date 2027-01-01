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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.input.pointer.pointerInput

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
import io.ktor.client.HttpClient
import io.ktor.client.request.head
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.contentType
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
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
  var resetNonce by remember(pager.settledPage) { mutableIntStateOf(0) }
  var feedback by remember { mutableStateOf<String?>(null) }
  var fallbackVideoUrls by remember { mutableStateOf(setOf<String>()) }
  var videoControlsVisible by remember { mutableStateOf(true) }
  LaunchedEffect(current) {
    videoControlsVisible = true
  }
  val favorites = remember { mutableStateMapOf<String, Boolean>() }
  val isFav = favorites[activeEntry.url] == true
  var fileMeta by remember(activeEntry.url) { mutableStateOf<MediaFileMeta?>(null) }
  LaunchedEffect(activeEntry.url) {
    fileMeta = fetchMediaFileMeta(activeEntry.url, activeEntry.video)
  }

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
  val scrimColor =
    if (isMetro) Color(0xFF001420).copy(alpha = 0.72f * openProgress.value)
    else Color(0xFF0E1422).copy(alpha = 0.62f * openProgress.value)
  val chromeColor =
    if (isMetro) Color(0xFF001B2B).copy(alpha = 0.78f)
    else Color(0xFF172033).copy(alpha = 0.66f)
  val chromeBorder =
    if (isMetro) Color(0xFF20D5FF).copy(alpha = 0.30f)
    else Color.White.copy(alpha = 0.14f)
  BoxWithConstraints(
    Modifier.fillMaxSize()
      .background(scrimColor)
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
    val side = maxWidth >= 900.dp && maxWidth > maxHeight * 1.4f
    val strip = if (media.size > 1) 68.dp else 0.dp
    val bottomChrome = strip + 52.dp
    HorizontalPager(
      state = pager,
      key = { "${it}_${media[it].url}" },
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
      DisposableEffect(page) { onDispose { zoomed.remove(page) } }
      var panX by remember(page) { mutableFloatStateOf(0f) }
      var panY by remember(page) { mutableFloatStateOf(0f) }
      val isPageZoomed = page == current && viewerZoom > 1.01f
      LaunchedEffect(isPageZoomed, resetNonce) {
        zoomed[page] = isPageZoomed
        if (!isPageZoomed) {
          panX = 0f
          panY = 0f
        }
      }
      LaunchedEffect(resetNonce) {
        if (page == current && resetNonce > 0) {
          panX = 0f
          panY = 0f
        }
      }
      val isPlayingInline =
        entry.video &&
          page == pager.settledPage &&
          !pager.isScrollInProgress &&
          entry.url !in fallbackVideoUrls
      val mediaTransformMod =
        Modifier.graphicsLayer {
          if (page == current) {
            scaleX = animZoom
            scaleY = animZoom
            rotationZ = animAngle
            translationX = panX
            translationY = panY
            if (isMetro) {
              cameraDistance = 16f * density
            }
          }
        }
      Box(
        modifier =
          Modifier.fillMaxSize()
            .pointerInput(page, current, isPlayingInline) {
              var lastTapUpTimeMs = 0L
              val doubleTapTimeoutMs = viewConfiguration.doubleTapTimeoutMillis
              val touchSlop = viewConfiguration.touchSlop
              awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val downPos = down.position
                val downTimeMs = down.uptimeMillis
                var totalMove = 0f
                var isMultiTouch = false
                var upTimeMs = downTimeMs
                do {
                  val event = awaitPointerEvent()
                  val pressedChanges = event.changes.filter { it.pressed }
                  val pressedCount = pressedChanges.size
                  if (page == current) {
                    if (pressedCount >= 2) {
                      isMultiTouch = true
                      val zoomChange = event.calculateZoom()
                      val panChange = event.calculatePan()
                      val nextZoom = (viewerZoom * zoomChange).coerceIn(0.5f, 4f)
                      viewerZoom = nextZoom
                      if (nextZoom > 1.01f) {
                        val maxX = size.width * (nextZoom - 1f) * 0.6f
                        val maxY = size.height * (nextZoom - 1f) * 0.6f
                        panX = (panX + panChange.x).coerceIn(-maxX, maxX)
                        panY = (panY + panChange.y).coerceIn(-maxY, maxY)
                      } else {
                        panX = 0f
                        panY = 0f
                      }
                      event.changes.forEach { if (it.pressed) it.consume() }
                    } else if (pressedCount == 1) {
                      val panChange = event.calculatePan()
                      totalMove += kotlin.math.hypot(panChange.x, panChange.y)
                      if (viewerZoom > 1.01f && totalMove > touchSlop * 0.5f) {
                        val maxX = size.width * (viewerZoom - 1f) * 0.6f
                        val maxY = size.height * (viewerZoom - 1f) * 0.6f
                        panX = (panX + panChange.x).coerceIn(-maxX, maxX)
                        panY = (panY + panChange.y).coerceIn(-maxY, maxY)
                        event.changes.forEach { if (it.pressed) it.consume() }
                      }
                    }
                  }
                  event.changes.firstOrNull()?.let { upTimeMs = it.uptimeMillis }
                } while (pressedCount > 0)

                if (
                  page == current &&
                    !isMultiTouch &&
                    totalMove <= touchSlop &&
                    (upTimeMs - downTimeMs) < 350L
                ) {
                  if (lastTapUpTimeMs > 0L && (upTimeMs - lastTapUpTimeMs) <= doubleTapTimeoutMs) {
                    lastTapUpTimeMs = 0L
                    val angleNorm = ((viewerAngle % 360f) + 360f) % 360f
                    val needsReset =
                      viewerZoom > 1.01f ||
                        viewerZoom < 0.99f ||
                        kotlin.math.abs(panX) > 2f ||
                        kotlin.math.abs(panY) > 2f ||
                        angleNorm > 0.5f
                    if (needsReset) {
                      viewerZoom = 1f
                      viewerAngle = 0f
                      panX = 0f
                      panY = 0f
                      resetNonce++
                      feedback = "Reset view"
                    } else {
                      viewerZoom = 2.5f
                      val maxX = size.width * (2.5f - 1f) * 0.5f
                      val maxY = size.height * (2.5f - 1f) * 0.5f
                      panX = ((size.width * 0.5f - downPos.x) * 1.2f).coerceIn(-maxX, maxX)
                      panY = ((size.height * 0.5f - downPos.y) * 1.2f).coerceIn(-maxY, maxY)
                    }
                  } else {
                    lastTapUpTimeMs = upTimeMs
                    if (isPlayingInline) {
                      videoControlsVisible = !videoControlsVisible
                    }
                  }
                } else if (totalMove > touchSlop || isMultiTouch) {
                  lastTapUpTimeMs = 0L
                }
              }
            },
        contentAlignment = Alignment.Center,
      ) {
        if (entry.video) {
          if (isPlayingInline) {
            Box(Modifier.fillMaxSize()) {
              entry.preview
                ?.takeIf { it.isNotBlank() }
                ?.let { posterUrl ->
                  AsyncImage(
                    url = posterUrl,
                    contentDescription = entry.alt.ifBlank { mediaLabel(entry, page, media.size) },
                    contentScale = ContentScale.Fit,
                    size = Size(2048, 2048),
                    modifier = Modifier.fillMaxSize().then(mediaTransformMod),
                  )
                }
              InlineVideoPlayer(
                url = entry.url,
                modifier = Modifier.fillMaxSize(),
                videoModifier = mediaTransformMod,
                rotationDegrees = animAngle,
                controlsVisible = videoControlsVisible,
                onFallback = {
                  fallbackVideoUrls = fallbackVideoUrls + entry.url
                  play(entry.asVideo())
                },
              )
            }
          } else {
            Box(Modifier.fillMaxSize().then(mediaTransformMod)) {
              Preview(entry, page, media.size, Modifier.fillMaxSize()) {
                fallbackVideoUrls = fallbackVideoUrls - entry.url
                videoControlsVisible = true
              }
            }
          }
        } else {
          AsyncImage(
            url = entry.url,
            contentDescription = entry.alt.ifBlank { mediaLabel(entry, page, media.size) },
            contentScale = ContentScale.Fit,
            size = Size(2048, 2048),
            modifier = Modifier.fillMaxSize().then(mediaTransformMod),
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
          .background(chromeColor)
          .border(width = 0.5.dp, color = chromeBorder)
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
              append("${current + 1} / ${media.size}")
              val typeLabel = fileMeta?.fileType ?: if (activeEntry.video) "VIDEO" else "IMAGE"
              append(" · $typeLabel")
              fileMeta?.formattedSize?.let { append(" · $it") }
              fileMeta?.resolution?.let { append(" · $it") }
              val angle = ((viewerAngle % 360f) + 360f) % 360f
              if (angle > 0.5f) append(" · ${angle.toInt()}°")
            },
          color = Color.White.copy(alpha = 0.75f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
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
      IconButton(onClick = { scope.launch { links.openExternalLink(activeEntry.url) } }) {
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
          .background(chromeColor)
          .border(width = 0.5.dp, color = chromeBorder)
          .padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      IconButton(
        enabled = current > 0,
        onClick = {
          val target = (pager.currentPage - 1).coerceIn(0, media.lastIndex)
          scope.launch { pager.scrollToPage(target) }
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
                resetNonce++
                feedback = "Reset view"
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
        enabled = current < media.lastIndex,
        onClick = {
          val target = (pager.currentPage + 1).coerceIn(0, media.lastIndex)
          scope.launch { pager.scrollToPage(target) }
        },
      ) {
        Icon(
          imageVector = TwineIcons.ArrowBack,
          contentDescription = "Next",
          tint = if (current < media.lastIndex) Color.White else Color.White.copy(alpha = 0.35f),
          modifier = Modifier.graphicsLayer { scaleX = -1f },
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
    itemsIndexed(media, key = { i, item -> "${i}_${item.url}" }) { i, entry ->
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
      modifier.fillMaxWidth().height(68.dp).background(
        if (LocalVisuals.current.variant == ThemeVariant.Metro) Color(0xFF001B2B).copy(alpha = 0.74f)
        else Color(0xFF172033).copy(alpha = 0.60f)
      ),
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


private data class MediaFileMeta(
  val fileType: String,
  val formattedSize: String? = null,
  val resolution: String? = null,
)

private fun guessExtensionFromUrl(url: String, isVideo: Boolean): String {
  val clean = url.substringBefore('?').substringBefore('#')
  val ext = clean.substringAfterLast('.', "").uppercase()
  return when (ext) {
    "JPG", "JPEG", "PNG", "WEBP", "GIF", "AVIF", "BMP", "SVG", "MP4", "WEBM", "MOV", "M3U8" -> ext
    else -> if (isVideo) "VIDEO" else "IMAGE"
  }
}

private fun formatFileBytes(bytes: Long): String {
  if (bytes < 1024L) return "$bytes B"
  val kb = bytes / 1024.0
  if (kb < 1024.0) return "${((kb * 10).toInt() / 10.0)} KB"
  val mb = kb / 1024.0
  return "${((mb * 10).toInt() / 10.0)} MB"
}

private suspend fun fetchMediaFileMeta(url: String, isVideo: Boolean): MediaFileMeta =
  withContext(Dispatchers.Default) {
    val fallbackType = guessExtensionFromUrl(url, isVideo)
    val client = HttpClient()
    try {
      val response = client.head(url)
      val cType = response.contentType()?.contentSubtype?.uppercase()
      val sizeBytes = response.contentLength()
        ?: response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
      val resolvedType =
        when {
          !cType.isNullOrBlank() && cType != "OCTET-STREAM" -> cType.replace("JPEG", "JPG")
          else -> fallbackType
        }
      MediaFileMeta(
        fileType = resolvedType,
        formattedSize = sizeBytes?.takeIf { it > 0L }?.let { formatFileBytes(it) },
      )
    } catch (_: Exception) {
      MediaFileMeta(fileType = fallbackType)
    } finally {
      client.close()
    }
  }
