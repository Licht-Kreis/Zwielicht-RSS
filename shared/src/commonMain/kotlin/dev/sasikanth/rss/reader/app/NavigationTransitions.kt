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
 */
package dev.sasikanth.rss.reader.app

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.contains
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import dev.sasikanth.rss.reader.ui.ArchivePostOpenEffect
import dev.sasikanth.rss.reader.ui.ContentWashDimState
import dev.sasikanth.rss.reader.ui.DefaultWashPushEndAnchor
import dev.sasikanth.rss.reader.ui.DefaultWashPushStartAnchor
import dev.sasikanth.rss.reader.ui.FLUENT_DRILL_ENTER_MS
import dev.sasikanth.rss.reader.ui.FLUENT_DRILL_EXIT_MS
import dev.sasikanth.rss.reader.ui.FluentEnterEasing
import dev.sasikanth.rss.reader.ui.FluentExitEasing
import dev.sasikanth.rss.reader.ui.LocalActiveThemeVariant
import dev.sasikanth.rss.reader.ui.METRO_TURNSTILE_ENTER_MS
import dev.sasikanth.rss.reader.ui.METRO_TURNSTILE_EXIT_MS
import dev.sasikanth.rss.reader.ui.MetroEnterEasing
import dev.sasikanth.rss.reader.ui.MetroExitEasing
import dev.sasikanth.rss.reader.ui.WASH_ENTER_SLIDE_FRACTION
import dev.sasikanth.rss.reader.ui.WASH_EXIT_SLIDE_FRACTION
import dev.sasikanth.rss.reader.ui.WASH_POP_ENTER_SLIDE_FRACTION
import dev.sasikanth.rss.reader.ui.WASH_POP_EXIT_SLIDE_FRACTION
import dev.sasikanth.rss.reader.ui.WashDirection
import dev.sasikanth.rss.reader.ui.WashEnterProgressSpring
import dev.sasikanth.rss.reader.ui.WashExitProgressSpring
import dev.sasikanth.rss.reader.ui.contentWashMask
import dev.sasikanth.rss.reader.ui.isArchiveCustomMotion
import dev.sasikanth.rss.reader.ui.screenTransitionSpring
import dev.sasikanth.rss.reader.ui.themeNavTransition
import kotlin.math.roundToInt

@Composable
internal fun rememberContentWashNavDecorator(
  backStackSize: Int,
  washStartAnchorProvider: () -> Offset = { DefaultWashPushStartAnchor },
  washEndAnchorProvider: () -> Offset = { DefaultWashPushEndAnchor },
  washDimState: ContentWashDimState? = null,
  onEntryTransitionWeight: ((contentKey: String, weight: Float) -> Unit)? = null,
): NavEntryDecorator<NavKey> {
  val latestWeightCallback = rememberUpdatedState(onEntryTransitionWeight)
  val latestStartAnchor = rememberUpdatedState(washStartAnchorProvider)
  val latestEndAnchor = rememberUpdatedState(washEndAnchorProvider)
  val latestWashDimState = rememberUpdatedState(washDimState)
  val lastStackSizeState = remember { mutableIntStateOf(backStackSize) }
  val isPoppingState = remember { mutableStateOf(false) }
  if (backStackSize != lastStackSizeState.intValue) {
    val popping = backStackSize < lastStackSizeState.intValue
    isPoppingState.value = popping
    if (washDimState != null && washDimState.isPopping != popping) {
      washDimState.isPopping = popping
    }
    lastStackSizeState.intValue = backStackSize
  }
  val latestIsPopping = rememberUpdatedState(isPoppingState.value)

  return remember {
    NavEntryDecorator { entry ->
      val contentKey = entry.contentKey.toString()
      val isBottomSheet = BottomSheetSceneStrategy.Companion.BottomSheetKey in entry.metadata
      if (isBottomSheet || contentKey.matchesNavContentKeyPrefix("ImageViewer(")) {
        entry.Content()
        return@NavEntryDecorator
      }

      val activeVariant = LocalActiveThemeVariant.current
      val transition = LocalNavAnimatedContentScope.current.transition
      val isExitingEntry =
        transition.targetState == EnterExitState.PostExit ||
          transition.currentState == EnterExitState.PostExit
      val isEnteringEntry = !isExitingEntry
      val currentWashDimState = latestWashDimState.value
      val isPopping = currentWashDimState?.isPopping ?: latestIsPopping.value

      // Metro (turnstile pivot + mosaic card open) & Fluent (connected drill-in + inset reveal)
      if (activeVariant.isArchiveCustomMotion && activeVariant != null) {
        val themeProgress =
          transition.animateFloat(
            transitionSpec = {
              val entering = targetState == EnterExitState.Visible
              when (activeVariant) {
                ThemeVariant.Metro ->
                  if (entering) {
                    tween(
                      durationMillis = METRO_TURNSTILE_ENTER_MS,
                      delayMillis = if (isPopping) 0 else 45,
                      easing = MetroEnterEasing,
                    )
                  } else {
                    tween(durationMillis = METRO_TURNSTILE_EXIT_MS, easing = MetroExitEasing)
                  }
                else ->
                  if (entering) {
                    tween(durationMillis = FLUENT_DRILL_ENTER_MS, easing = FluentEnterEasing)
                  } else {
                    tween(durationMillis = FLUENT_DRILL_EXIT_MS, easing = FluentExitEasing)
                  }
              }
            },
            label = "archiveThemeNavProgress",
          ) { state ->
            if (state == EnterExitState.Visible) 0f else 1f
          }

        val callback = latestWeightCallback.value
        if (callback != null) {
          LaunchedEffect(contentKey) {
            snapshotFlow { 1f - themeProgress.value }
              .collect { weight -> latestWeightCallback.value?.invoke(contentKey, weight) }
          }
          DisposableEffect(contentKey) {
            onDispose { latestWeightCallback.value?.invoke(contentKey, 0f) }
          }
        }

        val isReaderEntry = contentKey.matchesNavContentKeyPrefix("Reader(")
        Box(
          modifier =
            Modifier.fillMaxSize()
              .themeNavTransition(
                variant = activeVariant,
                progressProvider = { themeProgress.value },
                isEntering = isEnteringEntry,
                isPopping = isPopping,
              )
        ) {
          if (isReaderEntry) {
            ArchivePostOpenEffect(variant = activeVariant, contentKey = contentKey) {
              entry.Content()
            }
          } else {
            entry.Content()
          }
        }
        return@NavEntryDecorator
      }

      // All other themes keep Twine's default vertical content wash transition unchanged.
      val washProgressState =
        transition.animateFloat(
          transitionSpec = {
            if (targetState == EnterExitState.Visible) {
              WashEnterProgressSpring
            } else {
              WashExitProgressSpring
            }
          },
          label = "contentWashProgress",
        ) { state ->
          if (state == EnterExitState.Visible) 0f else 1f
        }

      val latestEntryIsPopping = rememberUpdatedState(isPopping)
      val maskDirection =
        resolveWashMaskDirection(isEnteringEntry = isEnteringEntry, isPopping = isPopping)

      val callback = latestWeightCallback.value
      if (callback != null) {
        LaunchedEffect(contentKey) {
          snapshotFlow { 1f - washProgressState.value }
            .collect { weight -> latestWeightCallback.value?.invoke(contentKey, weight) }
        }
        DisposableEffect(contentKey) {
          onDispose { latestWeightCallback.value?.invoke(contentKey, 0f) }
        }
      }

      val entryStartAnchorProvider = remember { { latestStartAnchor.value() } }
      val entryEndAnchorProvider = remember { { latestEndAnchor.value() } }
      val entrySlideFractionProvider =
        remember(isEnteringEntry) {
          {
            val popping = latestEntryIsPopping.value
            when {
              isEnteringEntry && !popping -> WASH_ENTER_SLIDE_FRACTION
              !isEnteringEntry && !popping -> WASH_EXIT_SLIDE_FRACTION
              isEnteringEntry && popping -> WASH_POP_ENTER_SLIDE_FRACTION
              else -> WASH_POP_EXIT_SLIDE_FRACTION
            }
          }
        }
      val entrySlideSignProvider =
        remember(isEnteringEntry) {
          {
            val popping = latestEntryIsPopping.value
            when {
              isEnteringEntry && !popping -> 1f
              !isEnteringEntry && !popping -> -1f
              isEnteringEntry && popping -> -1f
              else -> 1f
            }
          }
        }

      DisposableEffect(contentKey, maskDirection, currentWashDimState) {
        if (currentWashDimState != null && maskDirection == WashDirection.Reveal) {
          currentWashDimState.bind(
            contentKey = contentKey,
            progressProvider = { 1f - washProgressState.value },
            startAnchorProvider = entryStartAnchorProvider,
            endAnchorProvider = entryEndAnchorProvider,
            slideFractionProvider = entrySlideFractionProvider,
          )
        }
        onDispose { currentWashDimState?.unbind(contentKey) }
      }

      Box(
        modifier =
          Modifier.fillMaxSize()
            .contentWashMask(
              progressProvider = { washProgressState.value },
              directionProvider = { maskDirection },
              startAnchorProvider = entryStartAnchorProvider,
              endAnchorProvider = entryEndAnchorProvider,
              slideFractionProvider = entrySlideFractionProvider,
              slideSignProvider = entrySlideSignProvider,
            )
      ) {
        entry.Content()
      }
    }
  }
}

internal fun twineWashTransitionSpec(washDimState: ContentWashDimState? = null): ContentTransform {
  if (washDimState != null && washDimState.isPopping) {
    washDimState.isPopping = false
  }
  return TwineWashEnterTransition togetherWith TwineWashExitTransition
}

internal fun twineWashPopTransitionSpec(
  washDimState: ContentWashDimState? = null
): ContentTransform {
  if (washDimState != null && !washDimState.isPopping) {
    washDimState.isPopping = true
  }
  return TwineWashPopEnterTransition togetherWith TwineWashPopExitTransition
}

internal fun twineWashPredictivePopTransitionSpec(
  washDimState: ContentWashDimState? = null
): ContentTransform {
  if (washDimState != null && !washDimState.isPopping) {
    washDimState.isPopping = true
  }
  return TwineWashPopEnterTransition togetherWith TwineWashPopExitTransition
}

internal fun resolveWashMaskDirection(isEnteringEntry: Boolean, isPopping: Boolean): WashDirection =
  if (isEnteringEntry != isPopping) {
    WashDirection.Reveal
  } else {
    WashDirection.Dissolve
  }

internal fun Any.matchesNavContentKey(key: NavKey): Boolean {
  val actual = toString()
  val expected = key.toString()
  return actual == expected || actual.startsWith("$expected:") || actual.startsWith("($expected, ")
}

internal fun Any.matchesNavContentKeyPrefix(prefix: String): Boolean {
  val actual = toString()
  return actual.startsWith(prefix) || actual.startsWith("($prefix")
}

internal val TwineWashEnterTransition =
  slideInVertically(
    animationSpec = screenTransitionSpring(IntOffset.VisibilityThreshold),
    initialOffsetY = { (it * WASH_ENTER_SLIDE_FRACTION).roundToInt() },
  )
internal val TwineWashExitTransition =
  slideOutVertically(
    animationSpec = screenTransitionSpring(IntOffset.VisibilityThreshold),
    targetOffsetY = { -(it * WASH_EXIT_SLIDE_FRACTION).roundToInt() },
  )
internal val TwineWashPopEnterTransition =
  slideInVertically(
    animationSpec = screenTransitionSpring(IntOffset.VisibilityThreshold),
    initialOffsetY = { -(it * WASH_POP_ENTER_SLIDE_FRACTION).roundToInt() },
  )
internal val TwineWashPopExitTransition =
  slideOutVertically(
    animationSpec = screenTransitionSpring(IntOffset.VisibilityThreshold),
    targetOffsetY = { (it * WASH_POP_EXIT_SLIDE_FRACTION).roundToInt() },
  )

internal fun instantCutTransitionSpec(washDimState: ContentWashDimState? = null): ContentTransform {
  if (washDimState != null && washDimState.isPopping) {
    washDimState.isPopping = false
  }
  return androidx.compose.animation.EnterTransition.None togetherWith
    androidx.compose.animation.ExitTransition.None
}

internal fun instantCutPredictivePopTransitionSpec(
  washDimState: ContentWashDimState? = null
): ContentTransform {
  if (washDimState != null && !washDimState.isPopping) {
    washDimState.isPopping = true
  }
  return androidx.compose.animation.EnterTransition.None togetherWith
    androidx.compose.animation.ExitTransition.None
}
