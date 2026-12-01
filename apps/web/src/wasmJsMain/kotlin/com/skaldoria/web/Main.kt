package com.skaldoria.web
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.skaldoria.work.BrowserSuiteWork

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    BrowserSuiteWork.configure(WorkerBuild.PATH)
    ComposeViewport(viewportContainerId = "skaldoria-root") {
        val channel = queryValue("audience")
        if (channel.isNotEmpty()) AudienceWindow(channel) else SuiteWorkspace()
    }
}
