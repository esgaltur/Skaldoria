---
name: cv-markdown-syntax
description: >-
  Provides the explicit Markdown syntax rules and structure required to author or modify a Skaldoria CV document correctly. Activate this skill when asked to write, format, or edit a CV/resume.
---

# Skaldoria CV Markdown Syntax Guide

A Skaldoria CV is plain Markdown in which **the heading level decides what each part is**. The
parser never guesses from what text looks like: a line is a contact, an entry or a role only
because of how it is written. Follow these rules exactly and the preview, the PDF and every
applicant tracking system (ATS) read the same document.

## At a glance

| Write | It becomes |
| :--- | :--- |
| `---` block at the very top | Settings (template, theme, font, paper, headline) |
| `# Name` | The candidate. Exactly one. |
| Lines right under the name | Contacts |
| `## Section` | A section: Experience, Education, Skills… |
| `### Entry` | One job, degree, certificate or project |
| `#### Role` | A role inside an entry, such as a promotion at the same employer |
| `- item` / `1. item` | Bulleted or numbered points |
| Plain lines | Paragraphs |

## 1. Settings (front matter)

Optional. If present, it must be the first thing in the file.

```yaml
---
template: professional-ats
theme: modern-blue
font: roboto
paper: a4
headline: Operations Analyst · Process Improvement
---
```

| Key | Accepted values | Default |
| :--- | :--- | :--- |
| `template` | `professional-ats` (business, operations and service roles), `software-engineer-ats` (compact technical CVs) | `professional-ats` |
| `theme` | `ats-classic`, `modern-blue`, `graphite`, `forest`, `warm-minimal` | `ats-classic` |
| `font` | `roboto`, `inter`, `noto-sans`, `arial`, `calibri`, `georgia`, `cambria`, `system-sans`, `system-serif` | `roboto` |
| `paper` | `a4`, `letter` | `a4` |
| `headline` | Free text, shown under the name | none |

- **Only these five keys are read.** Any other key is ignored.
- **An unrecognised value silently falls back to the default**, with no warning, so copy the
  identifiers exactly.
- **Use `roboto` for a layout that is identical on every machine.** It ships with the app. The
  other fonts are used only when installed; otherwise the preview and the PDF both fall back to
  Roboto and say so.

## 2. The candidate

Exactly **one** level-one heading: the candidate's name. It also becomes the PDF's title and
author. A missing or second `#` heading is reported.

```markdown
# Alex Morgan
```

## 3. Contacts

Put contacts directly under the name, one per line or as a bulleted list. They are recognised by
**explicit syntax only**, and become live links in the PDF:

| Contact | Write it as |
| :--- | :--- |
| Email | `alex.morgan@example.com` or `[Email](mailto:alex.morgan@example.com)` |
| Phone | `[+1 (555) 123-4567](tel:+15551234567)`, always as a `tel:` link |
| Website or profile | `https://example.com` or `[LinkedIn](https://linkedin.com/in/example)` |
| Location | `Location: San Francisco, CA` or `Based in: San Francisco, CA` |

```markdown
# Alex Morgan

alex.morgan@example.com · [+1 (555) 123-4567](tel:+15551234567)
Location: San Francisco, CA
```

- **A bare phone number or place name is not a contact.** It stays an ordinary line: the parser
  cannot tell `+1 (555) 123-4567` from `2019 - 2021`, or `San Francisco, CA` from `Kotlin, Java`,
  without guessing.
- **A line holding only contacts moves into the header strip.** A line with other words as well,
  such as `Email: alex.morgan@example.com`, counts as a contact *and* stays as text, so it
  appears twice. Use the forms in the table.

## 4. Sections

Each section is a level-two heading. These names are recognised (any letter case):

| Section | Accepted names |
| :--- | :--- |
| Profile | `Profile`, `Summary`, `About` |
| Experience | `Experience`, `Work Experience`, `Employment` |
| Education | `Education` |
| Skills | `Skills`, `Technical Skills` |
| Projects | `Projects` |
| Certifications | `Certifications`, `Certificates` |
| Publications | `Publications` |
| Languages | `Languages` |
| Volunteering | `Volunteering`, `Volunteer Experience` |

Any other name, such as `Training & Courses`, is kept and laid out the same way. For ATS
parsing, prefer the standard names: many systems look for `Skills` and `Experience` exactly.

## 5. Entries

Each job, degree, certificate or project is a level-three heading inside a section. An entry
before the first section is reported.

With the `professional-ats` template, write **`### Role — Organisation | dates`**:

```markdown
### Operations Analyst — Northwind | 2023–Present
```

- **How it's laid out:** the role is set prominently, and `Northwind | 2023–Present` goes on a
  quieter line below.
- **How it's split:** at the **last** ` — ` (space, em dash, space) and the **first** ` | `.
- **Dashes inside titles are safe:** a title that itself contains a dash, such as
  `Customer Service Representative — Retail Account — Northwind | 2014–2015`, keeps everything
  before the last ` — ` as the role.

- **Either separator can be left out:** `### Northwind | 2016–Present` sets `Northwind` as the
  title with the dates below it, and a heading with neither separator is printed as written.
- **Only `professional-ats` splits headings.** `software-engineer-ats` always prints the heading
  as written.

## 6. Roles within an entry

To show progression at one employer, make the employer the entry and give each role a
**level-four heading**, newest first:

```markdown
### Northwind | 2016–Present

#### Operations Analyst | 2023–Present

- Mapped the order-to-delivery process and removed two redundant approvals.

#### Team Lead | 2019–2023

- Coached a team of twelve support specialists.
```

Several roles can also share one description. Put the roles first and the shared points after the
last one:

```markdown
### Online English Teacher (Part-Time)

#### Example Academy | 2024–Present

#### Sample Learning Co. | 2019–2021

- Taught one-to-one lessons tailored to each learner's level.
```

- **A role is never left alone at the bottom of a page.** It moves to the next page with its
  first point.
- **Use `####`, never a `**bold**` paragraph.** A bold paragraph looks the same, but the layout
  cannot know it is a heading, so it can be stranded at a page break.
- **`####` only means something inside an entry.** Anywhere else it is reported, and so is any
  `#####` or deeper heading.

## 7. Content

Under a section or an entry you can write:
- **Bulleted** (`-`) and **numbered** (`1.`) lists. Each item is one point; long items wrap.
- **Paragraphs.** A plain line of text.
- **Inline formatting:** `**bold**`, `*italic*` and `[links](https://example.com)`. A bold label
  at the start of a line is a clean way to group skills:

  ```markdown
  - **Tools:** Excel, Power BI, Salesforce, SharePoint
  ```
- **A divider:** `---` on its own line.

**Not supported in a CV:** code blocks (` ``` ` fences), images and HTML. A code fence is
reported. An HTML comment such as `<!-- pagebreak -->` is printed literally, because it is not a
directive.

## 8. Pagination

There are **no manual page breaks.** Pages are computed from the content at the chosen paper
size, font and template, so the same file produces the same pages everywhere. The layout:
- keeps every heading with what follows it: a section with its first entry, an entry with its
  first point, a role with its first point;
- splits a group of points across pages only when at least two land on each side; otherwise it
  moves the group to the next page.

To change where a page breaks, change the content: shorten or merge points, or remove one.

## 9. ATS checklist

- Use the standard section names, especially **Skills** and **Experience**.
- Keep skills as plain comma-separated text, not images, tables or icons.
- Start each achievement with a verb in the past tense (present tense for the current role).
- Put degrees in the heading:
  `### Bachelor of Science in Business Administration — Example University | 2011–2015`.
- Write contacts in the explicit forms above, so they become links and land in the header.

## Example

```markdown
---
template: professional-ats
theme: modern-blue
font: roboto
paper: a4
headline: Operations Analyst · Process Improvement
---

# Alex Morgan

alex.morgan@example.com · [+1 (555) 123-4567](tel:+15551234567)
Location: San Francisco, CA

## Summary

Operations analyst with eight years of experience improving service processes.

## Experience

### Northwind | 2016–Present

#### Operations Analyst | 2023–Present

- Mapped the order-to-delivery process and removed two redundant approvals.
- Built a weekly service dashboard used by four regional managers.

#### Team Lead | 2019–2023

- Coached a team of twelve support specialists.

### Customer Support Specialist — Contoso | 2015–2016

- Resolved billing and account requests by phone, email and chat.

## Education

### Bachelor of Science in Business Administration — Example University | 2011–2015

## Skills

- **Process:** Process Mapping (BPMN), Root Cause Analysis, Lean
- **Tools:** Excel, Power BI, Salesforce, SharePoint
```
