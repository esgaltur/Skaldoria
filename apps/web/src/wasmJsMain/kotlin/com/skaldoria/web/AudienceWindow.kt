@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.skaldoria.web

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.skaldoria.core.json.Json
import com.skaldoria.core.models.AnnotationStroke
import com.skaldoria.core.presentation.HudVisibility
import com.skaldoria.markdown.models.SlideTransition
import com.skaldoria.state.DeckViewerState
import com.skaldoria.state.PresentationState
import com.skaldoria.theme.BuiltinThemes
import com.skaldoria.ui.screens.FullscreenDeck
import com.skaldoria.ui.components.ProvideDeckEnvironment
import com.skaldoria.platform.LocalFile
import com.skaldoria.platform.absolutePath

/** Only delivery state is broadcast. The presenter console owns its controls and notes. */
class AudienceWindowBridge {
    val channel = kotlin.uuid.Uuid.random().toString()
    fun open(): Boolean = openAudience(channel)
    fun publish(state: PresentationState) {
        val strokes = state.currentSlideStrokes.joinToString(",", "[", "]") { stroke ->
            "{\"color\":${stroke.color.toArgb()},\"width\":${stroke.strokeWidth},\"points\":[" +
                stroke.points.joinToString(",") { "[${it.x},${it.y}]" } + "]}"
        }
        publishAudience(channel, "{\"markdown\":${Json.string(state.markdownText)},\"theme\":${Json.string(state.currentTheme.id)}," +
            "\"baseDir\":${Json.string(state.deckBaseDir?.absolutePath.orEmpty())},\"index\":${state.currentSlideIndex},\"transition\":${Json.string(state.transition.name)}," +
            "\"black\":${state.isBlackoutActive},\"white\":${state.isWhiteoutActive},\"strokes\":$strokes}")
    }
    fun close() = closeAudienceChannel()
}

@Composable
fun AudienceWindow(channel: String) {
    val state = remember { DeckViewerState().apply { hudVisibility = HudVisibility.HIDDEN } }
    var connected by remember { mutableStateOf(false) }
    var baseDir by remember { mutableStateOf<LocalFile?>(null) }
    DisposableEffect(channel) {
        receiveAudience(channel) { payload ->
            val data = Json.parseObject(payload) ?: return@receiveAudience
            val markdown = data.string("markdown") ?: return@receiveAudience
            baseDir = data.string("baseDir")?.takeIf { it.isNotEmpty() }?.let(::LocalFile)
            if (state.markdownText != markdown) state.updateMarkdown(markdown)
            data.string("theme")?.let { id -> BuiltinThemes.publicThemes.firstOrNull { it.id == id }?.let { state.currentTheme = it } }
            data.string("transition")?.let { name -> SlideTransition.entries.firstOrNull { it.name == name }?.let(state::selectTransition) }
            data.number("index")?.toIntOrNull()?.let { if (state.currentSlideIndex != it) state.goToSlide(it) }
            if (state.isBlackoutActive != (data.fields["black"] as? Json.BooleanValue)?.value) state.toggleBlackout()
            if (state.isWhiteoutActive != (data.fields["white"] as? Json.BooleanValue)?.value) state.toggleWhiteout()
            state.clearAnnotations()
            data.array("strokes").orEmpty().filterIsInstance<Json.ObjectValue>().forEach { stroke ->
                val points = stroke.array("points").orEmpty().filterIsInstance<Json.ArrayValue>().mapNotNull { pair ->
                    val x = (pair.values.getOrNull(0) as? Json.NumberValue)?.value?.toFloatOrNull()
                    val y = (pair.values.getOrNull(1) as? Json.NumberValue)?.value?.toFloatOrNull()
                    if (x != null && y != null) Offset(x, y) else null
                }
                state.addStroke(AnnotationStroke(points, Color(stroke.number("color")?.toIntOrNull() ?: 0), stroke.number("width")?.toFloatOrNull() ?: 4f))
            }
            connected = true
            publishStatus(state.currentSlideIndex, state.slides.size, state.currentSlide?.title.orEmpty())
        }
        onDispose { closeAudienceChannel() }
    }
    SideEffect { routeChrome("audience", true) }
    MaterialTheme {
        if (connected) ProvideDeckEnvironment(baseDir, null) { FullscreenDeck(state, Modifier.fillMaxSize()) } else Text("Waiting for the presenter…")
    }
}

private fun openAudience(channel: String): Boolean = js("""{
    const url = new URL(location.href); url.search = ''; url.searchParams.set('audience',channel); url.hash='';
    return !!window.open(url.href,'skaldoria-audience','popup,width=1280,height=720');
}""")
private fun publishAudience(channel: String, payload: String): Unit = js("""{
    if (!window.__skaldoriaAudienceChannel) {
      const bc = new BroadcastChannel('skaldoria-'+channel); window.__skaldoriaAudienceChannel=bc;
      bc.onmessage = e => { if(e.data==='ready' && window.__skaldoriaAudienceSnapshot) bc.postMessage(window.__skaldoriaAudienceSnapshot); };
    }
    const data=JSON.parse(payload); data.assets=Array.from(window.__skaldoriaAssets.entries()); payload=JSON.stringify(data);
    window.__skaldoriaAudienceSnapshot=payload; window.__skaldoriaAudienceChannel.postMessage(payload);
}""")
private fun receiveAudience(channel: String, receive: (String) -> Unit): Unit = js("""{
    const bc = new BroadcastChannel('skaldoria-'+channel); window.__skaldoriaAudienceChannel=bc;
    bc.onmessage = e => { if(typeof e.data==='string' && e.data!=='ready') {
      const data=JSON.parse(e.data); for(const [path,url] of data.assets || []) window.__skaldoriaAssets.set(path,url); receive(e.data);
    } }; bc.postMessage('ready');
}""")
private fun closeAudienceChannel(): Unit = js("{ window.__skaldoriaAudienceChannel?.close(); window.__skaldoriaAudienceChannel=null; }")
internal fun publishStatus(index: Int, count: Int, title: String): Unit = js("""{
    window.__skaldoriaDeckStatus={slideIndex:index,slideCount:count,slideTitle:title};
    document.body.dataset.slideIndex=String(index); document.body.dataset.slideCount=String(count); document.body.dataset.slideTitle=title;
    document.title=(title ? title+' — ' : '')+'Skaldoria';
}""")
