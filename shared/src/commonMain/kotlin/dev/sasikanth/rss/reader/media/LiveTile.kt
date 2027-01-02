// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.size.Size
import dev.sasikanth.rss.reader.components.image.AsyncImage
import dev.sasikanth.rss.reader.core.model.local.ResolvedPost
import dev.sasikanth.rss.reader.ui.AppTheme
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun rememberTile(post: ResolvedPost): TileFace {
  val library = LocalLibrary.current
  return remember(library, post.id, post.imageUrl, post.date) { TileFace(post, library) }
}

@Composable
internal fun LiveTile(
  face: TileFace,
  imageSize: Size,
  modifier: Modifier = Modifier,
  active: Boolean = true,
  precomputedAttachments: List<Attachment>? = null,
) {
  val options = LocalVisuals.current.options
  if (!options.tiles || face.post.imageUrl == null) return
  var visible by remember(face) { mutableStateOf(false) }
  Box(modifier.clipToBounds().onVisibilityChanged(minFractionVisible = .25f) { visible = it }) {
    if (!visible) return@Box
    val items = precomputedAttachments ?: rememberAttachments(face.post)
    val urls =
      remember(items, face) {
        (listOfNotNull(face.post.imageUrl) + items.mapNotNull { it.preview }).distinct()
      }
    if (urls.size < 2) return@Box
    key(face, urls, options.turnstile) {
      var current by remember { mutableIntStateOf(0) }
      var pending by remember { mutableIntStateOf(-1) }
      var loaded by remember { mutableStateOf<Boolean?>(null) }
      val progress = remember { Animatable(0f) }
      var direction by remember { mutableIntStateOf(-1) }
      DisposableEffect(face, urls) {
        face.visibleUrl = {
          val target = pending
          urls[if (target >= 0 && progress.value >= .5f) target else current]
        }
        onDispose { face.visibleUrl = null }
      }
      if (active)
        WhileMoving(urls to options.interval) {
          progress.snapTo(0f)
          var cursor = current
          try {
            while (true) {
              delay(options.interval * 1000L)
              cursor = (cursor + 1) % urls.size
              if (cursor == current) continue
              loaded = null
              pending = cursor
              val success =
                withTimeoutOrNull(12000L) { snapshotFlow { loaded }.first { it != null } }
              if (success == true) {
                direction = tileDirection(direction, Random.nextInt(if (direction < 0) 4 else 3))
                progress.animateTo(
                  1f,
                  tween(if (options.turnstile) 550 else 410, easing = FastOutSlowInEasing),
                )
                current = cursor
              }
              pending = -1
              progress.snapTo(0f)
            }
          } finally {
            pending = -1
          }
        }
      for (index in listOf(current, pending)) {
        if (index < 0 || (index == 0 && pending < 0)) continue
        val incoming = index == pending
        key(urls[index]) {
          var decoded by remember { mutableStateOf(false) }
          AsyncImage(
            url = urls[index],
            size = imageSize,
            contentDescription = null,
            crossfade = false,
            contentScale = if (index == 0) ContentScale.Crop else ContentScale.Fit,
            modifier =
              Modifier.fillMaxSize()
                .graphicsLayer {
                  val p = if (pending == -1) 0f else progress.value
                  val sign = if (direction % 2 == 0) 1f else -1f
                  val horizontal = direction < 2
                  val slide = (if (incoming) 1f - p else -p) * sign
                  alpha = if (!decoded || (incoming && p == 0f)) 0f else 1f
                  if (options.turnstile) {
                    val angle = 90f * slide
                    val pivot = if ((sign > 0) == incoming) 0f else 1f
                    transformOrigin =
                      if (horizontal) TransformOrigin(pivot, .5f) else TransformOrigin(.5f, pivot)
                    cameraDistance = 14f * density
                    rotationY = if (horizontal) angle else 0f
                    rotationX = if (horizontal) 0f else -angle
                  } else {
                    translationX = if (horizontal) size.width * slide else 0f
                    translationY = if (horizontal) 0f else size.height * slide
                  }
                }
                .background(AppTheme.colorScheme.surface),
            onSuccess = {
              decoded = true
              if (index == pending) loaded = true
            },
            onError = { if (index == pending) loaded = false },
          )
        }
      }
      val displayIndex = (if (pending >= 0 && progress.value >= 0.5f) pending else current) + 1
      Text(
        text = "$displayIndex/${urls.size}",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
        modifier =
          Modifier.align(Alignment.BottomStart)
            .padding(8.dp)
            .background(Color.Black.copy(alpha = 0.72f), CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
      )
    }
  }
}

internal class TileFace(val post: ResolvedPost, private val library: MediaLibrary?) {
  var visibleUrl: (() -> String)? = null

  fun open() {
    library?.openedFace = visibleUrl?.invoke()?.let { post.id to it }
  }
}
