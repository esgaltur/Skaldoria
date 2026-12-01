package com.skaldoria.worker
import com.esgaltur.offthread.runWorkerKernel
import com.skaldoria.work.suiteJobRegistry

fun main() = runWorkerKernel(suiteJobRegistry)
