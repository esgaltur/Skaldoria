@file:OptIn(ExperimentalWasmJsInterop::class)

package com.skaldoria.web

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ComposeViewport
import com.skaldoria.BuildInfo
import com.skaldoria.core.deck.SampleDecks
import com.skaldoria.core.presentation.HudVisibility
import com.skaldoria.state.DeckViewerState
import com.skaldoria.theme.PresentationTheme
import com.skaldoria.ui.components.AppTooltip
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

private fun openLocalMarkdownPicker(): Unit = js(
    """{
        var input = document.getElementById('skaldoria-file-input');
        if (input) {
            input.value = '';
            input.click();
        }
    }"""
)

private fun installBrowserDeckHooks(
    onMarkdownLoaded: (String, String) -> Unit,
    onHashSlideRequested: (Int) -> Unit,
    onStepSlide: (Int) -> Unit
): Unit = js(
    """{
        window.__skaldoriaLoadMarkdown = function(text, sourceName) {
            onMarkdownLoaded(String(text || ''), String(sourceName || 'Custom Deck'));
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

        var overlay = document.getElementById('skaldoria-drop-overlay');
        var dragDepth = 0;
        window.addEventListener('dragenter', function(e) {
            e.preventDefault();
            dragDepth++;
            if (overlay) overlay.classList.add('active');
        });
        window.addEventListener('dragover', function(e) {
            e.preventDefault();
        });
        window.addEventListener('dragleave', function(e) {
            e.preventDefault();
            dragDepth = Math.max(0, dragDepth - 1);
            if (dragDepth === 0 && overlay) overlay.classList.remove('active');
        });
        window.addEventListener('drop', function(e) {
            e.preventDefault();
            dragDepth = 0;
            if (overlay) overlay.classList.remove('active');
            var files = e.dataTransfer && e.dataTransfer.files;
            if (files && files.length > 0) {
                var file = files[0];
                file.text().then(function(text) {
                    onMarkdownLoaded(text, file.name || 'Dropped Deck');
                });
            }
        });

        var fileInput = document.getElementById('skaldoria-file-input');
        if (fileInput) {
            fileInput.addEventListener('change', function() {
                var files = fileInput.files;
                if (files && files.length > 0) {
                    var file = files[0];
                    file.text().then(function(text) {
                        onMarkdownLoaded(text, file.name || 'Local Deck');
                    });
                }
            });
        }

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
                .then(function(text) {
                    var label = deckUrl.split('/').pop() || 'Remote Deck';
                    onMarkdownLoaded(text, label);
                })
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
        if (slideTitle) {
            document.title = slideTitle + ' — Skaldoria';
        }
        var loader = document.getElementById('skaldoria-boot-loader');
        if (loader && !loader.classList.contains('loaded')) {
            loader.classList.add('loaded');
        }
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
    ComposeViewport(viewportContainerId = "skaldoria-root") {
        var deckSourceLabel by remember { mutableStateOf("Showcase Deck") }
        var isCustomDeckLoaded by remember { mutableStateOf(false) }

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
                onMarkdownLoaded = { markdown, label ->
                    state.updateMarkdown(markdown)
                    deckSourceLabel = label
                    isCustomDeckLoaded = true
                },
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
            Box(modifier = Modifier.fillMaxSize()) {
                FullscreenDeck(state = state, modifier = Modifier.fillMaxSize())

                AnimatedVisibility(
                    visible = state.hudVisibility != HudVisibility.HIDDEN &&
                        !state.isBlackoutActive &&
                        !state.isWhiteoutActive,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(220)),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    WebBrandHeader(
                        theme = state.currentTheme,
                        deckLabel = deckSourceLabel,
                        isCustomDeck = isCustomDeckLoaded,
                        onOpenMarkdown = { openLocalMarkdownPicker() },
                        onResetSample = {
                            state.updateMarkdown(SampleDecks.DEFAULT_SAMPLE_MARKDOWN)
                            deckSourceLabel = "Showcase Deck"
                            isCustomDeckLoaded = false
                        },
                        onCycleTheme = { state.cycleTheme() },
                        onToggleFullscreen = { toggleBrowserFullscreen() }
                    )
                }
            }
        }
    }
}

@Composable
private fun WebBrandHeader(
    theme: PresentationTheme,
    deckLabel: String,
    isCustomDeck: Boolean,
    onOpenMarkdown: () -> Unit,
    onResetSample: () -> Unit,
    onCycleTheme: () -> Unit,
    onToggleFullscreen: () -> Unit
) {
    Row(
        modifier = Modifier
            .padding(top = 14.dp)
            .shadow(10.dp, CircleShape)
            .clip(CircleShape)
            .background(theme.surface.copy(alpha = 0.92f))
            .border(1.dp, theme.cardBorder, CircleShape)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Brand Badge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(theme.primary.copy(alpha = 0.18f))
                    .border(1.dp, theme.primary.copy(alpha = 0.5f), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "♛",
                    color = Color(0xFFFBBF24),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "SKALDORIA",
                color = theme.textPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.2.sp
            )
            Text(
                text = BuildInfo.DISPLAY_VERSION,
                color = theme.primary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        VerticalDivider(modifier = Modifier.height(14.dp), color = theme.cardBorder)

        // Active Deck Pill
        Text(
            text = deckLabel,
            color = theme.textSecondary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )

        VerticalDivider(modifier = Modifier.height(14.dp), color = theme.cardBorder)

        // Open Local Markdown Action
        AppTooltip(text = "Open or Drop a .md Deck", theme = theme) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(theme.primary.copy(alpha = 0.14f))
                    .border(1.dp, theme.primary.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                    .clickable(onClick = onOpenMarkdown)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.UploadFile,
                    contentDescription = "Open Markdown File",
                    tint = theme.primary,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Open .md",
                    color = theme.textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (isCustomDeck) {
            AppTooltip(text = "Restore Built-in Showcase Deck", theme = theme) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onResetSample)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "Showcase Deck",
                        tint = theme.textMuted,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Showcase",
                        color = theme.textMuted,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Theme Cycler
        AppTooltip(text = "Theme: ${theme.name}", theme = theme, shortcut = "T") {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onCycleTheme)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = "Cycle Theme",
                    tint = theme.textMuted,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = theme.name,
                    color = theme.textSecondary,
                    fontSize = 11.sp
                )
            }
        }

        // Fullscreen Toggle
        AppTooltip(text = "Browser Fullscreen", theme = theme, shortcut = "F11") {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleFullscreen),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Fullscreen,
                    contentDescription = "Toggle Fullscreen",
                    tint = theme.textMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
