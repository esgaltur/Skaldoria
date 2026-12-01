@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.skaldoria.work

import com.esgaltur.offthread.*

/** One bounded, lazy worker pool for the suite, independent of Compose and document state. */
object BrowserSuiteWork {
    private var executor: BackgroundExecutor? = null
    fun configure(workerUrl: String) {
        if (executor != null) return
        val workers = BrowserWorkerExecutor(workerUrl, requiredJobs = SuiteJobs.required)
        executor = if (workers.supported) workers.resilient() else InProcessExecutor(suiteJobRegistry)
        publishMode(workers.supported)
    }
    suspend fun <I, O> run(job: Job<I, O>, input: I): O {
        val result = checkNotNull(executor) { "Background work is not initialized" }.run(job, input)
        publishCompleted(job.name)
        return result
    }
}
private fun publishMode(workers: Boolean): Unit = js("{ globalThis.__skaldoriaWork={mode:workers?'worker':'in-process',completed:0,lastJob:''}; }")
private fun publishCompleted(job: String): Unit = js("{ globalThis.__skaldoriaWork.completed++; globalThis.__skaldoriaWork.lastJob=job; }")
