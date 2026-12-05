@file:OptIn(ExperimentalWasmJsInterop::class)

package com.skaldoria.web

import com.skaldoria.accounts.AccountSummary
import com.skaldoria.accounts.AccountsClient
import com.skaldoria.accounts.ApiResult
import com.skaldoria.accounts.initialOf
import com.skaldoria.platform.browserFailure
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.Node
import org.w3c.dom.events.KeyboardEvent

/**
 * The suite bar's account control (`#account-control` in index.html): "Sign in with Google", or
 * who is signed in, with a menu for the account page and signing out. It is real HTML beside the
 * Compose canvas, so it reads, focuses and tabs like the rest of the bar.
 *
 * Where the site offers no accounts (the LAN), it stays hidden. `aria-busy` is true until the
 * first answer from the accounts service, so assistive technology knows it may still change.
 */
internal class AccountBar(private val client: AccountsClient, private val scope: CoroutineScope) {
    private val root = element<HTMLElement>("account-control")
    private val signInLink = element<HTMLAnchorElement>("account-signin-link")
    private val menuButton = element<HTMLButtonElement>("account-menu-button")
    private val menu = element<HTMLElement>("account-menu")
    private val accountPageLink = element<HTMLAnchorElement>("account-page-link")
    private val signOutButton = element<HTMLButtonElement>("account-signout-button")

    fun start() {
        updateSignInLink()
        window.addEventListener("hashchange", { updateSignInLink() })
        signInLink.addEventListener("click", { updateSignInLink() })
        menuButton.addEventListener("click", { if (menu.hidden) openMenu() else closeMenu() })
        signOutButton.addEventListener("click", { signOut() })
        document.addEventListener("pointerdown", { event ->
            if (!menu.hidden && !root.contains(event.target?.unsafeCast<Node>())) closeMenu()
        })
        document.addEventListener("keydown", { event ->
            if (!menu.hidden && event.unsafeCast<KeyboardEvent>().key == "Escape") {
                event.preventDefault()
                closeMenu()
                menuButton.focus()
            }
        })
        scope.launch { refresh() }
    }

    private suspend fun refresh() {
        when (val me = client.me()) {
            is ApiResult.Success -> render(me.value.signInAvailable, me.value.account)
            // The service isn't there or is failing: offer nothing rather than a broken button.
            ApiResult.SignedOut, ApiResult.Unavailable, is ApiResult.Failed -> render(available = false, account = null)
        }
        root.setAttribute("aria-busy", "false")
    }

    private fun render(available: Boolean, account: AccountSummary?) {
        root.hidden = !available && account == null
        signInLink.hidden = account != null
        menuButton.hidden = account == null
        if (account == null) {
            updateSignInLink()
            closeMenu()
            return
        }
        element<HTMLElement>("account-avatar").textContent = initialOf(account.displayName)
        element<HTMLElement>("account-name").textContent = account.displayName
        element<HTMLElement>("account-menu-name").textContent = account.displayName
        element<HTMLElement>("account-menu-email").textContent = account.email
    }

    private fun signOut() {
        scope.launch {
            signOutButton.disabled = true
            try {
                when (val result = client.signOut()) {
                    is ApiResult.Failed -> browserFailure("Could not sign out. ${result.reason}.")
                    else -> {
                        closeMenu()
                        refresh()
                    }
                }
            } finally {
                signOutButton.disabled = false
            }
        }
    }

    /** Sign-in comes back to the tool that was open. */
    private fun updateSignInLink() {
        val hash = window.location.hash.takeIf { it.startsWith("#/") } ?: "#/studio"
        signInLink.href = AccountsClient.signInPath("/$hash")
    }

    private fun openMenu() {
        menu.hidden = false
        menuButton.setAttribute("aria-expanded", "true")
        accountPageLink.focus()
    }

    private fun closeMenu() {
        menu.hidden = true
        menuButton.setAttribute("aria-expanded", "false")
    }
}

private fun <T : HTMLElement> element(id: String): T =
    checkNotNull(document.getElementById(id)) { "#$id is missing from index.html" }.unsafeCast()
