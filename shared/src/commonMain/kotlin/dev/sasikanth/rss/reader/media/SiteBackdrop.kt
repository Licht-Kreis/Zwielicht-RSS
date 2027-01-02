// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import dev.sasikanth.rss.reader.ui.AppTheme
import dev.sasikanth.rss.reader.utils.LocalAmoledSetting
import kotlin.math.*
import kotlinx.coroutines.delay

@Composable
internal fun siteSceneActive(): Boolean {
  val visuals = LocalVisuals.current
  return visuals.supportsScene &&
    visuals.options.scene &&
    !(AppTheme.isDark && LocalAmoledSetting.current)
}

@Composable
internal fun SiteBackdrop(modifier: Modifier = Modifier) {
  val visuals = LocalVisuals.current
  val dark = AppTheme.isDark
  val scene = if (siteSceneActive()) visuals.variant else null
  val motion = visuals.options.motion
  Crossfade(
    targetState = scene,
    modifier = modifier,
    animationSpec = tween(330),
    label = "Website scene",
  ) { variant ->
    if (variant != null) {
      if (archiveRenderer) {
        ArchiveSurface(variant == ThemeVariant.Metro, motion, Modifier.fillMaxSize())
        return@Crossfade
      }
      val time = remember { mutableFloatStateOf(0f) }
      val pointerX = remember { mutableFloatStateOf(0.5f) }
      val pointerY = remember { mutableFloatStateOf(0.5f) }
      val rippleAge = remember { mutableFloatStateOf(99f) }
      val intro = remember(variant) { Animatable(if (motion) 0f else 1f) }
      LaunchedEffect(variant, motion) {
        if (motion) {
          intro.snapTo(0f)
          intro.animateTo(1f, tween(durationMillis = 1150, easing = FastOutSlowInEasing))
        } else {
          intro.snapTo(1f)
        }
      }
      LaunchedEffect(variant) {
        BackdropImpulseBus.impulses.collect { impulse ->
          pointerX.floatValue = impulse.normalizedX
          pointerY.floatValue = impulse.normalizedY
          if (impulse.isTap) {
            rippleAge.floatValue = 0f
          }
        }
      }
      LaunchedEffect(rippleAge.floatValue < 2.2f) {
        if (rippleAge.floatValue < 2.2f) {
          while (rippleAge.floatValue < 2.2f) {
            delay(16)
            rippleAge.floatValue += 0.032f
          }
        }
      }
      if (motion)
        WhileMoving(variant) {
          val previous = time.floatValue
          val start = withFrameNanos { it }
          while (true) {
            delay(28)
            withFrameNanos { time.floatValue = previous + (it - start) / 1_000_000_000f }
          }
        }
      Box(Modifier.fillMaxSize()) {
        val metro = variant == ThemeVariant.Metro
        Spacer(
          Modifier.matchParentSize().graphicsLayer().drawWithCache {
            val w = size.width
            val h = size.height
            val gradient =
              Brush.linearGradient(
                if (metro) listOf(Color(0xff00121f), Color(0xff002338), Color(0xff003e59))
                else listOf(Color(0xff0b0d19), Color(0xff10162a), Color(0xff090b15)),
                Offset.Zero,
                Offset(w * .78f, h),
              )
            val bloom =
              Brush.radialGradient(
                listOf(if (metro) Color(0x990097be) else Color(0x995267ab), Color.Transparent),
                Offset(.84f * w, .26f * h),
                max(w, h) * .67f + 1f,
              )
            val halo =
              Brush.radialGradient(
                listOf(Color(0x447846be), Color.Transparent),
                Offset(.16f * w, .75f * h),
                w * .6f + 1f,
              )
            val stars =
              List(82) { n -> Offset(w * ((n * 113) % 199) / 199, h * ((n * 73) % 131) / 131) }
            onDrawBehind {
              drawRect(gradient)
              drawRect(bloom)
              if (!metro) {
                drawRect(halo)
                stars.forEachIndexed { i, p ->
                  drawCircle(
                    if (i % 3 == 0) Color(0x78ffe8b8) else Color(0x80d0e4ff),
                    .6.dp.toPx(),
                    p,
                  )
                }
              }
            }
          }
        )
        if (metro) Panorama(time, Modifier.matchParentSize())
        else Silk(time, Modifier.matchParentSize())
        Spacer(
          Modifier.matchParentSize().drawWithCache {
            onDrawBehind {
              val px = pointerX.floatValue * size.width
              val py = pointerY.floatValue * size.height
              val age = rippleAge.floatValue
              val glowColor = if (metro) Color(0x3820d5ff) else Color(0x36c7a8ff)
              val glowRadius = max(size.width, size.height) * 0.28f
              drawCircle(
                brush =
                  Brush.radialGradient(
                    colors = listOf(glowColor, Color.Transparent),
                    center = Offset(px, py),
                    radius = glowRadius,
                  ),
                radius = glowRadius,
                center = Offset(px, py),
              )
              if (age < 2.2f) {
                val w = size.width
                val h = size.height
                if (metro) {
                  // Website ambient.js cascade('burst'): Manhattan diamond of flipping tiles
                  val side = max(56.dp.toPx(), min(w, h) * 0.145f)
                  val cx = floor(px / side).toInt()
                  val cy = floor(py / side).toInt()
                  val cols = ceil(w / side).toInt()
                  val rows = ceil(h / side).toInt()
                  val elapsedMs = age * 1000f
                  // Center .tile-pulse flash matching ambient.js tap()
                  if (elapsedMs < 560f && cx in 0 until cols && cy in 0 until rows) {
                    val ct = (elapsedMs / 560f).coerceIn(0f, 1f)
                    val ca = (1f - ct).pow(1.6f) * 0.65f
                    val gap = 2.dp.toPx()
                    drawRect(
                      color = Color(0xff20d5ff).copy(alpha = ca * 0.45f),
                      topLeft = Offset(cx * side, cy * side),
                      size = Size(side - gap, side - gap),
                    )
                    drawRect(
                      color = Color(0xffb8f2ff).copy(alpha = ca),
                      topLeft = Offset(cx * side, cy * side),
                      size = Size(side - gap, side - gap),
                      style = Stroke(width = 1.5.dp.toPx()),
                    )
                  }
                  for (i in -3..3) {
                    for (j in -3..3) {
                      val dist = abs(i) + abs(j)
                      if (dist == 0 || dist > 3) continue
                      val tx = cx + i
                      val ty = cy + j
                      if (tx < 0 || tx >= cols || ty < 0 || ty >= rows) continue
                      val startMs = (dist - 1) * 128f
                      val local = ((elapsedMs - startMs) / 940f).coerceIn(0f, 1f)
                      if (local <= 0f || local >= 1f) continue
                      val horizontal = abs(i) > abs(j)
                      val angle = local * PI.toFloat()
                      val scale = abs(cos(angle)).coerceAtLeast(0.06f)
                      val strength = (0.60f - dist * 0.11f) * sin(local * PI).toFloat()
                      val gap = 2.dp.toPx()
                      val tw = if (horizontal) (side - gap) * scale else (side - gap)
                      val th = if (horizontal) (side - gap) else (side - gap) * scale
                      val left = tx * side + ((side - gap) - tw) * 0.5f
                      val top = ty * side + ((side - gap) - th) * 0.5f
                      drawRect(
                        color = Color(0xff20d5ff).copy(alpha = strength * 0.45f),
                        topLeft = Offset(left, top),
                        size = Size(tw, th),
                      )
                      drawRect(
                        color = Color(0xffb8f2ff).copy(alpha = strength * 0.72f),
                        topLeft = Offset(left, top),
                        size = Size(tw, th),
                        style = Stroke(width = 1.dp.toPx()),
                      )
                    }
                  }
                } else {
                  // Fluent dual concentric luminous silk ripples
                  val t = (age / 2.2f).coerceIn(0f, 1f)
                  val maxR = max(w, h) * 0.56f
                  val r1 = max(w, h) * 0.03f + maxR * t
                  val a1 = (1f - t).pow(1.4f) * 0.55f
                  drawCircle(
                    color = Color(0xffffd68d).copy(alpha = a1),
                    radius = r1,
                    center = Offset(px, py),
                    style = Stroke(width = (3.2f * (1f - t) + 1f).dp.toPx()),
                  )
                  val t2 = ((age - 0.18f) / 2.02f).coerceIn(0f, 1f)
                  if (t2 > 0f) {
                    val r2 = max(w, h) * 0.02f + maxR * 0.85f * t2
                    val a2 = (1f - t2).pow(1.3f) * 0.48f
                    drawCircle(
                      color = Color(0xffc7a8ff).copy(alpha = a2),
                      radius = r2,
                      center = Offset(px, py),
                      style = Stroke(width = (2.2f * (1f - t2) + 0.8f).dp.toPx()),
                    )
                  }
                }
              }
            }
          }
        )
        if (intro.value < 1f) {
          Spacer(
            Modifier.matchParentSize().drawWithCache {
              onDrawBehind {
                val p = intro.value
                val w = size.width
                val h = size.height
                if (metro) {
                  val cols = if (w > h) 8 else 4
                  val rows = max(4, (24 / cols))
                  val cw = w / cols
                  val ch = h / rows
                  for (i in 0 until cols) {
                    for (j in 0 until rows) {
                      val stagger = (i + j).toFloat() / (cols + rows).coerceAtLeast(1)
                      val local = ((p - stagger * 0.55f) / 0.45f).coerceIn(0f, 1f)
                      val alpha = sin(local * PI).toFloat() * 0.28f
                      if (alpha > 0.01f) {
                        val inset = (1f - sin(local * PI).toFloat()) * 6.dp.toPx()
                        drawRect(
                          color = Color(0xff20d5ff).copy(alpha = alpha),
                          topLeft = Offset(i * cw + inset, j * ch + inset),
                          size =
                            Size(
                              (cw - inset * 2f).coerceAtLeast(0f),
                              (ch - inset * 2f).coerceAtLeast(0f),
                            ),
                        )
                      }
                    }
                  }
                } else {
                  val radius = max(w, h) * (0.12f + p * 0.95f)
                  val center = Offset(w * (0.2f + p * 0.5f), h * (0.7f - p * 0.35f))
                  drawCircle(
                    brush =
                      Brush.radialGradient(
                        colors =
                          listOf(
                            Color(0x44c7a8ff).copy(alpha = (1f - p) * 0.45f),
                            Color.Transparent,
                          ),
                        center = center,
                        radius = radius,
                      ),
                    radius = radius,
                    center = center,
                  )
                }
              }
            }
          )
        }
        Spacer(
          Modifier.matchParentSize().drawWithCache {
            val wash = if (dark) Color(0x40040b19) else Color(0xe2f3f7ff)
            onDrawBehind { drawRect(wash) }
          }
        )
      }
    }
  }
}

@Composable
private fun Panorama(time: FloatState, modifier: Modifier = Modifier) {
  Spacer(
    modifier.graphicsLayer().drawWithCache {
      val w = size.width
      val h = size.height
      val cell = max(76.dp.toPx(), min(w, h) * .205f)
      val count = ceil(w / cell).toInt() + 4
      val gap = 3.dp.toPx()
      val edge = Stroke(.65.dp.toPx())
      val glass =
        Brush.linearGradient(
          listOf(Color(0x493fe1ff), Color(0x151ea2dd), Color(0x601353b8)),
          Offset.Zero,
          Offset(w * .84f, h),
        )
      onDrawBehind {
        val t = time.floatValue
        for (layer in 0..1) {
          val drift = t * (if (layer == 0) .068f else .12f)
          val phase = drift - floor(drift)
          for (i in -2..count) {
            val seed = (i - floor(drift).toInt()) * 37 + layer * 13
            val x = (i + phase) * cell
            val row = (.54f + .15f * sin(.91f * seed) + layer * .22f) * h
            val piece = if (seed and 1 == 0) cell else cell * .5f
            val origin = Offset(x, row)
            val block = Size(cell - gap, piece - gap)
            drawRect(glass, origin, block, alpha = if (layer == 0) .55f else .92f)
            drawRect(Color(0x3820d5ff), origin, block, style = edge)
            if (seed % 3 == 0) drawRect(Color(0x3101cfd3), Offset(x, row - piece), block)
          }
        }
      }
    }
  )
}

@Composable
private fun Silk(time: FloatState, modifier: Modifier = Modifier) {
  Spacer(
    modifier.graphicsLayer().drawWithCache {
      val w = size.width
      val h = size.height
      val colors = listOf(Color(0xff976afa), Color(0xff3989fc), Color(0xffffd68d))
      val fill =
        colors.map {
          Brush.verticalGradient(
            listOf(Color.Transparent, it.copy(.23f), it.copy(.035f), Color.Transparent),
            startY = h * .16f,
            endY = h * .96f,
          )
        }
      val stroke = Stroke(.95.dp.toPx())
      val path = Path()
      onDrawBehind {
        val t = time.floatValue * .28f
        for (i in colors.indices) {
          val phase = i * 1.77f - t
          val mid = h * (.46f + .065f * i)
          val thickness = h * (.13f + .025f * cos(phase))
          path.reset()
          for (k in 0..48) {
            val x = k / 48f
            val y = mid + h * (.14f * sin(phase + x * 5f) + .044f * cos(x * 8f + phase * 1.3f))
            if (k == 0) path.moveTo(0f, y) else path.lineTo(x * w, y)
          }
          drawPath(path, colors[i].copy(.56f), style = stroke)
          for (k in 48 downTo 0) {
            val x = k / 48f
            val y =
              mid +
                h * (.14f * sin(phase + x * 5f + .58f) + .044f * cos(x * 8f + phase * 1.3f)) +
                thickness
            path.lineTo(x * w, y)
          }
          path.close()
          drawPath(path, fill[i], alpha = if (i == 2) .4f else 1f)
        }
      }
    }
  )
}
