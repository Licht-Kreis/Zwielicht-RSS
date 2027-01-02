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

package dev.sasikanth.rss.reader.platform

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import dev.sasikanth.rss.reader.components.CircularIconButton
import dev.sasikanth.rss.reader.media.ClipSources
import dev.sasikanth.rss.reader.media.mediaKey
import dev.sasikanth.rss.reader.media.resumePoint
import dev.sasikanth.rss.reader.resources.icons.Close
import dev.sasikanth.rss.reader.resources.icons.TwineIcons
import dev.sasikanth.rss.reader.resources.icons.Website
import dev.sasikanth.rss.reader.ui.AppTheme
import org.jetbrains.compose.resources.stringResource
import twine.shared.generated.resources.Res
import twine.shared.generated.resources.buttonClose
import twine.shared.generated.resources.openInBrowser
import twine.shared.generated.resources.videoPlaybackError

private val CloseButtonScrim = Color.Black.copy(alpha = 0.65f)

private val DIRECT_MEDIA_EXTENSIONS =
  setOf("mp4", "m4v", "webm", "mov", "mkv", "avi", "ogv", "ogg", "3gp", "m3u8", "mpd", "clip")

private fun isDirectMediaUrl(url: String): Boolean {
  val clean = url.substringBefore('#').substringBefore('?').lowercase()
  val ext = clean.substringAfterLast('.', "")
  return ext in DIRECT_MEDIA_EXTENSIONS
}

private fun toEmbedVideoUrl(url: String): String {
  val uri = url.toUri()
  val host = (uri.host ?: "").lowercase()
  val path = uri.path ?: ""

  // YouTube watch / shorts / youtu.be / embed links
  if (host.contains("youtu.be")) {
    val id = path.trim('/').substringBefore('/').takeIf { it.isNotBlank() }
    if (id != null) {
      return "https://www.youtube-nocookie.com/embed/$id?autoplay=1&playsinline=1&rel=0"
    }
  }
  if (host.contains("youtube.com") || host.contains("youtube-nocookie.com")) {
    val id =
      when {
        path.startsWith("/watch") -> uri.getQueryParameter("v")
        path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
        path.startsWith("/live/") -> path.removePrefix("/live/").substringBefore('/')
        path.startsWith("/embed/") -> path.removePrefix("/embed/").substringBefore('/')
        else -> null
      }?.takeIf { it.isNotBlank() }
    if (id != null) {
      return "https://www.youtube-nocookie.com/embed/$id?autoplay=1&playsinline=1&rel=0"
    }
  }

  // Vimeo links
  if (host.contains("vimeo.com") && !host.contains("player.vimeo.com")) {
    val id = path.trim('/').substringBefore('/').takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
    if (id != null) {
      return "https://player.vimeo.com/video/$id?autoplay=1"
    }
  }

  return url
}

class VideoPlayerActivity : ComponentActivity() {

  private var exoPlayer: ExoPlayer? = null
  private var embeddedWebView: WebView? = null
  private var controlsVisible by mutableStateOf(true)
  private var playbackFailed by mutableStateOf(false)
  private var useWebFallback by mutableStateOf(false)
  private var customFullscreenView by mutableStateOf<View?>(null)
  private var customViewCallback: WebChromeClient.CustomViewCallback? = null

  @SuppressLint("SetJavaScriptEnabled")
  @OptIn(UnstableApi::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val videoUrl = intent.getStringExtra(EXTRA_VIDEO_URL)
    val localGallery =
      android.net.Uri.fromFile(java.io.File(noBackupFilesDir, "gallery")).toString() + "/"
    val isLocalClip =
      videoUrl != null &&
        videoUrl.startsWith(localGallery) &&
        videoUrl.removePrefix(localGallery).matches(Regex("[a-f0-9]{64}[.]clip"))
    if (
      videoUrl.isNullOrBlank() ||
        !(videoUrl.startsWith("https://", true) ||
          videoUrl.startsWith("http://", true) ||
          isLocalClip)
    ) {
      finish()
      return
    }

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
    )

    val insetsController =
      WindowInsetsControllerCompat(window, window.decorView).apply {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      }

    val startWithWebPlayer = !isLocalClip && !isDirectMediaUrl(videoUrl)
    useWebFallback = startWithWebPlayer
    val embedUrl = toEmbedVideoUrl(videoUrl)

    if (!startWithWebPlayer) {
      val mediaSourceFactory = ClipSources.factory(this, videoUrl)
      val savedPosition =
        getSharedPreferences("clip-positions", MODE_PRIVATE).getLong(mediaKey(videoUrl), 0L)
      val audioAttributes =
        AudioAttributes.Builder()
          .setUsage(C.USAGE_MEDIA)
          .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
          .build()

      exoPlayer =
        ExoPlayer.Builder(this)
          .setMediaSourceFactory(mediaSourceFactory)
          .setAudioAttributes(audioAttributes, true)
          .setHandleAudioBecomingNoisy(true)
          .build()
          .apply {
            addListener(
              object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                  if (!isLocalClip) {
                    // Seamlessly retry inside the in-app WebView player before showing error
                    release()
                    exoPlayer = null
                    useWebFallback = true
                    controlsVisible = true
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                  } else {
                    playbackFailed = true
                    controlsVisible = true
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                  }
                }
              }
            )
            setMediaItem(MediaItem.fromUri(videoUrl), savedPosition)
            playWhenReady = true
            prepare()
          }
    }

    setContent {
      AppTheme(useDarkTheme = true) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
          val activePlayer = exoPlayer
          if (!useWebFallback && activePlayer != null) {
            AndroidView(
              modifier = Modifier.fillMaxSize(),
              factory = { context ->
                PlayerView(context).apply {
                  this.player = activePlayer
                  keepScreenOn = true
                  useController = true
                  setShowNextButton(false)
                  setShowPreviousButton(false)
                  setControllerVisibilityListener(
                    PlayerView.ControllerVisibilityListener { visibility ->
                      val isVisible = visibility == View.VISIBLE
                      controlsVisible = isVisible
                      if (isVisible) {
                        insetsController.show(WindowInsetsCompat.Type.systemBars())
                      } else {
                        insetsController.hide(WindowInsetsCompat.Type.systemBars())
                      }
                    }
                  )
                }
              },
            )
          } else if (useWebFallback) {
            AndroidView(
              modifier = Modifier.fillMaxSize().statusBarsPadding(),
              factory = { context ->
                WebView(context).apply {
                  setBackgroundColor(AndroidColor.BLACK)
                  keepScreenOn = true
                  settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                  }
                  webViewClient =
                    object : WebViewClient() {
                      override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                      ): Boolean = false
                    }
                  webChromeClient =
                    object : WebChromeClient() {
                      override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                        customFullscreenView = view
                        customViewCallback = callback
                        insetsController.hide(WindowInsetsCompat.Type.systemBars())
                      }

                      override fun onHideCustomView() {
                        customFullscreenView = null
                        customViewCallback?.onCustomViewHidden()
                        customViewCallback = null
                        insetsController.show(WindowInsetsCompat.Type.systemBars())
                      }
                    }
                  embeddedWebView = this
                  loadUrl(embedUrl)
                }
              },
            )
          }

          customFullscreenView?.let { fsView ->
            AndroidView(
              modifier = Modifier.fillMaxSize().background(Color.Black),
              factory = { context ->
                FrameLayout(context).apply {
                  (fsView.parent as? ViewGroup)?.removeView(fsView)
                  addView(
                    fsView,
                    FrameLayout.LayoutParams(
                      ViewGroup.LayoutParams.MATCH_PARENT,
                      ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                  )
                }
              },
            )
          }

          if (playbackFailed) {
            Column(
              modifier = Modifier.align(Alignment.Center).padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              Text(
                text = stringResource(Res.string.videoPlaybackError),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
              )

              if (!videoUrl.startsWith("file:")) {
                Button(
                  onClick = { openExternally(videoUrl) },
                  colors =
                    ButtonDefaults.buttonColors(
                      containerColor = Color.White,
                      contentColor = Color.Black,
                    ),
                ) {
                  Text(text = stringResource(Res.string.openInBrowser))
                }
              }
            }
          }

          AnimatedVisibility(
            visible =
              (controlsVisible || playbackFailed || useWebFallback) && customFullscreenView == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier =
              Modifier.align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(16.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              CircularIconButton(
                icon = TwineIcons.Close,
                label = stringResource(Res.string.buttonClose),
                backgroundColor = CloseButtonScrim,
                contentColor = Color.White,
                onClick = ::finish,
              )
              if (!videoUrl.startsWith("file:")) {
                CircularIconButton(
                  icon = TwineIcons.Website,
                  label = stringResource(Res.string.openInBrowser),
                  backgroundColor = CloseButtonScrim,
                  contentColor = Color.White,
                  onClick = { openExternally(videoUrl) },
                )
              }
            }
          }
        }
      }
    }
  }

  private fun openExternally(url: String) {
    try {
      startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: android.content.ActivityNotFoundException) {
      android.util.Log.w("VideoPlayer", "No handler for external video playback")
    } catch (_: SecurityException) {
      android.util.Log.w("VideoPlayer", "External playback is restricted")
    }
  }

  override fun onPause() {
    super.onPause()
    embeddedWebView?.onPause()
    exoPlayer?.let { player ->
      player.pause()
      val url = intent.getStringExtra(EXTRA_VIDEO_URL) ?: return
      if (player.duration <= 0 || !player.isCurrentMediaItemSeekable) return
      val positions = getSharedPreferences("clip-positions", MODE_PRIVATE)
      val id = mediaKey(url)
      val edit = positions.edit()
      val point = resumePoint(player.currentPosition, player.duration)
      if (point == 0L) edit.remove(id)
      else {
        val keys = positions.all.keys
        if (keys.size >= 200 && id !in keys) edit.remove(keys.first())
        edit.putLong(id, point)
      }
      edit.apply()
    }
  }

  override fun onResume() {
    super.onResume()
    embeddedWebView?.onResume()
  }

  override fun onDestroy() {
    customViewCallback?.onCustomViewHidden()
    customViewCallback = null
    embeddedWebView?.apply {
      stopLoading()
      loadUrl("about:blank")
      destroy()
    }
    embeddedWebView = null
    exoPlayer?.release()
    exoPlayer = null
    super.onDestroy()
  }

  companion object {
    private const val EXTRA_VIDEO_URL = "extra_video_url"

    fun createIntent(context: Context, videoUrl: String): Intent {
      return Intent(context, VideoPlayerActivity::class.java).apply {
        putExtra(EXTRA_VIDEO_URL, videoUrl)
      }
    }
  }
}
