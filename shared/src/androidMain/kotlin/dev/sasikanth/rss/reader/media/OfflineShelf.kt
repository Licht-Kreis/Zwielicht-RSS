// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.media

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*

internal fun mediaKey(url: String): String =
  MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") {
    "%02x".format(it)
  }

private fun Context.shelf() = File(noBackupFilesDir, "gallery")

internal suspend fun Context.savedMedia() =
  withContext(Dispatchers.IO) {
    shelf()
      .listFiles()
      .orEmpty()
      .filter { it.extension in setOf("clip", "photo") }
      .sortedByDescending { it.lastModified() }
      .map { Attachment(Uri.fromFile(it).toString(), video = it.extension == "clip") }
  }

internal suspend fun Context.removeCopy(item: Attachment) =
  withContext(Dispatchers.IO) {
    val file = File(requireNotNull(Uri.parse(item.url).path))
    file.parentFile == shelf() && file.delete()
  }

// Never expose a partial file to the gallery. Only direct media is supported.
internal suspend fun Context.keep(item: Attachment, original: Boolean) =
  withContext(Dispatchers.IO) {
    val source = if (item.video) item.url else offlineVariant(item.url, original)
    require(source.startsWith("https://"))
    val dir = shelf().apply { mkdirs() }
    val dest = File(dir, mediaKey(source) + if (item.video) ".clip" else ".photo")
    if (dest.isFile) return@withContext
    val limit = if (item.video) 512L * 1024 * 1024 else 48L * 1024 * 1024
    val connection = URI(source).toURL().openConnection() as HttpsURLConnection
    val tmp = File.createTempFile("incoming", ".part", dir)
    try {
      connection.connectTimeout = 12000
      connection.readTimeout = 18000
      connection.setRequestProperty("Accept-Encoding", "identity")
      check(connection.responseCode == 200 && connection.url.protocol == "https")
      val length = connection.getHeaderField("Content-Length")?.toLongOrNull()
      check(length == null || length in 1..limit)
      val type = connection.contentType.orEmpty().substringBefore(';')
      check(
        type.startsWith(if (item.video) "video/" else "image/") ||
          type == "application/octet-stream"
      )
      connection.inputStream.use { input ->
        tmp.outputStream().buffered().use { out ->
          val buffer = ByteArray(65536)
          var count = 0L
          while (true) {
            ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            count += n
            check(count <= limit)
            out.write(buffer, 0, n)
          }
          check(count > 0 && (length == null || count == length))
        }
      }
      if (item.video) {
        val info = MediaMetadataRetriever()
        try {
          info.setDataSource(tmp.path)
          check(info.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
        } finally {
          info.release()
        }
      } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tmp.path, bounds)
        check(bounds.outWidth > 0 && bounds.outHeight > 0)
      }
      ensureActive()
      check(tmp.renameTo(dest))
    } finally {
      connection.disconnect()
      tmp.delete()
    }
  }
