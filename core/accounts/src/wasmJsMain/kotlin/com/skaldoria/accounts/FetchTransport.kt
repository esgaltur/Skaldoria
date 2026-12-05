package com.skaldoria.accounts

import com.skaldoria.platform.browserExchange

/** [AccountsTransport] over the browser's fetch. The service is on the page's own origin, so the
 *  session cookie goes along and the service's origin check sees this site. */
object FetchTransport : AccountsTransport {
    override suspend fun exchange(path: String, jsonBody: String?): HttpReply {
        val reply = if (jsonBody == null) browserExchange(path) else browserExchange(path, "POST", jsonBody)
        return HttpReply(reply.status, reply.body)
    }
}
