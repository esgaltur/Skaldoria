@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.skaldoria.cv

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import com.skaldoria.cv.core.CvFontId
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.io.encoding.Base64

actual object CvFontProgram {
    private var bundled: LoadedCvFont? = null
    private val cache = mutableMapOf<CvFontId, LoadedCvFont>()
    suspend fun initialize() {
        if (bundled != null) return
        val regular = loadBytes("fonts/Roboto.ttf")
        val italic = loadBytes("fonts/Roboto-Italic.ttf")
        bundled = LoadedCvFont(
            FontFamily(Font("Roboto", regular, FontWeight.Normal, FontStyle.Normal),
                Font("Roboto-Italic", italic, FontWeight.Normal, FontStyle.Italic)),
            "Roboto (bundled)", regular, italic, null
        )
    }
    actual fun load(fontId: CvFontId): LoadedCvFont = cache.getOrPut(fontId) {
        val font = checkNotNull(bundled) { "CV fonts are still loading" }
        if (fontId == CvFontId.Roboto) font else LoadedCvFont(font.family, font.resolvedName,
            font.regular, font.italic, "${fontId.displayName}: the browser uses bundled Roboto for matching preview and PDF metrics.")
    }
}

actual object CvFontResolver {
    actual fun resolve(fontId: CvFontId): ResolvedCvFont {
        val font = CvFontProgram.load(fontId)
        return ResolvedCvFont(font.family, font.resolvedName, fontId != CvFontId.Roboto, isBundled = true)
    }
}

actual object CvExamples {
    private var source = "# Your Name\n\n## Experience\n\nDescribe your experience."
    suspend fun initialize() { source = loadBytes("cv-example.md").decodeToString() }
    actual fun softwareEngineer(): String = source
}

private suspend fun loadBytes(path: String): ByteArray = suspendCoroutine { continuation ->
    fetchBytes(path, { continuation.resume(Base64.decode(it)) }, { continuation.resumeWithException(IllegalStateException(it)) })
}
private fun fetchBytes(path: String, loaded: (String) -> Unit, failed: (String) -> Unit): Unit = js("""{
    fetch(path).then(r => { if (!r.ok) throw Error('Could not load ' + path); return r.arrayBuffer(); })
      .then(buffer => { const bytes = new Uint8Array(buffer); let value = '';
        for (let i=0;i<bytes.length;i+=8192) value += String.fromCharCode.apply(null,bytes.subarray(i,i+8192));
        loaded(btoa(value)); }).catch(e => failed(e.message));
}""")
