// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dev.sasikanth.rss.reader.core.model.local.ResolvedPost
import dev.sasikanth.rss.reader.platform.LocalVideoPlayer
import dev.sasikanth.rss.reader.settings.ui.SettingsSwitchItem
import dev.sasikanth.rss.reader.ui.LocalPostSharedTransitionState
import dev.sasikanth.rss.reader.ui.LocalSharedTransitionScope
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.stringResource
import twine.shared.generated.resources.*

private data class Page(
  val id: String,
  val title: String,
  val cover: String?,
  val post: ResolvedPost?,
  val entries: List<Attachment>,
)

@Composable
internal actual fun MediaTools(post: ResolvedPost?, media: List<Attachment>, index: Int) {
  val context = LocalContext.current
  val preferences =
    remember(context) { context.getSharedPreferences("media-options", Context.MODE_PRIVATE) }
  var autoplay by remember { mutableStateOf(preferences.getBoolean("muted", false)) }
  var original by remember { mutableStateOf(preferences.getBoolean("original", false)) }
  val snapshot = LocalBrowsePosts.current
  var open by rememberSaveable(post?.id) { mutableStateOf(false) }
  if (post == null) {
    SettingsSwitchItem(
      title = stringResource(Res.string.clipMotion),
      subtitle = stringResource(Res.string.clipHint),
      checked = autoplay,
      onValueChange = {
        autoplay = it
        preferences.edit().putBoolean("muted", it).apply()
      },
    )
    SettingsSwitchItem(
      title = stringResource(Res.string.originalPhotos),
      subtitle = stringResource(Res.string.originalHint),
      checked = original,
      onValueChange = {
        original = it
        preferences.edit().putBoolean("original", it).apply()
      },
    )
    TextButton(onClick = { open = true }) { Text(stringResource(Res.string.offlineShelf)) }
  } else {
    Row(verticalAlignment = Alignment.CenterVertically) {
      TextButton(onClick = { open = true }) { Text(stringResource(Res.string.browseLoaded)) }
      SaveAction(media[index], original)
    }
  }
  if (open) {
    val rows =
      remember(post?.id) {
        if (post == null) emptyList()
        else
          (snapshot() + post)
            .distinctBy { it.id }
            .mapNotNull { row ->
              val lead = row.imageUrl?.takeIf { it.startsWith("https://") }
              if (row.id == post.id) Page(post.id, post.title, media[index].preview, post, media)
              else if (lead != null) Page(row.id, row.title, lead, row, emptyList()) else null
            }
      }
    Dialog(
      onDismissRequest = { open = false },
      properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
      CompositionLocalProvider(
        LocalSharedTransitionScope provides null,
        LocalPostSharedTransitionState provides null,
      ) {
        Browser(
          rows,
          post?.id,
          index,
          preferences.getBoolean("muted", false),
          preferences.getBoolean("original", false),
        ) {
          open = false
        }
      }
    }
  }
}

@Composable
private fun SaveAction(item: Attachment, original: Boolean) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  val success = stringResource(Res.string.keptMedia)
  val failure = stringResource(Res.string.failedMedia)
  TextButton(
    enabled = !busy,
    onClick = {
      busy = true
      scope.launch {
        try {
          context.keep(item, original)
          Toast.makeText(context, success, Toast.LENGTH_SHORT).show()
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          Toast.makeText(context, failure, Toast.LENGTH_LONG).show()
        } finally {
          busy = false
        }
      }
    },
  ) {
    if (busy) CircularProgressIndicator(Modifier.size(18.dp))
    else Text(stringResource(Res.string.keepMedia))
  }
}

@Composable
private fun Browser(
  initial: List<Page>,
  start: String?,
  initialIndex: Int,
  autoplay: Boolean,
  original: Boolean,
  close: () -> Unit,
) {
  val context = LocalContext.current
  var generation by remember { mutableIntStateOf(0) }
  val pages by
    produceState<List<Page>?>(if (start == null) null else initial, generation) {
      if (start == null)
        value = context.savedMedia().map { Page(it.url, "", it.preview, null, listOf(it)) }
    }
  var selection by rememberSaveable { mutableStateOf(start) }
  val player = LocalVideoPlayer.current
  val library = LocalLibrary.current
  val scope = rememberCoroutineScope()
  val failure = stringResource(Res.string.deleteCopyFailed)
  Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
    val rows = pages
    if (selection == null || rows.isNullOrEmpty()) {
      Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          stringResource(if (start == null) Res.string.offlineShelf else Res.string.browseLoaded),
          Modifier.weight(1f),
          color = Color.White,
        )
        TextButton(onClick = close) {
          Text(stringResource(Res.string.buttonClose), color = Color.White)
        }
      }
      if (rows == null) CircularProgressIndicator()
      else if (rows.isEmpty())
        Text(stringResource(Res.string.shelfEmpty), Modifier.padding(16.dp), color = Color.White)
      else
        LazyVerticalStaggeredGrid(
          columns = StaggeredGridCells.Adaptive(156.dp),
          contentPadding = PaddingValues(8.dp),
          verticalItemSpacing = 8.dp,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(rows, key = { it.id }) { row -> Thumbnail(row) { selection = row.id } }
        }
    } else {
      val pager =
        rememberPagerState(
          initialPage = rows.indexOfFirst { it.id == selection }.coerceAtLeast(0)
        ) {
          rows.size
        }
      val current = rows[pager.currentPage.coerceIn(rows.indices)]
      var locked by remember { mutableStateOf<String?>(null) }
      var confirm by remember { mutableStateOf(false) }
      if (confirm) {
        AlertDialog(
          onDismissRequest = { confirm = false },
          title = { Text(stringResource(Res.string.removeMedia)) },
          confirmButton = {
            TextButton(
              onClick = {
                confirm = false
                scope.launch {
                  if (context.removeCopy(current.entries.first())) {
                    selection = null
                    generation++
                  } else Toast.makeText(context, failure, Toast.LENGTH_SHORT).show()
                }
              }
            ) {
              Text(stringResource(Res.string.delete))
            }
          },
          dismissButton = {
            TextButton(onClick = { confirm = false }) {
              Text(stringResource(Res.string.buttonCancel))
            }
          },
        )
      }
      Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(onClick = { selection = null }) {
          Text(stringResource(Res.string.mediaGrid), color = Color.White)
        }
        Text(
          "${pager.currentPage+1} / ${rows.size}  " + current.title,
          Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          color = Color.White,
        )
        if (start == null)
          TextButton(onClick = { confirm = true }) {
            Text(stringResource(Res.string.delete), color = Color.White)
          }
      }
      val next = rows.getOrNull(pager.settledPage + 1)?.cover
      DisposableEffect(next) {
        val request =
          next?.let {
            SingletonImageLoader.get(context)
              .enqueue(ImageRequest.Builder(context).data(it).size(960, 960).build())
          }
        onDispose { request?.dispose() }
      }
      VerticalPager(
        state = pager,
        key = { rows[it].id },
        userScrollEnabled = locked != current.id,
        modifier = Modifier.weight(1f),
      ) { position ->
        val row = rows[position]
        val entries by
          produceState(row.entries, row.id) {
            if (value.isEmpty() && row.post != null) {
              val loaded =
                try {
                  library?.load(row.post).orEmpty()
                } catch (e: CancellationException) {
                  throw e
                } catch (_: Exception) {
                  emptyList()
                }
              value = loaded.ifEmpty { listOfNotNull(row.cover?.let { Attachment(it) }) }
            }
          }
        if (entries.isEmpty()) CircularProgressIndicator()
        else {
          var index by
            rememberSaveable(row.id) {
              mutableIntStateOf(if (row.id == start) initialIndex.coerceIn(entries.indices) else 0)
            }
          Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f)) {
              GalleryPages(
                entries,
                index,
                { index = it },
                if (start == null) ({ selection = null }) else close,
                { player.play(it.src) },
                autoplay =
                  autoplay &&
                    !confirm &&
                    pager.settledPage == position &&
                    !pager.isScrollInProgress,
                onZoom = { if (it) locked = row.id else if (locked == row.id) locked = null },
              )
            }
            if (start != null) SaveAction(entries[index.coerceIn(entries.indices)], original)
          }
        }
      }
    }
  }
}

@Composable
private fun Thumbnail(row: Page, open: () -> Unit) {
  val label =
    row.title.ifBlank {
      stringResource(
        if (row.entries.firstOrNull()?.video == true) Res.string.galleryWatch
        else Res.string.galleryOpen
      )
    }
  val model by
    produceState<Any?>(row.cover, row.id) {
      if (row.cover == null && row.post == null) {
        value =
          withContext(Dispatchers.IO) {
            val reader = MediaMetadataRetriever()
            try {
              reader.setDataSource(requireNotNull(Uri.parse(row.id).path))
              reader.getScaledFrameAtTime(
                2000000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                480,
                480,
              )
            } catch (_: Exception) {
              null
            } finally {
              reader.release()
            }
          }
      }
    }
  Box(
    Modifier.fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(Color(0xff19202c))
      .semantics { contentDescription = label }
      .clickable(onClick = open)
      .heightIn(min = 100.dp),
    contentAlignment = Alignment.Center,
  ) {
    if (model != null)
      AsyncImage(
        model,
        row.title,
        Modifier.fillMaxWidth().heightIn(max = 380.dp),
        contentScale = ContentScale.Fit,
      )
    if (row.entries.firstOrNull()?.video == true)
      Text("▶", Modifier.background(Color.Black.copy(.64f)).padding(10.dp), color = Color.White)
    if (row.title.isNotEmpty())
      Text(
        row.title,
        Modifier.align(Alignment.BottomCenter)
          .fillMaxWidth()
          .background(Color.Black.copy(.66f))
          .padding(8.dp),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        color = Color.White,
      )
  }
}
