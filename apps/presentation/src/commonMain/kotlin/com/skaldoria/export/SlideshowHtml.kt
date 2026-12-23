package com.skaldoria.export

import com.skaldoria.core.ports.PrintableDeckSource

/**
 * A single-file, keyboard-driven slideshow of the deck: one slide at a time, arrow keys and
 * Space to move. The counterpart of the printable deck, built from the same [SlideHtml], so it
 * is equally self-contained — it opens on a machine with no network.
 */
internal object SlideshowHtml {

    fun generate(source: PrintableDeckSource): String {
        val theme = source.currentTheme
        val bgHex = SlideHtml.cssHex(theme.background)
        val surfaceHex = SlideHtml.cssHex(theme.surface)
        val primaryHex = SlideHtml.cssHex(theme.primary)
        val textPrimaryHex = SlideHtml.cssHex(theme.textPrimary)
        val textMutedHex = SlideHtml.cssHex(theme.textMuted)
        val total = source.slides.size

        val slidesHtml = source.slides.mapIndexed { idx, slide ->
            """
            <section class='slide${if (idx == 0) " active" else ""}' id='slide-$idx'>
                <div class='slide-content'>
                    <h1 class='title'>${SlideHtml.escape(slide.title)}</h1>
                    ${slide.subtitle?.let { "<h3 class='subtitle'>${SlideHtml.escape(it)}</h3>" } ?: ""}
                    ${SlideHtml.elements(slide, theme, source.deckBaseDir)}
                </div>
                <div class='slide-footer'><span>${SlideHtml.escape(slide.layoutType.displayName)}</span><span>${idx + 1} / $total</span></div>
            </section>
            """.trimIndent()
        }.joinToString("\n")

        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <title>Skaldoria Presentation</title>
                <meta name="generator" content="Skaldoria ${com.skaldoria.BuildInfo.DISPLAY_VERSION}">
                <!-- OUT-01: self-contained. Maths, diagrams and local images are embedded; nothing is fetched. -->
                <style>
                    * { box-sizing: border-box; margin: 0; padding: 0; }
                    body { background: #0b0f19; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; display: flex; align-items: center; justify-content: center; height: 100vh; overflow: hidden; }
                    #deck-container { width: 90vw; max-width: 1280px; aspect-ratio: 16/9; background: $bgHex; border-radius: 16px; box-shadow: 0 25px 50px -12px rgba(0,0,0,0.5); position: relative; overflow: hidden; border: 1px solid rgba(255,255,255,0.1); }
                    .slide { display: none; width: 100%; height: 100%; padding: 48px 64px; flex-direction: column; justify-content: space-between; position: absolute; top: 0; left: 0; }
                    .slide.active { display: flex; animation: fadeIn 0.25s ease-out; }
                    .slide-content { overflow: auto; min-height: 0; color: $textPrimaryHex; }
                    @keyframes fadeIn { from { opacity: 0; transform: scale(0.98); } to { opacity: 1; transform: scale(1); } }
                    .title { font-size: 2.5rem; color: $textPrimaryHex; font-weight: 800; line-height: 1.2; }
                    .subtitle { font-size: 1.3rem; color: $primaryHex; margin-top: 8px; font-weight: 500; }
                    p { font-size: 1.2rem; margin-top: 16px; line-height: 1.6; }
                    ul, ol { margin-top: 20px; font-size: 1.2rem; padding-left: 24px; line-height: 1.8; }
                    ul.task-list { list-style: none; }
                    ul.task-list input[type='checkbox'] { margin-right: 10px; transform: scale(1.2); accent-color: $primaryHex; }
                    pre { background: $surfaceHex; padding: 20px; border-radius: 10px; color: $primaryHex; font-family: monospace; font-size: 1rem; margin-top: 20px; overflow-x: auto; border: 1px solid rgba(255,255,255,0.1); }
                    img { display: block; max-width: 100%; max-height: 55vh; height: auto; object-fit: contain; margin: 16px auto 0; border-radius: 8px; }
                    details { margin-top: 8px; color: $textMutedHex; }
                    blockquote { font-size: 1.8rem; font-style: italic; border-left: 4px solid $primaryHex; padding-left: 20px; margin-top: 30px; }
                    blockquote footer { font-size: 1rem; color: $textMutedHex; margin-top: 12px; font-style: normal; font-weight: bold; }
                    .metric { margin-top: 30px; }
                    .metric-val { display: block; font-size: 4.5rem; font-weight: 900; color: $primaryHex; line-height: 1; }
                    .metric-lbl { display: block; font-size: 1.3rem; color: $textMutedHex; margin-top: 8px; font-weight: 600; text-transform: uppercase; letter-spacing: 1px; }
                    table { width: 100%; border-collapse: collapse; margin-top: 24px; font-size: 1.1rem; }
                    th, td { padding: 12px 16px; text-align: left; border-bottom: 1px solid rgba(255,255,255,0.1); }
                    th { background: rgba(255,255,255,0.05); color: $primaryHex; font-weight: 700; }
                    .slide-footer { display: flex; justify-content: space-between; font-size: 0.9rem; color: $textMutedHex; font-weight: 500; }
                </style>
            </head>
            <body>
                <div id="deck-container">
                    $slidesHtml
                </div>
                <script>
                    let current = 0;
                    const slides = document.querySelectorAll('.slide');
                    function showSlide(index) {
                        if (index < 0 || index >= slides.length) return;
                        slides[current].classList.remove('active');
                        current = index;
                        slides[current].classList.add('active');
                    }
                    window.addEventListener('keydown', (e) => {
                        if (e.key === 'ArrowRight' || e.key === ' ' || e.key === 'PageDown') showSlide(current + 1);
                        if (e.key === 'ArrowLeft' || e.key === 'PageUp') showSlide(current - 1);
                        if (e.key === 'Home') showSlide(0);
                        if (e.key === 'End') showSlide(slides.length - 1);
                    });
                </script>
            </body>
            </html>
        """.trimIndent()
    }
}
