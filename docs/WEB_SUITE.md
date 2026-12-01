# Browser suite

Skaldoria Web is a Kotlin/Wasm single-page application. Hash routes work on static hosting:

| Route | Tool |
| --- | --- |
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

## Verification

```powershell
./scripts/verify.ps1
python -m unittest discover -s services/relay -v
```

Browser integration tests are in `WasmWebDeckBrowserTest`. The JVM CV tests read generated PDFs
back with PDFBox; `PdfJobTest` also checks that the serialized worker request preserves those
bytes and searchable Unicode text. Worker Canvas tests exercise the real serializer and compiler.
