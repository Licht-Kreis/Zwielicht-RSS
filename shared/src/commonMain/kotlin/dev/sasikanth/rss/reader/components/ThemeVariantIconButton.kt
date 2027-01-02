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
 *
 */

package dev.sasikanth.rss.reader.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.MeshGradientPainter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import dev.sasikanth.rss.reader.resources.icons.Check
import dev.sasikanth.rss.reader.resources.icons.DarkMode
import dev.sasikanth.rss.reader.resources.icons.FormatImageLeft
import dev.sasikanth.rss.reader.resources.icons.LightMode
import dev.sasikanth.rss.reader.resources.icons.TwineIcons
import dev.sasikanth.rss.reader.resources.icons.Wallpaper
import dev.sasikanth.rss.reader.ui.AppColorScheme
import dev.sasikanth.rss.reader.ui.AppTheme
import dev.sasikanth.rss.reader.ui.LocalDynamicColorState
import dev.sasikanth.rss.reader.ui.cachedColorValues
import dev.sasikanth.rss.reader.ui.systemDynamicColorScheme
import kotlin.math.cos
import kotlin.math.sin
import org.jetbrains.compose.resources.stringResource
import twine.shared.generated.resources.Res
import twine.shared.generated.resources.themeVariantAmber
import twine.shared.generated.resources.themeVariantAqua
import twine.shared.generated.resources.themeVariantCoral
import twine.shared.generated.resources.themeVariantDynamic
import twine.shared.generated.resources.themeVariantForest
import twine.shared.generated.resources.themeVariantLavender
import twine.shared.generated.resources.themeVariantParchment
import twine.shared.generated.resources.themeVariantRaspberry
import twine.shared.generated.resources.themeVariantSepia
import twine.shared.generated.resources.themeVariantSkyline
import twine.shared.generated.resources.themeVariantSlate
import twine.shared.generated.resources.themeVariantSolarized
import twine.shared.generated.resources.themeVariantSystemDynamic

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ThemeVariantIconButton(
  themeVariant: ThemeVariant,
  selected: Boolean,
  useDarkTheme: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  showLabel: Boolean = false,
) {
  val isDark = themeVariant.isDark(useDarkTheme)
  val dynamicScheme =
    if (themeVariant == ThemeVariant.Dynamic) {
      val appDynamicColorState = LocalDynamicColorState.current
      if (isDark) appDynamicColorState.darkAppColorScheme
      else appDynamicColorState.lightAppColorScheme
    } else {
      null
    }
  val (backgroundColor, contentColor) =
    when (themeVariant) {
      ThemeVariant.Dynamic -> {
        Pair(Color.Transparent, dynamicScheme!!.onPrimaryContainer)
      }

      ThemeVariant.SystemDynamic -> {
        val systemColors =
          (LocalPreviewSystemDynamicColorScheme.current?.invoke(isDark)
              ?: systemDynamicColorScheme(isDark))
            .peekValues()
        Pair(systemColors.primaryContainer, systemColors.onPrimaryContainer)
      }

      ThemeVariant.Solarized,
      ThemeVariant.Sepia -> {
        val colors = themeVariant.cachedColorValues(isDark)!!
        Pair(colors.surfaceContainerHighest, colors.onSurface)
      }

      ThemeVariant.Metro -> {
        Pair(Color(0xFF001B2E), Color.White)
      }

      ThemeVariant.Fluent -> {
        Pair(Color(0xFF0B0D19), Color.White)
      }

      ThemeVariant.Forest,
      ThemeVariant.Amber,
      ThemeVariant.Coral,
      ThemeVariant.Raspberry,
      ThemeVariant.Aqua,
      ThemeVariant.Skyline,
      ThemeVariant.Lavender -> {
        val colors = themeVariant.cachedColorValues(isDark)!!
        Pair(colors.primary, colors.onPrimary)
      }

      ThemeVariant.Parchment,
      ThemeVariant.Slate -> {
        val colors = themeVariant.cachedColorValues(isDark)!!
        Pair(colors.surface, colors.onSurface)
      }
    }

  val borderWidth by animateDpAsState(if (selected) 2.dp else 1.dp)
  val borderColor by
    animateColorAsState(
      if (selected) AppTheme.colorScheme.outline else AppTheme.colorScheme.outlineVariant
    )

  Column(
    modifier = modifier.width(IntrinsicSize.Min),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      modifier =
        Modifier.then(
          if (selected) {
            Modifier.border(borderWidth, borderColor, MaterialTheme.shapes.largeIncreased)
          } else {
            Modifier
          }
        ),
      contentAlignment = Alignment.Center,
    ) {
      Box(
        modifier =
          Modifier.requiredSize(width = 64.dp, height = 96.dp)
            .padding(4.dp)
            .clip(MaterialTheme.shapes.large)
            .background(backgroundColor)
            .then(
              if (!selected) {
                Modifier.border(borderWidth, borderColor, MaterialTheme.shapes.large)
              } else {
                Modifier
              }
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
      ) {
        if (themeVariant == ThemeVariant.Dynamic && dynamicScheme != null) {
          val meshPainter =
            remember(dynamicScheme, isDark) {
              MeshGradientPainter(rows = 2, columns = 2, hasBicubicColor = true) {
                val surfaceTone = dynamicScheme.surfaceContainerLow
                val containerTone = dynamicScheme.primaryContainer
                val accentSoft = dynamicScheme.inversePrimary
                val accentDeep =
                  lerp(dynamicScheme.primary, containerTone, if (isDark) 0.45f else 0.35f)
                val mutedTone = lerp(dynamicScheme.secondary, containerTone, 0.65f)

                setVertex(0, 0, Offset(0f, 0f), accentSoft)
                setVertex(0, 1, Offset(0.5f, 0f), containerTone)
                setVertex(0, 2, Offset(1f, 0f), surfaceTone)

                setVertex(1, 0, Offset(0f, 0.5f), mutedTone)
                setVertex(1, 1, Offset(0.58f, 0.44f), containerTone)
                setVertex(1, 2, Offset(1f, 0.5f), accentSoft)

                setVertex(2, 0, Offset(0f, 1f), surfaceTone)
                setVertex(2, 1, Offset(0.5f, 1f), accentSoft)
                setVertex(2, 2, Offset(1f, 1f), accentDeep)
              }
            }

          Spacer(modifier = Modifier.matchParentSize().paint(meshPainter))
        } else if (themeVariant == ThemeVariant.Metro) {
          // Signature Metro checkerbox / Live Tile grid swatch
          Canvas(modifier = Modifier.fillMaxSize()) {
            val cols = 3
            val rows = 4
            val gap = 1.5.dp.toPx()
            val cw = (size.width - gap * (cols + 1)) / cols
            val ch = (size.height - gap * (rows + 1)) / rows
            drawRect(
              brush =
                Brush.linearGradient(
                  listOf(Color(0xFF00121F), Color(0xFF00263D), Color(0xFF003E59)),
                  Offset.Zero,
                  Offset(size.width, size.height),
                )
            )
            for (r in 0 until rows) {
              for (c in 0 until cols) {
                val checker = (r + c) % 2 == 0
                val tileColor =
                  if (checker) {
                    if ((r + c) % 4 == 0) Color(0x9920D5FF) else Color(0x8801CFD3)
                  } else {
                    Color(0x281EA2DD)
                  }
                val topLeft = Offset(gap + c * (cw + gap), gap + r * (ch + gap))
                drawRect(color = tileColor, topLeft = topLeft, size = Size(cw, ch))
                drawRect(
                  color = Color(0x4520D5FF),
                  topLeft = topLeft,
                  size = Size(cw, ch),
                  style = Stroke(width = 0.6.dp.toPx()),
                )
              }
            }
          }
        } else if (themeVariant == ThemeVariant.Fluent) {
          // Signature Fluent flowing silk waves swatch
          Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(
              brush =
                Brush.linearGradient(
                  listOf(Color(0xFF0B0D19), Color(0xFF10162A), Color(0xFF090B15)),
                  Offset.Zero,
                  Offset(w, h),
                )
            )
            drawCircle(
              brush =
                Brush.radialGradient(
                  listOf(Color(0x705267AB), Color.Transparent),
                  center = Offset(w * 0.8f, h * 0.25f),
                  radius = h * 0.7f,
                ),
              radius = h * 0.7f,
              center = Offset(w * 0.8f, h * 0.25f),
            )
            val waveColors = listOf(Color(0xFF976AFA), Color(0xFF3989FC), Color(0xFFFFD68D))
            val path = Path()
            waveColors.forEachIndexed { idx, color ->
              val phase = idx * 1.45f
              val mid = h * (0.34f + idx * 0.16f)
              val thickness = h * (0.14f + 0.02f * cos(phase))
              path.reset()
              for (k in 0..24) {
                val x = k / 24f
                val y = mid + h * (0.11f * sin(phase + x * 4.2f))
                if (k == 0) path.moveTo(0f, y) else path.lineTo(x * w, y)
              }
              drawPath(path, color.copy(alpha = 0.75f), style = Stroke(width = 1.1.dp.toPx()))
              for (k in 24 downTo 0) {
                val x = k / 24f
                val y = mid + h * (0.11f * sin(phase + x * 4.2f + 0.55f)) + thickness
                path.lineTo(x * w, y)
              }
              path.close()
              drawPath(
                path,
                brush =
                  Brush.verticalGradient(
                    listOf(Color.Transparent, color.copy(alpha = 0.34f), Color.Transparent),
                    startY = mid - h * 0.12f,
                    endY = mid + thickness + h * 0.12f,
                  ),
              )
            }
          }
        }

        val icon =
          when {
            themeVariant == ThemeVariant.Dynamic -> TwineIcons.FormatImageLeft
            themeVariant == ThemeVariant.SystemDynamic -> TwineIcons.Wallpaper
            themeVariant == ThemeVariant.Metro || themeVariant == ThemeVariant.Fluent ->
              if (selected) TwineIcons.Check else null
            themeVariant.isDarkModeOnly -> TwineIcons.DarkMode
            themeVariant.isLightModeOnly -> TwineIcons.LightMode
            selected -> TwineIcons.Check
            else -> null
          }

        if (icon != null) {
          val isPatterned =
            selected && (themeVariant == ThemeVariant.Metro || themeVariant == ThemeVariant.Fluent)
          Box(
            modifier =
              if (isPatterned) {
                Modifier.requiredSize(30.dp)
                  .clip(CircleShape)
                  .background(Color.Black.copy(alpha = 0.58f))
              } else {
                Modifier
              },
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = icon,
              contentDescription = null,
              tint = if (isPatterned) Color.White else contentColor,
              modifier = Modifier.requiredSize(if (isPatterned) 18.dp else 24.dp),
            )
          }
        }
      }
    }

    if (showLabel) {
      Spacer(Modifier.height(8.dp))

      val themeName =
        when (themeVariant) {
          ThemeVariant.Dynamic -> stringResource(Res.string.themeVariantDynamic)
          ThemeVariant.SystemDynamic -> stringResource(Res.string.themeVariantSystemDynamic)
          ThemeVariant.Metro -> "Metro"
          ThemeVariant.Fluent -> "Fluent"
          ThemeVariant.Solarized -> stringResource(Res.string.themeVariantSolarized)
          ThemeVariant.Forest -> stringResource(Res.string.themeVariantForest)
          ThemeVariant.Amber -> stringResource(Res.string.themeVariantAmber)
          ThemeVariant.Coral -> stringResource(Res.string.themeVariantCoral)
          ThemeVariant.Raspberry -> stringResource(Res.string.themeVariantRaspberry)
          ThemeVariant.Aqua -> stringResource(Res.string.themeVariantAqua)
          ThemeVariant.Skyline -> stringResource(Res.string.themeVariantSkyline)
          ThemeVariant.Parchment -> stringResource(Res.string.themeVariantParchment)
          ThemeVariant.Sepia -> stringResource(Res.string.themeVariantSepia)
          ThemeVariant.Slate -> stringResource(Res.string.themeVariantSlate)
          ThemeVariant.Lavender -> stringResource(Res.string.themeVariantLavender)
        }

      Text(
        modifier = Modifier.fillMaxWidth(),
        text = themeName,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color =
          if (selected) AppTheme.colorScheme.onSurface else AppTheme.colorScheme.onSurfaceVariant,
        minLines = 2,
        maxLines = 2,
        textAlign = TextAlign.Center,
      )
    }
  }
}

internal val LocalPreviewSystemDynamicColorScheme =
  staticCompositionLocalOf<((Boolean) -> AppColorScheme)?> { null }
