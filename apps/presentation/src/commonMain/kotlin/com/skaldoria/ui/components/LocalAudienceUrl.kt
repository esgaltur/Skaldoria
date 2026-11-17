package com.skaldoria.ui.components

import androidx.compose.runtime.compositionLocalOf

/**
 * Where audience phones join the poll portal, or null while the companion server is stopped.
 *
 * The poll slide used to assemble this itself from the server singleton on every composition —
 * enumerating the machine's network interfaces each time a vote animated, in every thumbnail —
 * and showed a QR code even when no server was listening. The URL is now owned by the state
 * that starts and stops the server, and slides only read it.
 */
val LocalAudienceUrl = compositionLocalOf<String?> { null }
