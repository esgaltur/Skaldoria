# Project Plan — after 1.3.1

**Drafted:** 2026-11-08 · **Updated:** 2026-11-15 · **Baseline:** `e93416f` (1.3.1 + render-skip test fix) · **Status:** Phase 1 mostly done (uncommitted)

A cross-module plan, so it lives in the repository-level `docs/` rather than with one module.
Feature identifiers (`AUT-`, `DEL-`, `THM-`, …) refer to
[`FEATURE_INDEX.md`](../apps/presentation/docs/FEATURE_INDEX.md); the CV phases refer to
[`apps/cv/docs/ROADMAP.md`](../apps/cv/docs/ROADMAP.md).

---

## Where the project stands

| | |
| :--- | :--- |
| Version | 1.3.1 — seven Gradle modules: presentation (~15.5k lines), shared-ui, markdown, canvas, writer, cv, cv-core |
| Verification gate | `scripts/verify.ps1` **passes**: 1,222 tests, 0 failed, 0 skipped, zero compiler warnings |
| CI | `workflow_dispatch` only — a deliberate cost decision (PLT-01), not a gap this plan reopens |
| Uncommitted | `scripts/publish.ps1` (complete, referenced nowhere); personal CV/profile PDFs in `docs/` (not ignored) |

Test counts at baseline:

| Module | Tests |
| :--- | ---: |
| `:skaldoria-presentation` | 566 |
| `:skaldoria-shared-ui` | 192 |
| `:skaldoria-markdown` | 134 |
| `:skaldoria-cv` | 99 |
| `:skaldoria-canvas` | 96 |
| `:skaldoria-cv-core` | 68 |
| `:skaldoria-writer` | 67 |

---

## Defects found in the code

Each of these was confirmed by reading the source, not inferred from documentation.

### 1. The ZIP image export has its own renderer

`DeckExporter.renderSlideToBufferedImage` (`DeckExporter.kt:235`) draws slides with Java2D,
independently of the composables the app presents with:

- Mermaid diagrams become a `"MERMAID DIAGRAM: [ … ]"` placeholder above their raw source.
- Code blocks are truncated to seven lines.
- Text is never wrapped; long lines run off the 1920 px canvas.

The HTML/PDF export already renders real visuals through `ElementImageRenderer` and
`ImageComposeScene`. A second renderer is a second opinion about what a slide looks like, and it
is wrong.

### 2. Two HTML exporters

`FileManager.generateStandaloneHtml` still loads Mermaid from a CDN and links images by raw URL.
That contradicts OUT-01 ("an exported deck needs no network"), which `DeckExporter` satisfies.

### 3. `Slide.customBackground` is parsed and never rendered

`MarkdownSlideParser` fills it from the `background` directive; no renderer reads it. Under the
**Active Wiring Guarantee** in [`AGENTS.md`](../AGENTS.md) it must be wired (THM-07) or removed.

### 4. Task-list items are not in the grammar

`- [x]` / `- [ ]` render as literal text in every application (1.3.1 known gap). The fix belongs
in `:skaldoria-markdown` as grammar — a list-item marker followed by a task marker — not as a
check on what a line's text happens to look like.

### 5. Documentation drift

| Document | Claim | Reality |
| :--- | :--- | :--- |
| `QUALITY_BASELINE.md` → Known limitations | State, class, ER and Gantt diagrams unsupported; footer reports layout type | DIA-01…04 and DIA-06 shipped |
| `CHANGELOG.md` 1.3.0 → Known gaps | Editor ⇄ slide sync and find reveal still open | AUT-02 / AUT-03 shipped |
| `CHANGELOG.md` 1.3.0 → Known gaps | ZIP export draws only background, title and page number | It draws more — badly (defect 1) |
| `FEATURE_INDEX.md` | Several rows still 📋 | 1.3.0 shipped reactions, talk report, handout — each row needs checking |

---

## Phase 0 — Housekeeping *(½ day)*

- [ ] Keep personal files out of the repository: move them, or add them to `.gitignore`.
- [ ] Commit `scripts/publish.ps1` and document it in `CONTRIBUTING.md` beside `release.ps1`,
      stating the difference: no tests, no clean rebuild, no publishing.
- [ ] Correct every row in the drift table above. Verify each `FEATURE_INDEX` row against the code
      before changing its status — a ✅ nothing can reach is worse than a 📋.

**Done when:** `git status` is clean of unintended files, and no document contradicts the code.

## Phase 1 — One renderer, no orphaned logic *(2–3 days, test-first)*

- [x] **ZIP export through the real slide composables.** Render each slide with
      `ImageComposeScene` as `ElementImageRenderer` already does; delete
      `renderSlideToBufferedImage` and `truncateToWidth`. Guard with a render test that a diagram
      slide's PNG is not the placeholder, skipping headless per PLT-08.
- [x] **Fold `generateStandaloneHtml` into `DeckExporter`.** One HTML path; a test asserting the
      output references no `http(s)://` script or stylesheet.
- [ ] **Decide `customBackground`.** Either wire it through `SlideSurface` (THM-07, which also
      needs MED-02 if backgrounds may be SVG) or delete the field and directive. Recommendation:
      wire it — the directive is documented user syntax.
- [ ] **Task lists in the grammar.** Model the task marker in the list-item rule, carry a
      `checked` state on the item, render it in deck, writer, canvas and CV, and extend
      `LineRuleAgreementTest` so the highlighter and parser agree.

**Also done in the 2026-11-15 pass** (found while reviewing 1.3.2; see `CHANGELOG.md` → Unreleased):

- [x] Every layout renders every element (`LayoutContentPlanner`); numbered lists in split layouts.
- [x] `Slide.hasAuthoredTitle` replaces the `startsWith("Slide ")` guess.
- [x] Poll QR only while the server runs; no adapter enumeration per redraw.
- [x] Export failures reported; deck, project and canvas saves published atomically.
- [x] New project slide files never overwrite existing files.

**Done when:** each export path renders through the same code the presenter sees, and
`verify.ps1` passes with zero warnings.

## Phase 2 — CV release gate *(CV ROADMAP Phase 4)*

- [ ] Pre-export ATS compatibility report and contrast validation.
- [ ] Accessibility semantics for preview structure and controls.
- [ ] Keyboard-only interaction and desktop focus tests.
- [ ] Ten-page responsiveness and 100-page bounded-resource fixtures.
- [ ] Windows, macOS and Linux packages in the release artifacts.

## Phase 3 — Proven packaging *(PLT-02)*

- [ ] Build and install `.dmg` / `.pkg` on the macOS VM; `.deb` / `.rpm` on Linux.
- [ ] Record the verified recipe in `CONTRIBUTING.md`; mark PLT-02 ✅ only once each artifact has
      been installed and launched.

## Phase 4 — Features, by value per effort

**Quick wins (S)**

| ID | Feature |
| :--- | :--- |
| AUT-13 / AUT-14 | Editor-only / preview-only / split modes, and a draggable splitter |
| PRJ-05 | Recent decks on the welcome screen |
| PRJ-02 | New deck from template — the example decks already exist |
| MED-04 | Image width, alignment and crop directives |

**Larger bets (M–L)**

| ID | Feature |
| :--- | :--- |
| DEL-03 | Incremental reveals (bullet builds) — the most-requested gap |
| AUT-09 | Inline diagnostics at the source line (COR-10 already produces the reasons) |
| THM-01 | Font themes — the smallest slice of the Beamer-style theme work |

---

## Deliberately out of scope

- **Phase D of the markdown plan** (incremental reparse, viewport-windowed highlighting). The
  current ceiling is ~6,800 lines at 120 FPS, which covers presentations and long-form decks.
  It is only justified if Skaldoria is to become a general editor for 20,000+ line documents —
  a product decision, not an engineering one.
- **Automatic CI triggers.** Unchanged until a budget or a public repository exists (PLT-01).

## Order of work

Phase 0 → Phase 1 → Phase 2 / Phase 3 in parallel → Phase 4. Correctness and documentation
first, so features are built on renderers and docs that tell the truth.
