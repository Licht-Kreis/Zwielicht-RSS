// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import android.content.Context
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.*
import androidx.media3.datasource.cache.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.io.File
import kotlinx.coroutines.awaitCancellation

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
    if (!failed)
      BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val fit =
          if (maxWidth / maxHeight > aspect) Modifier.fillMaxHeight().aspectRatio(aspect)
          else Modifier.fillMaxWidth().aspectRatio(aspect)
        AndroidView(
          modifier = fit,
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
