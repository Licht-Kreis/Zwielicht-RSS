package dev.sasikanth.rss.reader.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Marks the two themes ported from https://licht-kreis.github.io/archive/ that use
 * bespoke turnstile / connected-motion transitions instead of Twine's defaults.
 */
internal val ThemeVariant?.isArchiveCustomMotion: Boolean
  get() = this == ThemeVariant.Metro || this == ThemeVariant.Fluent

internal val LocalActiveThemeVariant = compositionLocalOf<ThemeVariant?> { null }

// Refined Metro curves: classic Windows Phone exponential decelerate, smoother tail
internal val MetroEnterEasing = CubicBezierEasing(0.16f, 1f, 0.30f, 1f)
internal val MetroExitEasing = CubicBezierEasing(0.32f, 0f, 0.67f, 0f)

// Fluent curves from https://licht-kreis.github.io/archive/post-motion.js
internal val FluentEnterEasing = CubicBezierEasing(0.1f, 0.9f, 0.2f, 1f)
internal val FluentExitEasing = CubicBezierEasing(0.48f, 0f, 0.86f, 0.4f)

// Slowed, weighted Metro timings so the turnstile and mosaic wave read smoothly
internal const val METRO_TURNSTILE_ENTER_MS = 460
internal const val METRO_TURNSTILE_EXIT_MS = 310
internal const val METRO_POST_WAVE_TOTAL_MS = 680
internal const val FLUENT_DRILL_ENTER_MS = 300
internal const val FLUENT_DRILL_EXIT_MS = 180
internal const val FLUENT_POST_OPEN_MS = 385

/**
 * Smooth, weighted, zero-bounce Metro motion scheme for Material 3 Expressive components.
 */
@Immutable
internal object MetroMotionScheme : MotionScheme {
  override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 340, easing = MetroEnterEasing)

  override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 220, easing = MetroEnterEasing)

  override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 480, easing = MetroEnterEasing)

  override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 280, easing = MetroEnterEasing)

  override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 180, easing = MetroExitEasing)

  override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 400, easing = MetroEnterEasing)
}

/**
 * Smooth, decelerating Fluent motion scheme for Material 3 Expressive components.
 */
@Immutable
internal object FluentMotionScheme : MotionScheme {
  override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 280, easing = FluentEnterEasing)

  override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 180, easing = FluentEnterEasing)

  override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 385, easing = FluentEnterEasing)

  override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 220, easing = FluentEnterEasing)

  override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 140, easing = FluentExitEasing)

  override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
    tween(durationMillis = 300, easing = FluentEnterEasing)
}

/**
 * Optional origin tracker so Fluent post-open transitions can bias toward the tapped card.
 */
internal object PostOpenOriginTracker {
  var lastTapOffset: Offset? = null
    private set

  fun record(offset: Offset) {
    lastTapOffset = offset
  }

  fun consume(): Offset? {
    val value = lastTapOffset
    lastTapOffset = null
    return value
  }
}

/**
 * Applies classic Windows Phone turnstile pivot (Metro) or connected drill-in (Fluent)
 * directly to a Navigation 3 screen entry.
 */
internal fun Modifier.themeNavTransition(
  variant: ThemeVariant,
  progressProvider: () -> Float,
  isEntering: Boolean,
  isPopping: Boolean,
): Modifier =
  this.graphicsLayer {
    val p = progressProvider().coerceIn(0f, 1f)
    if (p <= 0.001f) {
      clip = false
      rotationY = 0f
      translationX = 0f
      translationY = 0f
      scaleX = 1f
      scaleY = 1f
      alpha = 1f
      compositingStrategy = CompositingStrategy.Auto
      return@graphicsLayer
    }
    // Cache the entire screen into a single GPU texture during animation so Coil images,
    // cards, and text aren't re-rasterized on every frame of the 3D turnstile or scale.
    compositingStrategy = CompositingStrategy.Offscreen
    when (variant) {
      ThemeVariant.Metro -> {
        transformOrigin = TransformOrigin(0f, 0.5f)
        cameraDistance = 16f * density
        val angle =
          when {
            isEntering && !isPopping -> -62f * p
            !isEntering && !isPopping -> 58f * p
            isEntering && isPopping -> 58f * p
            else -> -62f * p
          }
        val shift =
          when {
            isEntering && !isPopping -> size.width * 0.10f * p
            !isEntering && !isPopping -> -size.width * 0.08f * p
            isEntering && isPopping -> -size.width * 0.08f * p
            else -> size.width * 0.10f * p
          }
        clip = true
        rotationY = angle
        translationX = shift
        // Clean handoff fade so outgoing and incoming screens never ghost at 50/50
        alpha = if (isEntering) ((1f - p) / 0.85f).coerceIn(0f, 1f) else (1f - p / 0.72f).coerceIn(0f, 1f)
      }
      ThemeVariant.Fluent -> {
        transformOrigin = TransformOrigin(0.5f, 0.5f)
        val scale =
          when {
            isEntering && !isPopping -> 0.94f + 0.06f * (1f - p)
            !isEntering && !isPopping -> 1f + 0.03f * p
            isEntering && isPopping -> 1.03f - 0.03f * (1f - p)
            else -> 0.94f + 0.06f * (1f - p)
          }
        val shiftY =
          when {
            isEntering && !isPopping -> size.height * 0.04f * p
            !isEntering && !isPopping -> -size.height * 0.02f * p
            isEntering && isPopping -> -size.height * 0.02f * p
            else -> size.height * 0.04f * p
          }
        clip = true
        scaleX = scale
        scaleY = scale
        translationY = shiftY
        alpha = if (isEntering) ((1f - p) / 0.88f).coerceIn(0f, 1f) else (1f - p / 0.78f).coerceIn(0f, 1f)
      }
      else -> Unit
    }
  }

private data class MosaicTileSpec(
  val col: Int,
  val row: Int,
  val startFrac: Float,
  val spanFrac: Float,
  val hingeX: Float,
  val hingeY: Float,
  val tinted: Boolean,
)

/**
 * Wraps an opening reader/post screen with the website's signature card-open reveal:
 * - Metro: Single-clock 4x6 GPU-layer diagonal mosaic flip wave (zero per-frame recompositions).
 * - Fluent: Connected scale (0.86 -> 1.0) + soft rounded-inset clip reveal.
 */
@Composable
internal fun ArchivePostOpenEffect(
  variant: ThemeVariant?,
  contentKey: String,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  if (variant == ThemeVariant.Fluent) {
    val openProgress = remember(contentKey) { Animatable(0f) }
    val origin = remember(contentKey) { PostOpenOriginTracker.consume() }
    var settled by remember(contentKey) { mutableStateOf(false) }

    LaunchedEffect(contentKey) {
      openProgress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = FLUENT_POST_OPEN_MS, easing = FluentEnterEasing),
      )
      settled = true
    }

    val p = openProgress.value
    val cornerDp = ((1f - p) * 28f).dp
    val shiftBiasY = if (origin != null) ((origin.y / 12f).coerceIn(-60f, 60f)) else 42f

    Box(
      modifier =
        modifier
          .fillMaxSize()
          .pointerInput(contentKey) {
            awaitPointerEventScope {
              while (!settled) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.any { it.pressed }) {
                  settled = true
                }
              }
            }
          }
          .graphicsLayer {
            if (!settled) {
              compositingStrategy = CompositingStrategy.Offscreen
              val s = 0.86f + 0.14f * p
              scaleX = s
              scaleY = s
              translationY = shiftBiasY * (1f - p) * density
              alpha = (p * 1.2f).coerceIn(0f, 1f)
              transformOrigin = TransformOrigin(0.5f, 0.56f)
            } else {
              compositingStrategy = CompositingStrategy.Auto
            }
          }
          .then(if (!settled) Modifier.clip(RoundedCornerShape(cornerDp)) else Modifier)
    ) {
      content()
    }
    return
  }

  if (variant == ThemeVariant.Metro) {
    val cols = 4
    val rows = 6
    var settled by remember(contentKey) { mutableStateOf(false) }
    val baseSurface = AppTheme.colorScheme.surfaceContainerLowest
    val tintedSurface =
      AppTheme.colorScheme.primary.copy(alpha = 0.12f).compositeOver(baseSurface)

    // Precompute coherent diagonal wave order so tiles sweep gracefully in concert
    val specs =
      remember(contentKey) {
        val wave = (Random.nextDouble() * 0.45 + 0.18) * PI * 2.0
        val ax = cos(wave)
        val ay = sin(wave)
        val norm = (abs(ax) + abs(ay)).coerceAtLeast(0.001)
        val span = 0.42f
        buildList {
          for (r in 0 until rows) {
            for (c in 0 until cols) {
              val off = ((c + 0.5) / cols - 0.5) * ax + ((r + 0.5) / rows - 0.5) * ay
              val wavePos = ((off / norm) + 0.5).coerceIn(0.0, 1.0).toFloat()
              val checker = if ((c + r) % 2 == 0) 0f else 0.055f
              val startFrac = (wavePos * 0.50f + checker).coerceIn(0f, 1f - span)
              add(
                MosaicTileSpec(
                  col = c,
                  row = r,
                  startFrac = startFrac,
                  spanFrac = span,
                  hingeX = if (ax >= 0) 1f else -1f,
                  hingeY = if (ay >= 0) 1f else -1f,
                  tinted = (c + r) % 2 == 0,
                )
              )
            }
          }
        }
      }

    // One shared linear clock read ONLY inside graphicsLayer (zero recompositions per frame!)
    val waveProgress = remember(contentKey) { Animatable(0f) }

    LaunchedEffect(contentKey) {
      waveProgress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = METRO_POST_WAVE_TOTAL_MS, easing = LinearEasing),
      )
      settled = true
    }

    BoxWithConstraints(
      modifier =
        modifier.fillMaxSize().pointerInput(contentKey) {
          awaitPointerEventScope {
            while (!settled) {
              val event = awaitPointerEvent(PointerEventPass.Initial)
              if (event.changes.any { it.pressed }) {
                settled = true
              }
            }
          }
        }
    ) {
      content()

      if (!settled) {
        val tileW = maxWidth / cols
        val tileH = maxHeight / rows
        specs.forEach { spec ->
          Box(
            modifier =
              Modifier.offset {
                  IntOffset(
                    x = (tileW * spec.col).roundToPx(),
                    y = (tileH * spec.row).roundToPx(),
                  )
                }
                .size(width = tileW + 1.dp, height = tileH + 1.dp)
                .graphicsLayer {
                  val t = ((waveProgress.value - spec.startFrac) / spec.spanFrac).coerceIn(0f, 1f)
                  val eased = MetroEnterEasing.transform(t)
                  cameraDistance = 16f * density
                  // Coherent diagonal fold matching classic Metro live-tile wave
                  rotationX = spec.hingeY * 76f * eased
                  rotationY = -spec.hingeX * 18f * eased
                  translationX = spec.hingeX * size.width * 0.14f * eased
                  translationY = spec.hingeY * size.height * 0.14f * eased
                  val s = 1f - 0.16f * eased
                  scaleX = s
                  scaleY = s
                  alpha = (1f - eased * eased).coerceIn(0f, 1f)
                }
                .background(if (spec.tinted) tintedSurface else baseSurface)
          )
        }
      }
    }
    return
  }

  Box(modifier = modifier.fillMaxSize()) { content() }
}
