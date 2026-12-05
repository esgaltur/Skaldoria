# Accounts — plan for 1.5.0

**Drafted:** 2026-12-04 · **Status:** phase 2 done: Google sign-in, sessions, suite bar and credential setup script

Skaldoria accounts let people sign in on skaldoria.app so their work follows them between browsers
and devices, and so only signed-in presenters can open phone-remote and audience sessions. Nobody
has to sign in: without an account everything works as it does today, stored in the browser.

## Decisions

| | Chosen | Why |
| :--- | :--- | :--- |
| Sign-in | **Google only** | Almost everyone has one; another provider is one more row in `identities` later. |
| Storage | **SQLite on the Pi** | One file next to the service. Documents never leave the machine. |
| Server | **New Rust service, axum** | Twin Circuit's Google sign-in already runs in production on the same stack. One 3 MB binary using a few MB of memory, on a Pi shared with other services. The server stores drafts as text and never reads them, so sharing Kotlin models would gain little. |
| Guests | **Unchanged** | Local-first stays the default; an account adds sync, it never gates editing. |

## What 1.5.0 does

1. **Sign in with Google** from the suite bar, and sign out. The bar shows who is signed in.
2. **Drafts follow the account.** The browser keeps one draft per app (Studio, Writer, Canvas,
   CV); a signed-in person's drafts are stored on the server too and load on any device.
3. **Phone-remote and audience sessions need a signed-in presenter**, with a per-account limit.
   Audience members never need an account. This replaces today's global limit of 32 sessions,
   which anyone on the internet can fill.
4. **Delete my account** removes everything at once; **Download my data** exports the drafts.
5. **A privacy page** says what is stored, why, for how long, and how to delete it.

Not in 1.5.0: other providers, sharing or collaboration, more than one document per app, sync for
the desktop apps, passwords.

## Architecture

```
browser ──https──▶ Cloudflare ──tunnel──▶ nginx :8090 ─┬─ /          static suite
                                                       ├─ /relay/    relay (Python, unchanged)
                                                       └─ /api/      accounts (Rust) ──▶ SQLite
```

- **Crate `skaldoria-accounts`** in `services/accounts/`: axum and tokio, with SQLite compiled in
  (`rusqlite`, bundled), so the Pi needs no library installed. It is outside the Gradle build;
  `scripts/verify.ps1` runs its tests, lint and formatting check.
- **Built in Docker** for the Pi's 64-bit ARM (`services/accounts/Dockerfile`), on any x86-64
  machine with Docker.
- **Runs on the Pi** as `skaldoria-accounts.service`, on `127.0.0.1:8099` only; it refuses any
  other address. It is hardened like the tunnel (`DynamicUser`, `ProtectSystem=strict`, a system
  call filter, an exposure score of 1.1). Its database is in `StateDirectory=skaldoria-accounts`,
  and its secrets come as systemd credentials. Until sign-in needs Google, it may reach loopback
  only.
- **Same origin.** nginx routes `/api/` to the service, so the session cookie is first-party and no
  CORS is needed.
- **It never fetches an address a visitor supplies.** Its only outgoing calls are Google's fixed
  endpoints. Otherwise it could be used to reach other services on the Pi's loopback, which the
  tunnel itself can't.
- **Sign-in works on skaldoria.app only.** Google accepts `https` redirect URIs on public names and
  `localhost`, not a LAN address. On the LAN, Skaldoria works as today, without accounts.

## Sign-in

OAuth 2.0 authorization code flow with PKCE (`services/accounts/src/auth.rs`), the same flow as
Twin Circuit's sign-in.

- `GET /api/auth/google` starts it. `state`, the PKCE verifier and the return path are kept
  server-side for 10 minutes. The state also goes into a `__Host-skaldoria_signin` cookie for those
  10 minutes.
- `GET /api/auth/google/callback` checks `state` and finishes **only in the browser holding that
  cookie**. Otherwise someone could approve a sign-in with their own Google account and send the
  link to you. You would be signed in to their account, and your drafts would sync to it. Then the
  callback exchanges the code with the client secret, and reads the person's Google subject id,
  email and name from Google's userinfo endpoint. The account is keyed by the **subject id**, never
  the email, which can change hands.
- **Session.** A random 256-bit token in a `__Host-` cookie: `Secure`, `HttpOnly`,
  `SameSite=Lax`, `Path=/`. The database stores only its SHA-256. It lasts 30 days from last use,
  and signing out deletes it.
- **Changes need proof of origin.** Every request that changes something must be JSON and come from
  the site's own origin, as the relay already requires.
- **Scopes:** `openid email profile`. These are non-sensitive, so Google's consent screen needs no
  verification review.

## Data

| Table | Columns |
| :--- | :--- |
| `accounts` | `id`, `email`, `name`, `created_at` |
| `identities` | `provider`, `subject` (unique together), `account_id` |
| `sessions` | `token_hash`, `account_id`, `created_at`, `last_used_at` |
| `drafts` | `account_id`, `app` (`studio`/`writer`/`canvas`/`cv`), `content`, `revision`, `updated_at` |

Limits: 4 MB per draft, matching the relay's body limit, enforced by the table itself. Deleting an
account deletes everything it owns, also enforced by the tables.

Schema changes go through numbered migrations, applied at startup, each in its own transaction. A
release refuses a database from a newer one. So `deploy-accounts.ps1` copies the database before
switching releases, and puts the copy back if the new release fails.

## Sync

- **Upload.** The suite already autosaves each app's draft after 400 ms of quiet. When signed in,
  it also uploads the draft after 2 s of quiet, with the revision it was based on.
- **Never overwrite silently.** If the server's revision moved on (another device), the upload is
  refused with the server's copy, and the app asks: *keep this one* or *use the other*. The same
  happens at sign-in when a local draft and the account's draft differ.
- **Offline.** Editing carries on locally; uploads resume when the server answers.

## Relay sessions

nginx asks the accounts service before letting a presenter open a relay session
(`auth_request` on `POST /relay/<id>/host`). The service answers with the account id, which only
nginx may pass to the relay. The relay then limits sessions per account instead of globally.
Audience and remote pages, and their votes and questions, stay open to anyone holding the link's
token, as today.

## Privacy and operations

- **Privacy page** at `/privacy`, linked from the sign-in button. It covers what is stored (Google
  subject id, email, name, drafts), why, retention (until you delete it; backups for 14 days), and
  deletion. Its text is approved before release.
- **Backups.** A nightly encrypted copy of the database is kept for 14 days, and a weekly restore
  check proves the copies can be read back.
- **Secrets.** The Google client id and secret are checked against Google and installed by
  `scripts/configure-accounts.ps1 -Install` with a hidden prompt into `/etc/skaldoria`
  (root, 0600, encrypted with `systemd-creds --with-key=host`), and passed to the service via a
  systemd drop-in as credentials (`$CREDENTIALS_DIRECTORY`). They never go into the repository or
  onto a command line.
- **Deploy.** `deploy-accounts.ps1` stages versioned releases, checks health, and rolls back, as
  `deploy-web.ps1` does.

## Phases (test-first)

| # | Phase | Done when |
| :- | :--- | :--- |
| 1 | Service skeleton ✅ | The module builds and passes tests. It runs on the Pi behind `/api/` with a health check. The schema and migrations are in place. It is hardened, deployed, and can be rolled back. |
| 2 | Google sign-in and sessions ✅ | Sign-in and sign-out work on skaldoria.app. `/api/me` reports who is signed in, and the suite bar shows it. Tested against a fake OAuth provider. |
| 3 | Draft sync | All four apps sync, and both conflict prompts and offline editing are covered by browser tests. |
| 4 | Relay sessions per account | Opening a relay session needs a signed-in presenter, with a per-account limit. The audience is unaffected. |
| 5 | Privacy, deletion, export, backups | The privacy page is approved. Deleting an account and exporting data are tested, and backups and the restore check run. |
| 6 | Release 1.5.0 | Changelog, the full verification run, the release. |

## What only you can do

1. **Google Cloud.** Create a project named Skaldoria, then open Google Auth Platform
   (`console.cloud.google.com/auth/overview`):
   - Audience: External
   - App name: Skaldoria
   - Support email: yours
   - App logo: [`docs/branding/google-sign-in-logo.png`](branding/google-sign-in-logo.png)
     (120 × 120, rendered from the `.svg` beside it)
   - Home page: `https://skaldoria.app`
   - Authorized domain: `skaldoria.app`
   - Privacy policy URL: `https://skaldoria.app/privacy`, added in phase 5 when the page exists

   Then create an OAuth client of type Web application, with the authorized redirect URI
   `https://skaldoria.app/api/auth/google/callback`. Copy the client id and secret at once:
   Google may not show the secret again. `scripts/configure-accounts.ps1 -Install` asks for both.

   A new consent screen starts in **Testing**: only the Google accounts listed as test users can
   sign in, and everyone else is refused. Add yourself as the only test user. **Click Publish app
   only after phase 5**, when the privacy page, account deletion and data export exist. Every
   sign-in stores that person's name and email on the Pi, and before phase 5 there's no way for
   them to see or delete it. The scopes are non-sensitive, so they need no review. The logo does,
   though: publishing with a logo needs Google's brand verification, which takes a few working
   days and needs `skaldoria.app` verified in Google Search Console. Start it during phase 5.
2. **Approve the privacy page text** before release (phase 5).
