@file:OptIn(ExperimentalWasmJsInterop::class)

package com.skaldoria.web

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.skaldoria.state.DeckViewerState
import com.skaldoria.ui.screens.FullscreenDeck
import kotlin.js.ExperimentalWasmJsInterop

private fun getLocationHash(): String = js("window.location.hash || ''")

private fun setLocationHash(hash: String): Unit =
    js("window.history.replaceState(null, '', '#' + hash)")

private fun toggleBrowserFullscreen(): Unit = js(
    """{
        if (document.fullscreenElement) {
            document.exitFullscreen();
        } else if (document.documentElement && document.documentElement.requestFullscreen) {
            document.documentElement.requestFullscreen();
        }
    }"""
)

private fun installBrowserDeckHooks(
    onMarkdownLoaded: (String) -> Unit,
    onHashSlideRequested: (Int) -> Unit,
    onStepSlide: (Int) -> Unit
): Unit = js(
    """{
        window.__skaldoriaLoadMarkdown = function(text) {
            onMarkdownLoaded(String(text || ''));
        };
        window.__skaldoriaStepSlide = function(delta) {
            onStepSlide(delta | 0);
        };
        window.addEventListener('keydown', function(e) {
            var active = document.activeElement;
            var tag = active && active.tagName ? active.tagName.toLowerCase() : '';
            if (tag !== 'input' && tag !== 'textarea') {
                var canvas = document.querySelector('canvas');
                if (canvas && active !== canvas) {
                    canvas.focus();
                }
            }
        }, true);
        window.addEventListener('dragover', function(e) {
            e.preventDefault();
        });
        window.addEventListener('drop', function(e) {
            e.preventDefault();
            var files = e.dataTransfer && e.dataTransfer.files;
            if (files && files.length > 0) {
                files[0].text().then(function(text) {
                    onMarkdownLoaded(text);
                });
            }
        });
        window.addEventListener('hashchange', function() {
            var match = (window.location.hash || '').match(/slide=(\d+)/i);
            if (match) {
                var idx = parseInt(match[1], 10) - 1;
                if (!isNaN(idx) && idx >= 0) {
                    onHashSlideRequested(idx);
                }
            }
        });
        var params = new URLSearchParams(window.location.search || '');
        var deckUrl = params.get('deck');
        if (deckUrl) {
            fetch(deckUrl)
                .then(function(r) { return r.ok ? r.text() : Promise.reject(r.statusText); })
                .then(function(text) { onMarkdownLoaded(text); })
                .catch(function() {});
        }
    }"""
)

private fun publishWebDeckStatus(slideIndex: Int, slideCount: Int, slideTitle: String): Unit = js(
    """{
        window.__skaldoriaDeckStatus = {
            slideIndex: slideIndex,
            slideCount: slideCount,
            slideTitle: slideTitle
        };
        document.body.setAttribute('data-slide-index', String(slideIndex));
        document.body.setAttribute('data-slide-count', String(slideCount));
        document.body.setAttribute('data-slide-title', slideTitle);
        var canvas = document.querySelector('canvas');
        if (canvas && (!document.activeElement || document.activeElement === document.body)) {
            canvas.focus();
        }
    }"""
)

internal fun parseHashSlideIndex(hash: String): Int? {
    val cleaned = hash.removePrefix("#").trim()
    for (part in cleaned.split('&')) {
        val kv = part.split('=', limit = 2)
        if (kv.size == 2 && kv[0].equals("slide", ignoreCase = true)) {
            val oneBased = kv[1].toIntOrNull() ?: return null
            if (oneBased >= 1) return oneBased - 1
        }
    }
    return null
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport {
        val state = remember {
            DeckViewerState(
                onExitFullscreenRequested = { toggleBrowserFullscreen() },
                onSlideChanged = { index ->
                    setLocationHash("slide=${index + 1}")
                }
            )
        }

        LaunchedEffect(Unit) {
            parseHashSlideIndex(getLocationHash())?.let { state.goToSlide(it) }
            installBrowserDeckHooks(
                onMarkdownLoaded = { markdown -> state.updateMarkdown(markdown) },
                onHashSlideRequested = { index -> state.goToSlide(index) },
                onStepSlide = { delta ->
                    if (delta > 0) state.next() else if (delta < 0) state.prev()
                }
            )
        }

        val currentTitle = state.currentSlide?.title.orEmpty()
        LaunchedEffect(state.currentSlideIndex, state.slides.size, currentTitle) {
            publishWebDeckStatus(
                slideIndex = state.currentSlideIndex,
                slideCount = state.slides.size,
                slideTitle = currentTitle
            )
        }

        MaterialTheme {
            FullscreenDeck(state = state)
        }
    }
}
