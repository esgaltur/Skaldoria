# Accounts — plan for 1.5.0

**Drafted:** 2026-12-04 · **Revised:** 2026-12-05, documents move to Google Drive ·
**Status:** phase 3 done, Google sign-in and the account page are live on skaldoria.app

Skaldoria accounts let people sign in on skaldoria.app, keep their documents in their own Google
Drive, and open phone-remote and audience sessions. Nobody has to sign in: without an account
everything works as it does today, with drafts stored in the browser.

## Decisions

| | Chosen | Why |
| :--- | :--- | :--- |
| Sign-in | **Google only** | Almost everyone has one; another provider is one more row in `identities` later. |
| Documents | **The person's own Google Drive** | Real files, as many per app as they like, shareable through Drive, and still theirs if skaldoria.app goes away. The Pi stores no documents or images, so a leak or a lost SD card exposes none. |
| Account data | **SQLite on the Pi** | One file next to the service: accounts, sessions and the Drive grant. |
| Server | **New Rust service, axum** | Twin Circuit's Google sign-in already runs in production on the same stack. One 3 MB binary using a few MB of memory, on a Pi shared with other services. |
| Guests | **Unchanged** | Local-first stays the default; an account adds Drive, it never gates editing. |

The first draft synced one draft per app into SQLite on the Pi. Drive replaced that on 2026-12-05,
before any of it was built.

## What 1.5.0 does

1. **Sign in with Google** from the suite bar, and sign out. ✅
2. **An account page** at `/account/`: who you are, the devices signed in (sign any of them out),
   the Google Drive connection, **Download my data** and **Delete my account**.
3. **Google Drive.** Every app opens a document from Drive with Google's own file picker and saves
   to a `Skaldoria` folder in your Drive. A document with images is a folder there, as it is on a
   computer. A document opened from Drive saves back to it, and Skaldoria asks before overwriting a
   copy another device changed meanwhile.
4. **Insert image** in the editors: choose or paste a picture, and Skaldoria puts it in the
   document's `images/` folder, wherever the document lives, and writes the link.
5. **Phone-remote and audience sessions need a signed-in presenter**, with a per-account limit.
   Audience members never need an account. This replaces today's global limit of 32 sessions,
   which anyone on the internet can fill.
6. **A privacy page** says what is stored, why, for how long, and how to delete it.

Not in 1.5.0: other providers, collaboration, sync for the desktop apps, passwords, and "Open with
Skaldoria" from drive.google.com.

## Architecture

```
browser ──https──▶ Cloudflare ──tunnel──▶ nginx :8090 ─┬─ /          static suite, /account/
   │                                                   ├─ /relay/    relay (Python, unchanged)
   │                                                   └─ /api/      accounts (Rust) ──▶ SQLite
   │                                                                   │
   └──https (documents, a 1-hour token)──▶ Google Drive                └──▶ Google OAuth (tokens)
```

- **Crate `skaldoria-accounts`** in `services/accounts/`: axum and tokio, with SQLite compiled in
  (`rusqlite`, bundled), so the Pi needs no library installed. It is outside the Gradle build;
  `scripts/verify.ps1` runs its tests, lint and formatting check.
- **Built in Docker** for the Pi's 64-bit ARM (`services/accounts/Dockerfile`), on any x86-64
  machine with Docker.
- **Runs on the Pi** as `skaldoria-accounts.service`, on `127.0.0.1:8099` only; it refuses any
  other address. It is hardened like the tunnel (`DynamicUser`, `ProtectSystem=strict`, a system
  call filter, an exposure score of 1.1). Its database is in `StateDirectory=skaldoria-accounts`,
  and its secrets come as systemd credentials.
- **Same origin.** nginx routes `/api/` to the service, so the session cookie is first-party and no
  CORS is needed.
- **It never fetches an address a visitor supplies.** Its only outgoing calls are Google's fixed
  OAuth endpoints. Otherwise it could be used to reach other services on the Pi's loopback, which
  the tunnel itself can't.
- **Documents and images never pass through the Pi.** The browser reads and writes Drive itself,
  with a short-lived token the Pi mints for it.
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
  link to you. You would be signed in to their account, and what you then saved to Drive would go
  to theirs. Then the callback exchanges the code with the client secret, and reads the person's
  Google subject id, email and name from Google's userinfo endpoint. The account is keyed by the
  **subject id**, never the email, which can change hands.
- **Session.** A random 256-bit token in a `__Host-` cookie: `Secure`, `HttpOnly`,
  `SameSite=Lax`, `Path=/`. The database stores only its SHA-256. It lasts 30 days from last use,
  and signing out deletes it.
- **Changes need proof of origin.** Every request that changes something must be JSON and come from
  the site's own origin, as the relay already requires.
- **Scopes:** `openid email profile`. These are non-sensitive, so Google's consent screen needs no
  verification review.

## The account page

Real HTML at `/account/`, linked from the suite bar's account menu. A small Kotlin/Wasm module
(`apps/account`, about 110 KB compressed) fills it in and answers its buttons. It isn't the suite's
Compose canvas, so it opens without loading the suite, and its text selects, finds and reads aloud
like any page. The typed client of the API is `core/accounts`, which the suite bar's account
control uses too, and Drive will build on. Every call needs the session; every change also needs
JSON from the site's origin.

A status means the same on every call, so the page never reads an error's wording: 401 is signed
out, 404 is a site without accounts (the LAN), 409 is ending this device's own session (use Sign
out), and 410 is a device someone already signed out, which counts as done.

| Call | Does |
| :--- | :--- |
| `GET /api/account` | Name, email, member since, the signed-in devices (started, last used, which one is this), and the Drive connection. |
| `POST /api/account/sessions/end` | Signs out one device, by the handle `GET /api/account` gave it. |
| `POST /api/account/sessions/end-others` | Signs out every device but this one. |
| `GET /api/account/export` | Everything stored about you, as a JSON download. |
| `POST /api/account/delete` | Deletes the account and everything it owns, after disconnecting Drive. The request must repeat the account's email, which the page asks you to type. |

A device is shown by when it signed in and was last used. Skaldoria doesn't record browsers or
addresses, so there's nothing more to show.

## Google Drive

- **Scope `drive.file`**: Skaldoria sees only the files it created and the ones you pick for it.
  Google classes it as non-sensitive, so it needs no review. It is asked for separately, the first
  time you connect Drive, never at sign-in. Declining it keeps everything else working.
- **Connecting.** `GET /api/drive/connect` runs the same PKCE flow with the same browser-bound
  cookie, for `drive.file` only (`include_granted_scopes=true`, `access_type=offline`,
  `prompt=consent`, `login_hint` set to your email). The callback refuses a different Google
  account than the one you're signed in with, so nobody attaches their Drive to your account, and
  stores nothing if `drive.file` wasn't granted.
- **The refresh token is encrypted at rest** with ChaCha20-Poly1305, under a key that
  `configure-accounts.ps1` generates on the Pi and installs as the systemd credential
  `drive-token-key`. The key never leaves the Pi, and the account id is bound into each ciphertext,
  so a database copy or backup holds no usable token.
- **`POST /api/drive/token`** gives the signed-in browser a 1-hour access token, minted from the
  refresh token and cached in memory until 5 minutes before it expires. The browser then calls
  `www.googleapis.com` directly.
- **A grant Google no longer honours** (revoked in your Google account, or expired) is forgotten,
  and the account page offers Connect again. While the consent screen is in Testing, Google expires
  Drive grants after 7 days.
- **`POST /api/drive/disconnect`** revokes the grant at Google and deletes it. Deleting the account
  does the same.
- **In the browser,** `drive.js` loads Google's picker script only when someone opens from Drive.
  Each app keeps its own file type. A document opened from Drive remembers the file's `version`.
  Before each save, Skaldoria reads the version again. If another device saved meanwhile, it asks:
  *keep this one* or *use the other*.

### Images

Markdown holds only links to its images, so the images need a home too. They live where the
document does, never on the Pi.

- **A document with images is a folder,** in Drive as on a computer:
  `My Drive/Skaldoria/<document>/deck.md`, with its pictures in `images/` beside it. Links stay
  relative (`![](images/photo.png)`), so the same folder downloaded from Drive opens in the
  desktop apps, in any Markdown tool, or on GitHub. This is the model local project folders
  already follow: the browser serves a folder's images from memory, by their relative path.
- **Insert image** (new, in every editor that shows images): choose a file or paste one. Skaldoria
  writes it to `images/` under a name that doesn't clash, and inserts the link. In Drive it uploads
  straight from the browser. A browser draft that has no folder yet asks where to save first.
- **Images added in Drive outside Skaldoria.** `drive.file` shows Skaldoria only files it created
  or that you picked for it. Opening from Drive therefore lets you pick the document together with
  its images. Google documents that picking a folder lets an app write into it, but not whether it
  can then read the files already there. Phase 4 tests that before relying on it. The scope that
  sees all of Drive, `drive.readonly`, is restricted: Google requires a yearly paid security
  assessment for it. So the workflow is built around Insert image, and the app says so where it
  matters: an image in a Drive document that Skaldoria may not read shows, in place of the
  picture, why, with buttons to pick it in Google's picker or insert it again.
- **Size.** Images up to 5 MB go in one upload; larger ones use Drive's resumable upload.

## Data

| Table | Columns |
| :--- | :--- |
| `accounts` | `id`, `email`, `name`, `created_at` |
| `identities` | `provider`, `subject` (unique together), `account_id` |
| `sessions` | `token_hash`, `account_id`, `created_at`, `last_used_at` |
| `drive_grants` (phase 4) | `account_id`, `refresh_token` (encrypted), `connected_at` |

Deleting an account deletes everything it owns, enforced by the tables. Migration 2 drops the
`drafts` table of the first draft, which was never used.

Schema changes go through numbered migrations, applied at startup, each in its own transaction. A
release refuses a database from a newer one. So `deploy-accounts.ps1` copies the database before
switching releases, and puts the copy back if the new release fails.

## Relay sessions

nginx asks the accounts service before letting a presenter open a relay session
(`auth_request` on `POST /relay/<id>/host`). The service answers with the account id, which only
nginx may pass to the relay. The relay then limits sessions per account instead of globally.
Audience and remote pages, and their votes and questions, stay open to anyone holding the link's
token, as today.

## Privacy and operations

- **Privacy page** at `/privacy`, linked from the sign-in button. It covers what is stored (Google
  subject id, email, name, session dates, the encrypted Drive grant), that documents stay in your
  own Drive, why, retention (until you delete it; backups for 14 days), and deletion. Its text is
  approved before release.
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
| 3 | The account page | `/account/` shows the profile and the signed-in devices. Ending one device, ending all others, export and deletion work, covered by API and browser tests. |
| 4 | Google Drive | Connecting and disconnecting are tested against a fake Google, and the grant is encrypted at rest. Every app opens documents and folders from Drive and saves to them, images included, with the conflict prompt. Browser tests run against a fake Drive. What picking a folder grants is tested against the real Drive. |
| 4b | Insert image | Every editor that shows images can insert one, into a local folder or a Drive folder. A draft without a folder asks where to save first. Browser tests cover both. |
| 5 | Relay sessions per account | Opening a relay session needs a signed-in presenter, with a per-account limit. The audience is unaffected. |
| 6 | Privacy, backups, publishing | The privacy page is approved. Backups and the restore check run. Google has verified the brand, and the app is published. |
| 7 | Release 1.5.0 | Changelog, the full verification run, the release. |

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
   - Privacy policy URL: `https://skaldoria.app/privacy`, added in phase 6 when the page exists

   Then create an OAuth client of type Web application, with the authorized redirect URI
   `https://skaldoria.app/api/auth/google/callback`. Copy the client id and secret at once:
   Google may not show the secret again. `scripts/configure-accounts.ps1 -Install` asks for both.

   A new consent screen starts in **Testing**: only the Google accounts listed as test users can
   sign in, and everyone else is refused. Add yourself as the only test user. **Click Publish app
   only in phase 6**, when the privacy page, account deletion and data export exist. Every
   sign-in stores that person's name and email on the Pi, and until then there's no way for them
   to see or delete it. The scopes are non-sensitive, so they need no review. The logo does,
   though: publishing with a logo needs Google's brand verification, which takes a few working
   days and needs `skaldoria.app` verified in Google Search Console. Start it during phase 5.
2. **Google Drive (phase 4).** In the same project:
   - Enable the **Google Drive API** and the **Google Picker API**.
   - Under Data Access, add the scope `.../auth/drive.file`.
   - Create an **API key**, restricted to the Google Picker API and to the website
     `https://skaldoria.app/*`. It is public by design: the picker runs in the browser.
   - Note the **project number** (the dashboard shows it). The picker calls it the App ID.

   `configure-accounts.ps1` will ask for the API key and the project number.
3. **Approve the privacy page text** before release (phase 6).
