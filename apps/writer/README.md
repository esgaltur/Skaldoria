# Skaldoria Writer

The standalone Markdown writing application. One switch shows the document as Visual, Source or
Preview, while sharing Markdown semantics with `:skaldoria-markdown` and UI foundations with
`:skaldoria-shared-ui`.

```text
./gradlew :skaldoria-writer:run
./gradlew :skaldoria-writer:desktopTest
```

## Modes

One switch, `Visual | Source | Preview`, and the document is on screen once in each. Visual and
Source are two renderings of the same editor, so switching keeps the text, caret and undo history.
Preview is the finished document, read-only: the only mode that draws Mermaid diagrams, formulas
and highlighted code. It keeps the editor's reading width, so the text doesn't move sideways.

There used to be two switches, `Edit | Split | Preview` and `Visual | Source`: six combinations,
and Split put the source beside a preview of it, which Visual mode already is.

**Source** colours the markdown without hiding any of it. The scan comes from
`MarkdownHighlightTokenizer`; only the mapping onto the active theme is Writer's own, which is what
keeps fenced code, blockquotes and list markers agreeing with the other Skaldoria editors.

**Visual** folds the syntax away. Markers reveal on the line holding the caret so they stay
editable — with headings as the exception: an ATX marker folds even on the caret's line and reveals
only while the caret is *inside* it. Revealing on "the caret is somewhere on this line" meant a
document opened in visual mode always showed `# ` on its title, because the caret starts at offset
0 and offset 0 is the H1.

The reveal window is strictly inside the marker, so clicking at the start of a heading does not
make the text jump sideways under the pointer; left-arrow from there steps in and reveals it.
Typing a new heading behaves the way live-preview editors do — the `# ` folds away as soon as the
line becomes a heading.

Visual mode cannot use the shared tokenizer: folding needs a non-identity `OffsetMapping`, which is
a different problem from colouring and stays local.

## Chrome

Two rows. The first is the document — outline toggle, open, save, filename with an unsaved dot —
plus the theme menu, the focus toggle and the mode switch. The second is the formatting buttons,
left-aligned so nothing moves as the window resizes. It disappears in Preview, which can't be
edited.

Focus mode hides both rows and the outline. It shows an escape chip, because the control that
turned it on is one of the things it hides.

See [the application requirements](./docs/REQUIREMENTS.md).
