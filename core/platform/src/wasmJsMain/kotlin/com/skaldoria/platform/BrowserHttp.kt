@file:OptIn(ExperimentalWasmJsInterop::class)
package com.skaldoria.platform

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** An HTTP answer: its status, whatever it was, and its body as text. */
class BrowserHttpReply(val status: Int, val body: String)

/** The text of a successful request; any other status throws with the server's answer. */
suspend fun browserFetch(url: String, method: String = "GET", body: String = "", token: String = ""): String {
    val reply = browserExchange(url, method, body, token)
    if (reply.status !in 200..299) throw IllegalStateException("Request failed (${reply.status}): ${reply.body}")
    return reply.body
}

/**
 * One request, answered with its status and body. It throws only when nothing answered: the
 * network failed, or 15 seconds passed. A body goes with every method but GET, as JSON. Requests
 * to the page's own origin carry its cookies.
 */
suspend fun browserExchange(url: String, method: String = "GET", body: String = "", token: String = ""): BrowserHttpReply =
    suspendCancellableCoroutine { continuation ->
        val id = beginExchange(url, method, body, token,
            { status, text -> if (continuation.isActive) continuation.resume(BrowserHttpReply(status, text)) },
            { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) })
        continuation.invokeOnCancellation { cancelExchange(id) }
    }

private fun beginExchange(url: String, method: String, body: String, token: String, answered: (Int, String) -> Unit, failed: (String) -> Unit): Int = js("""{
    window.__skaldoriaRequests ||= new Map(); const id = (window.__skaldoriaRequestId = (window.__skaldoriaRequestId || 0) + 1);
    const controller = new AbortController(); window.__skaldoriaRequests.set(id,controller);
    const timeout = setTimeout(() => controller.abort(),15000);
    const headers = {}; if (method !== 'GET') headers['Content-Type']='application/json'; if (token) headers.Authorization = 'Bearer ' + token;
    fetch(url,{method,headers,body:method === 'GET' ? undefined : body,signal:controller.signal})
      .then(async r => answered(r.status, await r.text()))
      .catch(e => failed(e.message)).finally(() => { clearTimeout(timeout); window.__skaldoriaRequests.delete(id); }); return id;
}""")
private fun cancelExchange(id: Int): Unit = js("{ window.__skaldoriaRequests?.get(id)?.abort(); }")
