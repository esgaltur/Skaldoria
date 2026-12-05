@file:OptIn(ExperimentalWasmJsInterop::class)

package com.skaldoria.account

import com.skaldoria.accounts.AccountsClient
import com.skaldoria.accounts.FetchTransport
import kotlinx.coroutines.MainScope
import kotlin.time.Instant

fun main() {
    AccountPage(AccountsClient(FetchTransport), MainScope()).start()
}

/** A date in the reader's own language and calendar, such as "December 5, 2026". */
internal fun formatDate(instant: Instant): String = formatDate(instant.toEpochMilliseconds().toDouble())

/** A date and time in the reader's own language, such as "Dec 5, 2026, 8:09 AM". */
internal fun formatDateTime(instant: Instant): String = formatDateTime(instant.toEpochMilliseconds().toDouble())

private fun formatDate(epochMs: Double): String =
    js("new Intl.DateTimeFormat(undefined, { dateStyle: 'long' }).format(new Date(epochMs))")

private fun formatDateTime(epochMs: Double): String =
    js("new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(epochMs))")
