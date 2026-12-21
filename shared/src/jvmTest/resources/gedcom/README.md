# GEDCOM fixtures

Test files for the GEDCOM reader. Every person and family in them is made up.

| File | What it covers |
|------|----------------|
| `three-generations.ged` | A clean GEDCOM 5.5.1 file, written by hand: three generations with a remarriage, an annulment, an engagement, a separation and a divorce, half-siblings, an adoption, notes (inline and as a record, with `CONT`/`CONC`) and every supported date form. Reads with no problems. |
| `names-utf8.ged`, `names-utf16.ged`, `names-windows1252.ged`, `names-ansel.ged` | The same accented names in four character sets (Windows-1252 has only the first four). |
| `messy.ged` | A broken file: Windows line endings, no `TRLR`, lines that are not GEDCOM, a level jump, duplicate and missing cross-references, a family with three spouses, a loop of descent, dates that are not understood, and more. |

`make_fixtures.py` generates every file except `three-generations.ged`. The UTF-16 and
Windows-1252 files use Python's own encoders. Python has no ANSEL encoder, so the ANSEL file
uses the small table in the script.
