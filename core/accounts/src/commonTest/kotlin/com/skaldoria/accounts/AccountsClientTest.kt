package com.skaldoria.accounts

import com.skaldoria.accounts.ApiResult.Failed
import com.skaldoria.accounts.ApiResult.SignedOut
import com.skaldoria.accounts.ApiResult.Success
import com.skaldoria.accounts.ApiResult.Unavailable
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/** Replies are the ones services/accounts sends; its own tests pin the same shapes. */
class AccountsClientTest {

    private class FakeService(private val reply: (path: String) -> HttpReply) : AccountsTransport {
        val requests = mutableListOf<Pair<String, String?>>()
        override suspend fun exchange(path: String, jsonBody: String?): HttpReply {
            requests += path to jsonBody
            return reply(path)
        }
    }

    private fun answering(status: Int, body: String) = FakeService { HttpReply(status, body) }

    @Test
    fun `me reads who is signed in and whether this site offers accounts`() = runTest {
        val signedIn = """{"signedIn":true,"signInAvailable":true,"account":{"id":"a1","email":"ada@example.org","name":"Ada"}}"""
        assertEquals(Success(Me(true, AccountSummary("ada@example.org", "Ada"))), AccountsClient(answering(200, signedIn)).me())
        assertEquals(
            Success(Me(true, null)),
            AccountsClient(answering(200, """{"signedIn":false,"signInAvailable":true}""")).me(),
        )
        assertEquals(
            Success(Me(false, null)),
            AccountsClient(answering(200, """{"signedIn":false,"signInAvailable":false}""")).me(),
        )
    }

    @Test
    fun `the overview becomes typed devices with real instants`() = runTest {
        val body = """{"account":{"email":"ada@example.org","name":"Ada","createdAt":951782400000},
            "sessions":[{"handle":"0123456789abcdef","createdAt":1000,"lastUsedAt":2000,"current":true},
                        {"handle":"fedcba9876543210","createdAt":3000,"lastUsedAt":4000,"current":false}]}"""
        val overview = (AccountsClient(answering(200, body)).overview() as Success).value
        assertEquals(Profile("ada@example.org", "Ada", Instant.parse("2000-02-29T00:00:00Z")), overview.profile)
        assertEquals(
            listOf(
                Device("0123456789abcdef", Instant.fromEpochMilliseconds(1000), Instant.fromEpochMilliseconds(2000), true),
                Device("fedcba9876543210", Instant.fromEpochMilliseconds(3000), Instant.fromEpochMilliseconds(4000), false),
            ),
            overview.devices,
        )
    }

    @Test
    fun `a reply missing a field fails instead of making a half-filled model`() = runTest {
        val noTimes = """{"account":{"email":"ada@example.org","name":"Ada"},"sessions":[]}"""
        val result = AccountsClient(answering(200, noTimes)).overview()
        assertEquals(Failed(200, "The accounts service sent a reply this page doesn't understand"), result)
        assertEquals(Failed(200, "The accounts service sent a reply this page doesn't understand"), AccountsClient(answering(200, "<html>")).me())
    }

    @Test
    fun `statuses mean the same on every call`() = runTest {
        assertEquals(SignedOut, AccountsClient(answering(401, """{"error":"Sign in first"}""")).overview())
        assertEquals(Unavailable, AccountsClient(answering(404, """{"error":"Accounts are not available on this host"}""")).overview())
        assertEquals(Failed(500, "Could not load the account"), AccountsClient(answering(500, """{"error":"Could not load the account"}""")).overview())
        assertEquals(Failed(502, "The accounts service answered HTTP 502"), AccountsClient(answering(502, "Bad Gateway")).deleteAccount("a@b.c"))
        val unreachable = AccountsClient { _, _ -> throw IllegalStateException("Failed to fetch") }
        assertEquals(Failed(null, "Skaldoria could not be reached (Failed to fetch)"), unreachable.overview())
    }

    @Test
    fun `changes post JSON with every value escaped`() = runTest {
        val service = FakeService { path ->
            if (path.endsWith("end-others")) HttpReply(200, """{"ended":2}""") else HttpReply(200, """{"ok":true}""")
        }
        val client = AccountsClient(service)
        assertEquals(Success(Unit), client.endDevice("""a"b\c"""))
        assertEquals(Success(2), client.endOtherDevices())
        assertEquals(Success(Unit), client.deleteAccount("ada@example.org"))
        assertEquals(Success(Unit), client.signOut())
        assertEquals(
            listOf<Pair<String, String?>>(
                "/api/account/sessions/end" to """{"handle":"a\"b\\c"}""",
                "/api/account/sessions/end-others" to "{}",
                "/api/account/delete" to """{"email":"ada@example.org"}""",
                "/api/auth/logout" to "{}",
            ),
            service.requests,
        )
    }

    @Test
    fun `a device someone already signed out counts as signed out`() = runTest {
        assertEquals(Success(Unit), AccountsClient(answering(410, """{"error":"That device is already signed out"}""")).endDevice("x"))
        assertEquals(
            Failed(409, "That is this device; use Sign out instead"),
            AccountsClient(answering(409, """{"error":"That is this device; use Sign out instead"}""")).endDevice("x"),
        )
    }

    @Test
    fun `sign-in returns to the page it started from`() {
        assertEquals("/api/auth/google?return_to=%2F%23%2Fwriter", AccountsClient.signInPath("/#/writer"))
        assertEquals("/api/auth/google?return_to=%2Faccount%2F", AccountsClient.signInPath(AccountsClient.ACCOUNT_PAGE))
        assertEquals("%C3%A9-._~%20", percentEncode("é-._~ "))
    }

    @Test
    fun `names and initials for the avatar`() {
        assertEquals("Ada", displayNameOf(" Ada ", "ada@example.org"))
        assertEquals("ada@example.org", displayNameOf("  ", "ada@example.org"))
        assertEquals("Account", displayNameOf("", ""))
        assertEquals("A", initialOf("ada"))
        assertEquals("😀", initialOf("😀 smile"), "an emoji stays whole")
        assertEquals("?", initialOf(" "))
    }
}
