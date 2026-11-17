# Handover: Kotlin Multiplatform / Wasm migration

> Written for the next engineer or AI agent picking this up. Last updated 2026-11-17.

## Goal

Ship a **browser version of Skaldoria** (first: present a deck from a URL) by compiling the existing
Kotlin/Compose code to the `wasmJs` target — Kotlin Multiplatform, not a separate JS rewrite.
Desktop apps must keep working unchanged. Accounts/sign-in (backend + DB) are a later, separate phase.

## Status at a glance

| Step | State |
|---|---|
| 0. Kotlin 2.2.0 → **2.4.0** + Java **25** toolchain | ✅ done |
| 1. `:skaldoria-markdown` → KMP (`jvm` + `wasmJs`) | ✅ done, tests green on both |
| 1b. New folder layout (`core/`, `apps/`) + `build-logic/` conventions | ✅ done |
| 2. `:skaldoria-shared-ui` → `commonMain` + `wasmJs` | ✅ done, compiles clean on both |
| 3. Split `:skaldoria-presentation` into common rendering + desktop shell | ⏳ next (largest) |
| 4. New `apps/web` (`wasmJs` browser viewer) | ⏳ todo |
| 5. Browser editing, `localStorage` drafts | optional |
| 6. Accounts: small Ktor server + DB + OAuth | later |

### ✅ Verification command

All suites (including `CanvasLoadAndUndoTest` and `:skaldoria-shared-ui` WasmJs compilation) pass on Java 25:

```powershell
.\gradlew.bat :skaldoria-presentation:desktopTest :skaldoria-markdown:jvmTest :skaldoria-markdown:wasmJsNodeTest `
  :skaldoria-shared-ui:desktopTest :skaldoria-shared-ui:compileKotlinWasmJs :skaldoria-shared-ui:compileTestKotlinWasmJs `
  :skaldoria-writer:desktopTest :skaldoria-canvas:desktopTest `
  :skaldoria-cv-core:test :skaldoria-cv:desktopTest -PwarningsAsErrors -PskipBrowserTests --continue
```

### ⚠️ Uncommitted work in the tree

Before this migration started, the tree already held ~50 uncommitted changes dated 2026-11-15, for
example `SlideshowHtml.kt`, the `DeckExporter` rewrite, `hasAuthoredTitle`, and layout changes. They
were **kept and moved with their files**, not reverted. Nothing from either batch is committed yet. When
committing, separate the migration from that earlier work if possible.

## What was done

### Kotlin 2.4.0
- `gradle/libs.versions.toml`: `kotlin = "2.4.0"` (2.4.21 is the newest patch, if wanted).
- Kotlin 2.4's smarter smart-casts made several `!!`, `?.` and `as` redundant, which
  `-PwarningsAsErrors` rejects. Fixed in `TrueTypeFont.kt`, `ErDiagramParser.kt`,
  `CanvasGestures.kt`, `WysiwygVisualTransformationTest.kt`, `SlideDocumentTest.kt` and
  `ImageResolverTest.kt`.

### `:skaldoria-markdown` is multiplatform
- Layout: `src/commonMain` (engine), `src/jvmMain` (`core.io.AtomicFileWriter` only),
  `src/commonTest` (15 test classes), and `src/jvmTest` (`AtomicFileWriterTest` only).
- JVM APIs replaced:
  - `java.util.UUID` → `kotlin.uuid.Uuid`
  - `System.currentTimeMillis` → `kotlin.time.Clock`
  - `LocalTime`/`DateTimeFormatter` → `kotlinx-datetime` (new dependency, `0.8.0`)
  - `"%04x".format` → `toString(16).padStart`
  - `@Volatile` → `kotlin.concurrent.Volatile`
- **commonTest runs on Wasm through Node** (`wasmJsNodeTest`): 133 tests pass. This matters because Wasm
  `Regex` uses the JavaScript RegExp engine, and the parser relies heavily on regexes.
- Task names changed: `:skaldoria-markdown:test` → `jvmTest` + `wasmJsNodeTest`. Updated in
  `.github/workflows/ci.yml`, `scripts/build_linux.sh`, `scripts/verify.ps1`, `README.md`,
  `CONTRIBUTING.md` and `core/markdown/README.md`.

### New folder layout (Gradle project names unchanged)

| Gradle path | Folder |
|---|---|
| `:skaldoria-markdown` | `core/markdown` |
| `:skaldoria-shared-ui` | `core/ui` |
| `:skaldoria-cv-core` | `core/cv` |
| `:skaldoria-presentation` | `apps/presentation` |
| `:skaldoria-writer` | `apps/writer` |
| `:skaldoria-canvas` | `apps/canvas` |
| `:skaldoria-cv` | `apps/cv` |

- The mapping lives in `settings.gradle.kts`. Project names stay the same, so task names, release
  scripts and `-PreleaseBuildRoot` output folders don't change.
- Every repo-relative path and Markdown link was rewritten, and a link check found 0 broken links. Updated:
  - CI artifact paths
  - `scripts/publish.ps1` (new `Dir` field)
  - cv-core tests that read fonts from `apps/cv/...`
  - `PresentationStateDisposalTest.TEST_SOURCE_ROOT`
  - documentation

### `build-logic/` (included build, convention plugins)

| Plugin / helper | Purpose |
|---|---|
| `skaldoria.kotlin.jvm` | Kotlin JVM + `-PwarningsAsErrors` (used by `core/cv`) |
| `skaldoria.kotlin.multiplatform` | KMP + warnings flag + opt-ins for `Uuid`/`Clock` |
| `skaldoria.compose.multiplatform` | the above + Compose + Compose compiler plugin |
| `skaldoria.desktop.application` | the above; enables `desktopApplication(mainClass, packageName, description, icon)` |
| `wasmBrowser(nodeTests)` | `wasmJs { browser(); nodejs()? }` |
| `registerBuildInfo(pkg)` | generates `<pkg>.BuildInfo` (`VERSION`, `DISPLAY_VERSION`) |

Each module still declares its own targets, for example `jvm("desktop")`, `jvm()` or `wasmBrowser()`.
`build-logic` uses `compileOnly` on the Kotlin and Compose Gradle plugins; the root `build.gradle.kts`
puts them on the classpath with `apply false`, and must keep doing so.

## Next steps (in order)

### Step 2: `core/ui` (`:skaldoria-shared-ui`)
1. Add `wasmBrowser()`. Move `src/desktopMain` → `src/commonMain`, keeping desktop-only files in
   `desktopMain`. Keep the target name `desktop` so `desktopTest` and CI stay valid.
2. Port the remaining JVM uses (only three files):
   - `core/diagram/GanttSchedule.kt`: `java.time.LocalDate`/`DayOfWeek`/`ChronoUnit` → `kotlinx.datetime`.
   - `GanttChartView.kt`: `DateTimeFormatter` → format by hand or with the `kotlinx.datetime` format API.
   - `UnsavedChangesPrompt.kt`: `javax.swing.JOptionPane` → stays in `desktopMain`, or becomes a Compose dialog.
3. Dependencies: `compose.desktop.currentOs` stays in `desktopMain` only. Material3, icons and resources
   go in `commonMain`. Check that `material-icons-extended 1.7.3` publishes a Wasm variant; if not, bump it.
4. Verify with `:skaldoria-shared-ui:compileKotlinWasmJs` and `desktopTest`.

### Step 3: `apps/presentation`. This is the main work: 88 files, 27 of them use JVM APIs.
- Move the portable code out into a new module, for example `feature/presentation`
  (`:skaldoria-presentation-ui`, compose multiplatform, `desktop` + `wasmBrowser`): `core/models`, `core/deck`,
  `core/presentation`, `ui/layouts`, `ui/components` (non-AWT), `ui/screens/FullscreenDeck.kt`, and the
  navigation state.
- Keep in the app: `export/` (AWT, zip, PDF/PPTX), `remote/` (sockets, companion server), `project/`
  (file system), `config/`, `Main.kt`, and file dialogs.
- `core/ports/Ports.kt` exposes `java.io.File` (`ProjectRepository`, `FileDialogs`, `PrintableDeckSource`).
  Introduce a platform-neutral handle, for example a path string or `DeckLocation`, so `PresentationState`
  can live in common code. Alternatively, split `PresentationState` into a common viewer state and a
  desktop editor façade. The ADR on this is `apps/presentation/docs/adr/003-god-object-decomposition.md`.
- `ui/components/SlideImage.kt`: needs `expect`/`actual` image loading (desktop: file; web: `fetch` URL →
  `decodeToImageBitmap()`).
- Fonts and assets: move to Compose resources (`composeResources/`) so both targets load them.
- Mirror the markdown approach: move pure tests to `commonTest` and run them with `wasmJsNodeTest`.

### Step 4: `apps/web` (`:skaldoria-web`)
- Plugin `skaldoria.compose.multiplatform`, `wasmBrowser()`, `binaries.executable()`,
  `ComposeViewport(document.body!!) { … }`, and `src/wasmJsMain/resources/index.html`.
- Features: `?deck=<url>` to load Markdown over `fetch`, drag-and-drop of a `.md` file, arrow-key
  navigation, Fullscreen API, and `#slide=N` deep links.
- Output: `:skaldoria-web:wasmJsBrowserDistribution` produces static files, which can be hosted on
  GitHub Pages or behind Caddy. Add the task to CI.
- Browser support needs WasmGC: Chrome 119+, Firefox 120+, Safari 18.2+. The first download is about
  5–10 MB.

## Conventions to respect (from `AGENTS.md`)
- No dead code: every new abstraction must be wired in or deleted.
- Reuse `core/ui` and `core/markdown` before adding new helpers.
- `-PwarningsAsErrors` must pass; CI enforces it.
- Keep `core/markdown` free of Compose.
- Don't revert the pre-existing uncommitted work.

## Useful commands
```powershell
# compile everything, all targets, strict
.\gradlew.bat compileKotlinDesktop compileKotlinJvm compileKotlin compileKotlinWasmJs `
  compileTestKotlinDesktop compileTestKotlin compileTestKotlinJvm -PwarningsAsErrors --continue
# markdown on both platforms
.\gradlew.bat :skaldoria-markdown:jvmTest :skaldoria-markdown:wasmJsNodeTest
```
`kotlin-js-store/wasm/yarn.lock` is generated by the Wasm toolchain. **Commit it.**
