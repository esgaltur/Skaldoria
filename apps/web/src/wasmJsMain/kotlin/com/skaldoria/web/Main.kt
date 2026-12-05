package com.skaldoria.web
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.skaldoria.accounts.AccountsClient
import com.skaldoria.accounts.FetchTransport
import com.skaldoria.work.BrowserSuiteWork
import kotlinx.coroutines.MainScope

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    BrowserSuiteWork.configure(WorkerBuild.PATH)
    val channel = queryValue("audience")
    // The audience window shows slides only; its copy of the suite bar stays hidden.
    if (channel.isEmpty()) AccountBar(AccountsClient(FetchTransport), MainScope()).start()
    ComposeViewport(viewportContainerId = "skaldoria-root") {
        if (channel.isNotEmpty()) AudienceWindow(channel) else SuiteWorkspace()
    }
}
