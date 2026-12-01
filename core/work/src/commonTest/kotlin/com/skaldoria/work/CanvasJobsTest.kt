package com.skaldoria.work.tests

import com.skaldoria.work.CanvasExportRequest
import com.skaldoria.work.SuiteJobs
import com.skaldoria.work.suiteJobRegistry

import com.esgaltur.offthread.BackgroundWorkException
import com.esgaltur.offthread.InProcessExecutor
import com.esgaltur.offthread.run
import com.skaldoria.canvas.model.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class CanvasJobsTest {
    @Test
    fun canvas_jobs_preserve_graph_and_share_the_real_compiler() = runTest {
        val work = InProcessExecutor(suiteJobRegistry)
        val doc = CanvasDocument(title = "Worker round trip", nodes = listOf(
            CanvasNode(id = "a", x = 0f, y = 0f, markdown = "# First\n\nŽluťoučký kůň"),
            CanvasNode(id = "b", x = 500f, y = 0f, markdown = "# Second")
        ), edges = listOf(CanvasEdge(id = "edge", fromNodeId = "a", toNodeId = "b")))
        val persisted = work.run(SuiteJobs.canvasSave, doc)
        assertEquals(doc, work.run(SuiteJobs.canvasRead, persisted))
        val deck = work.run(SuiteJobs.canvasExport, CanvasExportRequest(doc, true))
        assertEquals("# First\n\nŽluťoučký kůň\n\n---\n\n# Second", deck)
        val document = work.run(SuiteJobs.canvasExport, CanvasExportRequest(doc, false))
        assertTrue(document.startsWith("# Worker round trip"))
        assertFalse(document.contains("---"))
    }

    @Test
    fun malformed_canvas_is_reported_as_a_failed_job() = runTest {
        assertFailsWith<BackgroundWorkException> { InProcessExecutor(suiteJobRegistry).run(SuiteJobs.canvasRead, "not JSON") }
    }
}
