package com.skaldoria.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import java.io.File

/**
 * Where audience phones join the poll portal, or null while the companion server is stopped.
 *
 * The poll slide used to assemble this itself from the server singleton on every composition —
 * enumerating the machine's network interfaces each time a vote animated, in every thumbnail —
 * and showed a QR code even when no server was listening. The URL is now owned by the state
 * that starts and stops the server, and slides only read it.
 */
val LocalAudienceUrl = compositionLocalOf<String?> { null }

/**
 * Provides what slide content needs from the deck that is not part of a slide: the folder
 * relative image paths resolve against ([LocalDeckBaseDir]) and the audience portal address
 * ([LocalAudienceUrl]). Provided once per window root so no layout threads them down.
 */
@Composable
fun ProvideDeckEnvironment(baseDir: File?, audienceUrl: String?, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalDeckBaseDir provides baseDir,
        LocalAudienceUrl provides audienceUrl,
        content = content
    )
}
