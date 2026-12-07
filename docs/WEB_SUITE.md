# Browser suite

Skaldoria Web serves a static HTML landing page at `/` without booting WebAssembly, and loads
the Kotlin/Wasm single-page application on demand when opening a tool route. Hash routes work on
static hosting:

| Route | View / Tool |
| --- | --- |
| `/` | Landing page with interactive workspace preview, tool cards, and desktop links (no Wasm boot) |
| `/guide/` | Markdown syntax guide for Presentations (`#presentations`) and CV (`#cv`) (no Wasm boot) |
| `#/studio` | Deck editor, preview, themes, find/replace, filmstrip, parking lot, presenting |
| `#/writer` | Visual/source Markdown editing, split preview, outline, formatting |
| `#/canvas` | Spatial Markdown cards, edges, inspector, minimap, tours, deck/document compilation |
| `#/cv` | CV source, paginated preview, themes, outline, diagnostics, selectable-text PDF |

The suite owns document lifetimes. Switching tools preserves their document and undo state.
Browser drafts restore on reload. Drafts use local browser storage, with quota and persistence
failures surfaced to the user. They are separate from explicitly saving a real file.

## Build

Use JDK 25 for Skaldoria and JDK 17 for Offthread's Gradle plugin. Kotlin is pinned to 2.4.20,
matching Offthread's binary Wasm interoperability requirements.

Offthread 0.9.0 is built from [esgaltur/offthread](https://github.com/esgaltur/offthread).
CI pins revision `6fa6280`. Local development automatically finds the supplied checkout at
`../../KotlinProjects/WasmWorkers`; another location can be supplied explicitly:

```powershell
./gradlew.bat :skaldoria-web:wasmJsBrowserDistribution -PoffthreadSource=C:/path/to/offthread
```

`OFFTHREAD_SOURCE` is the equivalent environment variable. Alternatively, publish Offthread
0.9.0 to Maven Local first. Only the Offthread group resolves from Maven Local.

The output is `apps/web/build/dist/wasmJs/productionExecutable`. Serve it over HTTP(S), with
`.wasm` as `application/wasm`. The worker script and Wasm assets must share the app's origin.
No shared memory or cross-origin isolation headers are needed.

## Platform boundaries

| Module | Responsibility |
| --- | --- |
| `core/platform` | File capabilities, browser file operations, storage, clipboard, clocks, JVM synchronization |
| `core/markdown` | Shared grammar, parsers and JSON handling |
| `core/ui` | Shared Compose components and themes |
| `core/canvas` | Compose-free Canvas schema, geometry, serialization and compilation |
| `core/cv` | CV grammar adapter, pagination, fonts and portable PDF encoder |
| `core/work` | Typed worker contracts and registry; bounded browser executor |
| `apps/worker` | Compose-free Wasm worker executable |
| `apps/web` | SPA composition, routing, draft effects and audience-window synchronization |

The desktop and browser shells use the same editor screens and state classes. Native file
dialogs, system font lookup and sockets stay in desktop source sets. Browser adapters perform
asynchronous I/O and report failures through the existing state/error surfaces.

## File operations and exports

- Chromium on a secure origin supports native file pickers and saving to the same granted file.
  Opening a project directory grants access to its manifests, slides and relative image assets.
- Other browsers, and insecure origins, use upload and download. Project directories can be
  uploaded; saving a project produces a ZIP preserving its directory structure.
- Studio exports use shared HTML and Compose image renderers. PDF opens the browser's print
  preview. Exported HTML embeds loaded local images, diagrams and math; image export produces PNGs
  in a ZIP archive.
- CV PDF is generated directly from the preview's resolved geometry and font bytes. It contains
  real searchable text and embedded fonts. Portable zlib stored blocks replace JVM compression;
  files are larger than the former compressed output.
- Browser CV fonts use bundled Roboto. System-font choices disclose substitution so preview and
  PDF metrics remain consistent.

## Background jobs

Offthread compiles a separate, content-hashed Wasm kernel. Canvas import, save, and deck/document
compilation use typed binary CBOR jobs. CV export sends the already resolved page geometry and
font programs to the same pool, which writes the PDF without re-paginating.

The pool is lazy and bounded. Cancelling a calling coroutine cancels its job; failed workers
report errors instead of silently re-running heavy work on the UI thread. A browser without the
Worker API explicitly uses the in-process executor. Gestures and drawing stay on Compose's UI
thread. Tests run the same job registry on JVM and Wasm.

## Presenting and phones

The speaker console opens an audience window. A per-session BroadcastChannel synchronizes slides,
theme, transitions, blackout/whiteout, and annotations. The window can be moved to a projector and
put into fullscreen through the browser. Popup permission is required.

Phones use `services/relay`, a Python standard-library HTTP service behind the same nginx origin.
The Studio remains the state authority and exchanges bounded public snapshots and acknowledged
events with the relay. A speaker capability protects remote control and notes. Audience devices
can submit questions, upvote, vote in the active poll, and send room reactions. Sessions are
ephemeral and expire; documents are never stored on the relay.

Run locally (from the repository root):

```powershell
python services/relay/server.py --port 8098
# Open http://127.0.0.1:8098/
```

Deploy the built SPA and relay to Pi 29:

```powershell
./scripts/deploy-web.ps1
```

The script stages versioned releases, checks Python and nginx configuration, switches symlinks,
and probes relay health. It retains the previous site and a configuration backup for rollback.
The existing Mantis service is not restarted. The site remains on port 8090.

### Public site: skaldoria.app

The public reaches the same site through a Cloudflare Tunnel, set up like TengenGo's and Twin
Circuit's. It is remotely managed: the tunnel `skaldoria` and its route live in the Cloudflare
dashboard (Zero Trust → Networks → Tunnels). On the Pi, `cloudflared-skaldoria.service`
([unit](../services/tunnel/cloudflared-skaldoria.service)) runs it, hardened, with its token in
`/etc/cloudflared/skaldoria.token` (root, 0600). Nothing on the Pi listens for the internet.
cloudflared itself updates through apt, from Cloudflare's package repository.

Mantis stays on the LAN. The tunnel serves `skaldoria.app → HTTP 127.0.0.1:8090`, plus any
other sites listed in a local file outside this repository
(`%USERPROFILE%\.skaldoria\tunnel-routes.psd1`, e.g. `@{ 'example.org' = 'http://127.0.0.1:3100' }`),
each from its own loopback port, with 404 for anything else. `tunnel.ps1` reads the routes the
connector last received and flags any route not on that list. `-Install` also refuses to run if
another nginx site listens on port 8090.

Setting it up, or changing its token:

1. In the dashboard, create the tunnel (Cloudflared, named `skaldoria`), or refresh its token.
2. Run the install command it shows on the Pi, or keep just the token to paste in step 3.
3. Run `./scripts/tunnel.ps1 -Install`. It moves the token into the hardened service and removes
   the stock `cloudflared.service`, or asks for the token at a hidden prompt.
4. In the dashboard, add the public hostname `skaldoria.app`, service HTTP, URL `127.0.0.1:8090`.
   Cloudflare creates the DNS record.

```powershell
./scripts/tunnel.ps1            # status: the service, its routes, public health
./scripts/tunnel.ps1 -Install   # run the tunnel in the hardened service, or change its token
./scripts/tunnel.ps1 -Remove    # stop it and delete its token from the Pi
```

`deploy-web.ps1` installs what the public site relies on:

- **Visitor addresses.** nginx reads `CF-Connecting-IP`, trusted only from loopback, where the
  tunnel connects. A LAN client can't claim another address.
- **The relay's rate limit:** 100 requests a second per address, with a burst of 200
  (`/etc/nginx/conf.d/skaldoria-http.conf`). An audience behind one venue address polls about
  1.25 times a second each, so this serves a room of about 80 on one address.
- **Headers** on everything the site serves (`/etc/nginx/snippets/skaldoria-headers.conf`):
  `nosniff`, `Referrer-Policy: no-referrer`, because presenter and audience links carry a
  capability, and `frame-ancestors 'self'`.

The relay holds at most 32 sessions for up to 4 hours each. On the public site, anyone can fill
those slots and lock presenters out of the phone remote and audience portal until they expire.

### Accounts

`services/accounts` is the accounts service for 1.5.0 ([plan](ACCOUNTS_PLAN.md)). It is a Rust
program (axum, SQLite compiled in), and nginx serves it at `/api/`. It provides `GET /api/health`,
`GET /api/me`, Google OAuth 2.0 + PKCE sign-in (`GET /api/auth/google`,
`GET /api/auth/google/callback`), and `POST /api/auth/logout` with `__Host-` session cookies. Its
database is `/var/lib/skaldoria-accounts/accounts.db`, and its schema migrates at startup.

The account page, `/account/`, is `apps/account` (`:skaldoria-account-page`): real HTML driven by
Kotlin/Wasm, not Compose. It calls `GET /api/account`, `POST /api/account/sessions/end` and
`/sessions/end-others`, `GET /api/account/export` and `POST /api/account/delete` through
`core/accounts` (`:skaldoria-accounts-client`), the typed client the suite bar's account control
also uses. The suite's build copies the page's production build into its own distribution under
`account/`, so `deploy-web.ps1` ships both.

Run it locally (from the repository root):

```powershell
cargo run --manifest-path services/accounts/Cargo.toml -- --database build/accounts.db
# Then: http://127.0.0.1:8099/api/health
```

Deploy it to Pi 29 (needs Docker, which builds the Pi's 64-bit ARM binary):

```powershell
./scripts/deploy-accounts.ps1
```

Configure Google OAuth credentials on Pi 29 (verifies them with Google first, then encrypts them
with `systemd-creds` into `/etc/skaldoria` and installs a systemd drop-in):

```powershell
./scripts/configure-accounts.ps1             # status: credentials, service, /api/me
./scripts/configure-accounts.ps1 -Install    # prompt for client id & secret, verify, install
./scripts/configure-accounts.ps1 -Remove     # remove credentials and revert to loopback-only
```

If the service doesn't come back healthy with the new credentials, `-Install` removes its drop-in
again. The service then runs without sign-in, rather than taking `/api/` down.

The deploy script tests the service, builds it, and stages a versioned release. Before switching, it
stops the service and copies the database to `/var/backups/skaldoria`. If the new release isn't
healthy within 10 s, the previous release and that copy come back. `skaldoria-accounts-prune.timer`
deletes copies older than 14 days, daily, so a deleted account is gone from them too. The service runs as
`skaldoria-accounts.service`: a dynamic user on `127.0.0.1:8099`, sandboxed, and allowed to reach
loopback only until `configure-accounts.ps1 -Install` adds the Google credentials drop-in. Sign-in
is active on `skaldoria.app` only; LAN visits continue without accounts. nginx limits `/api/` to 10
requests a second per address, with a burst of 20.

## Verification

```powershell
./scripts/verify.ps1          # includes the accounts service's tests, clippy and rustfmt
python -m unittest discover -s services/relay -v
```

Browser integration tests are in `WasmWebDeckBrowserTest`. The JVM CV tests read generated PDFs
back with PDFBox; `PdfJobTest` also checks that the serialized worker request preserves those
bytes and searchable Unicode text. Worker Canvas tests exercise the real serializer and compiler.
