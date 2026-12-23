@file:OptIn(ExperimentalWasmJsInterop::class)
package com.skaldoria.web

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
import com.skaldoria.canvas.CanvasWindowContent
import com.skaldoria.canvas.handleKeyEvent
import com.skaldoria.canvas.handleShortcutKey
import com.skaldoria.core.presentation.DeckSurface
import com.skaldoria.cv.*
import com.skaldoria.export.BrowserDeckExports
import com.skaldoria.platform.*
import com.skaldoria.theme.BuiltinThemes
import com.skaldoria.ui.DeckKeyHandler
import com.skaldoria.ui.handleStudioKey
import com.skaldoria.ui.components.ProvideDeckEnvironment
import com.skaldoria.ui.screens.*
import com.skaldoria.writer.WriterEditor
import com.skaldoria.writer.handleWindowKeyEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest

@Composable
fun SuiteWorkspace() {
    val session = remember { SuiteSession() }
    val routing = remember { BrowserRouting() }
    val audience = remember { AudienceWindowBridge() }
    val state = session.studio
    val savedViews = rememberSaveableStateHolder()
    var canvasTheme by remember { mutableStateOf(BuiltinThemes.SkaldoriaDark) }

    DisposableEffect(Unit) {
        routing.install()
        installSuiteHooks(
            loaded = { text, path -> state.loadMarkdownFromFile(path, text) },
            step = { if (it > 0) state.next() else state.prev() },
            goTo = state::goToSlide,
            error = { session.error = it },
            action = { action -> when (action) {
                "new" -> { state.startBlankPresentation(); routing.navigate(SuiteTool.Studio) }
                "project" -> BrowserDocuments.openProject(state::openPath) { session.error = it }
                "audience" -> if (!audience.toggle()) session.error = "Allow popups to open the audience window."
                "fullscreen" -> toggleBrowserFullscreen()
            } },
            canvasKey = { code, isKeyDown, isCommand, isShift ->
                val key = mapDomCodeToComposeKey(code)
                if (routing.tool == SuiteTool.Canvas && key != null) {
                    session.canvas.handleShortcutKey(key, isKeyDown, isCommand, isShift)
                } else false
            }
        )
        onDispose { routing.dispose(); audience.dispose(); session.dispose(); BrowserDeckExports.dispose(); uninstallSuiteHooks() }
    }
    LaunchedEffect(Unit) { session.initializeCanvas() }
    LaunchedEffect(session) {
        snapshotFlow { Triple(session.writer.text, session.canvas.document.nodes.size, session.cv?.state?.source?.text.orEmpty()) }
            .collectLatest { (writer, nodes, cv) -> publishDocuments(writer, nodes, cv) }
    }
    LaunchedEffect(routing.tool) { if (routing.tool == SuiteTool.Cv) session.initializeCv() }
    LaunchedEffect(Unit) {
        val remote = queryValue("deck")
        if (remote.isNotEmpty()) {
            try { state.loadMarkdownFromFile(remote, browserFetch(remote)); state.startPresenting() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { session.error = "Could not load deck: ${failure.message}" }
        }
    }
    // The presenter view opens the stage, or reuses the one already open; leaving it closes the stage.
    LaunchedEffect(state.isPresenterModeActive) {
        if (!state.isPresenterModeActive) audience.closeWindow()
        else if (!audience.open()) session.error = "Allow popups, then select Audience window to open the stage."
    }
    LaunchedEffect(audience.isOpen) { markAudienceButton(audience.isOpen) }
    LaunchedEffect(state.currentSlideIndex) { updateSlideHash(state.currentSlideIndex) }
    LaunchedEffect(audience) { audience.mirror(state) }
    // Read here, not inside SideEffect: a SideEffect does not subscribe to what it reads, so
    // starting a presentation never re-ran it and the suite bar stayed over the deck.
    val presentingInThisTab = state.isFullscreen && !state.isPresenterModeActive
    val slideIndex = state.currentSlideIndex
    val slideCount = state.slides.size
    val slideTitle = state.currentSlide?.title.orEmpty()
    SideEffect {
        routeChrome(routing.tool.path, presentingInThisTab)
        publishStatus(slideIndex, slideCount, slideTitle)
    }
    PersistSuiteDrafts(session)

    val exitPresenterMode = {
        state.endPresenting()
        audience.closeWindow()
    }

    MaterialTheme {
        Box(Modifier.fillMaxSize().onKeyEvent { event ->
            when (routing.tool) {
                SuiteTool.Studio -> when {
                    state.isPresenterModeActive -> DeckKeyHandler.handle(event, state, DeckSurface.Console, exitPresenterMode)
                    state.isFullscreen -> DeckKeyHandler.handle(event, state, DeckSurface.Deck, state::endPresenting)
                    else -> handleStudioKey(event, state)
                }
                SuiteTool.Writer -> session.writer.handleWindowKeyEvent(event, session.writerFiles::open, session.writerFiles::save)
                SuiteTool.Canvas -> session.canvas.handleKeyEvent(event)
                // The CV workspace handles its own keys.
                SuiteTool.Cv -> false
            }
        }) {
            savedViews.SaveableStateProvider(routing.tool.path) {
                when (routing.tool) {
                    SuiteTool.Studio -> ProvideDeckEnvironment(state.deckBaseDir, state.audienceUrl) {
                        when {
                            state.isPresenterModeActive -> PresenterView(state, exitPresenterMode)
                            state.isFullscreen -> FullscreenDeck(state)
                            state.showWelcome -> WelcomeScreen(state)
                            else -> EditorWorkspace(state)
                        }
                    }
                    SuiteTool.Writer -> WriterEditor(session.writer, session.writerFiles::open, session.writerFiles::save)
                    SuiteTool.Canvas -> CanvasWindowContent(session.canvas, canvasTheme, { canvasTheme = it }, session.canvasFiles)
                    SuiteTool.Cv -> session.cv?.let { BrowserCvWorkspace(it) } ?: Text("Loading CV fonts…")
                }
            }
            session.error?.let { message ->
                AlertDialog(onDismissRequest = { session.error = null }, title = { Text("Operation failed") }, text = { Text(message) },
                    confirmButton = { TextButton(onClick = { session.error = null }) { Text("Close") } })
            }
        }
    }
}


private fun mapDomCodeToComposeKey(code: String): Key? = when (code) {
    "KeyD" -> Key.D
    "KeyZ" -> Key.Z
    "KeyY" -> Key.Y
    "KeyA" -> Key.A
    "KeyV" -> Key.V
    "KeyC" -> Key.C
    "KeyH" -> Key.H
    "ArrowLeft" -> Key.DirectionLeft
    "ArrowRight" -> Key.DirectionRight
    "ArrowUp" -> Key.DirectionUp
    "ArrowDown" -> Key.DirectionDown
    "Delete" -> Key.Delete
    "Backspace" -> Key.Backspace
    "Enter", "NumpadEnter" -> Key.Enter
    "Escape" -> Key.Escape
    "Space" -> Key.Spacebar
    "Equal", "NumpadAdd" -> Key.Equals
    "Minus", "NumpadSubtract" -> Key.Minus
    "Digit0", "Numpad0" -> Key.Zero
    "F5" -> Key.F5
    "PageUp" -> Key.PageUp
    "PageDown" -> Key.PageDown
    "Home" -> Key.MoveHome
    "End" -> Key.MoveEnd
    else -> null
}

private fun installSuiteHooks(
    loaded: (String, String) -> Unit,
    step: (Int) -> Unit,
    goTo: (Int) -> Unit,
    error: (String) -> Unit,
    action: (String) -> Unit,
    canvasKey: (String, Boolean, Boolean, Boolean) -> Boolean
): Unit = js("""{
    window.__skaldoriaLoadMarkdown = loaded; window.__skaldoriaStepSlide=step; window.__skaldoriaError=error;
    window.__skaldoriaGotoSlide=goTo;
    window.__skaldoriaSuiteAction = action;
    if (window.__skaldoriaPendingError) { error(window.__skaldoriaPendingError); window.__skaldoriaPendingError=''; }
    const input=document.getElementById('skaldoria-file-input');
    input.onchange=async()=>{ try { if(input.files[0]) loaded(await input.files[0].text(),input.files[0].name); }catch(e){error(e.message);} };
    window.__skaldoriaDrop=async e=>{if(document.documentElement.dataset.view!=='app')return; e.preventDefault(); try { const f=e.dataTransfer.files[0]; if(f) loaded(await f.text(),f.name); }catch(err){error(err.message);} };
    window.__skaldoriaDrag=e=>{if(document.documentElement.dataset.view==='app') e.preventDefault();};
    window.__skaldoriaContextMenu=e=>{if(document.documentElement.dataset.view==='app' && document.body.dataset.tool==='canvas' && e.target.closest('#skaldoria-root')) e.preventDefault();};
    const makeCanvasKey = (isDown) => (e) => {
        if (document.documentElement.dataset.view !== 'app' || document.body.dataset.tool !== 'canvas') return;
        const active = document.activeElement;
        if (active && active !== document.body && active !== document.documentElement) return;
        if (canvasKey(e.code || '', isDown, !!(e.ctrlKey || e.metaKey), !!e.shiftKey)) e.preventDefault();
    };
    window.__skaldoriaCanvasKeyDown = makeCanvasKey(true);
    window.__skaldoriaCanvasKeyUp = makeCanvasKey(false);
    addEventListener('drop',window.__skaldoriaDrop); addEventListener('dragover',window.__skaldoriaDrag); addEventListener('contextmenu',window.__skaldoriaContextMenu);
    addEventListener('keydown',window.__skaldoriaCanvasKeyDown); addEventListener('keyup',window.__skaldoriaCanvasKeyUp);
    window.__skaldoriaHash=()=>{ const m=location.hash.match(/slide=(\d+)/); if(m) window.__skaldoriaGotoSlide?.(Number(m[1])-1); };
    addEventListener('hashchange',window.__skaldoriaHash);
}""")
private fun uninstallSuiteHooks(): Unit = js("""{
    removeEventListener('drop',window.__skaldoriaDrop); removeEventListener('dragover',window.__skaldoriaDrag); removeEventListener('contextmenu',window.__skaldoriaContextMenu);
    removeEventListener('keydown',window.__skaldoriaCanvasKeyDown); removeEventListener('keyup',window.__skaldoriaCanvasKeyUp);
    removeEventListener('hashchange',window.__skaldoriaHash);
}""")
internal fun toggleBrowserFullscreen(): Unit = js("""{
    if(document.fullscreenElement) document.exitFullscreen(); else document.documentElement.requestFullscreen?.().catch(e=>window.__skaldoriaError(e.message));
}""")
private fun publishDocuments(writer: String, nodes: Int, cv: String): Unit = js("{ window.__skaldoriaDocuments={writer,canvasNodes:nodes,cv}; }")
