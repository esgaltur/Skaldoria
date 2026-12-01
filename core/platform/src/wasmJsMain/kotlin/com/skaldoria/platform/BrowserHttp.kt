@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.skaldoria.platform

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

suspend fun browserFetch(url: String, method: String = "GET", body: String = "", token: String = ""): String =
    suspendCancellableCoroutine { continuation ->
        val id = beginFetch(url, method, body, token,
            { if (continuation.isActive) continuation.resume(it) },
            { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) })
        continuation.invokeOnCancellation { cancelFetch(id) }
    }

private fun beginFetch(url: String, method: String, body: String, token: String, loaded: (String) -> Unit, failed: (String) -> Unit): Int = js("""{
    window.__skaldoriaRequests ||= new Map(); const id = (window.__skaldoriaRequestId = (window.__skaldoriaRequestId || 0) + 1);
    const controller = new AbortController(); window.__skaldoriaRequests.set(id,controller);
    const timeout = setTimeout(() => controller.abort(),15000);
    const headers = {}; if (method !== 'GET') headers['Content-Type']='application/json'; if (token) headers.Authorization = 'Bearer ' + token;
    fetch(url,{method,headers,body:method === 'GET' ? undefined : body,signal:controller.signal})
      .then(async r => { if (!r.ok) throw Error('Request failed ('+r.status+'): '+await r.text()); return r.text(); })
      .then(loaded).catch(e => failed(e.message)).finally(() => { clearTimeout(timeout); window.__skaldoriaRequests.delete(id); }); return id;
}""")
private fun cancelFetch(id: Int): Unit = js("{ window.__skaldoriaRequests?.get(id)?.abort(); }")
