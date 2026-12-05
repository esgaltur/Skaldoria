package com.skaldoria.accounts

import com.skaldoria.accounts.ApiResult.Failed
import com.skaldoria.accounts.ApiResult.SignedOut
import com.skaldoria.accounts.ApiResult.Success
import com.skaldoria.accounts.ApiResult.Unavailable
import com.skaldoria.core.json.Json
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant

/** One request to the accounts service, on the page's own origin. A [jsonBody] makes it a POST. */
fun interface AccountsTransport {
    suspend fun exchange(path: String, jsonBody: String?): HttpReply
}

data class HttpReply(val status: Int, val body: String)

/**
 * The accounts API (services/accounts/src/api.rs and account.rs) with typed results.
 *
 * Statuses mean the same on every call: 401 is [SignedOut], 404 is [Unavailable] (the service
 * answers 404 only where accounts aren't offered), and anything else unexpected is [Failed] with
 * the service's own explanation. Replies are read by `core.json`'s grammar, field by field; a
 * reply missing a field is [Failed], never a half-filled model.
 */
class AccountsClient(private val transport: AccountsTransport) {

    suspend fun me(): ApiResult<Me> = request("/api/me", body = null) { reply ->
        val signedIn = reply.boolean("signedIn") ?: return@request null
        val available = reply.boolean("signInAvailable") ?: return@request null
        val account = if (!signedIn) null else {
            val fields = reply.fields["account"] as? Json.ObjectValue ?: return@request null
            AccountSummary(fields.string("email") ?: return@request null, fields.string("name") ?: return@request null)
        }
        Me(available, account)
    }

    suspend fun overview(): ApiResult<AccountOverview> = request("/api/account", body = null) { reply ->
        val account = reply.fields["account"] as? Json.ObjectValue ?: return@request null
        val profile = Profile(
            email = account.string("email") ?: return@request null,
            name = account.string("name") ?: return@request null,
            createdAt = account.instant("createdAt") ?: return@request null,
        )
        val devices = (reply.array("sessions") ?: return@request null).map { value ->
            val session = value as? Json.ObjectValue ?: return@request null
            Device(
                handle = session.string("handle") ?: return@request null,
                signedInAt = session.instant("createdAt") ?: return@request null,
                lastUsedAt = session.instant("lastUsedAt") ?: return@request null,
                isThisDevice = session.boolean("current") ?: return@request null,
            )
        }
        AccountOverview(profile, devices)
    }

    /** Signs out one of the account's other devices. One that is already signed out (by another
     *  tab, say) counts as done: the service says 410, and the device is out all the same. */
    suspend fun endDevice(handle: String): ApiResult<Unit> {
        val result = request("/api/account/sessions/end", """{"handle":${Json.string(handle)}}""", ::acknowledged)
        return if (result is Failed && result.status == GONE) Success(Unit) else result
    }

    /** Signs out every device but this one, and says how many that was. */
    suspend fun endOtherDevices(): ApiResult<Int> = request("/api/account/sessions/end-others", "{}") { reply ->
        reply.number("ended")?.toIntOrNull()
    }

    /** Deletes the account. The service checks [typedEmail] against the account's email. */
    suspend fun deleteAccount(typedEmail: String): ApiResult<Unit> =
        request("/api/account/delete", """{"email":${Json.string(typedEmail)}}""", ::acknowledged)

    suspend fun signOut(): ApiResult<Unit> = request("/api/auth/logout", "{}", ::acknowledged)

    private suspend fun <T> request(path: String, body: String?, decode: (Json.ObjectValue) -> T?): ApiResult<T> {
        val reply = try {
            transport.exchange(path, body)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            return Failed(null, "Skaldoria could not be reached (${failure.message ?: failure::class.simpleName})")
        }
        return when (reply.status) {
            in 200..299 -> Json.parseObject(reply.body)?.let(decode)?.let { Success(it) }
                ?: Failed(reply.status, "The accounts service sent a reply this page doesn't understand")
            UNAUTHORIZED -> SignedOut
            NOT_FOUND -> Unavailable
            else -> Failed(
                reply.status,
                Json.parseObject(reply.body)?.string("error") ?: "The accounts service answered HTTP ${reply.status}",
            )
        }
    }

    companion object {
        /** The account page, which sign-in from it returns to. */
        const val ACCOUNT_PAGE = "/account/"

        /** "Download my data": a plain link, so the browser saves the file itself. */
        const val EXPORT_PATH = "/api/account/export"

        private const val UNAUTHORIZED = 401
        private const val NOT_FOUND = 404
        private const val GONE = 410

        /** Where "Sign in with Google" goes; [returnTo] is the path on this site to come back to. */
        fun signInPath(returnTo: String): String = "/api/auth/google?return_to=" + percentEncode(returnTo)
    }
}

private fun acknowledged(reply: Json.ObjectValue): Unit? = if (reply.boolean("ok") == true) Unit else null

private fun Json.ObjectValue.boolean(name: String): Boolean? = (fields[name] as? Json.BooleanValue)?.value

private fun Json.ObjectValue.instant(name: String): Instant? =
    number(name)?.toLongOrNull()?.let(Instant::fromEpochMilliseconds)

/** RFC 3986 percent-encoding of everything but the unreserved characters, over UTF-8. */
internal fun percentEncode(text: String): String = buildString {
    for (byte in text.encodeToByteArray()) {
        val unsigned = byte.toInt() and 0xFF
        val char = unsigned.toChar()
        if (char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' || char in "-._~") append(char)
        else append('%').append(HEX[unsigned shr 4]).append(HEX[unsigned and 0x0F])
    }
}

private const val HEX = "0123456789ABCDEF"
