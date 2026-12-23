package com.skaldoria.export

import androidx.compose.ui.graphics.Color
import com.skaldoria.markdown.models.Slide
import com.skaldoria.markdown.models.SlideElement
import com.skaldoria.theme.PresentationTheme
import com.skaldoria.platform.LocalFile as File
import kotlin.math.roundToInt

/**
 * The one translation of slide content into HTML, shared by every HTML the app produces — the
 * printable deck behind PDF export, the audience follow-along pages, and the keyboard-driven
 * slideshow export.
 *
 * There used to be two. The slideshow's copy never received the fixes made to this one: its
 * colours were wrong (EXP-1), it loaded KaTeX and Mermaid from a CDN (OUT-01) and it linked
 * images by raw URL, so relative paths broke once the file left the deck folder.
 */
internal object SlideHtml {

    /** The slide's elements, in authored order, as self-contained HTML. */
    fun elements(slide: Slide, theme: PresentationTheme, baseDir: File?): String =
        slide.elements.joinToString("\n") { element(it, theme, baseDir) }

    private fun element(el: SlideElement, theme: PresentationTheme, baseDir: File?): String = when (el) {
        is SlideElement.BulletList -> {
            val tag = if (el.isOrdered) "ol" else "ul"
            nestedListHtml(el.items.mapIndexed { index, item -> el.depthOf(index) to escape(item) }, tag)
        }
        is SlideElement.TaskList ->
            nestedListHtml(
                el.items.map { item ->
                    val box = when (item.checked) {
                        null -> ""
                        true -> "<input type='checkbox' checked disabled /> "
                        false -> "<input type='checkbox' disabled /> "
                    }
                    item.depth to "$box${escape(item.text)}"
                },
                "ul",
                listClass = "task-list"
            )
        is SlideElement.Text -> "<p>${escape(el.content)}</p>"
        is SlideElement.Quote ->
            "<blockquote>${escape(el.quote)}${el.author?.let { "<footer>— ${escape(it)}</footer>" } ?: ""}</blockquote>"
        is SlideElement.Metric ->
            "<div class='metric'><span class='metric-val'>${escape(el.value)}</span><span class='metric-lbl'>${escape(el.label)}</span></div>"
        is SlideElement.CodeBlock -> "<pre><code>${escape(el.code)}</code></pre>"
        is SlideElement.Table ->
            "<table><thead><tr>" + el.headers.joinToString("") { "<th>${escape(it)}</th>" } + "</tr></thead><tbody>" +
                el.rows.joinToString("") { row -> "<tr>" + row.joinToString("") { "<td>${escape(it)}</td>" } + "</tr>" } +
                "</tbody></table>"
        is SlideElement.Image -> "<img src='${exportedImageSource(el.url, baseDir)}' alt='${escape(el.altText)}' />"
        // OUT-01: rendered by the application at export time and embedded, so the file needs
        // no network. The source is kept as alt text and a <details> fallback — it is the only
        // description a screen reader has, and the only way an author recovers the diagram
        // from an exported file.
        is SlideElement.MermaidDiagram -> {
            val uri = ElementImageRenderer.diagramToDataUri(el.code, theme)
            if (uri != null) {
                "<figure class='diagram'><img src='$uri' alt='${escape(el.code)}' />" +
                    "<details><summary>Diagram source</summary><pre><code>${escape(el.code)}</code></pre></details></figure>"
            } else {
                "<pre class='diagram-source'><code>${escape(el.code)}</code></pre>"
            }
        }
        is SlideElement.MathFormula -> {
            val uri = ElementImageRenderer.mathToDataUri(el.formula, el.isBlock, theme)
            if (uri != null) {
                "<figure class='math-block'><img src='$uri' alt='${escape(el.formula)}' /></figure>"
            } else {
                "<div class='math-block'><code>${escape(el.formula)}</code></div>"
            }
        }
        is SlideElement.Poll ->
            "<div class='poll-container'><h4>📊 ${escape(el.question.ifBlank { "Live Poll" })}</h4><div class='poll-options'>" +
                el.options.mapIndexed { idx, opt ->
                    "<div class='poll-opt'><span class='opt-badge'>${'A' + idx}</span><span>${escape(opt)}</span></div>"
                }.joinToString("") +
                "</div></div>"
    }

    /**
     * Emits `(depth, content)` pairs as genuinely nested lists: a child `<ul>`/`<ol>` lives
     * inside its parent `<li>`, which is what makes browsers and print engines indent and
     * number it correctly. Depth jumps deeper than one level open intermediate lists; a
     * shallower item closes back down to its own level.
     */
    private fun nestedListHtml(items: List<Pair<Int, String>>, tag: String, listClass: String? = null): String {
        if (items.isEmpty()) return ""
        val open = if (listClass != null) "<$tag class='$listClass'>" else "<$tag>"
        val sb = StringBuilder(open)
        var depth = 0
        var liOpen = false
        for ((itemDepth, content) in items) {
            val target = itemDepth.coerceAtLeast(0)
            while (depth < target) {
                if (!liOpen) { sb.append("<li>"); liOpen = true }
                sb.append(open)
                depth++
                liOpen = false
            }
            while (depth > target) {
                if (liOpen) { sb.append("</li>"); liOpen = false }
                sb.append("</$tag>")
                depth--
                liOpen = true
            }
            if (liOpen) sb.append("</li>")
            sb.append("<li>").append(content)
            liOpen = true
        }
        while (depth > 0) {
            if (liOpen) { sb.append("</li>"); liOpen = false }
            sb.append("</$tag>")
            depth--
            liOpen = true
        }
        if (liOpen) sb.append("</li>")
        sb.append("</$tag>")
        return sb.toString()
    }

    /**
     * EXP-1: `Color.value` packs R/G/B into the *high* bits of a ULong, so the previous
     * `0xFFFFFF and value.toInt()` kept the low 32 bits — mostly blue, alpha and the
     * colour-space id — and every colour in the exported deck was wrong. The component
     * accessors are the supported way to read a channel.
     */
    fun cssHex(color: Color): String {
        val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
        val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
        val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        return "#" + listOf(r, g, b).joinToString("") { it.toString(16).uppercase().padStart(2, '0') }
    }

    /**
     * EXP-2: `'` must be escaped because every attribute in the generated markup is
     * single-quoted — without it an apostrophe in alt text or a crafted URL breaks out of
     * the attribute and injects markup into a deck that may be shared onward.
     */
    fun escape(str: String): String =
        str.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")

    /**
     * The `src` for an exported image, resolved by the same [ImageResolver] the slides use.
     *
     * EXP-2: only `http`/`https` survive as URLs; `javascript:`, `data:` and every other
     * scheme resolve to [ImageSource.Unsupported] and are dropped, since a broken image beats
     * script execution.
     *
     * Local files are embedded (OUT-01) rather than linked. The previous scheme sniffing read
     * the drive letter in `C:/deck/logo.png` as an unknown scheme and dropped the image, and a
     * relative path broke as soon as the HTML was written anywhere but beside the deck —
     * which `exportPdf` always does, into the temp directory.
     */
}

internal expect fun exportedImageSource(rawUrl: String, baseDir: com.skaldoria.platform.LocalFile?): String
