@file:OptIn(ExperimentalWasmJsInterop::class)

package com.skaldoria.account

import com.skaldoria.accounts.AccountOverview
import com.skaldoria.accounts.AccountsClient
import com.skaldoria.accounts.ApiResult
import com.skaldoria.accounts.Device
import com.skaldoria.accounts.initialOf
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement

/** What the page shows. Exactly one of the four sections is visible at a time. */
private sealed interface View {
    data object Loading : View
    data class SignedOut(val signInAvailable: Boolean) : View
    data class SignedIn(val overview: AccountOverview) : View
    data object Deleted : View
}

/**
 * The account page: who you are, your signed-in devices, your data, and deleting the account.
 * The markup is `index.html`; this fills it in and answers its buttons. Every value goes in as
 * text, never as HTML.
 */
class AccountPage(private val client: AccountsClient, private val scope: CoroutineScope) {
    private val loading = element<HTMLElement>("account-loading")
    private val signedOut = element<HTMLElement>("signed-out")
    private val signedIn = element<HTMLElement>("signed-in")
    private val deleted = element<HTMLElement>("deleted")
    private val errorBox = element<HTMLElement>("account-error")
    private val deviceList = element<HTMLElement>("device-list")
    private val endOthersButton = element<HTMLButtonElement>("end-other-sessions")
    private val confirmInput = element<HTMLInputElement>("delete-confirm")
    private val deleteButton = element<HTMLButtonElement>("delete-account")

    /** The email the delete confirmation must match, while an account is shown. */
    private var accountEmail: String? = null

    fun start() {
        element<HTMLAnchorElement>("signed-out-signin").href = AccountsClient.signInPath(AccountsClient.ACCOUNT_PAGE)
        element<HTMLAnchorElement>("export-link").href = AccountsClient.EXPORT_PATH
        endOthersButton.addEventListener("click", {
            change(endOthersButton, "Could not sign the other devices out") { client.endOtherDevices() }
        })
        confirmInput.addEventListener("input", { deleteButton.disabled = !confirmed() })
        deleteButton.addEventListener("click", { deleteAccount() })
        scope.launch { load() }
    }

    private suspend fun load() {
        when (val result = client.overview()) {
            is ApiResult.Success -> show(View.SignedIn(result.value))
            ApiResult.SignedOut, ApiResult.Unavailable -> showSignedOut()
            is ApiResult.Failed -> {
                report("Could not load your account. ${result.reason}.")
                showSignedOut()
            }
        }
    }

    /** Signed out, or on a site without accounts: `/api/me` tells which. */
    private suspend fun showSignedOut() {
        val available = (client.me() as? ApiResult.Success)?.value?.signInAvailable == true
        show(View.SignedOut(available))
    }

    private fun show(view: View) {
        loading.hidden = view != View.Loading
        signedOut.hidden = view !is View.SignedOut
        signedIn.hidden = view !is View.SignedIn
        deleted.hidden = view != View.Deleted
        accountEmail = (view as? View.SignedIn)?.overview?.profile?.email
        when (view) {
            is View.SignedOut -> {
                element<HTMLElement>("signed-out-signin").hidden = !view.signInAvailable
                element<HTMLElement>("signed-out-text").textContent = if (view.signInAvailable) {
                    "Sign in to see your account."
                } else {
                    "Accounts are available on skaldoria.app. Here, Skaldoria works without one."
                }
            }
            is View.SignedIn -> renderAccount(view.overview)
            View.Loading, View.Deleted -> Unit
        }
        deleteButton.disabled = !confirmed()
    }

    private fun renderAccount(overview: AccountOverview) {
        val profile = overview.profile
        element<HTMLElement>("profile-avatar").textContent = initialOf(profile.displayName)
        element<HTMLElement>("profile-name").textContent = profile.displayName
        element<HTMLElement>("profile-email").textContent = profile.email
        element<HTMLElement>("profile-since").textContent = "Member since ${formatDate(profile.createdAt)}"
        element<HTMLElement>("delete-email").textContent = profile.email
        deviceList.textContent = ""
        overview.devices.forEach { deviceList.appendChild(deviceRow(it)) }
        endOthersButton.hidden = overview.devices.none { !it.isThisDevice }
    }

    private fun deviceRow(device: Device): HTMLElement {
        val lastUsed = formatDateTime(device.lastUsedAt)
        val row = create<HTMLElement>("li").apply {
            className = "device"
            setAttribute("data-handle", device.handle)
        }
        val description = create<HTMLElement>("div")
        description.appendChild(create<HTMLElement>("strong").apply {
            textContent = if (device.isThisDevice) "This device" else "Another device"
        })
        description.appendChild(create<HTMLElement>("small").apply {
            textContent = "Signed in ${formatDateTime(device.signedInAt)} · last used $lastUsed"
        })
        row.appendChild(description)
        if (!device.isThisDevice) {
            val button = create<HTMLButtonElement>("button").apply {
                type = "button"
                textContent = "Sign out"
                setAttribute("aria-label", "Sign out the device last used $lastUsed")
            }
            button.addEventListener("click", {
                change(button, "Could not sign that device out") { client.endDevice(device.handle) }
            })
            row.appendChild(button)
        }
        return row
    }

    /** Runs a change, then shows the account as it now is: signed out, if it was this session
     *  that ended elsewhere meanwhile. */
    private fun change(button: HTMLButtonElement, failure: String, action: suspend () -> ApiResult<*>) {
        scope.launch {
            button.disabled = true
            report(null)
            try {
                val result = action()
                if (result is ApiResult.Failed) report("$failure. ${result.reason}.")
                load()
            } finally {
                button.disabled = false
            }
        }
    }

    private fun deleteAccount() {
        if (!confirmed()) return
        scope.launch {
            deleteButton.disabled = true
            report(null)
            when (val result = client.deleteAccount(confirmInput.value.trim())) {
                is ApiResult.Success -> {
                    confirmInput.value = ""
                    show(View.Deleted)
                }
                ApiResult.SignedOut, ApiResult.Unavailable -> showSignedOut()
                is ApiResult.Failed -> {
                    report("Could not delete your account. ${result.reason}.")
                    deleteButton.disabled = !confirmed()
                }
            }
        }
    }

    private fun confirmed(): Boolean {
        val email = accountEmail ?: return false
        return confirmInput.value.trim().lowercase() == email.trim().lowercase()
    }

    private fun report(message: String?) {
        errorBox.textContent = message.orEmpty()
        errorBox.hidden = message == null
    }
}

private fun <T : HTMLElement> element(id: String): T =
    checkNotNull(document.getElementById(id)) { "#$id is missing from index.html" }.unsafeCast()

private fun <T : HTMLElement> create(tag: String): T = document.createElement(tag).unsafeCast()
