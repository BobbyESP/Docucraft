<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Docucraft documentation

How each part of the app works and why it is built that way, as it is now. The project map and the
rules for working on the code are in [`AGENTS.md`](../AGENTS.md), and history is in git.

| Document | Covers | Read when |
|---|---|---|
| [architecture.md](architecture.md) | Modules and their boundaries, layers, ports, results instead of exceptions, MVI, DI | Adding a module, a port or a use case, or wiring something across modules |
| [design-system.md](design-system.md) | Theme, fonts, accent themes, tokens, the component selection matrix, adaptive layouts, insets, accessibility | Building or changing any screen, sheet, dialog or shared composable |
| [blur.md](blur.md) | Frosted surfaces, halos and focus blur, their tokens and API levels | Adding a surface over scrolling content, a floating button or menu, or anything out of focus |
| [motion.md](motion.md) | Navigation transitions, shared elements, the theme's motion, shared animation helpers | Adding a transition, a shared element or a hand-written duration |
| [navigation.md](navigation.md) | One back stack, scenes (overlays, list-detail), modal destinations, requests from outside the UI | Adding a destination, a sheet or a dialog, or a way into the app |
| [scanning.md](scanning.md) | The scanning contract, ML Kit, process death, saving and reviewing a scan, Recents, search, reading the text of pages | Touching the scanner, the save path, Recents, search or the background text reading |
| [database.md](database.md) | The catalogue's tables and rules, migrations, the bin, upkeep and reconciliation, decisions DB1 to DB11 | Changing a table, a query, a migration, the bin or the upkeep |
| [importing.md](importing.md) | Bringing PDFs of the device into the library, by picking files or searching a folder | Changing where documents come from or what an import does |
| [backup.md](backup.md) | The backup file and its format, restoring and settling differences, the automatic backup | Changing the format, what a restoration does or the automatic backup |
| [organization.md](organization.md) | Folders, tags and favorites, the palette, Home's sections, the destinations that organize the library | Adding a way to organize documents, a palette color or an icon |
| [pdf-engine.md](pdf-engine.md) | `:composepdf`: rendering, layout, gestures, extension points, reading position | Changing the engine or plugging something into it |
| [pdf-viewer.md](pdf-viewer.md) | The viewer feature: screen, settings, search, details, errors, the external viewer | Changing the viewer's screen, its bars, settings or the external viewer |
| [text-and-links.md](text-and-links.md) | Page content, text selection, search in a document, OCR readiness, safe links | Touching selection, page text, in-document search or links |
| [widgets.md](widgets.md) | Home-screen widgets, why not Glance, the scan and recent documents widgets | Touching a widget or its receiver |
| [performance.md](performance.md) | Rendering and cache bounds, previews, background work, UI cost, process death | Changing caches, rendering limits, background work or saved state |
| [analytics.md](analytics.md) | What is reported to Firebase, the event catalogue, debugging, adding an event | Logging an event or touching the Firebase setup |
| [testing.md](testing.md) | What is tested where, running tests, fixtures, checking by hand, the device checklist | Writing a test or verifying a release on a device |
| [comments.md](comments.md) | How comments and KDoc are written, and what they never contain | Writing or trimming a comment or a KDoc |
| [ci.md](ci.md) | The CI and release workflows, the gate job, the release secrets | Changing a workflow, a required check or the release secrets |

## Decisions referenced in the code

Comments in the code cite these by name. Each is explained where it lives.

| Name | Decision | Where |
|---|---|---|
| D1 | Below API 35, reading text degrades, with no second PDF library and no higher `minSdk` | [text-and-links.md](text-and-links.md#providers) |
| D2 | App-wide display defaults, plus per-document memory for the session. A1 counts a process death as the same session, and A2 makes fit to width the factory setting | [pdf-viewer.md](pdf-viewer.md#display-settings-d2) |
| D3 | A link shows its real destination before anything opens | [text-and-links.md](text-and-links.md#showing-d3) |
| D4 | Links open in a Custom Tab, then `ACTION_VIEW`, then a message | [text-and-links.md](text-and-links.md#opening-d4) |
| D5 | The external viewer has its own task and its own back stack | [pdf-viewer.md](pdf-viewer.md#the-external-viewer-d5) |
| DB1–DB11 | The catalogue's search engine, Recents, other apps' documents, folders, Home's sections, the bin, text recognition, backups, limits, reading position, language | [database.md](database.md#decisions) |
| E1–E6 | The engine's restoration, gesture consumption, claimable gestures, overlay scope, scroll-to-point and content padding | [pdf-engine.md](pdf-engine.md) |

## Status

The app has been through a stabilization, one subsystem at a time. What is still to be checked on a
device is gathered in the [device checklist](testing.md#device-verification-checklist).

| Subsystem | State |
|---|---|
| Scanning and the catalogue | Done. The process-death paths are still to be checked on a device. |
| Domain boundaries | Done. |
| Navigation | Done. |
| PDF viewer, text and links | Done. The whole viewer, TalkBack and links without Custom Tabs are still to be checked on a phone and a tablet. |
| Database | Done. An upgrade from version 4 with real documents, and recognition below API 35, are still to be checked on a phone. |
| Preferences and theme | Done. The theme changes in steps rather than by fading a picture of the screen ([design-system.md](design-system.md#theme-rules)). |
| Search and filtering | Pending. |
| Modules | Done. The app is a shell over feature, library and core modules ([architecture.md](architecture.md#modules)). |
| Analytics | Pending. What the code reports today is in [analytics.md](analytics.md). |

## How a subsystem is stabilized

The method used so far, for the next ones.

1. **Map.** Trace the flow file by file, from the user's gesture to its effect. Mark every layer
   boundary it crosses, and what type crosses it.
2. **Find the coupling.** Where do an SDK's types appear? Does the SDK dictate the *shape* of a
   contract? What does it do for us that would vanish if it were replaced?
3. **Diagnose.** Prioritize by what each problem blocks today, not by how ugly it is. Write down the
   bugs found on the way, because there always are some. The acid test is whether the critical step
   can be tested on the JVM.
4. **Design.** Name the one key decision, since the rest follows from it. Then add:
   - a port in the domain, with its own models;
   - sealed results;
   - room in the contract for what another implementation would need;
   - a swap point that is one line of DI.
5. **Migrate in small steps.**
   - Tests first, including a failing one for a bug found.
   - Delete dead code before refactoring.
   - Add the new thing unwired, then wire it.
   - Isolate the riskiest step in its own commit. Never fix a bug and move code in the same commit.
   - Verify each step on a device, and write down what was verified.
6. **Close.** Update `AGENTS.md` if a rule changed, and update the documentation here.

Each stabilization goes on its own branch (`refactor/<subsystem>`), merged through a pull request.

## Conventions

- **English, describing the current state.** When the code changes, the document changes with it.
  No dated snapshots, step-by-step plans, bug numbers or "used to" history.
- **The why goes briefly next to each decision**, in fluent prose without colon splices.
- **Code-level detail belongs in the KDoc.** These documents point to the class instead of
  repeating it, and comments follow [comments.md](comments.md).
- **A new document gets a row in the index above**, with when to read it, and a pointer from the
  rule group of [`AGENTS.md`](../AGENTS.md) it serves.
