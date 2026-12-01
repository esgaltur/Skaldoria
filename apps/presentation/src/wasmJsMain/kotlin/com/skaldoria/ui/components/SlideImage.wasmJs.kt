@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.skaldoria.ui.components

import androidx.compose.foundation.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.skaldoria.platform.*
import com.skaldoria.theme.PresentationTheme
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.io.encoding.Base64
import org.jetbrains.skia.Image as SkiaImage

private data class CachedImage(val bitmap: ImageBitmap, val dataUri: String)
private val imageCache = linkedMapOf<String, CachedImage>()

internal fun browserImageUrl(url: String, baseDir: LocalFile?): String {
    require(!Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(url) || Regex("^(https?:|data:image/|blob:)").containsMatchIn(url)) { "Unsupported image address" }
    return resolveImage(url, baseDir?.absolutePath.orEmpty())
}
private fun resolveImage(path: String, base: String): String = js("window.skaldoriaFiles.resolveImage(path, base)")

internal suspend fun loadBrowserImage(url: String, baseDir: LocalFile?) {
    val resolved = browserImageUrl(url, baseDir)
    if (resolved in imageCache) return
    val uri = suspendCancellableCoroutine { continuation ->
        fetchImage(resolved, { if (continuation.isActive) continuation.resume(it) },
            { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) })
    }
    val bytes = Base64.decode(uri.substringAfter(','))
    val decoded = SkiaImage.makeFromEncoded(bytes)
    require(decoded.width.toLong() * decoded.height <= 32_000_000) { "Image exceeds 32 megapixels" }
    imageCache[resolved] = CachedImage(decoded.toComposeImageBitmap(), uri)
    while (imageCache.size > 32) imageCache.remove(imageCache.keys.first())
}
internal fun browserImageData(url: String, baseDir: LocalFile?): String = imageCache[browserImageUrl(url, baseDir)]?.dataUri ?: browserImageUrl(url, baseDir)
internal actual fun preloadSlideImage(url: String, baseDir: LocalFile?) = Unit

@Composable
actual fun SlideImage(url: String, altText: String, theme: PresentationTheme, modifier: Modifier, contentScale: ContentScale) {
    val baseDir = LocalDeckBaseDir.current
    val resolved = runCatching { browserImageUrl(url, baseDir) }.getOrDefault("")
    var bitmap by remember(resolved) { mutableStateOf(imageCache[resolved]?.bitmap) }
    var error by remember(resolved) { mutableStateOf<String?>(null) }
    LaunchedEffect(resolved) {
        try { loadBrowserImage(url, baseDir); bitmap = imageCache[resolved]?.bitmap }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "Could not load image" }
    }
    val ready = bitmap
    when {
        ready != null -> Image(ready, altText, modifier, contentScale = contentScale)
        error != null -> SlideImageFailure(altText, error.orEmpty(), theme, modifier)
        else -> CircularProgressIndicator()
    }
}
private fun fetchImage(url: String, loaded: (String) -> Unit, failed: (String) -> Unit): Unit = js("""{
    const controller = new AbortController(); const timeout = setTimeout(() => controller.abort(), 10000);
    fetch(url, {signal:controller.signal}).then(async r => {
      if (!r.ok) throw Error('Image request failed: ' + r.status);
      if (Number(r.headers.get('Content-Length')) > 24*1024*1024) throw Error('Image exceeds 24 MB');
      const blob = await r.blob(); if (blob.size > 24*1024*1024) throw Error('Image exceeds 24 MB');
      const reader = new FileReader(); reader.onload = () => loaded(String(reader.result)); reader.onerror = () => failed('Could not read image'); reader.readAsDataURL(blob);
    }).catch(e => failed(e.message)).finally(() => clearTimeout(timeout));
}""")
