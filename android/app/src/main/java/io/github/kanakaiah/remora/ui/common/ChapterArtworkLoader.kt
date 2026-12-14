package io.github.kanakaiah.remora.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

object ChapterArtworkLoader {
    private var cache: ChapterArtworkCache? = null

    suspend fun loadChapterArtwork(
        context: Context, bookKey: String, chapter: Int,
        onCached: (ImageBitmap) -> Unit = {}
    ): ImageBitmap? {
        val store = synchronized(this) {
            cache ?: ChapterArtworkCache(File(context.cacheDir, "chapter_artwork")).also { cache = it }
        }
        return store.load(bookKey, chapter) { bitmap ->
            withContext(Dispatchers.Main) { onCached(bitmap.asImageBitmap()) }
        }?.asImageBitmap()
    }
}

internal data class ArtworkRequest(val url: String, val etag: String? = null, val modified: String? = null)
internal data class ArtworkResponse(val status: Int, val bytes: ByteArray = byteArrayOf(), val etag: String? = null, val modified: String? = null)

/** A new process always revalidates disk images; recently checked memory entries avoid repeat requests. */
internal class ChapterArtworkCache(
    private val directory: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val fetch: suspend (ArtworkRequest) -> ArtworkResponse = ::fetchChapterArtwork
) {
    private data class Entry(val bitmap: Bitmap, val retryAt: Long)
    private val memory = object : LruCache<String, Entry>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Entry) = value.bitmap.allocationByteCount
    }
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun load(bookKey: String, chapter: Int, onCached: suspend (Bitmap) -> Unit = {}): Bitmap? = withContext(Dispatchers.IO) {
        val slug = bookKey.lowercase().trim()
        if (!slug.matches(Regex("[a-z0-9_-]+")) || chapter < 1) return@withContext null
        val key = "${slug}_ch$chapter"
        locks.getOrPut(key) { Mutex() }.withLock {
            val remembered = memory.get(key)
            if (remembered != null && now() < remembered.retryAt) return@withLock remembered.bitmap
            directory.mkdirs()
            val imageFile = AtomicFile(File(directory, "$key.img"))
            val metadataFile = AtomicFile(File(directory, "$key.properties"))
            val cached = remembered?.bitmap ?: runCatching { decodeArtwork(imageFile.readFully()) }.getOrNull()
            if (cached != null) onCached(cached)
            val metadata = Properties().apply {
                runCatching { metadataFile.openRead().use { load(it) } }
            }
            for (extension in listOf("png", "jpg")) {
                val url = "https://kanakaiah.github.io/chapters/$slug/ch$chapter.$extension"
                val canValidate = cached != null && metadata.getProperty("url") == url
                try {
                    currentCoroutineContext().ensureActive()
                    val response = fetch(ArtworkRequest(url,
                        if (canValidate) metadata.getProperty("etag") else null,
                        if (canValidate) metadata.getProperty("modified") else null))
                    currentCoroutineContext().ensureActive()
                    if (response.status == 304 && canValidate) {
                        memory.put(key, Entry(cached, now() + 5 * 60_000))
                        return@withLock cached
                    }
                    if (response.status == 200) {
                        val decoded = decodeArtwork(response.bytes)
                        if (decoded != null) {
                            // Never replace a usable offline image with an error page or partial download.
                            runCatching {
                                imageFile.writeSafely(response.bytes)
                                val updated = Properties().apply {
                                    setProperty("url", url)
                                    response.etag?.let { setProperty("etag", it) }
                                    response.modified?.let { setProperty("modified", it) }
                                }
                                val bytes = java.io.ByteArrayOutputStream().use { output ->
                                    updated.store(output, null)
                                    output.toByteArray()
                                }
                                metadataFile.writeSafely(bytes)
                            }
                            memory.put(key, Entry(decoded, now() + 5 * 60_000))
                            return@withLock decoded
                        }
                    }
                    // Don't replace cached PNG artwork with an older JPG after a transient server error.
                    if (cached != null && response.status != 404 && response.status != 410) break
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (cached != null) break
                }
            }
            if (cached != null) memory.put(key, Entry(cached, now() + 60_000))
            cached
        }
    }
}

private fun AtomicFile.writeSafely(bytes: ByteArray) {
    val output = startWrite()
    try {
        output.write(bytes)
        finishWrite(output)
    } catch (error: Exception) {
        failWrite(output)
        throw error
    }
}

private fun decodeArtwork(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = 1 }
    while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 1536) options.inSampleSize *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

private fun fetchChapterArtwork(request: ArtworkRequest): ArtworkResponse {
    val connection = (URL(request.url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000
        readTimeout = 8000
        useCaches = false
        setRequestProperty("Cache-Control", "no-cache")
        setRequestProperty("User-Agent", "Remora-Android/1.0")
        request.etag?.let { setRequestProperty("If-None-Match", it) }
        request.modified?.let { setRequestProperty("If-Modified-Since", it) }
    }
    return try {
        val status = connection.responseCode
        ArtworkResponse(status,
            if (status == 200) connection.inputStream.use { it.readBytes() } else byteArrayOf(),
            connection.getHeaderField("ETag"), connection.getHeaderField("Last-Modified"))
    } finally {
        connection.disconnect()
    }
}
