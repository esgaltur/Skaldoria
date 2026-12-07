# Changelog

All notable changes to **Skaldoria** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.4.0] - 2026-12-07

### Added
- **Native UML Class, ER crow's-foot, and State Mermaid diagrams.** `classDiagram` renders
  three-compartment UML class boxes with hollow triangles, filled/hollow diamonds, and open
  arrows; `erDiagram` renders entity tables with `PK`/`FK`/`UK` badges and crow's-foot
  cardinality at both ends; `stateDiagram-v2` renders solid initial dots, terminal bullseyes,
  choice diamonds, and fork/join bars. Also supports `state`, `class`, `er`, and `gantt` fenced
  code-block synonyms in Studio and Writer.
- **Whimsical-style Canvas editing.** Double-click inline text editing with live Markdown
  formatting, floating node inspector (shape, accent color, actions), right-click context menu,
  and a collapsible Markdown source drawer synced live with the canvas.
- **File dialog extension filtering across desktop and web.** Open and Save dialogs in Studio,
  Writer, Canvas, and CV now filter to relevant formats (`.md`, `.markdown`, `.mdpres`,
  `.mdproj`, `.json`, `.png`, `.svg`, `.pdf`, `.html`).
- **Markdown syntax guide & pure Kotlin/Wasm site shell (`:skaldoria-site`).** Added a full
  Presentations and CV syntax guide at `/guide/` and migrated the landing page, app switcher,
  and guide controls to a lightweight Kotlin/Wasm DOM shell without booting Compose/Skiko.
- **Google sign-in and Account management (`/account/`).** Optional same-origin Rust accounts
  service (`services/accounts`) with an account page (`apps/account`) for viewing sessions,
  exporting data, and deleting accounts.
- **The whole suite runs in the browser.** Studio, Writer, Canvas and CV share one page with an
  app switcher. Drafts persist in browser storage across switching apps and reloading. Canvas
  compilation and CV PDF generation run off the UI thread in an Offthread Wasm worker.
- **Phone companion relay for the browser suite.** A small same-origin relay
  (`services/relay`) carries phone remotes, polls, questions and reactions.
  `scripts/deploy-web.ps1` deploys the suite and the relay together, checks the relay's health,
  and rolls back automatically if the new release does not come up.
- **CV: Professional ATS template** for business, operations and service roles, now the default.
  The role is set prominently, with the company and dates on a quieter line below
  (`### Role — Company | dates`).
- **CV: roles within an entry.** A level-four heading (`####`) under an entry marks each role,
  so promotions at one employer read as a single entry.
- **One folder for results.** `./gradlew collectResults` builds every application and places it
  in `dist/`: the desktop apps, ready to run, under `dist/apps`, and the browser suite under
  `dist/web`.
- **WebAssembly browser presentation viewer (`:skaldoria-web` in `apps/web`).** Compiles the shared
  Compose Multiplatform slide surface, all 11 slide layouts, HUD controls, command palette, grid
  overview, magnifier, and pen/laser annotations to a static `wasmJs` browser bundle
  (`:skaldoria-web:wasmJsBrowserDistribution`), supporting `?deck=<url>` remote Markdown loading,
  drag-and-drop `.md` files, and `#slide=N` deep links, verified end-to-end in headless Chromium via
  Playwright (`WasmWebDeckBrowserTest`).
- **Branded Skaldoria Web experience.** The browser viewer now ships a crown-and-slide SVG
  favicon, a 1200×630 OpenGraph/Twitter social card (`og-card.svg`) with matching meta tags, a
  branded boot screen with keyboard-shortcut hints shown while the Wasm engine initialises, a
  drag-and-drop overlay for `.md` files, and a `WebBrandHeader` top bar (version badge, active
  deck name, **Open .md** file picker, **Showcase** reset, theme cycler, and browser fullscreen).
  Compose mounts into a dedicated `#skaldoria-root` container so these overlays stay intact.

### Changed
- **Canvas: the dot grid is drawn with analytic anti-aliasing.** One shader computes each
  pixel's exact coverage of the nearest dot, so dots stay smooth at every zoom, hold still while
  panning, and fade in as you zoom out instead of popping. It replaces one draw call per dot,
  which reached thousands per frame when zoomed out.
- **Ending a talk pauses the talk timer.** Leaving the deck or the speaker console used to leave
  the clock running while you edited, so the next run started minutes behind and pacing said you
  were late from the first slide. Presenting again carries on from where the talk stopped; Reset
  in the speaker console still starts from zero.
- **Upgraded the build toolchain and runtime to Java 25.** All Gradle convention plugins, the
  Gradle daemon JVM toolchain (`gradle/gradle-daemon-jvm.properties`), IDE project settings, and CI
  workflows now target JDK 25, with `--enable-native-access=ALL-UNNAMED` configured for Skiko
  native library loading under JEP 472.
- **Upgraded to Kotlin 2.4.0 and Compose Multiplatform 1.11.1 with `wasmJs` browser
  targets across core and presentation modules.** `:skaldoria-markdown` (`core/markdown`),
  `:skaldoria-shared-ui` (`core/ui`), and `:skaldoria-presentation` (`apps/presentation`) now
  compile for both Desktop JVM and WebAssembly (`wasmJs`). Shared UI components, themes,
  code/math/table/diagram renderers, Gantt scheduling (`kotlinx.datetime`), slide layouts,
  `FullscreenDeck`, and `DeckSession` / `DeckViewerState` live in `commonMain` and `commonTest`.
- **Reorganised the repository into `core/`, `apps/`, and `build-logic/`.** Shared libraries live
  under `core/markdown`, `core/ui`, and `core/cv`; applications live under `apps/presentation`,
  `apps/web`, `apps/writer`, `apps/canvas`, and `apps/cv`; shared Gradle convention plugins live in
  `build-logic/`.
- **Writer, Canvas and CV moved to shared code.** Their UI and the CV engine live in `commonMain`
  with `wasmJs` targets, alongside the new shared modules `core/canvas` (the canvas model and
  its exporters), `core/platform` (file access) and `core/work` (background jobs).

### Fixed
- **The audience saw only the first pen stroke on each slide.** Later strokes, and undo, changed
  the slide's strokes without telling anything that showed them, so the audience's view kept the
  first stroke alone and never lost an undone one.
- **Presenting in the browser could leave you stuck in the deck.** Hovering any toolbar button
  showed a tooltip that took the keyboard and never gave it back, and a clicked toolbar button
  took the keyboard away when the toolbar faded. Either way the arrow keys and Escape stopped
  working, with the toolbar hidden. Tooltips in every app and the presenting toolbar no longer
  take keyboard focus. The suite bar now also hides while presenting, and the deck fills the
  space it leaves.
- **Presentation windows piled up and outlived the talk.** Starting Presenter View again, or
  choosing Audience window, opened another stage window each time, and every print opened a new
  tab. The browser suite now keeps one window per purpose, brings it to the front when asked
  again, and closes the stage when Presenter View ends and every window when the page reloads
  or closes. The suite bar's button shows whether the audience window is open and closes it.
  On the desktop, leaving the speaker console or the deck now ends the talk and closes both.
- **The browser build compiled against an older Compose than it ran on.** Material 3 brings
  Compose 1.9.1, and only the desktop build was lifted to 1.11.1, so the browser libraries were
  compiled against 1.9.1 but ran on 1.11.1. Any API that changed in between failed to link only
  when a page reached it. Every module now compiles against the Compose it runs on.
- **CV: bold text inside a line printed as regular in the PDF.** Inline bold, such as a bold label
  at the start of a skills line, is now drawn bold.
- **CV: page breaks stranded headings and wasted space.** An entry heading or role could end a
  page alone, and a section that did not fit was moved whole, leaving half a page empty. Headings
  now stay with their first item, and a group splits only when at least two items fall on each
  side of the break.
- **Slides silently dropped content their layout did not expect.** Each layout drew only the
  element kinds it was built for and skipped the rest: two code blocks with no prose rendered
  as an empty slide, an image beside a quote vanished, `layout: code` hid every paragraph, and a
  table or image on a poll slide never appeared. Every layout now places its signature element
  and renders everything else in authored order, shrinking to fit when needed.
  `LayoutContentPlanner` decides the split and is tested over every layout. Existing decks may
  look fuller where they were losing content.
- **Numbered lists showed bullets** in the side-by-side code and image layouts and in HTML
  exports.
- **A heading starting with "Slide" was hidden** on diagram, code and maths slides ("Slide
  transitions" disappeared). The parser now records whether a title was written
  (`Slide.hasAuthoredTitle`) instead of the renderer guessing from the text.
- **Poll slides showed a QR code when the companion server was not running**, pointing phones at
  a port nothing listened on. They also enumerated the network adapters on every redraw. The
  audience URL now comes from the running server, follows the adapter chosen in the pairing
  dialog, and is replaced by a hint while the server is off.
- **The ZIP image export drew slides with a separate Java2D renderer**: diagrams were a text
  placeholder, code stopped at seven lines and text ran off the edge. It now renders the same
  composables as the deck window, and the archive is written atomically.
- **"Export HTML" needed the internet.** It used an older second exporter that loaded KaTeX and
  Mermaid from a CDN, had wrong theme colours (EXP-1) and linked local images by raw path.
  Both HTML exports now share one renderer and are self-contained.
- **Diagrams and formulas ran off the page in PDF export.** Embedded images had no size bound.
- **Export failures were silent.** A failed PDF, ZIP or HTML export did nothing visible; it is
  now reported in the error dialog.
- **Saving could truncate a deck.** Single-file saves, project slide files, the project manifest
  and the canvas markdown export wrote in place; all are now published atomically (COR-17).
- **Adding a slide file to a project could overwrite an existing file** when a slide had been
  removed earlier, because the new name was derived from the slide count.

## [1.3.2] - 2026-11-12

### Fixed
- **Math formulas showed `\text{...}` literally.** A formula such as
  `\text{Daily interest} = \frac{\text{Total RIA}}{\text{Days}}` was rendered with the raw
  command and braces in italics. `\text`, `\textrm`, `\textbf`, `\textit`, `\mathrm`, `\mathbf`,
  `\mathit`, `\operatorname` and `\mbox` now render their contents as upright text — on slides,
  inline math, and in the PNG export — and the fraction bar is sized to the visible text.

## [1.3.1] - 2026-10-26

### Fixed
- **The grid overview opened in every window at once.** Opened from the speaker console, it also
  appeared on the projected deck — every upcoming slide, in front of the room. The grid and the
  command palette (Ctrl+P) now open only in the window they were asked for, and the speaker
  console draws its own palette instead of opening it on the audience's screen.
- **Numbered lists rendered as bullets** in slides and canvas cards. The parser recognised `1.` and
  then discarded it; a bulleted list straight after a numbered one is also no longer merged into it.
- **Canvas: text in shaped figures was cut off while editing.** A circle, diamond or cylinder
  confined its source to the area inside the outline — a heading and a line, at most. Editing
  now uses the whole figure, and the shape returns when editing ends.
- **Canvas: text shrank twice below 100% zoom**, and the editing box came out half size at 50%.
- **Canvas: tables, metrics, polls, quote authors and images** were silently dropped from cards.
  Images show as a labelled placeholder; the deck export renders the real image.
- **Canvas:** connection handles were cut in half by the figure outline, and the cylinder drew
  straight lines across its lid and base.
- **Writer: the visual editor and the preview disagreed.** Headings, body text, lists and quotes
  were sized and coloured differently on each side; both now share one typography. A fenced code
  block in visual mode lost two of its three backticks and folded the code inside it — fences,
  code, tables and math are now shown exactly as written, and bullets, quotes and rules read as
  they do in the preview.

### Changed
- GitHub release notes contain only the released version's changelog section, so the downloads
  are no longer buried below the entire history.

### Known gaps
- Task-list checkboxes (`- [x]`) are shown as literal text in every app; the parser does not
  model them yet.

## [1.3.0] - 2026-10-26

Roadmap and delivery work. The candidate feature set is catalogued in
[`apps/presentation/docs/FEATURE_INDEX.md`](./apps/presentation/docs/FEATURE_INDEX.md); the connectivity design is
[ADR-005](./apps/presentation/docs/adr/005-companion-link-establishment.md).
Test suite: **235 to 1207 tests**, zero compiler warnings — 561 `:skaldoria-presentation`,
192 `:skaldoria-shared-ui`, 133 `:skaldoria-markdown`, 99 `:skaldoria-cv`, 93 `:skaldoria-canvas`,
68 `:skaldoria-cv-core`, 61 `:skaldoria-writer`.

### Performance

Measured, not guessed — see [`PERFORMANCE_BASELINE.md`](./apps/presentation/docs/PERFORMANCE_BASELINE.md).

- **The editor's syntax highlighter compiled three regexes per line, on every keystroke.** They
  were `Regex(...)` literals inside the per-line loop, and the highlighter runs on every
  composition of the text field. On an 886-line deck that was roughly 900 `Pattern.compile`
  calls per character typed. **-37%** on the highlighter.
- **Project mode reparsed every file in the deck just to display the editor's text.** The
  slide→file map is derived by parsing every file, nothing cached it, and `currentEditorText`
  reaches it on every composition. Now computed once per project change: **1.09 ms to 1 µs** on
  that path, with four guards against the stale-cache case (which would be COR-3 — the editor
  writing to the wrong file).
- **Caret tracking allocated the whole document per cursor move.** Slide ⇄ offset mapping built
  a list of every line and a boxed integer per line start to answer a question about one line.
  Now a forward scan that stops. **-70%**.
- **Moving the caret re-highlighted the entire document.** `VisualTransformation.filter()` runs on
  every recomposition, not only on text change, so an arrow key rebuilt every span in the deck to
  produce a byte-identical result. Memoised on its inputs: **~425 µs to 1–2 µs** on that path,
  which also covers selection drags, focus changes and slide navigation.
- **The parking-lot scan ran in full on decks that have no parking-lot items.** It reconciles on
  every deck change, and most decks have never used the feature. A pre-scan short-circuits it:
  **640 µs to 31 µs**. The guard deliberately covers *both* extraction paths — directive comments
  and checkbox task lists — because the obvious `parking-lot:`-only check would have silently
  dropped every checkbox-derived item.

  Together with PRF-7: **~2.4 ms to ~1.08 ms per keystroke** on an 886-line deck.

- **The benchmark itself was unreliable, and that is the finding worth keeping.**
  `PerformanceProbe` timed a single pass and discarded every result. Back-to-back runs of an
  unchanged binary produced **579 µs and 1.27 ms** for the same measurement — a 2.2× spread, wide
  enough to invent a regression that never existed. Three plausible causes were investigated
  against that noise before it was recognised as noise. The probe now reports the fastest of three
  passes and routes every result through a sink. **Figures in
  [`PERFORMANCE_BASELINE.md`](./apps/presentation/docs/PERFORMANCE_BASELINE.md) that predate this change should
  be re-run before being trusted.**

### Added
- **Canvas present mode.** *Present* (or F5) takes the board full screen and flies the camera
  from an overview to each card in arrow order — the same reading order the Markdown export
  uses. Arrows, Space or a click step; Esc leaves. Presenting never moves the saved viewport or
  marks the board dirty.
- **Audience phones follow the slides.** The audience portal shows the slide on screen, lets a
  listener look back at slides already shown, and never serves one the speaker has not reached
  (`/slide` answers 403). Slides are the printable HTML export, so they carry their full content
  and no speaker notes.
- **Shareable handout.** *Share slides* in the presenter view or on the phone remote releases the
  whole deck as a download on every phone; until then `/handout` is refused.
- **Live reactions.** Phones send 🐢 *Too fast*, 😕 *Lost me* or 👍 *Good*; the presenter view and
  the remote show a room-pulse meter that turns hot at three people. One person per device,
  over the last minute.
- **Post-talk report.** *📝 Talk report* in the presenter view saves a Markdown report — time on
  each slide against the plan, where the room reacted, questions ranked by upvotes, and poll
  results — and opens it in the system's Markdown app. Slide time is measured on the talk clock,
  so a paused timer is billed to no slide. Audience text is escaped so it cannot restyle the report.
- **CV glyph coverage check.** The Document checks panel warns about characters the embedded PDF
  font cannot draw, which the preview silently borrowed from system fonts.
- **Headless Playwright suite** for both companion portals and the HTML/PDF export
  (`-PskipBrowserTests` stands it down offline).
- **One markdown highlighter under three editors.** Syntax highlighting was written three times —
  a complete version in `:skaldoria-presentation`, a partial one in `:skaldoria-writer`, and a
  47-line reimplementation in `:skaldoria-cv` that shared nothing with the rest of Skaldoria but a
  class name. `MarkdownHighlightTokenizer` in `:skaldoria-markdown` now answers *"what is this
  span?"* once, delegating every line rule to the shared grammar; each editor keeps only a `when`
  mapping token kinds onto its own palette.

  **The CV copy was invisible to the existing guards, which is the part worth remembering.**
  `LineRuleAgreementTest` and `FenceLexerAgreementTest` compare the parser against the *deck*
  editor, and `:skaldoria-cv` did not depend on `:skaldoria-markdown` at all — a test cannot catch
  a duplicate in a module that never links the thing it is asserting about. See
  `MARKDOWN_UNIFICATION_PLAN.md`, Phase G.

- **`InlineRuns`, shared inline parsing that yields renderable runs.** `MarkdownToken` keeps the
  delimiters and says where they are, which is what a highlighter needs; a renderer needs the
  opposite. Emphasis, inline code, strikethrough and links now resolve once for both CV renderers,
  which is what lets preview and PDF lay out identical text.

- **Skaldoria CV: a resolved layout model (Phase 2).** Pagination used to live inside the preview's
  `SubcomposeLayout`, so it existed only while Compose was measuring and could not be inspected,
  tested or reused. `CvLayoutEngine` resolves a document into positioned pages through an injected
  `CvTextMeasurer`, Compose-free and unit-testable against a deterministic fake. Preview and export
  consume the same `CvResolvedLayout`, so the pages a user approves are the pages that get written.

  Measurement runs at **density 1.0** deliberately: a point is a point on every monitor, so a CV
  cannot paginate differently on a HiDPI display than on a projector. The user's hardware is not
  one of the settings CV-NFR-041 talks about.

- **Skaldoria CV: accessible, text-based PDF export (Phase 3).** Real text-showing operators
  against embedded CIDFontType2 fonts — selectable, searchable, extractable by an ATS, with a
  `ToUnicode` CMap so arbitrary Unicode round-trips, URI link annotations for email and web
  contacts, document metadata, and an atomic temp-sibling write so a failed export never replaces
  an existing file.

  **The writer is hand-rolled** (`:skaldoria-cv-core/pdf` — objects, xref, Flate streams, TrueType
  embedding), keeping the repository's zero third-party runtime dependencies. Apache PDFBox is a
  **test-only** dependency that reads back what the writer produced; a guard checking our own bytes
  with our own model would pass on a file no reader accepts.

  Two decisions recorded rather than rediscovered: faces embed **whole**, because subsetting means
  rebuilding `glyf`, `loca` and composite-glyph references for a two-face document; and **weights
  are synthesised** with text rendering mode 2, because only regular and italic Roboto are bundled
  and the text has to stay a real string for extraction to work.

- **`:skaldoria-markdown`, a Gradle module holding the markdown engine.** The parser, block rules,
  layout classifier and slide model, with **zero Compose on its compile classpath** — verified,
  not assumed. It compiles, tests and benchmarks without a UI toolkit, which is what makes the
  parser measurable in isolation and would let a non-desktop front end consume the engine.
  `AnnotationStroke` moved back out to the app module: it was the only type in the slide model
  needing Compose, and it is a drawing concern rather than a parsing one.

  Its types live under **`com.skaldoria.markdown.{parser,models,layout}`**. They were briefly
  under `com.skaldoria.core.*`, which the app module also uses — so `com.skaldoria.core.models`
  and `com.skaldoria.core.layout` existed *in both modules at once*, and a file in either one
  picked up the other's types with no import to show for it. Two app files were relying on
  exactly that. The split makes the module boundary visible in the import list.

  A note for anyone extracting the next module: a module boundary stops Kotlin smart-casting
  nullable `val`s, because another module could in principle change them. That produced 11 compile
  errors here — mechanical to fix, but not free.
- **The editor has a caret.** The source pane used the `String` overload of `TextField`, so the
  application had no handle on selection, caret offset or scroll position for the one control a
  user spends all day in. Two of the three reported defects below were consequences of that one
  gap rather than separate bugs.
- **Selecting a slide moves the editor to it.** Clicking thumbnail #37 in a fifty-slide deck
  used to repaint the preview and leave the source showing line 1. The filmstrip, the grid
  overview and the command palette all inherit this, because all three route through the same
  call.
- **Moving the caret selects the slide.** Typing in slide 12's source selects slide 12 in the
  preview and filmstrip. There is a toggle in the editor header, defaulting to on.
- **Presenter clickers blank the screen.** Forward and back already worked — a clicker is an
  ordinary HID keyboard and <kbd>PageUp</kbd>/<kbd>PageDown</kbd> were bound. The blank-screen
  button was not: it sends <kbd>.</kbd> or <kbd>,</kbd>, the convention the hardware is built
  against, and only <kbd>B</kbd> and <kbd>W</kbd> were bound. Both pairs now work.
- **Undo/redo for structural slide edits.** Deleting a slide was a single click on the
  filmstrip with no way back — the only undo in the application was for annotation strokes.
  Delete, move, duplicate and insert are now reversible in both single-file and project mode
  (<kbd>Ctrl+Z</kbd> / <kbd>Ctrl+Shift+Z</kbd> / <kbd>Ctrl+Y</kbd>, plus toolbar buttons).
- **Presentation toolbar visibility.** The HUD covered the bottom of every slide — the last
  lines of a full-bleed code slide and the deck's own footer — and could not be hidden. It now
  auto-hides when the pointer rests, cycles with <kbd>H</kbd>, and the choice persists.
- **Jump to a slide by number** during a presentation: type the number, press <kbd>Enter</kbd>.
- **A local verification gate** (`scripts/verify.ps1`): both test suites and the zero-warning
  compile in one command. This entry once announced a CI pipeline at `.github/workflows/ci.yml`
  while no such file existed, so every rule in `CONTRIBUTING.md` was enforced by memory. The gate
  now lives where the release is actually cut, and both release pipelines run it before packaging
  anything.
- **`.github/workflows/ci.yml`, and this time the file is real** — the same two checks as
  `verify.ps1`, on `ubuntu-latest`. **`workflow_dispatch` is its only trigger:** CI was deferred
  on cost (`PLT-01`), and a `push:`/`pull_request:` trigger bills hosted minutes for an answer on
  every commit whether or not anyone wanted one, whereas a button costs nothing until pressed.
  That is what made adoption possible, and it is also the limit of what changed — **nothing is
  verified automatically, and `verify.ps1` on the developer's machine is still the gate.** The
  render guards (`PLT-08`) need a display, so a runner stands them down by default and verifies
  strictly less than a machine with a screen; the `render_tests` input takes `xvfb` when they
  should actually run there.
- **`printVersion` Gradle task**, so the release scripts read `appVersion` instead of carrying
  their own default. `package_release.ps1`, `release.ps1` and `build_linux.sh` each defaulted to
  a literal `1.0.0`: run without an explicit argument, they stamped `Skaldoria-v1.0.0-*` onto
  artefacts built from 1.2.0 sources. They now read the build's version and **refuse** an
  argument that disagrees with it, rather than honouring the mislabel.

### Changed
- **Skaldoria CV's top bar, from one row of fourteen controls to two tiers.** Nothing indicated
  grouping, so "Save As" sat beside "Template" as if they were the same kind of thing; selection was
  shown by prefixing a label with a bullet (`• Zoom`, `• Split`), which is not an affordance anyone
  recognises and made buttons change width as state changed; and every dropdown spelled out its
  category *and* value (`Template: Software Engineer — ATS Single Column`), overflowing the default
  window. Split by **frequency and consequence**: file actions on top with Export PDF as the only
  filled button, document appearance on a tonal strip below. Adds a diagnostics badge, real zoom
  controls (previously reachable only through an overlay you had to switch on first), and a keyboard
  shortcut in every tooltip — `Ctrl+1/2/3`, `Ctrl+±/0` and `Ctrl+Shift+E` had existed with nothing
  on screen to reveal them.

- **Skaldoria Writer's top bar, from three stacked rows to two.** `Edit | Split | Preview` and
  `Visual | Source` were glued together with a 16dp gap, reading as one five-button run despite
  answering different questions; they now sit in different rows, because position separates where a
  gap does not. The formatting toolbar was centre-aligned and scrollable, so every button moved when
  the window resized — it is left-aligned now. The theme became a menu with colour swatches instead
  of a button that cycled blindly through the list, and the outline toggle stopped using a Close (X)
  icon, which reads as closing the document.

  **Focus mode used to hide its own way out**, leaving Esc and F11 as the only exits with nothing on
  screen to say so. It now shows an escape chip.

### Fixed
- **Canvas cards past 100% zoom showed only their top-left corner** — the clip was applied at the
  unscaled size. Affected the editor as well as presenting.
- **A phone could be told about a slide and then refused it** when the speaker moved on mid-request;
  the state feed now reads the slide index once.
- **Companion portals:** one upvote per device per question; votes for a closed poll or a missing
  option are refused; a rejected question stays in the box and a rejected vote is no longer
  reported as recorded; the remote shows a pairing banner on 401.
- **HTML/PDF export** embeds local images, fixing absolute Windows paths and relative paths.
- **Emphasis** follows CommonMark flanking rules in the deck, CV and writer — `snake_case_name`
  and `2 * 3 * 4` are no longer italicised.
- **Open asks before discarding unsaved changes** in the writer and CV; the CV used to clear its
  recovery snapshot too.
- **Writer toolbar** toggles compose (italic on bold is bold italic), line formats replace rather
  than stack, and apply to every selected line.
- **CV PDF links** with non-ASCII targets are percent-encoded; missing glyphs no longer all extract
  as the same character.
- **Canvas** undo keeps the viewport and prunes stale selection; loading clamps zoom and repairs
  non-positive card sizes; export orders cards after their parents.
- **Exported CVs ran their text off the right edge of the page.** `CvFontResolver` registered the
  bundled Roboto with `GraphicsEnvironment.registerFont` (AWT) and then returned
  `FontFamily("Roboto")` — a lookup **by name**. Compose shapes with Skia, Skia never sees AWT
  registrations, so the preview measured with a substituted face while export embedded the real
  Roboto file. Measured at **13% narrower**: lines broken to fit the substitute reached 610pt on a
  595pt-wide sheet once drawn in the real font.

  `CvFontProgram` now resolves a font to actual bytes and builds the Compose `FontFamily` **from
  those bytes**, so the metrics that decide line breaks are the metrics that draw the glyphs
  (measured drift after: 0.09%). This also removed a second copy of font-file location that export
  had been doing independently — the same "two places answering one question differently" shape as
  the highlighter.

  The guard for it needed fixing too: the first version passed with the bug deliberately
  reintroduced, because its fixture wrapped prose across source lines, and text 13% wider than a
  half-full line still fits. `CvPageFitTest` now measures the finished PDF's glyph positions with
  PDFBox against paragraphs that actually fill the content width.

- **PDF text extracted as "rel iable" and "P a g e  1  o f  1".** `Tc` (character spacing) belongs
  to the PDF graphics state and survives `ET`, so the `1 Tc` set for section-heading letter-spacing
  leaked into every following text object. Invisible on screen, but enough for an extractor to
  insert spaces after narrow glyphs — which is exactly what an ATS reads. Now written explicitly on
  every text object, including `0 Tc`.

- **PDF runs overlapped and swallowed characters**, so `**twelve** years` extracted as
  `welve years`. Each run was placed at the measurer's absolute `x`; when measurer and font metrics
  differ by fractions of a point the runs collide. The measurer now decides where lines *break* and
  the embedded font's own advances decide where glyphs *sit* within a line.

- **List text sat flush against its bullet.** A text measurer reports width to the last *visible*
  glyph, so the marker `"• "` measured exactly as wide as `"•"`. The gap is now an explicit
  `listMarkerGap` in the template rather than a trailing space that measures as nothing.

- **The CV editor's highlighter disagreed with the rest of Skaldoria.** It tracked no fenced code,
  so `# comment` inside a ```` ```bash ```` block coloured as a heading and `**` inside code still
  bolded; it anchored `#` to column 0, missing indented headings; it matched front matter with
  `^---\n.*?\n---` against raw text while `CvMarkdownAdapter` — the authority that actually reads
  the metadata — trimmed each delimiter, so a trailing space or a CRLF file parsed as metadata and
  displayed as unstyled text; and it used hardcoded hex that failed contrast on a dark scheme. All
  of it was grammar the shared rules had already settled.

- **Skaldoria Writer showed `#` on the document title in visual mode.** Raw syntax was revealed on
  whichever line held the caret, and the caret starts at offset 0 — the H1 in nearly every
  document. So the one line the user was most likely looking at was the one still showing markup.
  The marker now folds even on the caret's line and reveals only while the caret is *inside* it;
  strictly inside, so clicking at the start of a heading does not make the text jump sideways under
  the pointer.

- **Two deprecated Compose APIs, found by the new gate on its first run.** The suite was green
  and this document claimed zero warnings, but `-PwarningsAsErrors` reported
  `TooltipDefaults.rememberPlainTooltipPositionProvider` (`AppTooltip.kt`) and
  `LocalClipboardManager` (`ParkingLotView.kt`) — both deprecated by the Compose 1.11.1 line and
  invisible in a default build. Migrated, not suppressed, per CONTRIBUTING §6. The clipboard one
  is not a rename: `LocalClipboard.setClipEntry` is a **suspend** call, so the parking-lot export
  runs in a scope now, and desktop `ClipEntry` wraps an AWT `Transferable` with no text helper —
  hence one documented, function-scoped `@OptIn(ExperimentalComposeUiApi::class)`.
- **Code fences lost their language unless the info string had exactly one supported shape.**
  ` ```js {highlight=2} ` and ` ```python title="demo.py" ` are ordinary markdown that every other
  tool accepts. The parser recognised only `language [1,3-5]`, so anything else fell through: the
  language came back blank, and a blank language defaults to `kotlin` — so JavaScript rendered
  with Kotlin syntax colouring, and any `[1,3-5]` line highlighting on such a fence was discarded.
- **Tilde fences were not code.** A `~~~python` block was parsed as prose by the slide parser and
  styled as prose by the editor. Both now treat `~~~` and ` ``` ` identically.
- **A fence can no longer be closed by the wrong terminator.** Closing now requires the same
  marker, at least as long, and no info string — so a ` ``` ` nested inside a ` ```` ` block stays
  code instead of ending the outer fence.

  All three came from the same root cause: **four separate pieces of code each decided
  independently what opened a fence** — the slide splitter, the parser's fence regex, the block
  rules, and the editor's highlighter — and nothing compared them. They now share `FenceRules`,
  and `FenceLexerAgreementTest` fails if they ever diverge again.
- **`***` and `___` split a deck with no sign of it in the editor.** All three thematic-break
  forms end a slide, but the editor styled only an exact `---`, so the other two broke a slide
  invisibly. Both sides now defer to `ThematicBreakRules`.
- **Math formulas were coloured as prose.** The editor styled the `$$` delimiters and left the
  formula between them as ordinary text, because it tracked no block state. It now tracks `$$`
  exactly as it tracks code fences. A one-line `$$ x = 1 $$` correctly does not open a block.
- **The speaker console answered to no keyboard shortcut at all.** `PresenterView` had no key
  handling, and its window is `alwaysOnTop` — so it is the window a speaker actually looks at
  and the one holding focus for most of a talk. <kbd>H</kbd>, the arrows, blackout, the laser,
  and a presenter clicker's Page Up / Page Down were all silently dead there. The deck's
  dispatch is now shared (`DeckKeyHandler`) and both windows answer to the full set, with a
  window-level handler as a backstop so losing focus inside a window cannot starve it.
- **The editor's find buttons appeared to do nothing.** Search was complete and unit-tested:
  matches were found, the active one was restyled, the count updated. Nothing scrolled, so the
  match was off screen and the only feedback was a badge changing in a corner. ▲/▼ also moved
  focus out of the query field, so <kbd>Enter</kbd> stopped advancing until you clicked back.
  Both fixed; the bar now also states what it is searching, because in project mode it covers
  one file and answering `No matches` without saying so reads as a broken feature.
- **Slide transitions had no effect.** All four `SlideTransition` values were parsed, persisted
  and offered in a picker while the renderer hardcoded a fade. Every value now renders as
  itself, and a per-slide `transition:` directive overrides the deck default.
- **Five documented keyboard shortcuts did not exist.** <kbd>Ctrl+E</kbd>, <kbd>T</kbd>,
  <kbd>Home</kbd>, <kbd>End</kbd> and <kbd>Backspace</kbd> were in the README shortcut table and
  bound nowhere in the source.
- **Exported HTML required internet access.** KaTeX and Mermaid were loaded from a CDN, so an
  exported deck degraded to raw source offline — the situation the export exists for. Maths and
  diagrams are now rendered by Skaldoria at export time and embedded, with the source preserved
  as alt text and a `<details>` fallback.
- **The companion advertised unreachable addresses.** Ranking followed the default route, which
  a hotspot or tether interface never holds, so the pairing QR pointed at the laptop's own
  ethernet. Bluetooth PAN — which carries IP and needs no new code — was additionally excluded
  by a name-based denylist.
- **The slide footer misreported diagram slides**, labelling a sequence diagram
  "Architecture / Flow Diagram" while the diagram's own header said otherwise.
- **"Next match" scrolled the source pane by zero pixels (EDT-6).** The match counter advanced,
  the filmstrip jumped to the right slide and the preview followed — every signal except the one
  the user is looking at. The reveal effect was keyed on the text layout as well as the reveal
  token, so advancing the match restyled the active span, which re-laid out the text, which
  changed the key, which cancelled the scroll animation mid-flight; re-entering, the "already
  handled" guard had been set *before* the suspend and returned immediately. Keyed on the token
  alone now, with the layout awaited inside and the guard set after the scroll lands.

  **The guard for this passed the whole time**, because it mutated the state and then rendered
  into a fresh scene — so the reveal always arrived before the first composition, with nothing
  measured and no token handled. That is not a state the UI can produce. `FindRevealScrollTest`
  drives one live scene instead and reported `0.0%` pane movement across three presses.
- **A found match had no caret you could type over (EDT-7).** The selection was on the match all
  along, but an unfocused Compose text field draws neither cursor nor selection, and the find bar
  keeps focus on its query field so that Enter keeps cycling. The match was therefore revealed
  into a pane showing only the highlight overlay, and editing it meant clicking — which throws
  away the position just found. Closing the bar now hands focus back to the editor with the
  caret still on the match.

  The composable re-asserts the request across a few frames rather than asking once: the request
  is raised by the same action that unmounts the find bar, and Compose clears focus from an
  unmounting node in that pass, so a single call is a coin flip.

  **This one is guarded at the state level only, deliberately.** An `ImageComposeScene` has no
  platform text-input session — `requestFocus()` returns cleanly and the field still reports
  itself unfocused — so no pixel assertion about a caret can hold there, and the obvious
  pane-difference guard passes vacuously because closing the bar reflows the column. Recorded
  in `RENDERING_STATUS.md` under what the harness cannot see.
- **The test suite raced against itself through the autosave draft (COR-14).** A mutation
  schedules a debounced save 750 ms out on that `PresentationState`'s own scope, and `dispose()`
  is the only thing that cancels it — but disposal was by convention, and **18 of the 23 test
  files that created a state never disposed one**. A leaked job landed inside whatever test was
  running when it fired, replacing the process-wide draft between another test's write and its
  assertion. It blocked two builds through `DraftRecoveryTest`; `ConfigManagerTest` reads the
  same file and was exposed to it too.

  Tests now create state through `PresentationStateTestBase.presentationState()`, which disposes
  it in `@AfterTest` — 104 sites across 22 files. The previous mitigation, a
  `Thread.sleep(750 + 250)` in `DraftRecoveryTest`, is gone with the cause.

  **The base class is not the fix; the guard is.** Disposal by convention had already decayed
  once — the plan that recorded this counted 15 leaking files, and there were 18 by the time
  anyone fixed it, each added by someone with no way to know the rule existed. So
  `PresentationStateDisposalTest` fails on any direct construction in the test sources, which is
  what a new test cannot quietly get around.

### Known gaps
- Editor ⇄ slide synchronisation and find-result reveal remain open; both wait on the caret
  foundation in [ADR-004](./apps/presentation/docs/adr/004-editor-sync-and-presentation-hud.md) Phase 2.
- **No CI runs automatically** — hosted runner minutes are not free, so `.github/workflows/ci.yml`
  is `workflow_dispatch`-only. The project is still verified and released from a developer
  machine: `scripts/verify.ps1` is the gate (both test suites and the zero-warning build), and
  both release pipelines run it before packaging. The cost is honest: **nothing checks a push**,
  so a change that skips the script is unverified until someone runs it or dispatches the
  workflow. A per-commit trigger waits on a budget or a public repository.
- ~~**Tables written without outer pipes (`a | b` / `---|---`) are unsupported.**~~ **Closed
  (AUT-17).** Both sides defer to `TableRules` and the parser assembles the table. One deliberate
  asymmetry remains, pinned by `LineRuleAgreementTest`: the editor styles only the *delimiter* row
  of a pipe-less table, because recognising its header needs the one-line lookahead the parser has
  and the highlighter does not — and adding it would put lookahead on the per-keystroke path.
- ~~**Test suites leak `PresentationState` coroutine scopes.**~~ **Fixed — see below (COR-14).**
- ~~**The ZIP image export draws only each slide's background, title and page number**~~ **Fixed in Unreleased.** — body
  content is never rendered. The HTML and PDF exports, and the slides phones see, are unaffected.
- ~~**`FileManager.generateStandaloneHtml` is an older second HTML exporter**~~ **Fixed in Unreleased.** It still loads
  Mermaid from a CDN and links images by raw URL; it should be folded into `DeckExporter`.

## [1.2.0] - 2026-08-05

A correctness and hardening release, following a systematic pre-release review of the codebase.
The invariants established are recorded in [`QUALITY_BASELINE.md`](./apps/presentation/docs/QUALITY_BASELINE.md).
Test suite: **70 to 221 tests**.

### Security - companion server
- **Stored XSS fixed.** Audience-submitted text reached the presenter remote and every other
  audience device through `innerHTML`. Both portals now build DOM with `textContent`, and inline
  `onclick` attributes were replaced with listeners so a quote in an id cannot break out.
- **Session authentication added.** A 128-bit `SecureRandom` token, regenerated per server start
  and cleared on stop, gates presenter-scope routes (`/api/action`, `/api/qa/dismiss`). Compared
  in constant time. Delivered in the pairing QR and returned as an `X-Skaldoria-Token` header.
- **Speaker notes are no longer readable by the audience.** `/api/state` returns them empty
  without the token.
- **CSRF closed.** State-changing endpoints are `POST`-only, and all wildcard
  `Access-Control-Allow-*` headers were removed - the previous `*` let any site the presenter
  visited drive the deck.
- **Rate limiting and vote integrity.** Per-device token bucket on write endpoints; polls now
  record one ballot per device (voting again replaces, never stacks); question queue and text
  length are bounded.
- **Denial-of-service surface reduced.** Bounded worker pool (was unbounded), request-line and
  header caps, and an explicit `411` for unsupported chunked encoding.
- **Path traversal fixed.** Deck manifests are untrusted input; slide paths are canonicalised and
  rejected unless inside the project, on both load *and* save.

### Fixed - diagrams
- **Flowcharts follow their real topology.** A layered (Sugiyama-style) layout engine replaces the
  previous renderer, which emitted nodes in parse order as a straight chain - so a branch was
  drawn as a queue. Includes cycle breaking, layer compaction and barycentre crossing reduction.
- **Sequence diagrams render as sequence diagrams.** The old renderer drew a table of
  `From -> To | message` rows with no lifelines or arrows. Rebuilt on a dedicated model with
  lifelines, all eight arrow types, `loop`/`alt`/`else`/`opt`/`par` frames, notes, activation bars
  and self-calls.
- **`subgraph ... end` is supported**, drawn as a labelled frame around its members. Previously
  `subgraph`, `end`, `classDef` and `class` were each registered as *nodes*, so any diagram using
  them rendered phantom boxes for keywords that appear nowhere in the source.
- `[(datastore)]` nodes parse with a clean label and a cylinder shape; the square-bracket branch
  used to win and leave the parentheses in the visible text.
- Mid-link edge labels (`A -- yes --> B`) and `{{hexagon}}` nodes are parsed; both were silently
  dropped, which orphaned nodes and wrecked layout.
- Chained edges (`A --> B --> C`) no longer lose everything after the first pair.
- The `((circle))` node shape is reachable (alternation order); edge labels no longer overlap nodes.
- Diagrams scale to fit instead of clipping.

### Added
- **Images render.** `![](...)` now loads from the deck folder, an absolute path, or an `http(s)`
  URL - off the UI thread, cached, with timeouts and a size cap. Previously images were parsed and
  exported to HTML but never drawn. Unresolvable paths show the alt text and the reason.
- **Network address picker.** The companion QR advertised the first site-local address found,
  which on a machine with VirtualBox/VMware/Hyper-V adapters was a host-only address no phone
  could reach. Detection now prefers the adapter carrying the default route, ranks virtual
  adapters last, and the pairing dialog lets you choose.
- **Version is visible** in every window title, on the welcome screen, in exports and in both
  companion portals, generated from a single `appVersion` in `build.gradle.kts`.
- **Companion test deck** (`examples/companion_test_deck`) - 17 slides covering every layout with
  two live polls, Q&A and a seeded parking lot, for exercising the phone companion end to end.

### Fixed - editing and content
- **Slide operations acted on the wrong slide.** Editing used its own splitter that recognised
  only a literal `---`, disagreeing with the parser about `##` heading splits and `----` rules.
  Boundaries now come from the parser itself, so delete/move are exact.
- **Slide edits in project mode were silently discarded** - they were written to the compiled
  markdown while the project kept the old per-file content.
- **The per-slide editor wrote to the wrong file** whenever any file contained more than one slide.
- **Parking lot deletes now stick.** They were in-memory only, so the `<!-- parking-lot: ... -->`
  comment stayed in the file and the item returned on the next keystroke. Items carry a persisted
  `id:`, and captured questions are written to the deck.
- HTML comments no longer render as literal `<!-- ... -->` text on a slide.
- A paragraph beginning with a number (e.g. `2024 Roadmap Overview`) is no longer promoted to a
  giant KPI slide.
- A second heading in a section no longer leaks its raw `##` markers into the slide.
- Opening a `.mdpres` manifest opens the **project**, not the manifest's own JSON. Classification
  is by validation, not by file extension, so an unrelated `.json` cannot be mistaken for a deck.

### Fixed - export
- **Exported HTML/PDF used the wrong colours.** `Color.value` packs channels in the high bits;
  the exporter read the low 32 bits.
- HTML attribute injection closed (`'` escaped, image URLs sanitised, `javascript:`/`data:` refused).
- PNG export no longer silently drops tables, images and polls; long text is ellipsised instead of
  running off the canvas.
- PDF export no longer deadlocks on an undrained subprocess pipe, and the ZIP stream is closed on
  failure.

### Fixed - performance and correctness
- Audience/poll mutations from HTTP threads are applied inside a Compose snapshot, removing a
  swallowed `ConcurrentModificationException`.
- Autosave is debounced instead of writing the whole document on every keystroke.
- Find/replace no longer re-scans the entire document on every recomposition.
- The talk timer is derived from a monotonic clock instead of counting loop iterations, so it no
  longer drifts; its coroutine scope is cancelled on exit.
- Exports run off the UI thread (PDF export could freeze the app for 15 seconds).
- Theme and editor font size persist across launches; config writes are atomic.
- Audience question ids use `UUID`; project manifests escape JSON; slide files sort naturally
  (`2_x.md` before `10_x.md`).

### Fixed - UI
- Slide-overview search, parking-lot capture box and answer editor no longer clip their
  placeholders: Material 3 text fields enforce a 56.dp minimum and 16.dp vertical padding, so
  pinning them smaller crops the content. Replaced by a shared `CompactTextField`.
- Short parking-lot buttons no longer clip their labels (`contentPadding` reduced rather than
  height forced below the Material minimum).

### Changed
- **Removed deprecated API usage.** The window icon no longer calls the deprecated
  `painterResource(String)` behind a `@Suppress("DEPRECATION")`; the project compiles with zero
  deprecation warnings.
- `runCatching` replaced with explicit `catch (Exception)` in the image pipeline, rethrowing
  `CancellationException` so an aborted load is not reported as a decode failure.
- Unreachable `NodeShape` values and the unused `styleClass` field removed.

### Testing
- Added a **headless rendering harness** (`SlideRenderingTest`, `ImageComposeScene`) that renders
  slides and asserts content actually reaches the canvas. It was validated by reintroducing a
  regression that blanked every slide - unit tests and a clean launch had both missed it.

---

## [1.1.0] - 2026-08-04

### Added
- **Find & Replace in Slide Source Editor**:
  - In-editor search bar with real-time token highlighting and active match focus (<kbd>Ctrl+F</kbd> / <kbd>Ctrl+H</kbd>).
  - Match count indicator with cyclic previous (<kbd>Shift+Enter</kbd>) and next (<kbd>Enter</kbd>) navigation.
  - Search option toggles: Match Case (`Aa`), Whole Word (`\b`), and Regular Expressions (`.*`).
  - Seamless Single Replace and Replace All capabilities directly synchronized with live slide preview.
- **Presentation Parking Lot & Unanswered Questions (Aside)**:
  - Slide-out Parking Lot aside drawer in the editor workspace for capturing unanswered questions and follow-ups.
  - Interactive checkboxes for tracking open vs answered items.
  - Expandable text areas for typing answers and resolution notes.
  - Presenter Console Parking Lot tab with 1-click **Park for Later** action on live audience Q&A items.
  - Markdown persistence supporting `<!-- parking-lot: [ ] Question | Answer | slide:3 -->` directives and task lists. *(Writing back to the deck did not actually work until 1.2.0.)*
  - 1-click **Copy Markdown** action to export the follow-up checklist to the clipboard.
- **Algorithmic Speaker Rhythm & Pacing Gauge**:
  - Live pacing drift computation formula: $\Delta t = t_{elapsed} - \left( \frac{T_{target}}{N_{total}} \right) \cdot i_{current}$.
  - Real-time Presenter HUD visual gauge with color-coded status badges: Green (On Track), Cyan (Ahead), Amber (Behind), Red (Overtime).
- **LaTeX Mathematical Formula Engine**:
  - Recursive-descent brace matching supporting arbitrarily nested fractions (`\frac{a}{b}`), roots, subscripts, and superscripts.
  - Complete mapping for Greek mathematical glyphs (`\alpha`, `\beta`, `\Delta`, `\Omega`, `\pi`) and operators.
- **Restricted Corporate Themes & Access Code Gate**:
  - Interactive `UnlockCorporateThemeDialog` with instant live theme activation upon validation.
- **WCAG 2.1 AA Adaptive Contrast Science**:
  - `AdaptiveContrastEnforcer` and `ColorScience` engines calculating relative luminance and adjusting HSL lightness.
  - Guarantees $CR \ge 4.5:1$ across all light surfaces, eliminating low-contrast light gray syntax collisions.
- **Pure Kotlin QR Code Generator & Visual Pairing**:
  - Zero-dependency ISO/IEC 18004 Model 2 QR generator (`QrCodeGenerator`) rendering directly on GPU-accelerated Compose canvases (`QrCodeView`).
  - Interactive QR switcher in `RemotePairingDialog` allowing instant smartphone scanning for both Speaker Remote and Audience Portal.
  - Scannable high-contrast QR badge embedded directly into live `PollSlide` presentation footers for frictionless audience participation.
- **Zero-Dependency Native Socket Companion Server**:
  - Re-engineered HTTP/1.1 micro-server using standard `java.net.ServerSocket` in `java.base`, eliminating all `com.sun.net.httpserver` JPMS module errors across minimal JREs.
  - Sub-millisecond cold boot latency and 0 KB external footprint.
  - Multi-threaded executor with automatic port-fallback across 50 ports and ephemeral fallback.
  - CORS preflight (`OPTIONS`) handling and resilient error boundaries. *(The wildcard CORS headers were removed in 1.2.0 - they were a CSRF vector.)*
  - Added `/api/parking-lot/add` endpoint for remote companion integration.
  - Documented architectural decisions and protocol evaluations in [ADR-001](./apps/presentation/docs/adr/001-companion-server-architecture.md).

---

## [1.0.0] - 2026-08-04

### Added
- **Core Presentation Engine**:
  - Pure standard Markdown parser with automatic layout heuristics (Hero Title, Split Text/Code, Split Text/Media, Quote, Data Table, Metrics, Bullets).
  - 120 FPS GPU-accelerated slide transitions (Crossfade, Slide Horizontal, Slide Vertical, Zoom Scale).
  - Speaker notes extraction via standard HTML comments (`<!-- note: ... -->`).
- **Multi-File Projects (`.skaldoria` / `.mdpres`)**:
  - Support for modular slide decks split across multiple `.md` files.
  - One-click slide file creation and automatic indexing.
  - Per-slide isolated editing studio and compiled full-deck overview toggle.
- **Studio & Editor Workspace**:
  - Live split editor with real-time responsive slide preview.
  - Dynamic font zoom controls (`Ctrl++`, `Ctrl+-`, `Ctrl+0`).
  - Rich interactive tooltips on all controls.
  - Interactive filmstrip with slide thumbnails and add-slide action cards.
- **Presenter & Stage Controls**:
  - Dedicated dual-window speaker console with elapsed clocks, live timers, current slide notes, and next slide previews.
  - Live canvas annotation mode (`W` key) with pens, highlighters, laser pointer, and clear board.
  - Blackout mode (`B` key) and theme switcher (`T` key).
  - Spotlight Command Palette (`Ctrl+K`) with global keyword search across titles, code, and speaker notes.
- **Export & Portability**:
  - Standalone self-contained HTML deck generator with responsive navigation.
  - Native standalone Windows packaging (`.exe`, `.msi`) with embedded runtime.
