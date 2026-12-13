package dev.ftune.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Декодирует jpg/png/webp (Skia). null, если файл битый. */
fun decodeImage(bytes: ByteArray): ImageBitmap? =
    try {
        org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
    } catch (e: Throwable) {
        null
    }

private val imageCache = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 48
}

/** Замена coil.compose.AsyncImage: грузит картинку по ссылке и кеширует в памяти. */
@Composable
fun AsyncImage(
    model: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit
) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, key1 = model) {
        value = if (model.isNullOrBlank()) {
            null
        } else {
            synchronized(imageCache) { imageCache[model] } ?: withContext(Dispatchers.IO) {
                try {
                    val rq = okhttp3.Request.Builder().url(model)
                        .header("User-Agent", NPDownloader.UA).build()
                    val bytes = NPDownloader.client.newCall(rq).execute().use { r ->
                        if (r.isSuccessful) r.body?.bytes() else null
                    }
                    bytes?.let { decodeImage(it) }?.also { synchronized(imageCache) { imageCache[model] = it } }
                } catch (e: Exception) {
                    null
                }
            }
        }
    }
    val b = bmp
    if (b != null) Image(b, contentDescription, modifier, contentScale = contentScale) else Box(modifier)
}
