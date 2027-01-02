// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import android.graphics.Color
import android.util.Base64
import android.view.View
import android.webkit.WebView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*

internal actual val archiveRenderer = true

// Snapshot of https://licht-kreis.github.io/archive/ (ui/ambient.js?v=sky2 and
// ui/appearance.css?v=sky2). No feed HTML, bridges or remote resources.
@Composable
internal actual fun ArchiveSurface(metro: Boolean, motion: Boolean, modifier: Modifier) {
  val assets = LocalContext.current.assets
  val document by
    produceState<String?>(null, metro) {
      value =
        withContext(Dispatchers.IO) {
          fun asset(name: String) =
            assets.open("lichtkreis/ambient.$name").bufferedReader().use { it.readText() }
          val html =
            """<!doctype html><html data-theme="${if(metro)"metro" else "fluent"}" data-still="true">
     <head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
     <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'">
     <style>*{box-sizing:border-box}html,body{margin:0;overflow:hidden;width:100%;height:100%}
     ${asset("css")}</style></head><body class="archive-page"><div class="ambient" aria-hidden="true"></div>
     <script>${asset("js")}</script></body></html>"""
          html
        }
    }
  var active by remember(metro, motion) { mutableStateOf(motion) }
  if (motion)
    WhileMoving(metro) {
      active = true
      try {
        awaitCancellation()
      } finally {
        active = false
      }
    }
  val data = document ?: return
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  LaunchedEffect(active, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (!active) return@LaunchedEffect
    BackdropImpulseBus.impulses.collect { impulse ->
      val js =
        if (impulse.isTap) {
          """(function(){var w=window.innerWidth||1,h=window.innerHeight||1,x=${impulse.normalizedX}*w,y=${impulse.normalizedY}*h,t=document.body;var o={bubbles:true,cancelable:true,isPrimary:true,clientX:x,clientY:y,pointerId:1,pointerType:'mouse',button:0,buttons:0};t.dispatchEvent(new PointerEvent('pointerdown',Object.assign({},o,{buttons:1})));t.dispatchEvent(new PointerEvent('pointerup',o));})();"""
        } else {
          """(function(){var w=window.innerWidth||1,h=window.innerHeight||1,x=${impulse.normalizedX}*w,y=${impulse.normalizedY}*h,t=document.body;t.dispatchEvent(new PointerEvent('pointermove',{bubbles:true,clientX:x,clientY:y,isPrimary:true,pointerId:1,pointerType:'mouse',buttons:0}));})();"""
        }
      wv.evaluateJavascript(js, null)
    }
  }
  key(data) {
    AndroidView(
      modifier = modifier,
      factory = { context ->
        WebView(context.applicationContext).apply {
          webViewRef = this
          isFocusable = false
          isFocusableInTouchMode = false
          importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
          setBackgroundColor(Color.TRANSPARENT)
          settings.allowContentAccess = false
          settings.allowFileAccess = false
          settings.blockNetworkLoads = true
          settings.javaScriptEnabled = true
          webViewClient =
            object : android.webkit.WebViewClient() {
              override fun onPageFinished(view: WebView, url: String) {
                view.setMotion(active)
                if (active) {
                  view.evaluateJavascript(
                    "(function(){var t=document.documentElement;t.dataset.still='false';window.dispatchEvent(new Event('resize'));})();",
                    null,
                  )
                }
              }
            }
          loadData(
            Base64.encodeToString(
              data.replaceFirst("data-still=\"true\"", "data-still=\"${!active}\"").toByteArray(),
              Base64.NO_WRAP,
            ),
            "text/html",
            "base64",
          )
        }
      },
      update = { it.setMotion(active) },
      onReset = null,
      onRelease = {
        if (webViewRef === it) webViewRef = null
        it.stopLoading()
        it.webViewClient = android.webkit.WebViewClient()
        it.clearHistory()
        it.removeAllViews()
        (it.parent as? android.view.ViewGroup)?.removeView(it)
        it.destroy()
      },
    )
  }
}

private fun WebView.setMotion(active: Boolean) {
  evaluateJavascript("document.documentElement.dataset.still = '${!active}'", null)
}
