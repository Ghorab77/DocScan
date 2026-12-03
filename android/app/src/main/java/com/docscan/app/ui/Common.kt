package com.docscan.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import com.docscan.app.R
import com.docscan.app.data.ScanFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

val Accent = Color(0xFF2B59FF)
val Ground = Color(0xFFF3F4F6)
val Night = Color(0xFF0F1115)

@Composable
fun DocScanTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFF7D9BFF), onPrimary = Color.White, background = Night, surface = Color(0xFF181B21),
        surfaceVariant = Color(0xFF22262E), surfaceContainer = Color(0xFF181B21),
    ) else lightColorScheme(
        primary = Accent, onPrimary = Color.White, background = Ground, surface = Color.White,
        surfaceVariant = Color(0xFFE6E8EC), surfaceContainer = Color.White,
    )
    MaterialTheme(colorScheme = colors, content = content)
}

private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

/** Loads a page image off the main thread; [version] busts the cache after edits. */
@Composable
fun FileImage(file: File, version: Int, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val key = "${file.path}#$version"
    val bitmap by produceState(cache.get(key), key) {
        if (value == null) value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(file.path)?.also { cache.put(key, it) }
        }
    }
    val b = bitmap
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = contentScale)
    else Box(modifier.background(Color(0x14000000)))
}

@Composable
fun filterLabel(f: ScanFilter) = stringResource(
    when (f) {
        ScanFilter.ORIGINAL -> R.string.filter_original
        ScanFilter.MAGIC -> R.string.filter_magic
        ScanFilter.GRAY -> R.string.filter_gray
        ScanFilter.BW -> R.string.filter_bw
    }
)
