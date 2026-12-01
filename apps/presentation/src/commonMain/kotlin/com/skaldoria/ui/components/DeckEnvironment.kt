package com.skaldoria.ui.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.skaldoria.platform.*
import com.skaldoria.platform.LocalFile as File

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

val LocalDeckBaseDir = compositionLocalOf<File?> { null }
