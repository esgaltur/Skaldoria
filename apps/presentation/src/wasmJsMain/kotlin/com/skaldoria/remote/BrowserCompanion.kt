@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.skaldoria.remote

import com.skaldoria.core.audience.Reaction
import com.skaldoria.core.json.Json
import com.skaldoria.platform.browserFailure
import com.skaldoria.platform.browserFetch
import kotlinx.coroutines.*
import kotlin.uuid.Uuid

/** The browser owns deck state; the relay transports bounded commands and public snapshots. */
object BrowserCompanion {
    private var running: Job? = null
    private var scope: CoroutineScope? = null
    private var base = ""
    private var presenterToken = ""
    private var hostToken = ""
    fun presenterUrl(): String = "$base/remote?t=$presenterToken"

    fun start(deck: DeckControl, ready: (String) -> Unit = {}, failed: (String) -> Unit = ::browserFailure): String {
        stop()
        base = relayBase() + Uuid.random().toString()
        presenterToken = Uuid.random().toString()
        hostToken = Uuid.random().toString()
        val owner = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scope = it }
        running = owner.launch {
            var acknowledged = 0
            var announced = false
            var previousSlide = -1
            var slideHtml = ""
            try {
                while (isActive) {
                    if (previousSlide != deck.currentSlideIndex) {
                        previousSlide = deck.currentSlideIndex
                        slideHtml = deck.slideHtml(previousSlide)
                    }
                    val poll = deck.currentSlidePoll
                    val pollJson = poll?.let { "{\"question\":${Json.string(it.question)},\"options\":[${it.options.joinToString(",", transform = Json::string)}]}" } ?: "null"
                    val questions = deck.audience.snapshot().joinToString(",", "[", "]") {
                        "{\"id\":${Json.string(it.id)},\"author\":${Json.string(it.author)},\"text\":${Json.string(it.text)},\"upvotes\":${it.upvotes}}"
                    }
                    val snapshot = "{\"presenterToken\":${Json.string(presenterToken)},\"ack\":$acknowledged," +
                        "\"state\":{\"slideIndex\":${deck.currentSlideIndex},\"slideCount\":${deck.totalSlides}," +
                        "\"title\":${Json.string(deck.currentSlideTitle)},\"notes\":${Json.string(deck.currentSlideNotes.joinToString("\n"))}," +
                        "\"elapsed\":${deck.elapsedSeconds},\"blackout\":${deck.isBlackoutActive},\"whiteout\":${deck.isWhiteoutActive}," +
                        "\"poll\":$pollJson,\"questions\":$questions,\"html\":${Json.string(slideHtml)}}}"
                    val response = Json.readObject(browserFetch("$base/host", "POST", snapshot, hostToken))
                    if (!announced) { announced = true; ready(base) }
                    response.array("events").orEmpty().filterIsInstance<Json.ObjectValue>().forEach { event ->
                        val id = event.number("id")?.toIntOrNull() ?: return@forEach
                        if (id <= acknowledged) return@forEach
                        applyEvent(deck, event)
                        acknowledged = id
                    }
                    delay(600)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { failed("Companion relay: ${failure.message}") }
        }
        return base
    }

    private fun applyEvent(deck: DeckControl, event: Json.ObjectValue) {
        val voter = event.string("voter").orEmpty()
        when (event.string("action")) {
            "next" -> deck.nextSlide()
            "previous" -> deck.previousSlide()
            "blackout" -> deck.toggleBlackout()
            "whiteout" -> deck.toggleWhiteout()
            "timer" -> deck.toggleTimer()
            "resetTimer" -> deck.resetTimer()
            "question" -> event.string("text")?.takeIf { it.isNotBlank() }?.let { deck.audience.submit(event.string("author").orEmpty(), it) }
            "upvote" -> deck.audience.upvote(event.string("questionId").orEmpty(), voter)
            "vote" -> {
                val slide = event.number("slide")?.toIntOrNull()
                val option = event.number("option")?.toIntOrNull()
                if (slide == deck.currentSlideIndex && option != null && option in deck.currentSlidePoll?.options.orEmpty().indices) deck.audience.recordVote(slide, option, voter)
            }
            "reaction" -> Reaction.fromWire(event.string("reaction"))?.let { deck.audience.reactions.react(voter, it, deck.currentSlideIndex) }
        }
    }

    fun stop() {
        running?.cancel(); running = null
        val oldScope = scope
        if (oldScope != null && base.isNotEmpty()) {
            val oldBase = base; val oldToken = hostToken
            oldScope.launch {
                try { browserFetch("$oldBase/host", "DELETE", token = oldToken) }
                catch (_: Exception) { /* An unreachable relay expires the session automatically. */ }
                finally { oldScope.cancel() }
            }
        }
        scope = null
    }
}
private fun relayBase(): String = js("new URL('relay/',window.location.href).href")
