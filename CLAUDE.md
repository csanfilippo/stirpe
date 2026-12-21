# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Purpose

Stirpe edits and renders family trees stored as GEDCOM files; GEDCOM is its only file format. Use GEDCOM's own vocabulary for domain names (individual, family, spouse, child, event, cross-reference / xref) rather than ad-hoc synonyms.

Supported format: GEDCOM 5.5 at minimum; later versions may be added.

## Design boundaries

Three separate concerns, with dependencies pointing inward to the domain model:

1. **GEDCOM parsing** — an anti-corruption layer at the edge. Owns everything format-specific: lines, levels, tags, `@xref@` pointers, version differences. Its output is the domain model; nothing GEDCOM-shaped leaks past it.
2. **Family-tree domain model** — individuals, families and their relationships, independent of any file format or version.
3. **Layout and rendering** — depends only on the domain model, never on parser types. Test it with model instances built directly, not GEDCOM text.

Supporting a new GEDCOM version must be a parser change only, never a domain-model change.

## Project state

Kotlin Multiplatform + Compose Multiplatform app targeting **Desktop (JVM) only**.

The MVP scope, milestones and open questions are in `docs/MVP.md`. Milestone status is tracked there, not in this file: update its Status column when a milestone lands.

## Commands

- Run desktop app: `./gradlew :desktopApp:run`
- Run it on a file: `./gradlew :desktopApp:run --args="/path/to/tree.ged"`
- Run with Compose hot reload: `./gradlew :desktopApp:hotRun --auto`
- All tests (`commonTest` + `jvmTest`): `./gradlew :shared:jvmTest`
- Single test class/method: `./gradlew :shared:jvmTest --tests "it.csanfilippo.stirpe.SomeTest.someMethod"`
- Screenshots from the UI tests (`ui/AppTest`), to look at by eye: set `STIRPE_SCREENSHOT_DIR` to a folder before running them
- Full verification: `./gradlew check`
- Native installer for current OS (dmg/msi/deb): `./gradlew :desktopApp:packageDistributionForCurrentOS`

No linter or formatter is configured; `kotlin.code.style=official` is the only style setting.

CI (`.github/workflows/ci.yml`) runs `./gradlew check` on Linux and Windows for every push and pull request.

## Architecture

Two Gradle modules, versions centralized in `gradle/libs.versions.toml`:

- `:shared` — KMP module (only `jvm()` target). All app logic and Compose UI live here.
  - `commonMain`: platform-agnostic code and UI. Platform differences are expressed with `expect`/`actual`.
  - `jvmMain`: JVM `actual` implementations.
  - `commonTest` uses `kotlin.test`; since JVM is the only target, it runs through `jvmTest`.
  - Compose resources go in `src/commonMain/composeResources/` and are accessed via the generated `stirpe.shared.generated.resources.Res` accessor.
  - Packages follow the design boundaries: `model` is the family-tree domain model; `gedcom` is the GEDCOM layer, whose only public API is `GedcomReader` and its `LoadReport`; `layout` turns a `FamilyTree` into a `ChartLayout` (cards, lines and labels in abstract units, no Compose), which the screen draws and the PDF export will draw; `ui` is the Compose UI, with its state in `StirpeState`. `jvmMain` adds `platform` (the native file dialog, and the window's sizes for the screen).
  - Layout tests build trees in code (`TreeSketches`, and `randomTree` for large or random ones) and check every layout with `invariantProblems`; add a sketch for each new hard case.
  - GEDCOM fixture files for reader tests are in `src/jvmTest/resources/gedcom/` (see its README; `make_fixtures.py` regenerates all but `three-generations.ged`). Reader unit tests in `commonTest` use inline GEDCOM text.
- `:desktopApp` — plain Kotlin/JVM module; only the `main()` entry point (`it.csanfilippo.stirpe.MainKt`) that opens a window hosting `App()` from `:shared`. Keep it a thin shell.

Base package: `it.csanfilippo.stirpe`.

## Build environment

- Gradle daemon runs on Azul JDK 21, auto-provisioned via foojay (`gradle/gradle-daemon-jvm.properties`).
- Configuration cache and build cache are enabled (`gradle.properties`); build logic must stay configuration-cache compatible.
