package io.github.kanakaiah.remora.ui.common

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.kanakaiah.remora.theme.RemoraCardBgElevated
import io.github.kanakaiah.remora.theme.RemoraTextMuted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

object BookCoverLoader {
    private val memoryCache = ConcurrentHashMap<String, ImageBitmap>()

    suspend fun loadCover(context: Context, bookKey: String, maxDecodeDimension: Int? = null): ImageBitmap? {
        val key = bookKey.lowercase().trim()
        val cacheKey = if (maxDecodeDimension == null) key else "$key@$maxDecodeDimension"
        memoryCache[cacheKey]?.let { return it }

        return withContext(Dispatchers.IO) {
            try {
                val options = BitmapFactory.Options().apply { inSampleSize = 1 }
                if (maxDecodeDimension != null) {
                    options.inJustDecodeBounds = true
                    context.assets.open("books/$key.png").use { BitmapFactory.decodeStream(it, null, options) }
                    options.inJustDecodeBounds = false
                    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxDecodeDimension.coerceAtLeast(1)) {
                        options.inSampleSize *= 2
                    }
                }
                context.assets.open("books/$key.png").use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream, null, options) ?: return@withContext null
                    val imgBitmap = bitmap.asImageBitmap()
                    memoryCache[cacheKey] = imgBitmap
                    imgBitmap
                }
            } catch (e: Exception) {
                null
            }
        }
    }
}

@Composable
fun BookCoverImage(
    bookKey: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    maxDecodeDimension: Int? = null
) {
    val context = LocalContext.current
    var imageBitmap by remember(bookKey, maxDecodeDimension) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(bookKey, maxDecodeDimension) {
        imageBitmap = BookCoverLoader.loadCover(context, bookKey, maxDecodeDimension)
    }

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap!!,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
            alignment = Alignment.TopCenter
        )
    } else {
        Box(
            modifier = modifier.background(RemoraCardBgElevated),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = bookKey.take(1).uppercase(),
                color = RemoraTextMuted,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
