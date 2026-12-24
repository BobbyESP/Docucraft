<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Performance, memory, battery and process death

Docucraft draws PDF pages, reads their text and keeps a library, all on devices that may have little
memory and a system that kills the process when it is in the background. Read this before touching
rendering, caches, background work, the theme or blur, or anything that must survive a process
death. Each subsystem's own document keeps the detail; this one gathers what bounds its cost.

## Memory

### Rendering

[pdf-engine.md](pdf-engine.md) explains how pages are planned and drawn. The limits it implies are:

| What | Bound | Why |
|---|---|---|
| Base bitmap of a page | 2048 px a side (`PlanComputer.MAX_BITMAP_PX`) at 1.5x oversampling (`PdfViewerDefaults.RenderQuality`) | One bitmap's memory has a ceiling however large the page is. A page the cap shrinks is tiled instead, so it stays sharp. |
| Tiles | 512 px (`PlanComputer.TILE_SIZE`), at zoom steps of √2 | Sharp detail costs only what is on screen, and bitmaps stay reusable while pinching. |
| Base pages planned | The visible pages plus `prefetchDistance` (2) on each side | A page never shows blank, and nothing farther is rendered. |
| `PageBitmapStore` | A quarter of the heap, at most 96 MB | Base bitmaps are the fallback the user always sees. |
| `TileStore` | A quarter of the heap, at most 128 MB | Tiles sharpen the base bitmaps drawn under them. |
| `BitmapPool` | 32 MB | Bitmaps are recycled with `Bitmap.reconfigure` instead of reallocated. |
| Work per worker pass | At most 4 tiles of one page (`RenderEngine.MAX_TILE_BATCH`) | Tiles of the same page share one page open. |

- **Rendering is planned, never requested.** Every plan replaces the work queue, so a fling renders
  only where it ends. Above 3500 px/s no tiles are planned and the base pages carry the frame
  (`PlanComputer.HIGH_SPEED_PX_PER_S`).
- **A renderer is never built with its constructor.** It is opened with `PdfRenderers.open` or
  `PdfRenderers.use`, which also take the one lock Android 7 needs, because it kills the process
  in native code when two documents draw at once ([pdf-engine.md](pdf-engine.md#android-7)). The
  engine opens each document twice because a `PdfRenderer` allows one open page at a time.
- **Night mode and scaling are applied when drawing**, not baked into bitmaps, so changing them
  re-renders nothing.

### Previews

- **A preview is drawn once per version of a document.** `CachedDocumentThumbnails` writes one WebP
  file (quality 65) per document and content version under `cacheDir/thumbnails`, from the first
  page at the page's own size. The system may empty the cache when space is short, and losing a
  preview costs only drawing it again.
- **One preview is drawn at a time** (a `Mutex`), because a list and a shelf ask for the same one at
  once. The file is written under a temporary name and renamed, so a file with its final name is
  always whole.
- **Previews are loaded through Coil.** The app's `ImageLoader` (`CoreModules.kt`) has a memory cache
  of 25% of the heap and a disk cache of 2% of the disk, and keys a preview by uuid and version, so
  each version is decoded once. `retainOnly` deletes the previews of documents that no longer exist.
- **The widget asks for a preview with a budget.** `RecentDocumentsWidgetRenderer` waits at most
  4 s for the previews and shows the placeholder for those not ready, because the system gives a
  receiver only a few seconds. It decodes at 30 x 40 dp without hardware bitmaps, since another
  process cannot receive one.

### Reading text and searching

- **Page content is read where the reader stops.** The viewer reports the visible pages after
  150 ms without movement (`VisiblePagesSettle`), reads those pages and one on each side, and drops
  the text and links of the rest. A newer request cancels an older one ([text-and-links.md](text-and-links.md)).
- **Search folds each page once.** Each page read for a search is folded to `FoldedText` and kept
  while the bar is open, so typing again reads nothing. Reading starts after 250 ms without typing
  (`SEARCH_SETTLE_MS`) and results are published every 16 pages (`PUBLISH_EVERY`).
- **Highlights are capped at 500 a page** (`SearchHighlights.MaxPerPage`), so a one-letter query on a
  dense page stays cheap. The active match is lit even past the cap.
- **The library's search takes at most 8 terms** (`Fts4Query.MAX_TERMS`), and the search screen waits
  150 ms after typing. Home and search process the library with `mapLatest` on the default
  dispatcher, so a newer snapshot cancels an older one.
- **Other apps' documents are bounded**: no more than 50 are kept as `LINKED`
  (`RegisterLinkedDocumentUseCase.MAX_LINKED_DOCUMENTS`).

## Battery and background work

- **Reading a document's text is WorkManager work.** `WorkManagerDocumentIndexQueue` enqueues one
  unique piece of work per document, named `index/<uuid>`, with `KEEP` so a document already waiting
  keeps its turn. It has no constraints and ends well whatever happened; a page is given up after 3
  attempts (`IndexDocumentTextUseCase.MAX_ATTEMPTS`). What is left is found again from the pages each
  time `App` starts (`ResumeTextIndexingUseCase`), which does not depend on what WorkManager
  remembers.
- **Text recognition is the user's choice, per document**, because it costs time and battery.
  Nothing recognizes a page of a document that has it off ([text-and-links.md](text-and-links.md)).
- **The upkeep runs once a day**, as unique periodic work (`library-maintenance`, `KEEP`) that requires
  the battery not to be low. It purges the bin and reconciles files and catalogue
  ([database.md](database.md)).
- **The automatic backup has a turn a day**, as unique periodic work that requires the battery not to be
  low. It writes only when it is due and something changed, streams from file to file, and keeps
  nothing larger than the catalogue in memory ([backup.md](backup.md#the-automatic-backup)).
- **WorkManager may be missing.** It starts on first use, not with the process, and a device whose
  system lacks a method it expects makes `WorkManagerGateway` return nothing. Indexing then runs in
  the app, one reading per document, and the upkeep and the automatic backup run at each start. They only do
  what is due.
- **No service runs in the background**, and a widget asks for no periodic update
  (`updatePeriodMillis="0"`). The app refreshes the widgets that show the library 750 ms after it
  changes, so a scan saved in three writes redraws them once ([widgets.md](widgets.md)).
- **The reading position is written after 1 s without movement**
  (`ReadingPositionSettle`), and once more when the viewer leaves.

## UI cost

- **The theme moves in 10 steps over 100 ms** (`ThemeTransitionState.Steps`, `DurationMillis`). Every
  scheme given to Material recomposes everything under it, so the steps are the cost.
- **Color schemes are built off the main thread and cached.** Only the first one is built in
  composition. `ColorSchemeCache` keeps 32 (light and dark of the current and previous colors, and the
  palette's), and `PrepareAccentThemes` builds the palette's accent schemes one at a time, 1 s after the
  last change ([architecture.md](architecture.md#theme)).
- **Geometry that moves is read in layout and draw, never in composition.** The blur halo writes its
  geometry from layout and reads it in the shader (`HaloGeometry`), and the viewer's overlays follow
  pan and zoom without recomposing ([pdf-engine.md](pdf-engine.md)).
- **Blur is limited by the device.** `Modifier.blurHalo` does nothing below Android 13
  (`DocucraftBlurDefaults.isHaloSupported`) and keeps the shadow; below Android 12 a frosted surface is
  nearly opaque ([architecture.md](architecture.md#blur)). No setting disables it.
- **Bars answer to a scroll that is going somewhere.** `ScrollHeadingTracker` gives a heading only after
  56 dp of travel the same way (`ScrollHeadingThreshold`, shared by the viewer and the lists), so a
  settling finger or the correction after a fling moves nothing.

## Process death

The system may kill the process while Docucraft is in the background. The back stack survives
(`rememberNavBackStack`, which saves keys by class name; `NavKeySerializationTest` guards it against R8),
and each destination gets its own `SavedStateHandle` and `rememberSaveable` state.

- **Keys carry uuids at most**, never a feature's types or lists, so the saved state stays small.
  The system caps what one process saves at 1 MB per Binder transaction, and a list in a key would
  count against it.
- **A ViewModel keeps only what cannot be recomputed.** The catalogue is on disk, so a restored screen
  observes it again; what it saves is where the user was.
- **What is typed lives in `rememberSaveable`**, not in the ViewModel ([organization.md](organization.md)).
- **A scan outlives the process.** The scanner runs in Play Services' process, so the flag and the
  result both survive ([scanning.md](scanning.md#not-yet-verified-on-a-device) lists what has not been
  checked on a device).

### Recovery

| Feature | Survives process death | Behavior on restore |
|---|---|---|
| Scanning | `scan_in_flight`, `scan_folder` and `scan_to_review` (`ScanViewModel`) | Rejoins the scan through `DocumentScanner.resumePendingScan()`, which returns `null` if nothing was owed. A saved scan opens its review. |
| Scanner launch | `pending_activity_result_launch` (`MainActivity`), beside the result registry's request | The result is re-delivered, and a stale flag cannot leave the spinner on. |
| Search | The query (`query` in `DocumentSearchViewModel`) | Searches again. |
| Viewer display | `viewer_fit_mode` and `viewer_night_mode` (A1 of D2) | Restores the chosen setting, even one inherited from the session. |
| Viewer position and zoom | `PdfViewerState`'s saver (the anchor and the zoom, E1) | Applied once the document is laid out. The position along the other axis is not restored. |
| Viewer search and bars | `ViewerSearchState` (open, text) and `ViewerChromeState` (visible) | The same query searches again from the reader's page. |
| Edit and review forms | Title and description (`rememberSaveable`) | What was typed stays, also when a sheet becomes a dialog. |
| Folder and tag forms | Name, color and icon keys; the text typed in the tags sheet | Same. |
| Documents selected in a list | Nothing (`DocumentSelection`) | The list opens with none selected, and a sheet that was acting on them closes. |
| Choosing a folder | `browsing_folder` (`MoveToFolderViewModel`) | Returns to the folder being browsed. |
| Selection, links, found matches | Nothing | Read again from the document. |
| Reading position of a document | In the catalogue, not in saved state | Written 1 s after movement, so it is also there at the next launch. |

- **A review is only an edit of a saved document**, so a process that dies during it loses nothing the
  user had not typed ([scanning.md](scanning.md#reviewing-a-scan)).
- **Nothing resumes a write on its own.** A document is saved before the review, and the bin and the
  upkeep only act on what the catalogue says.
