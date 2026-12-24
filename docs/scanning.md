<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Scanning and the catalogue

How a scan becomes a document the app owns, and how the catalogue lists, finds and reads it. Read
this before touching the scanner, the save path, Recents, search or the background reading of text.
The tables and rules underneath are in [database.md](database.md).

## The scanner

`DocumentScanner` (`:scanner:api`) is `scan(request): ScanOutcome` plus `resumePendingScan()`. An
outcome is `Completed(draft)`, `Cancelled` or `Failed(error)`.

- **A scan is one suspending call.** ML Kit launches through an `IntentSender` and answers through
  an activity result, and the contract hides those two halves.
- **Cancelling is a result, not an error**, so it is never shown as a failure.
- **The contract has room for another engine.** `ScanArtifact.Pages` serves engines that return
  images, and `ScannerCapabilities.requiresCameraPermission` serves an in-app CameraX engine.
- **Locations are `ContentRef`**, a URI as a string, so `android.net.Uri` stays out of every domain.
- **`MlKitDocumentScanner` is the only class that knows ML Kit** (`:scanner:mlkit`). It builds the
  options from the `ScanRequest`, launches through an `ActivityResultHost` and maps the result with
  `ScanResultMapper`, a pure decision table tested on the JVM. The engine is swapped at the
  `DocumentScanner` binding in `DocumentScannerModule.kt` (`:app`).
- **Only an activity can register for results**, so `MainActivity` lends its launcher to the
  process-scoped `ActivityResultHostImpl`. A caller that arrives while none is attached (a rotation)
  suspends until one is.

### Surviving process death

The scanner runs in Play Services' process, so the system may kill Docucraft mid-scan.

- **The result is not lost.** `registerForActivityResult` re-delivers it to the recreated activity,
  and `ActivityResultHostImpl` buffers one that arrives with nobody waiting.
- **Someone comes back for it.** `ScanViewModel` (`:feature:scan`) records `scan_in_flight` in its
  `SavedStateHandle` and, on restore, calls `resumePendingScan()`. It belongs to the shell
  (`rememberScanLauncher`) and not to a screen, because only the destinations in front are composed
  when the process returns, and any of them may be.
- **A stale flag cannot hang the spinner.** The process may have died before anything launched, so
  "a launch is pending" travels in the activity's saved state beside the registry's pending request,
  and both survive or neither does. With nothing pending, `resumePendingScan()` returns `null` at
  once, and `restorePendingLaunch` never overwrites a result already received.

### Entry points

- **A screen** is handed a `ScanLauncher` (`:library:ui`), which says whether a scan is going and
  starts one. It ends in `ScanViewModel.startScan()`, which guards against re-entry and suspends in
  `viewModelScope` until the outcome arrives. The launcher reads that state and never holds a copy,
  because a destination keeps the one it was built with ([navigation.md](navigation.md#the-model)).
- **A folder** starts it with its own uuid, and the scan is saved in it. The uuid is kept beside
  `scan_in_flight` (`scan_folder`), so it holds if the process dies behind the scanner. A folder
  deleted meanwhile leaves the document without one (`DocumentDao.insertManagedIn`).
- **The widget** sends `ACTION_SCAN_DOCUMENT` to `MainActivity`, which puts a standing request on
  `ScanRequestBus`. Two parts act on it, so each takes its own half (`take`, `takeCatalogueWanted`).
  `ScanRequestNavigation` brings Home to the front, and `ScanViewModel` scans. With one shared flag
  the first to look would take the request from the other, and the scan could run with another
  screen in front.

## Saving a scan

`SaveScanDraftUseCase` fixes the order, and the order is the rule: **the file first, the catalogue
after**, so a document is never listed before it can be opened. The write to the catalogue is not
cancelled half way, because Room lets go of a cancelled caller after writing and the file would be
removed from under a document that is there.

1. **Store the file.** `DocumentStorage` copies the scanner's short-lived file to
   `documents/<uuid>.pdf` under a temporary name renamed at the end, so a file with its final name
   is whole. An empty file is refused, and the copy yields size, SHA-256 and page count.
2. **Catalogue it.** `DocumentsRepository.addScan` writes the document, its activity and one page
   row per page in a single transaction.
3. **If cataloguing fails, remove the file.** The save reports its own failure.

- **The file is named after the document's uuid**, given before the file is written. A scan-based
  name could collide within a second, and renaming a document would mean moving its file. Older
  documents stay in `scans/pdf/`, and the catalogue says where each is.
- **The page count is the scanner's, else the one counted in the file.** A file with neither is not
  catalogued.
- **A preview is a cache, not part of the document** (`DocumentThumbnails`). It can be redrawn at any
  time, so it is requested through a `DocumentThumbnail` (the document and the version of its content)
  and a missing one is a placeholder, never an error.

## Reviewing a scan

As the scanner closes, the scan is shown to be named and organized (`ScanReviewScreen`,
`:feature:scan`): a card with its first page and name, title and description fields, and a grouped
list with its folder, tags and whether its text is recognized.

- **The scan is saved first and reviewed after.** The review edits a document already in the library
  through the operations its actions use (`UpdateDocumentFieldsUseCase`, the folder picker, the tags
  sheet, `SetDocumentTextRecognitionUseCase`), so nothing waits in memory. A process death during the
  review, *Skip* and turning the review off (`UserPreferences.reviewNewScans`) all leave the
  document saved as it came.
- **It is a destination**, `ReviewScan(documentUuid)`, rising over the screen that asked for the scan
  with `RisingMotion`
  ([navigation.md](navigation.md#the-model)) because it interrupts rather than follows.
- **The uuid is state, not an effect.** `ScanViewModel` keeps it in its state and `SavedStateHandle`
  (`toReview`) and the shell opens the review. The scan is saved while the scanner still covers the
  app, and after a process death nobody is there to take an effect.
- **It reuses the rest of the app.** Home's app bar, section headers and grouped list,
  `DocumentHeroCard` (`:library:ui`, shared with the viewer's details), and the fields that edit a
  document later (`EditDocumentDetailsContent`), so a title that fits here fits there. Folder and
  tags open the document actions' overlays over the review.
- **Suggestions will show here.** `DocumentSuggester` (`domain/suggestions`) proposes a title,
  description, folder and tags from a document's text. No build binds one, so
  `SuggestDocumentDetailsUseCase` takes it as nullable and the review does not mention suggestions.
  The use case waits for the document's pages (`PagesRepository.observeTextStatus`). With
  recognition off the answer is `SuggestionOutcome.TextRecognitionOff` and the suggester is not
  asked. A proposal is never applied by itself, and each part is taken with a tap.

## The catalogue

- **A scan is a `documents` row** with custody `MANAGED` and origin `SCAN`, a `document_activity` row
  and one `pages` row per page ([database.md](database.md)). `DocumentLocations` builds a
  `FileProvider` URI from the stored relative path on request.
- **Home's list** filters and then sorts what `ObserveLibraryUseCase` gives
  ([organization.md](organization.md#home)), and deleting sends a document to the bin
  ([database.md](database.md#the-life-of-a-document)).
- **Export and share.** `DocumentExporter` (FileKit) answers `Saved`, `Cancelled` or `Failed`.
  `DocumentSharer` shares the `FileProvider` URI, and `CatalogueFileProvider` answers `DISPLAY_NAME`
  with the catalogue's name, since a plain `FileProvider` would show the uuid on disk.

### Recents

The shelf at the top of Home shows the documents used last (`ObserveRecentDocumentsUseCase`),
whatever the list is sorted by (DB2).

- **Recent means opened or new.** `document_activity.last_activity_at` is the later of entering the
  catalogue and the last open. It is stored though derivable because Recents is ordered by it and
  needs the index.
- **The viewer reports opens** once each (`RecordDocumentOpenedUseCase`) and whether the file was
  there (`RecordDocumentAvailabilityUseCase`), since only whoever just tried to read it knows. An
  unreachable document is shown faded.
- **Activity is its own table** because reading writes it, and it also keeps where each document was
  left ([pdf-viewer.md](pdf-viewer.md#reading-position)). In `documents`, each write would re-index
  the document and make every library list emit.
- **The shelf hides when it would repeat the list.** With three documents or fewer it is left out
  unless it holds another app's document, which is in no list and reachable only from the shelf. The
  bin is never recent.
- **The same content appears once.** A PDF opened from a chat arrives at a new location each time.
  `ActivityDao.observeRecents` leaves a linked document out when the library has one with the same
  hash, or when another linked document with it was used later. All rows are kept, each with its
  location and reading position. Two library documents are never merged, since a second copy is the
  user's choice, and a never-read linked document has no hash and is listed.

## Documents of other apps

A PDF another app opens in the viewer becomes a `LINKED` document, a reference so it can be found
again in Recents and nothing else (DB3).

- **Its file is never the app's.** It is never copied, changed or deleted from here.
- **Its location is its identity.** `RegisterLinkedDocumentUseCase` reuses the document for that URI
  or adds one, so opening a file ten times is one entry and one reading position. The same file
  through two URIs is two documents.
- **It is not in the library.** It has no folder, tags, pages or bin and its text is not read.
  Triggers enforce this, and it shows in Recents only.
- **Read permission is kept when possible** (`ExternalDocumentAccess`). Most apps refuse and a shared
  file never allows it, so the document then opens only while the loan lasts. Whether it was kept is
  noted and released when the document is forgotten.
- **No more than 50** (DB9), since they would pile up unseen, each holding a permission. Registering
  one over the limit forgets the least recently used in the same transaction, and the statement names
  the custody, so no mistake above it can delete a document the app keeps.
- **What it turned out to be is noted after it opens.** `DescribeLinkedDocumentUseCase` learns size,
  pages, hash and password protection. It reads the whole file, so it runs after the document is on
  screen and on every opening, since the file can be replaced. It also tells whether the library
  already keeps that content ([pdf-viewer.md](pdf-viewer.md#the-external-viewer-d5)).
- **Saving it** (`SaveLinkedToLibraryUseCase`) copies the file, file first and catalogue after as for
  a scan, and turns the reference into a `MANAGED` document with origin `IMPORT`.
  - **It is the same document afterwards.** The row changes in place in one statement, so uuid, last
    opened and reading position stay, and the origin is kept in `source_uri`.
  - **The answer is a result** (`SaveToLibraryOutcome`) that says saved, not readable (the library
    only keeps what it can show), already in the library (same hash), or nothing to save.
  - **A copy that is not kept is removed**, unless another window saved the document meanwhile, since
    both copies have the same name.
  - **A duplicate is asked about, not refused.** The question is a destination (`SaveCopyToLibrary`).
  - **The same location opened after saving is a new linked document**, since the reference went
    with the save and the file is still the other app's.
- **On the shelf it has no preview**, because its file is not read to draw one. Tapping one that was
  unreachable offers *Remove from Recents* (`ForgetLinkedDocumentUseCase`), and only the reference
  goes.

## Search

`SearchIndex` is the port, text in and matching documents out, best first (DB1). `Fts4SearchIndex`
uses SQLite's FTS4, which Room supports and every device has, and FTS5 would be another
implementation and one line of DI. `DocumentSearchViewModel` combines the library with the query
(debounced 150 ms) for `SearchDocumentsUseCase`.

- **Two indexes.** `documents_fts` covers title, original name, suggested title, description and the
  PDF's author, subject and keywords. `page_texts_fts` covers page text. Neither holds text of its
  own, since triggers keep them in step with `documents` and `page_texts`.
- **`unicode61` ignores case and accents** in the index and the query, so "cancion" finds "Canción".
- **What the user types is text, never syntax** (`Fts4Query`). FTS4 gives meaning to quotes, `*`,
  `-`, `:`, `OR`, `NOT` and `NEAR`, so the query is cut into words as the tokenizer cuts a document,
  lowered and limited to eight. Each becomes a prefix and they are joined with spaces, which requires
  all of them. Never `AND`, which Android's SQLite treats as a word to look for. Accents stay in the
  terms because SQLite runs each term through the tokenizer, and stripping them in Kotlin too would
  apply other rules.
- **Relevance is computed in Kotlin** (`Bm25`), since FTS4 has no ranking function. Okapi BM25 over
  `matchinfo(…, 'pcnalx')` weights columns (title 10, original name 8, suggested title 6,
  description 4, PDF metadata 2, page text 1). A document scores its own row plus half its best page,
  and ties go to the most recently used.
- **Passages come from `snippet()`**, about twelve words around a page match. Its marks are control
  characters removed in `MarkedFragment`, so a document's own brackets stay text.
- **Only the library is searched.** Both queries use the `library_documents` view, which excludes the
  bin and other apps' documents.
- **Limits.** FTS4 finds whole words and their beginnings, not text inside a word, and does not split
  Chinese, Japanese or Korean into words.

## Reading the text of pages

The viewer reads the pages on screen and forgets them ([text-and-links.md](text-and-links.md#providers)).
For search, every library page is read in the background and kept (`IndexDocumentTextUseCase`).

- **The queue is a port.** `DocumentIndexQueue` is implemented by WorkManager, one unique work per
  document (`index/<uuid>`, `KEEP`), so reading outlives the screen and the process.
  `IndexDocumentWorker` only gives the use case somewhere to run.
- **WorkManager may not start, and that never stops the app.** Its initializer is removed in the
  manifest and `App` is its `Configuration.Provider`, so it is built on first use. Some devices report
  an Android version whose system lacks a method WorkManager calls (`JobScheduler.forNamespace`,
  API 34), which would end the process at launch. The gateway answers `null` for such a device and the
  queue reads in the app, one document at a time, for the life of the process. The daily upkeep
  (`WorkManagerLibraryMaintenance`) does the same.
- **A document is queued** when a scan or another app's document is saved, and at app start
  (`ResumeTextIndexingUseCase`) for every library document with a page still pending. The start
  covers a just-migrated library and a save that could not queue, and saving never fails because of
  the queue.
- **Pages are written one by one, each in one transaction** (`PageDao`), so a process death leaves
  what was read and the rest pending. Text is removed and added, never replaced, because replacing a
  row does not run the triggers that keep `page_texts_fts` in step.
- **The document's own text comes first**, through `PlatformPageContentProvider`. A page with text is
  `EXTRACTED`, origin `EMBEDDED`.
- **Recognition runs only where needed and only if asked** (DB7). A page without text of its own, or
  any page below API 35, goes to recognition when its document has `ocr_enabled`, and otherwise
  becomes `OCR_DISABLED` and waits. Recognition is slow and uses battery, so a page whose text the
  PDF gives is never sent. A recognized page is `EXTRACTED` with origin `RECOGNIZED`, and an image
  with no words is `NO_TEXT` and not asked again. Whether recognition is wanted is asked page by page,
  since it can be turned on mid-reading.
- **Each recognized word's position is stored** (`page_layouts`, `PageLayoutCodec`). A PDF's own text
  can be read again from the PDF, but recognized text would cost another recognition, and the viewer
  selects on a scanned page from what is stored.
- **Turning it on or off** (`SetDocumentTextRecognitionUseCase`). On makes waiting pages pending and
  queues the document. Off deletes recognized text and layouts in one transaction and puts those pages
  back to waiting, so they stop being found by content. The document's own text is untouched.
- **New documents follow *Recognize text in new documents*** (Settings, off until chosen).
- **Failures are counted per page.** A failed page is retried at once up to three times, then
  `FAILED`, and the others are still read. Failed pages become pending at app start, since the cause
  (a file out of reach) may be over. Cancellation is not a failure.
- **A newer extractor reads again.** Each page keeps the version that read it
  (`IndexDocumentTextUseCase.EXTRACTOR_VERSION`), and raising it makes older pages pending at the next
  start, keeping their text until reread.
- **The bin and other apps' documents are not read.** A document migrated without page rows has them
  counted and created first (`DocumentStorage.pageCount`).
- **Not done.** Nothing on screen shows reading progress (`PagesRepository.observeTextStatus` exists
  for it), and the recognition choice is not offered when saving.

## Not yet verified on a device

`ActivityResultHostImplTest` covers the process-death paths, but a real kill is not covered.

1. Start a scan, run `adb shell am kill com.bobbyesp.docucraft.debug`, and finish the scan. The
   document must appear saved.
2. Repeat with "Don't keep activities" on.
3. Kill before the scanner shows. The spinner must stop on its own.
