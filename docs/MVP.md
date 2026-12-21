# Stirpe — MVP scope

## Goal

A Windows desktop app (it also runs on macOS and Linux) where a user can start a family tree from
scratch or open a GEDCOM file, see every individual and family in one chart they can move around in,
edit individuals and families, save the result as GEDCOM and export the chart to PDF.

**Scope decision.** Stirpe was defined as a *viewer* of GEDCOM files. This MVP makes it an
*editor* as well. GEDCOM stays the only file format: Stirpe has no private format of its own. As a
result, the GEDCOM layer needs a writer as well as a reader, and the Purpose section of `CLAUDE.md`
should be changed from "renders" to "edits and renders".

Priorities: **Must** = no release without it. **Should** = in the MVP unless it slips; it can ship
in a 1.x release.

## Features

### A. Files and GEDCOM

| ID | Feature | Priority | Notes |
|----|---------|----------|-------|
| A1 | New, empty tree | Must | |
| A2 | Open a `.ged` file (GEDCOM 5.5 / 5.5.1) | Must | After loading, a report shows how many individuals and families were loaded, and which lines or tags were skipped. |
| A3 | Save / Save As in GEDCOM 5.5.1, UTF-8 | Must | Writes `HEAD`, `SUBM` and `TRLR`. Writes to a temp file and renames it over the original, so a crash during a save can't corrupt the user's file. |
| A4 | Prompt for unsaved changes on close, New or Open | Must | The window title shows the file name and a "modified" marker. |
| A5 | Tolerant parsing | Must | A malformed line, an unknown tag or a dangling pointer (e.g. `FAMS @F9@` with no `@F9@`) goes into the load report instead of stopping the load. |
| A6 | Make data loss visible | Must | If the file held data Stirpe does not model (sources, media, other events), Save says what will be dropped. See Q1. |
| A7 | More character sets on read: ASCII, ANSI (CP1252), ANSEL | Should | Older genealogy programs export ANSEL. Stirpe always writes UTF-8. |
| A8 | Recent files list | Should | |

### B. Individuals

| ID | Feature | Priority | Notes |
|----|---------|----------|-------|
| B1 | Given name(s) and surname | Must | GEDCOM `NAME Giovanni /Rossi/` plus `GIVN` / `SURN`. |
| B2 | Sex: male, female, unknown | Must | `SEX M/F/U`. Used for drawing only. Nothing assumes that two spouses have different sexes. |
| B3 | Birth date and place; death date and place | Must | Includes "deceased, date unknown" (`DEAT Y`). An individual with a death event counts as deceased. |
| B4 | Genealogical dates, not calendar dates | Must | Exact (`12 MAR 1901`), month and year, year only, about (`ABT`), before/after (`BEF`/`AFT`), between (`BET … AND …`). Free-text date phrases are kept verbatim. Entered as a qualifier plus day/month/year fields, where day and month can be left empty. |
| B5 | Free-text note on an individual | Should | `NOTE` |

### C. Families and relationships

| ID | Feature | Priority | Notes |
|----|---------|----------|-------|
| C1 | A family has up to two spouses and an ordered list of children | Must | GEDCOM `FAM` with `HUSB` / `WIFE` / `CHIL`. The domain model uses two spouses with no gender roles. The writer maps them to `HUSB` / `WIFE` (see Q4). |
| C2 | Marriage and divorce events with date and place | Must | `MARR`, `DIV` |
| C3 | Status of each couple, visible on the chart | Must | Married, divorced, or partners (a family with no marriage event). Divorced couples get a different connector style and a label such as "div. 1975". |
| C4 | More than one family per individual | Must | Remarriage, and children by different partners (half-siblings). Families are ordered by marriage date. |
| C5 | Single-parent families (one spouse unknown) | Must | |
| C6 | Engagement, annulment and separation events | Should | `ENGA`, `ANUL`. GEDCOM 5.5 has no separation tag, so separation is written as `EVEN` with `TYPE Separation`. |
| C7 | How a child belongs to a family: birth, adopted, foster | Should | `FAMC … PEDI`. Drawn with a dashed child line. |

Siblings are not stored as their own relation: individuals are siblings because they are children of
the same family.

### D. Tree view

| ID | Feature | Priority | Notes |
|----|---------|----------|-------|
| D1 | Generational layout of the whole file | Must | One row per generation, spouses side by side, children centred under their parents' family connector. Separate sub-trees are placed side by side. |
| D2 | Card for each individual | Must | Full name, life span (`1901 – 1975`, `b. 1950`, `1890 – ?`), sex shown by colour or border, a deceased marker. |
| D3 | Pan, zoom and fit to window | Must | Drag or scroll to pan. Ctrl+wheel or +/- to zoom. |
| D4 | Selection and details panel | Must | Click a card to select it; a side panel shows its details. Double-click to edit. |
| D5 | Find by name | Must | Centres the view on the match and highlights it. |
| D6 | Hard cases are drawn correctly, even if not beautifully | Must | Multiple marriages, half-siblings, and pedigree collapse (e.g. cousins who marry). Each individual is drawn once; lines may cross. |
| D7 | Focus view: the selected individual's ancestors and descendants, N generations each way | Should | Needed once a tree has more than a few hundred individuals. Also what F1 exports when it is active. |
| D8 | Highlight the selected individual's direct line | Should | |
| D9 | A stable layout after edits | Should | Adding a child does not rearrange unrelated branches. |

### E. Editing

| ID | Feature | Priority | Notes |
|----|---------|----------|-------|
| E1 | Add a relative from the selected individual | Must | Add father, mother, spouse or partner, child (asks which family when there are several), or sibling. Each one creates the individual and the family links in one step. |
| E2 | Edit an individual (all of B) and a family (spouses, events, order of children) | Must | |
| E3 | Link existing individuals | Must | Make X the spouse of Y, or add an existing Z as a child, from a searchable picker. Needed to join two branches. |
| E4 | Delete an individual, or remove a link without deleting anyone | Must | Asks for confirmation. A deleted individual is removed from its families, and families left empty are removed. |
| E5 | Undo / redo for every edit | Must | Ctrl+Z / Ctrl+Y |
| E6 | Block cycles | Must | An individual cannot become their own ancestor. A cycle would also break the layout. |
| E7 | Plausibility warnings, never blocking | Should | Death before birth; marriage before birth; child born when a parent was under 12, or after the mother's death, or more than 9 months after the father's death. |
| E8 | Keyboard shortcuts | Should | Ctrl+N / O / S / F, Del |

### F. PDF export

| ID | Feature | Priority | Notes |
|----|---------|----------|-------|
| F1 | Export the chart to vector PDF | Must | The whole tree, or the focus view when it is active. Looks the same as on screen. Text can be selected and searched, and stays sharp at any zoom. |
| F2 | Page setup | Must | A4, A3 or Letter, portrait or landscape, or "one page sized to the chart" for print shops and plotters. |
| F3 | Embedded Unicode fonts | Must | Accented names (à, è, ñ, ł …) come out right on any machine. |
| F4 | Tile a large chart over several pages | Should | With overlap and alignment marks, for A4 printers. |
| F5 | Title, export date and legend | Should | |

### G. Desktop app and Windows delivery

| ID | Feature | Priority | Notes |
|----|---------|----------|-------|
| G1 | Windows 10/11 x64 MSI installer with a bundled JVM | Must | No separate Java install needed. Built with the existing `packageDistributionForCurrentOS` task on a Windows CI runner, because jpackage can't build an MSI on Linux or macOS. |
| G2 | Native file dialogs and a standard menu bar (File, Edit, View, Help) | Must | The window remembers its size and position. |
| G3 | App icon, and version in an About dialog | Should | |
| G4 | `.ged` file association ("Open with Stirpe") | Should | |

The `.dmg` and `.deb` targets are already configured, so macOS and Linux builds come at no extra
cost; they are not tested for the MVP.

### H. Quality

| ID | Feature | Priority | Notes |
|----|---------|----------|-------|
| H1 | Tests for each layer | Must | GEDCOM read and write fixtures, including round trips. Domain invariants. Layout tests use model instances built in code, never GEDCOM text (as `CLAUDE.md` requires). |
| H2 | CI runs `./gradlew check` on Linux and Windows | Must | GitHub Actions |
| H3 | Performance target | Must | Open and lay out a 2,000-individual file in under 2 s; pan and zoom smoothly on it. |

## Not in the MVP

- GEDCOM 7.0. Per the design boundaries, adding it is a parser-only change.
- Sources and citations, media and photos, notes on events.
- Other events: baptism, burial, occupation, residence …
- Other chart types (fan chart, pedigree only, descendants only) and text reports.
- PNG or SVG export, printing directly from the app.
- Merging duplicate individuals, comparing two files.
- Hiding the details of living individuals in exports.
- Autosave and crash recovery.
- Sync and collaboration.

## How it fits the existing design

```
shared/commonMain/kotlin/it/csanfilippo/stirpe/
  model/    Individual, Family, Event, GenealogicalDate, FamilyTree (immutable: each edit returns a new tree, so undo/redo keeps earlier trees)
  gedcom/   GedcomReader, GedcomWriter. Produce and consume only model types.
  layout/   FamilyTree -> ChartLayout: positioned cards and connectors, in abstract units. No Compose.
  ui/       Compose: the chart canvas (draws a ChartLayout), panels, forms, ViewModels
shared/jvmMain/kotlin/it/csanfilippo/stirpe/
  export/pdf/   ChartLayout -> PDF (Apache PDFBox)
  platform/     file dialogs, preferences
desktopApp/     main() only
```

The key point: the layout produces a `ChartLayout` that knows nothing about how it is drawn. Both
the Compose canvas and the PDF exporter draw from it. That is what makes the PDF match the screen and
stay vector, and it keeps the PDF code away from Compose and GEDCOM.

For the PDF library, Apache PDFBox 3 is the recommendation: Apache-2.0 licence, pure JVM, embeds and
subsets fonts.

## Milestones

| # | Milestone | Delivers | Status |
|---|-----------|----------|--------|
| M0 | Remove the template scaffolding (`Greeting`, `Platform`, the button demo, the `example()` tests); CI on Linux and Windows | H2 | Done |
| M1 | Domain model and genealogical dates, with tests | B, C (model side), E6 | Done |
| M2 | GEDCOM 5.5 / 5.5.1 reader with load report; a set of fixture files | A2 (reading), A5, A7 | Done |
| M3 | Open a GEDCOM file and show its load report; layout and a read-only chart: pan, zoom, select, find | A2 (opening), D. **First usable build**: Stirpe's original viewer purpose is met here. | Done. D1–D7; D8 and D9 deferred. Double-click to edit (D4) comes with M4. |
| M4 | Editing and saving: forms, add relative, link, delete, undo/redo, GEDCOM writer | A1, A3, A4, A6, E | Not started |
| M5 | PDF export | F | Not started |
| M6 | Windows MSI, menus, icon, polish. **MVP release** | G | Not started |

**Main risk: the layout** (D1, D6). It is the hardest part of the app. Tackle it early in M3,
against a set of hard fixture trees: remarriage, half-siblings, cousin marriage, 10+ generations. If
a custom layered layout proves too costly, the fallback is the layered algorithm of the Eclipse
Layout Kernel (ELK).

*Outcome (M3).* The custom layered layout held up; ELK was not needed. Each tree in the hard-case
set, and random trees of up to 2,000 individuals with cousin marriages, remarriages and loops, passes
the same checks: one card each, no overlaps, children below their parents, every line ending on its
card, no line through a card, no two families' lines along each other, and each marriage label clear
of everything but its own couple's lines. Rows with many overlapping lines between them are further
apart, so that each line has a depth of its own. The one exception left is a line between spouses
in different rows, which may cross the cards and, rarely (0.5% of labels in the random trees), the
labels between them. A 2,000-individual file is read and laid out in about 0.1 s, and a frame of its
chart is drawn in about 10 ms without a GPU; zoomed into a crowded part, card text is measured over a
few frames rather than all in one. A whole file that large draws correctly but is hard to read,
because many families marry across lines; the focus view (D7) is the answer there, so it shipped
with M3.

## Open questions

- **Q1. Data Stirpe does not model, on a round trip.** (a) Warn and drop it on save: simplest, keeps
  the domain model clean. Recommended for the MVP. (b) Keep the unknown GEDCOM structures verbatim
  inside the GEDCOM layer and write them back unchanged: lossless, but real work.
- **Q2. UI language.** English only, Italian only, or both from the start? Compose resources support
  both; the cost is translating the strings.
- **Q3. Main use case.** Building trees from scratch (editing comes first) or importing from other
  genealogy software (GEDCOM compatibility comes first)? The answer changes the priority of A6, A7
  and Q1.
- **Q4. Same-sex couples in GEDCOM 5.5.** `HUSB` and `WIFE` are gendered tags. The proposed
  convention is to write them in the order the spouses are stored, and to read them back the same
  way.
