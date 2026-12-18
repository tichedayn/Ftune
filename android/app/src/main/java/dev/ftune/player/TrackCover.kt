package dev.ftune.player

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** Кэш декодированных обложек: уменьшены до нужного размера, число одновременных декодирований ограничено. */
object CoverCache {
    private val cache = object : android.util.LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 6).coerceAtMost(64L * 1024 * 1024).toInt()
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    private val gate = Semaphore(3)

    fun peek(key: String): ImageBitmap? = cache.get(key)

    fun key(file: File, maxSide: Int) = "${file.absolutePath}|${file.lastModified()}|$maxSide"

    suspend fun load(key: String, file: File, maxSide: Int): ImageBitmap? = gate.withPermit {
        cache.get(key)?.let { return@withPermit it }
        try {
            if (!file.exists()) return@withPermit null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (longest / (sample * 2) >= maxSide) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, options)?.asImageBitmap()?.also { cache.put(key, it) }
        } catch (error: Exception) {
            AppLog.error("Unable to decode cover ${file.name}", error)
            null
        }
    }
}

@Composable
fun Cover(file: File?, modifier: Modifier, corner: Dp = 12.dp, iconSize: Dp = 28.dp, maxSide: Int = 512) {
    val key = file?.let { CoverCache.key(it, maxSide) }
    val bitmap by produceState<ImageBitmap?>(initialValue = key?.let { CoverCache.peek(it) }, key1 = key) {
        if (key == null) {
            value = null
            return@produceState
        }
        value = CoverCache.peek(key) ?: withContext(kotlinx.coroutines.Dispatchers.IO) {
            CoverCache.load(key, file, maxSide)
        }
    }
    Box(
        modifier.clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(
                Icons.Rounded.MusicNote, null,
                Modifier.size(iconSize),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
