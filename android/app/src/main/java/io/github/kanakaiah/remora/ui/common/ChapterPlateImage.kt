package io.github.kanakaiah.remora.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kanakaiah.remora.theme.*

@Composable
fun ChapterPlateImage(
    bookKey: String,
    chapter: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    var imageBitmap by remember(bookKey, chapter) { mutableStateOf<ImageBitmap?>(null) }
    var isLoading by remember(bookKey, chapter) { mutableStateOf(true) }

    LaunchedEffect(bookKey, chapter) {
        isLoading = true
        imageBitmap = ChapterArtworkLoader.loadChapterArtwork(context, bookKey, chapter) { cached ->
            imageBitmap = cached
            isLoading = false
        }
        isLoading = false
    }

    Box(
        modifier = modifier
            .background(RemoraCardBgElevated)
            .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap!!,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
                alignment = Alignment.TopCenter
            )
        } else {
            // Elegant placeholder numeral plate
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                        color = RemoraAccent.copy(alpha = 0.5f)
                    )
                } else {
                    Text(
                        text = chapter.toString(),
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold,
                        color = RemoraTextMuted.copy(alpha = 0.25f)
                    )
                }
            }
        }

        // Top-left chapter numeral badge
        Box(
            modifier = Modifier
                .padding(8.dp)
                .sizeIn(minWidth = 28.dp, minHeight = 28.dp)
                .background(RemoraBackground.copy(alpha = 0.88f), CircleShape)
                .border(1.dp, RemoraCardBorder, CircleShape)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = chapter.toString(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = RemoraTextPrimary
            )
        }
    }
}
