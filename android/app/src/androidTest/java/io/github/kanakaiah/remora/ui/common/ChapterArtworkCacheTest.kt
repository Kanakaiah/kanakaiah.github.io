package io.github.kanakaiah.remora.ui.common

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

// AtomicFile replacement must run on Android: Windows rename semantics differ.
@RunWith(AndroidJUnit4::class)
class ChapterArtworkCacheTest {
    @get:Rule val temporary = TemporaryFolder()
    private fun png(color: Int): ByteArray = ByteArrayOutputStream().use { output ->
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        bitmap.recycle()
        output.toByteArray()
    }

    @Test fun oldUnversionedCacheIsShownThenReplaced() = runBlocking {
        val old = png(Color.RED)
        val fresh = png(Color.BLUE)
        val file = File(temporary.root, "job_ch1.img").apply { writeBytes(old) }
        val observed = mutableListOf<Int>()
        val cache = ChapterArtworkCache(temporary.root, fetch = {
            assertEquals(listOf(Color.RED), observed)
            assertNull(it.etag)
            ArtworkResponse(200, fresh, "new-version")
        })
        assertEquals(Color.BLUE, cache.load("Job", 1) { observed += it.getPixel(0, 0) }!!.getPixel(0, 0))
        assertArrayEquals(fresh, file.readBytes())
    }

    @Test fun memoryExpiresAndConditionalRequestKeepsUnchangedImage() = runBlocking {
        var time = 1_000L
        var calls = 0
        val bytes = png(Color.BLUE)
        val cache = ChapterArtworkCache(temporary.root, now = { time }, fetch = {
            calls++
            if (calls == 1) ArtworkResponse(200, bytes, "v1", "server-date") else {
                assertEquals("v1", it.etag)
                assertEquals("server-date", it.modified)
                ArtworkResponse(304)
            }
        })
        val first = cache.load("job", 1)
        assertSame(first, cache.load("job", 1))
        assertEquals(1, calls)
        time += 300_001
        assertSame(first, cache.load("job", 1))
        assertEquals(2, calls)
        assertArrayEquals(bytes, File(temporary.root, "job_ch1.img").readBytes())
    }

    @Test fun newSessionRevalidatesDiskAndGetsChangedArtwork() = runBlocking {
        ChapterArtworkCache(temporary.root, fetch = { ArtworkResponse(200, png(Color.RED), "v1") }).load("job", 1)
        val restarted = ChapterArtworkCache(temporary.root, fetch = {
            assertEquals("v1", it.etag)
            ArtworkResponse(200, png(Color.BLUE), "v2")
        })
        assertEquals(Color.BLUE, restarted.load("job", 1)!!.getPixel(0, 0))
    }

    @Test fun offlineAndInvalidResponsesPreserveUsableDiskCopy() = runBlocking {
        val bytes = png(Color.RED)
        val file = File(temporary.root, "job_ch1.img").apply { writeBytes(bytes) }
        val offline = ChapterArtworkCache(temporary.root, fetch = { throw IOException("offline") })
        assertEquals(Color.RED, offline.load("job", 1)!!.getPixel(0, 0))
        val invalid = ChapterArtworkCache(temporary.root, fetch = { ArtworkResponse(200, "not an image".toByteArray()) })
        assertEquals(Color.RED, invalid.load("job", 1)!!.getPixel(0, 0))
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test fun jpgFallbackDoesNotHideNewPngOrLeakValidators() = runBlocking {
        val requests = mutableListOf<ArtworkRequest>()
        ChapterArtworkCache(temporary.root, fetch = {
            requests += it
            if (it.url.endsWith(".png")) ArtworkResponse(404) else ArtworkResponse(200, png(Color.RED), "jpg-v1")
        }).load("job", 1)
        assertEquals(2, requests.size)
        val restarted = ChapterArtworkCache(temporary.root, fetch = {
            assertTrue(it.url.endsWith(".png"))
            assertNull(it.etag)
            ArtworkResponse(200, png(Color.BLUE), "png-v1")
        })
        assertEquals(Color.BLUE, restarted.load("job", 1)!!.getPixel(0, 0))
    }

    @Test fun missingOrCorruptImageDoesNotSendStaleValidators() = runBlocking {
        ChapterArtworkCache(temporary.root, fetch = { ArtworkResponse(200, png(Color.RED), "v1") }).load("job", 1)
        File(temporary.root, "job_ch1.img").writeText("broken")
        val restarted = ChapterArtworkCache(temporary.root, fetch = {
            assertNull(it.etag)
            ArtworkResponse(200, png(Color.BLUE))
        })
        assertEquals(Color.BLUE, restarted.load("job", 1)!!.getPixel(0, 0))
    }

    @Test fun cancellationIsNotSilencedAndDoesNotOverwriteArtwork() = runBlocking {
        val bytes = png(Color.RED)
        val file = File(temporary.root, "job_ch1.img").apply { writeBytes(bytes) }
        val cache = ChapterArtworkCache(temporary.root, fetch = { throw CancellationException("screen closed") })
        try {
            cache.load("job", 1)
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertArrayEquals(bytes, file.readBytes())
        }
    }
}
