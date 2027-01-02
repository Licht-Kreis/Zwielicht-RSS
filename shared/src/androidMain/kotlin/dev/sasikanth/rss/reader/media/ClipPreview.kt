// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import android.content.Context
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.*
import androidx.media3.datasource.cache.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import dev.sasikanth.rss.reader.resources.icons.Pause
import dev.sasikanth.rss.reader.resources.icons.Play
import dev.sasikanth.rss.reader.resources.icons.TwineIcons
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
internal object ClipSources {
  private var cache: SimpleCache? = null

  @Synchronized
  fun factory(context: Context, url: String): DefaultMediaSourceFactory {
    val app = context.applicationContext
    if (!url.startsWith("https://")) return DefaultMediaSourceFactory(app)
    val shared =
      cache
        ?: SimpleCache(
            File(app.cacheDir, "video-previews"),
            LeastRecentlyUsedCacheEvictor(96L * 1024 * 1024),
            StandaloneDatabaseProvider(app),
          )
          .also { cache = it }
    return DefaultMediaSourceFactory(
      CacheDataSource.Factory()
        .setCache(shared)
        .setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory())
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    )
  }
}

@OptIn(UnstableApi::class)
@Composable
internal actual fun MutedClip(url: String, modifier: Modifier) {
  var active by remember { mutableStateOf(false) }
  WhileMoving(url) {
    active = true
    try {
      awaitCancellation()
    } finally {
      active = false
    }
  }
  if (!active) return
  key(url) {
    var aspect by remember { mutableFloatStateOf(16f / 9) }
    var failed by remember { mutableStateOf(false) }
    var firstFrameRendered by remember { mutableStateOf(false) }
    val videoAlpha by
      animateFloatAsState(
        targetValue = if (firstFrameRendered) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "mutedClipFade",
      )
    if (!failed)
      BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val fit =
          if (maxWidth / maxHeight > aspect) Modifier.fillMaxHeight().aspectRatio(aspect)
          else Modifier.fillMaxWidth().aspectRatio(aspect)
        AndroidView(
          modifier = fit.graphicsLayer { alpha = videoAlpha },
          factory = { context ->
            TextureView(context).apply {
              val player =
                ExoPlayer.Builder(context)
                  .setMediaSourceFactory(ClipSources.factory(context, url))
                  .build()
              tag = player
              player.setVideoTextureView(this)
              player.volume = 0f
              player.repeatMode = Player.REPEAT_MODE_ONE
              player.addListener(
                object : Player.Listener {
                  override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0)
                      aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                  }

                  override fun onRenderedFirstFrame() {
                    firstFrameRendered = true
                  }

                  override fun onPlayerError(error: PlaybackException) {
                    failed = true
                  }
                }
              )
              player.setMediaItem(MediaItem.fromUri(url))
              player.prepare()
              player.play()
            }
          },
          onReset = null,
          onRelease = { (it.tag as ExoPlayer).release() },
        )
      }
  }
}

private fun formatDurationMs(ms: Long): String {
  val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0) {
    "%d:%02d:%02d".format(hours, minutes, seconds)
  } else {
    "%d:%02d".format(minutes, seconds)
  }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
internal actual fun InlineVideoPlayer(
  url: String,
  modifier: Modifier,
  videoModifier: Modifier,
  rotationDegrees: Float,
  controlsVisible: Boolean,
  onFallback: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val currentOnFallback by rememberUpdatedState(onFallback)

  var aspect by remember(url) { mutableFloatStateOf(16f / 9f) }
  var isPlaying by remember(url) { mutableStateOf(true) }
  var isMuted by remember(url) { mutableStateOf(false) }
  var positionMs by remember(url) { mutableLongStateOf(0L) }
  var durationMs by remember(url) { mutableLongStateOf(0L) }
  var isScrubbing by remember(url) { mutableStateOf(false) }
  var scrubFraction by remember(url) { mutableFloatStateOf(0f) }
  var firstFrameRendered by remember(url) { mutableStateOf(false) }
  val videoAlpha by
    animateFloatAsState(
      targetValue = if (firstFrameRendered) 1f else 0f,
      animationSpec = tween(durationMillis = 220),
      label = "inlineVideoFade",
    )

  val exoPlayer =
    remember(url) {
      val savedPosition =
        context
          .getSharedPreferences("clip-positions", Context.MODE_PRIVATE)
          .getLong(mediaKey(url), 0L)
      val audioAttributes =
        AudioAttributes.Builder()
          .setUsage(C.USAGE_MEDIA)
          .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
          .build()

      ExoPlayer.Builder(context)
        .setMediaSourceFactory(ClipSources.factory(context, url))
        .setAudioAttributes(audioAttributes, true)
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
          addListener(
            object : Player.Listener {
              override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                  aspect =
                    (videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height).coerceIn(
                      0.25f,
                      4f,
                    )
                }
              }

              override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
              }

              override fun onPlaybackStateChanged(playbackState: Int) {
                if (duration > 0L) durationMs = duration
              }

              override fun onRenderedFirstFrame() {
                firstFrameRendered = true
              }

              override fun onPlayerError(error: PlaybackException) {
                currentOnFallback()
              }
            }
          )
          setMediaItem(MediaItem.fromUri(url), savedPosition)
          playWhenReady = true
          prepare()
        }
    }

  LaunchedEffect(exoPlayer, isScrubbing) {
    while (true) {
      if (!isScrubbing) {
        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
      }
      delay(250L)
    }
  }

  DisposableEffect(lifecycleOwner, exoPlayer, url) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_PAUSE -> exoPlayer.pause()
        Lifecycle.Event.ON_RESUME -> if (exoPlayer.playWhenReady) exoPlayer.play()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      if (exoPlayer.duration > 0 && exoPlayer.isCurrentMediaItemSeekable) {
        val positions = context.getSharedPreferences("clip-positions", Context.MODE_PRIVATE)
        val id = mediaKey(url)
        val edit = positions.edit()
        val point = resumePoint(exoPlayer.currentPosition, exoPlayer.duration)
        if (point == 0L) edit.remove(id)
        else {
          val keys = positions.all.keys
          if (keys.size >= 200 && id !in keys) edit.remove(keys.first())
          edit.putLong(id, point)
        }
        edit.apply()
      }
      exoPlayer.release()
    }
  }

  val normalizedAngle = ((rotationDegrees % 180f) + 180f) % 180f
  val isSideways = abs(normalizedAngle - 90f) < 45f

  BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
    val fitW = if (isSideways) maxHeight else maxWidth
    val fitH = if (isSideways) maxWidth else maxHeight
    val videoSizeMod =
      if (fitW / fitH > aspect) {
        Modifier.requiredHeight(fitH).aspectRatio(aspect)
      } else {
        Modifier.requiredWidth(fitW).aspectRatio(aspect)
      }

    // TextureView natively supports GPU rotation, pinch-zoom, and pan without SurfaceView clipping.
    AndroidView(
      modifier = videoSizeMod.then(videoModifier).graphicsLayer { alpha = videoAlpha },
      factory = { viewContext ->
        TextureView(viewContext).apply {
          keepScreenOn = true
          exoPlayer.setVideoTextureView(this)
        }
      },
      update = {},
      onRelease = { textureView -> exoPlayer.clearVideoTextureView(textureView) },
    )

    // Upright Compose playback controls anchored at the bottom (never rotated or zoomed).
    AnimatedVisibility(
      visible = controlsVisible,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier =
        Modifier.align(Alignment.BottomCenter)
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
      val safeDuration = durationMs.coerceAtLeast(1L)
      val displayProgress =
        if (isScrubbing) scrubFraction else (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
      val displayPosition = if (isScrubbing) (scrubFraction * safeDuration).toLong() else positionMs

      Column(
        modifier =
          Modifier.fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
      ) {
        val sliderState = rememberSliderState(value = displayProgress)
        LaunchedEffect(displayProgress, isScrubbing) {
          if (!isScrubbing) {
            sliderState.value = displayProgress
          }
        }
        Slider(
          state = sliderState,
          onValueChange = { value ->
            isScrubbing = true
            scrubFraction = value
            sliderState.value = value
          },
          onValueChangeFinished = {
            if (durationMs > 0L) {
              val target = (scrubFraction * durationMs).toLong().coerceIn(0L, durationMs)
              exoPlayer.seekTo(target)
              positionMs = target
            }
            isScrubbing = false
          },
          colors =
            SliderDefaults.colors(
              thumbColor = Color.White,
              activeTrackColor = Color.White,
              inactiveTrackColor = Color.White.copy(alpha = 0.30f),
            ),
          modifier = Modifier.fillMaxWidth().height(26.dp),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(
            onClick = {
              if (exoPlayer.isPlaying) {
                exoPlayer.playWhenReady = false
                exoPlayer.pause()
              } else {
                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                  exoPlayer.seekTo(0L)
                }
                exoPlayer.playWhenReady = true
                exoPlayer.play()
              }
            },
            modifier =
              Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)),
          ) {
            Icon(
              imageVector = if (isPlaying) TwineIcons.Pause else TwineIcons.Play,
              contentDescription = if (isPlaying) "Pause" else "Play",
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
          }
          Text(
            text = "${formatDurationMs(displayPosition)} / ${formatDurationMs(durationMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier.weight(1f),
          )
          Text(
            text = if (isMuted) "Muted" else "Audio",
            style = MaterialTheme.typography.labelSmall,
            color = if (isMuted) Color(0xFFFFD68D) else Color.White,
            modifier =
              Modifier.clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.16f))
                .clickable {
                  isMuted = !isMuted
                  exoPlayer.volume = if (isMuted) 0f else 1f
                }
                .padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }
    }
  }
}
