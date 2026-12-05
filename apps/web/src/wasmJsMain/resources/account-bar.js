(() => {
  'use strict';
  const root = document.getElementById('account-control');
  const signInLink = document.getElementById('account-signin-link');
  const menuButton = document.getElementById('account-menu-button');
  const avatar = document.getElementById('account-avatar');
  const nameLabel = document.getElementById('account-name');
  const menu = document.getElementById('account-menu');
  const menuName = document.getElementById('account-menu-name');
  const menuEmail = document.getElementById('account-menu-email');
  const signOutButton = document.getElementById('account-signout-button');
  if (!root || !signInLink || !menuButton || !menu || !signOutButton) return;

  let state = { loaded: false, signedIn: false, signInAvailable: false, account: null };

  function currentReturnTo() {
    const hash = location.hash && location.hash.startsWith('#/') ? location.hash : '#/studio';
    return '/' + hash;
  }

  function updateSignInHref() {
    signInLink.href = '/api/auth/google?return_to=' + encodeURIComponent(currentReturnTo());
  }

  function initialOf(account) {
    const source = (account?.name || account?.email || '?').trim();
    return (Array.from(source)[0] || '?').toUpperCase();
  }

  function closeMenu(restoreFocus = false) {
    menu.hidden = true;
    menuButton.setAttribute('aria-expanded', 'false');
    if (restoreFocus) menuButton.focus();
  }

  function render() {
    if (!state.signInAvailable && !state.signedIn) {
      root.hidden = true;
      closeMenu();
      return;
    }
    root.hidden = false;
    if (state.signedIn && state.account) {
      const displayName = (state.account.name || state.account.email || 'Account').trim();
      signInLink.hidden = true;
      menuButton.hidden = false;
      avatar.textContent = initialOf(state.account);
      nameLabel.textContent = displayName;
      menuName.textContent = displayName;
      menuEmail.textContent = state.account.email || '';
    } else {
      updateSignInHref();
      signInLink.hidden = false;
      menuButton.hidden = true;
      closeMenu();
    }
  }

  async function refresh() {
    try {
      const response = await fetch('/api/me', {
        credentials: 'same-origin',
        headers: { Accept: 'application/json' },
      });
      if (!response.ok) {
        state = { loaded: true, signedIn: false, signInAvailable: false, account: null };
        render();
        return state;
      }
      const data = await response.json();
      state = {
        loaded: true,
        signedIn: Boolean(data?.signedIn && data?.account),
        signInAvailable: Boolean(data?.signInAvailable),
        account: data?.signedIn && data?.account ? data.account : null,
      };
    } catch {
      state = { loaded: true, signedIn: false, signInAvailable: false, account: null };
    }
    render();
    return state;
  }

  menuButton.addEventListener('click', () => {
    const opening = menu.hidden;
    menu.hidden = !opening;
    menuButton.setAttribute('aria-expanded', String(opening));
    if (opening) signOutButton.focus();
  });

  signInLink.addEventListener('click', updateSignInHref);

  signOutButton.addEventListener('click', async () => {
    signOutButton.disabled = true;
    try {
      const response = await fetch('/api/auth/logout', {
        method: 'POST',
        credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: '{}',
      });
      if (!response.ok) {
        window.skaldoriaFiles?.fail?.('Could not sign out (HTTP ' + response.status + ').');
        return;
      }
      closeMenu();
      await refresh();
    } catch (error) {
      window.skaldoriaFiles?.fail?.('Could not sign out: ' + (error?.message || String(error)));
    } finally {
      signOutButton.disabled = false;
    }
  });

  document.addEventListener('pointerdown', e => {
    if (!menu.hidden && !root.contains(e.target)) closeMenu();
  });
  document.addEventListener('keydown', e => {
    if (!menu.hidden && e.key === 'Escape') {
      e.preventDefault();
      closeMenu(true);
    }
  });
  addEventListener('hashchange', updateSignInHref);

  window.__skaldoriaAccount = {
    get state() { return state; },
    refresh,
  };
  updateSignInHref();
  refresh();
})();
