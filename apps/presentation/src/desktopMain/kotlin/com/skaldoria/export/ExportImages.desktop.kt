package com.skaldoria.export
import com.skaldoria.core.media.ImageResolver
import com.skaldoria.core.media.ImageSource
import java.io.File
import java.util.Base64
    actual fun exportedImageSource(rawUrl: String, baseDir: File?): String =
        when (val source = ImageResolver.resolve(rawUrl, baseDir)) {
            is ImageSource.Remote -> SlideHtml.escape(source.url)
            is ImageSource.LocalFile -> runCatching {
                val mime = "image/" + when (val ext = source.file.extension.lowercase()) {
                    "jpg" -> "jpeg"
                    "ico" -> "x-icon"
                    "wbmp" -> "vnd.wap.wbmp"
                    else -> ext
                }
                "data:$mime;base64," + Base64.getEncoder().encodeToString(source.file.readBytes())
            }.getOrDefault("")
            is ImageSource.Unsupported -> ""
        }
