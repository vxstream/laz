package app.laz.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private val logoCache = object : android.util.LruCache<String, ImageBitmap>(24) {}

/** Цвет бренда подписки из #RRGGBB; null, если цвет не прислали. */
fun brandColor(hex: String): Color? = runCatching { if (hex.isBlank()) null else Color(android.graphics.Color.parseColor(hex)) }.getOrNull()

/** Логотип подписки из profile-logo: качается в фоне и кешируется на время работы. */
@Composable fun RemoteImage(url: String, m: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val bmp by produceState(logoCache.get(url), url) {
        if (value == null && url.isNotEmpty()) value = withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6000; readTimeout = 6000; instanceFollowRedirects = true
                    setRequestProperty("Accept", "image/*")
                }
                try { conn.inputStream.use { BitmapFactory.decodeStream(it)?.asImageBitmap() } } finally { conn.disconnect() }
            }.getOrNull()?.also { logoCache.put(url, it) }
        }
    }
    Box(m.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = contentScale) }
    }
}
