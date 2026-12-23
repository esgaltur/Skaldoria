package com.skaldoria.export
import com.skaldoria.core.ports.PrintableDeckSource

internal object PrintableHtml {
    fun generate(
        state: PrintableDeckSource,
        autoTriggerPrint: Boolean = true,
        slideIndices: IntRange = state.slides.indices
    ): String {
        val theme = state.currentTheme
        val bgHex = SlideHtml.cssHex(theme.background)
        val surfaceHex = SlideHtml.cssHex(theme.surface)
        val textHex = SlideHtml.cssHex(theme.textPrimary)
        val primaryHex = SlideHtml.cssHex(theme.primary)
        val mutedHex = SlideHtml.cssHex(theme.textMuted)

        val slidesHtml = state.slides.slice(slideIndices).joinToString("\n") { slide ->
            val elementsHtml = SlideHtml.elements(slide, theme, state.deckBaseDir)

            """
            <div class="slide">
                <div class="slide-content">
                    <h1>${SlideHtml.escape(slide.title)}</h1>
                    ${slide.subtitle?.let { "<h3>${SlideHtml.escape(it)}</h3>" } ?: ""}
                    $elementsHtml
                </div>
                <div class="slide-footer">
                    <span>${slide.layoutType.displayName} · Skaldoria ${com.skaldoria.BuildInfo.DISPLAY_VERSION}</span>
                    <span>${slide.index + 1} / ${state.slides.size}</span>
                </div>
            </div>
            """.trimIndent()
        }

        val autoPrintScript = if (autoTriggerPrint) """
            <script>
                window.addEventListener('load', () => {
                    setTimeout(() => window.print(), 800);
                });
            </script>
        """ else ""

        return """
<!DOCTYPE html>
<html>
<head>
    <meta charset="UTF-8">
    <title>Skaldoria Presentation</title>
    <!--
      OUT-01: this document is self-contained and loads nothing over the network.
      Maths and diagrams are rendered by Skaldoria itself at export time and embedded as
      images, so the deck displays identically on an air-gapped machine. It previously pulled
      KaTeX and Mermaid from a CDN, which meant an exported deck degraded to raw source in
      exactly the situation an offline export is for.
    -->
    <style>
        @page { size: 16in 9in; margin: 0; }
        * { box-sizing: border-box; margin: 0; padding: 0; }
        body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: $bgHex; color: $textHex; }
        .slide { width: 100vw; height: 100vh; page-break-after: always; page-break-inside: avoid; padding: 5vw; display: flex; flex-direction: column; justify-content: space-between; background: $bgHex; border-bottom: 2px solid $surfaceHex; }
        h1 { font-size: 3.2rem; color: $primaryHex; margin-bottom: 0.5rem; }
        h3 { font-size: 1.8rem; color: $mutedHex; margin-bottom: 1.5rem; }
        p, li { font-size: 1.6rem; line-height: 1.6; margin-bottom: 0.8rem; }
        ul, ol { padding-left: 2rem; }
        ul.task-list { list-style: none; }
        ul.task-list input[type='checkbox'] { margin-right: 0.6rem; transform: scale(1.2); accent-color: $primaryHex; }
        /* Diagrams and maths are embedded at 2x for sharp print; without a bound their intrinsic
           width (2200px) ran off the right edge of every 16in page. */
        img { display: block; max-width: 100%; max-height: 60vh; height: auto; object-fit: contain; margin: 1rem auto; }
        details { margin-top: 0.5rem; color: $mutedHex; }
        table { border-collapse: collapse; width: 100%; font-size: 1.3rem; margin: 1rem 0; }
        th, td { padding: 0.6rem 1rem; text-align: left; border-bottom: 1px solid $surfaceHex; }
        th { color: $primaryHex; }
        pre { background: $surfaceHex; padding: 1.5rem; border-radius: 12px; font-family: monospace; font-size: 1.3rem; margin: 1rem 0; }
        blockquote { border-left: 4px solid $primaryHex; padding-left: 1.5rem; font-style: italic; font-size: 2rem; margin: 1.5rem 0; }
        .metric-val { font-size: 4.5rem; font-weight: bold; color: $primaryHex; display: block; }
        .metric-lbl { font-size: 1.6rem; color: $mutedHex; }
        .mermaid { background: $surfaceHex; padding: 1.5rem; border-radius: 12px; margin: 1.5rem 0; display: flex; justify-content: center; }
        .math-block { background: $surfaceHex; padding: 2rem; border-radius: 12px; margin: 1.5rem 0; font-size: 2.2rem; display: flex; justify-content: center; color: $primaryHex; }
        .slide-footer { display: flex; justify-content: space-between; font-family: monospace; font-size: 1.1rem; color: $mutedHex; border-top: 1px solid $surfaceHex; padding-top: 1rem; }
        @media print {
            body { -webkit-print-color-adjust: exact; print-color-adjust: exact; }
            .slide { width: 16in; height: 9in; border: none; page-break-after: always; page-break-inside: avoid; }
        }
    </style>
</head>
<body>
    $slidesHtml
    $autoPrintScript
</body>
</html>
        """.trimIndent()
    }
}
