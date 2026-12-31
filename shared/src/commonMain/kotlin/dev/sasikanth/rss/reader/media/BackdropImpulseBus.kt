// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

internal data class BackdropImpulse(
  val normalizedX: Float,
  val normalizedY: Float,
  val isTap: Boolean,
)

/**
 * Lightweight non-consuming event bus mirroring `ambient.js` pointer/tap listeners on the
 * Licht Kreis Archive website. Foreground surfaces emit normalized coordinates on
 * [PointerEventPass.Initial] so scrolling and card clicks remain completely unaffected.
 */
internal object BackdropImpulseBus {
  private val _impulses = MutableSharedFlow<BackdropImpulse>(extraBufferCapacity = 16)
  val impulses = _impulses.asSharedFlow()

  fun emitMove(normalizedX: Float, normalizedY: Float) {
    _impulses.tryEmit(
      BackdropImpulse(
        normalizedX = normalizedX.coerceIn(0f, 1f),
        normalizedY = normalizedY.coerceIn(0f, 1f),
        isTap = false,
      )
    )
  }

  fun emitTap(normalizedX: Float, normalizedY: Float) {
    _impulses.tryEmit(
      BackdropImpulse(
        normalizedX = normalizedX.coerceIn(0f, 1f),
        normalizedY = normalizedY.coerceIn(0f, 1f),
        isTap = true,
      )
    )
  }
}

/**
 * Observes pointer moves and taps on the host surface without consuming them, forwarding
 * normalized coordinates to [BackdropImpulseBus] so [SiteBackdrop] / [ArchiveSurface] react
 * with the website's Metro tile-flip cascade or Fluent silk ripple/glow.
 */
internal fun Modifier.forwardBackdropImpulses(): Modifier =
  pointerInput(Unit) {
    awaitPointerEventScope {
      var lastEmitMs = 0L
      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull() ?: continue
        val w = size.width.coerceAtLeast(1).toFloat()
        val h = size.height.coerceAtLeast(1).toFloat()
        val nx = change.position.x / w
        val ny = change.position.y / h
        val now = change.uptimeMillis
        if (!change.pressed && change.previousPressed) {
          BackdropImpulseBus.emitTap(nx, ny)
          lastEmitMs = now
        } else if (now - lastEmitMs >= 36L) {
          BackdropImpulseBus.emitMove(nx, ny)
          lastEmitMs = now
        }
      }
    }
  }
