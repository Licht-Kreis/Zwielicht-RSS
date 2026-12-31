// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import androidx.compose.runtime.*
import androidx.compose.ui.MotionDurationScale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.sasikanth.rss.reader.core.model.local.ResolvedPost
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import dev.sasikanth.rss.reader.data.repository.PostContentRepository
import dev.sasikanth.rss.reader.data.repository.SettingsRepository.VisualOptions
import dev.sasikanth.rss.reader.utils.LocalBlockImage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.firstOrNull

internal class MediaLibrary(private val posts: PostContentRepository) {
  private val parser = Dispatchers.Default.limitedParallelism(2)
  var openedFace: Pair<String, String>? = null

  suspend fun load(post: ResolvedPost): List<Attachment> {
    val content = posts.postContent(post.id).firstOrNull() ?: return emptyList()
    return withContext(parser) {
      try {
        parseAttachments(
          content.feedContent?.ifBlank { null } ?: content.articleContent,
          post.imageUrl,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        emptyList()
      }
    }
  }
}

@Composable
internal fun rememberAttachments(post: ResolvedPost): List<Attachment> {
  val source = LocalLibrary.current
  if (source == null || LocalBlockImage.current) return emptyList()
  return key(post.id, post.imageUrl, post.date) {
    produceState<List<Attachment>>(emptyList(), source) { value = source.load(post) }.value
  }
}

@Composable
internal fun WhileMoving(key: Any, run: suspend () -> Unit) {
  val owner = LocalLifecycleOwner.current
  val latest by rememberUpdatedState(run)
  LaunchedEffect(owner, key) {
    owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      val scale = coroutineContext[MotionDurationScale]
      snapshotFlow { (scale?.scaleFactor ?: 1f) > 0f }
        .collectLatest { allowed -> if (allowed) latest() }
    }
  }
}

internal data class Visuals(
  val options: VisualOptions,
  val variant: ThemeVariant,
  val update: (VisualOptions) -> Unit,
) {
  val supportsScene: Boolean
    get() = variant == ThemeVariant.Metro || variant == ThemeVariant.Fluent
}

internal val LocalVisuals = compositionLocalOf { Visuals(VisualOptions(), ThemeVariant.Dynamic) {} }
internal val LocalLibrary = staticCompositionLocalOf<MediaLibrary?> { null }
