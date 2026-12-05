package com.skaldoria.accounts

import kotlin.time.Instant

/** What `GET /api/me` reports. */
data class Me(
    /** Whether this site offers accounts at all: skaldoria.app does, the LAN doesn't. */
    val signInAvailable: Boolean,
    /** Who is signed in in this browser, if anyone. */
    val account: AccountSummary?,
)

data class AccountSummary(val email: String, val name: String) {
    val displayName: String get() = displayNameOf(name, email)
}

/** What `GET /api/account` reports: the profile and the devices signed in to it. */
data class AccountOverview(val profile: Profile, val devices: List<Device>)

data class Profile(val email: String, val name: String, val createdAt: Instant) {
    val displayName: String get() = displayNameOf(name, email)
}

/** A signed-in browser, known by a short handle of its session and by its times, nothing more. */
data class Device(val handle: String, val signedInAt: Instant, val lastUsedAt: Instant, val isThisDevice: Boolean)

/** How a call to the accounts service ended. */
sealed interface ApiResult<out T> {
    data class Success<out T>(val value: T) : ApiResult<T>

    /** No valid session: never signed in here, signed out elsewhere, or the account was deleted. */
    data object SignedOut : ApiResult<Nothing>

    /** This site doesn't offer accounts (the LAN), so there is nothing to sign in to. */
    data object Unavailable : ApiResult<Nothing>

    /** Anything else. [reason] is a sentence fit to show after the one saying what failed, such
     *  as "Could not delete your account." [status] is null when the service wasn't reached. */
    data class Failed(val status: Int?, val reason: String) : ApiResult<Nothing>
}

/** The name to show for an account: its name, else its email. */
fun displayNameOf(name: String, email: String): String = name.trim().ifEmpty { email.trim() }.ifEmpty { "Account" }

/** The first character of [name], upper-cased, for an avatar. A character outside the Basic
 *  Multilingual Plane (an emoji, say) is two UTF-16 units and is kept whole. */
fun initialOf(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?"
    val length = if (trimmed[0].isHighSurrogate() && trimmed.length > 1) 2 else 1
    return trimmed.substring(0, length).uppercase()
}
