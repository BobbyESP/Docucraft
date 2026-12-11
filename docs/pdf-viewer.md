<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# The PDF viewer

The feature that shows a document, with its bars, settings, details, *Go to page*, errors and the
viewer for other apps' PDFs. Read it before changing the viewer's screen or its settings. Code:
`:feature:pdfviewer`. It draws with the engine ([pdf-engine.md](pdf-engine.md)), and text selection
and links are in [text-and-links.md](text-and-links.md).

## Structure

- **One ViewModel per open document**, keyed by a `ViewerDocumentRef`. `Catalogued(uuid)` is a document
  the app owns, observed from the catalogue so the viewer closes if it is deleted, and
  `External(uri, displayName)` is another app's file.
- **Pure UI state stays in the composition.** Page, zoom and pan are `PdfViewerState`, and whether the
  bars show is `ViewerChromeState`, since a round trip through the ViewModel per frame buys nothing.
  `PdfViewerScreenState` holds them with the search bar and the bars' heights, and with what each
  needs of the others (closing the search shows the bars, a match is revealed between them).
- **The screen never hands the ViewModel down.** `PdfViewerScreen` collects state, effects and
  messages, and `PdfViewerContent` draws from that state and sends intents back.
- **The ViewModel holds** the document, the display settings, the text and links of the pages near the
  screen, the selection and a link's preview. It sends effects for what needs the activity, such as
  printing, opening a link, copying and jumping to a page.
- **Its own keys.** `ViewerKeys.kt` holds `ExternalPdfViewer`, `PdfDocumentDetails`, `SaveCopyToLibrary`
  and `GoToPage`, which carry the viewer's own types. `PdfViewer`, the key other features open, is in
  `:core:navigation`, and `PageContentModule`, which chooses the page readers, is the app's.

## Display settings (D2)

- **Settings → Document viewer** can turn on app-wide defaults, a fit mode and night mode. With them
  off, every document opens with the factory settings, fit to width and night mode off (A2).
- **Changes made while reading apply to that document only**, for the session. They live in
  `InMemoryViewerSessionSettings`, shared by both activities for the process's lifetime, so reopening
  the app starts from the defaults again.
- **A process death is still the same session (A1).** The session memory dies with the process, so each
  ViewModel also copies a chosen setting into its `SavedStateHandle`, even one inherited from the
  session memory, because that is still what the user chose.
- **Resolution.** `ObserveViewerDisplaySettingsUseCase` takes the session's value if there is one, else
  the defaults if they are on, else the factory settings (`ViewerDisplaySettingsTest`).

## Reading position

A document opens where it was left, on the same line, whatever the screen it is opened on.

- **What is kept** is a page and a fraction along it (`ReadingPosition`), in the document's row of
  `document_activity`. It is the engine's own position
  ([pdf-engine.md](pdf-engine.md#reading-position)), which does not depend on the viewport.
- **When it is written.** A second after the reader stops moving, and when they leave (screen disposal
  and the activity's stop, the last moment an app is sure to get), never on every frame of a scroll.
  It writes the last position *seen*, since the engine may already have let go of the document, and it
  runs in the app's scope, which the ViewModel's cancellation cannot reach.
- **The position is known before the document is shown.** The ViewModel reads it first (`start` in its
  state) and the screen is composed only once it has it, so the pages are laid out once, in place. It
  is only where the state *starts*, since after a rotation or a process death the engine restores where
  the reader was, which is later than anything written down.
- **A position is always read as a place the document has** (`ReadingPosition.within`), so a file
  replaced by a shorter one takes the reader to its last page.
- **A document that moves is read where it was.** Saving another app's document into the library
  changes where it is read from while it is open. The viewer is keyed by that location and the new
  state starts at the last position seen, because the engine does not take a new state under a viewer
  that is already laid out.
- **It can be turned off** in Settings → Document viewer → *Remember where I left off*, on by default.
  `SetReadingPositionMemoryUseCase` then also forgets every position already kept.

## The screen

### Top bar (`PdfViewerTopBar`)

A `TopAppBar` with the document's name and description, frosted over the pages that scroll beneath it
(see [architecture.md](architecture.md#blur)). Every icon button has a tooltip and a TalkBack label.

- **Actions.** Search is always a button. Then come *Save to Docucraft*, Share, Print, Open with and
  Details, of which the bar's own width decides how many are buttons. Below 600 dp one is, and the rest
  go in a menu, so a phone shows one and "⋮" and a wide pane shows all of them.
- **The menu is the app's own**, in two groups (what is done with the document, and what it is), each
  frosted over the pages (`FrostedMenuGroup`). It has a shadow and no blur halo, unlike Home's sort
  menu. A halo blurs what was recorded around the menu, which is the pages, and this menu opens from the
  bar, which is not in that recording, so the halo drew the pages over the bar's buttons.
- **Save to Docucraft** comes first for a document that belongs to another app, once it is on screen,
  so a narrow bar shows it, since without it the document is on loan. It goes when the document is
  saved, from here or anywhere else, because the ViewModel follows the document in the catalogue
  ([scanning.md](scanning.md#documents-of-other-apps)).
- **What is left out.** Share and Open with are left out for a document that cannot leave the app
  (`canBeHandedOff`, only `content://`), Print until there is a document, and Back when the pane
  already offers a way back.

### Bottom toolbar (`PdfViewerBottomToolbar`)

A vibrant `HorizontalFloatingToolbar`, frosted in its own color over the pages instead of shadowed.

- **Page chip** ("3 / 12") opens *Go to page*.
- **Zoom.** The − / % / + group needs 600 dp of the toolbar's own width. Narrower, a zoom chip shows only
  while the zoom is not the fitted one, and tapping it returns to fit.
- **Fit mode** is a menu of the four modes by name. Like the top bar's menu it has a shadow, because the
  toolbar is not in the pages' recording either.
- **Night mode** is a toggle button.

### Search

The logic is in [text-and-links.md](text-and-links.md#search-in-the-document), and this is the screen.

- **Opening.** A button of its own in the top bar, never in the menu, because it is what a reader
  reaches for while reading. It is hidden until a document is on screen.
- **Arriving from a search.** Opening a document from the library's search carries the query in its
  `PdfViewer` key, and the reader's choice (`SearchArrival`, read once when the document opens) says
  what the viewer does with it. The factory choice lights the matches and scrolls to the first, without
  the find bar, until the reader first touches the document. The others open the find bar on the query,
  unfocused so the keyboard does not cover the matches, or do nothing.
- **`FindBar` takes the top bar's place**, with its height and frost, so the pages do not move.
- **`FindToolbar` sits at the bottom**, above the keyboard (`WindowInsets.ime`) so the thumb reaches it
  while typing, with the arrows and a "3 / 12" counter. A ring beside the counter shows reading
  progress, and TalkBack hears it when the search settles, not for every page. With nothing found it
  says so, or says why when the document is the cause (images only, or a device that cannot read the
  text).
  - Below API 30 the keyboard's insets only reach an activity that declares `adjustResize`.
    `MainActivity` does and `PdfViewerActivity` declares no soft input mode, so the toolbar may stay
    under the keyboard in the external viewer. Not checked on a device.
- **Both bars stay while searching**, since stepping scrolls the document and would otherwise hide them.
- **The keyboard.** Its search key dismisses it and keeps the matches, and so does touching the
  document, which the keyboard covers. A hardware Enter goes to the next match and Shift+Enter to the
  previous. Back dismisses the keyboard, then closes a link preview, then clears a selection, then
  leaves the search.
- **`reveal`** moves the document only if the match is outside the free area between the bars and the
  keyboard, so stepping through matches on one screen keeps the reader's place.
- **What survives.** Whether the bar is open and the typed text are presentation (`ViewerSearchState`,
  saved like the bars' visibility), and what was found is the ViewModel's. After a rotation the screen
  tells the ViewModel the same query, which changes nothing, and after a process death the same query
  searches again from the reader's page.

### Bars, scroller, indicator

- **One visibility for both bars.** Reading forward hides them, scrolling back shows them and a tap
  toggles them. They are the viewer's constant content padding, so the document never moves when they
  do.
  - They watch the viewer's nested scroll without consuming it, because a top app bar's own scroll
    behaviour would stop the document while the bar moves.
  - They follow where the scroll is heading, not its last pixel. The document has to travel
    `ScrollHeadingThreshold` one way first (`ScrollHeadingTracker`, shared with the buttons that float
    over the app's lists), so a finger that settles does not count as turning around.
- **Fast scroller.** On documents of 3 or more pages it sits on the trailing edge, inside the padding,
  and replaces the engine's passive indicator. It fades after 1.2 s, dragging its thumb jumps through
  the document with the page number beside it, and TalkBack sees it as an adjustable control.
- **Page pill.** With the bars hidden, a small "N / total" shows at the top when the page changes, so
  hiding the bars never hides where the reader is.

### Go to page, details

- **Both are destinations** (`GoToPage`, `PdfDocumentDetails`), a sheet on a phone and a dialog on a
  wide window ([navigation.md](navigation.md#modal-destinations)). *Go to page* returns the page through
  `ViewerPageRequests`, a standing request per document that the viewer consumes once it has scrolled.
- **Details** is written once on `OverlayForm`, like every other overlay, in three parts. The document
  is shown as in a scan's review (`DocumentHeroCard`, [scanning.md](scanning.md#reviewing-a-scan)). *In
  your library*, for a document the app keeps, gives its folder, tags, and when it was scanned or
  imported and last changed. *File* gives its name when that is not the document's, the version of PDF
  and whether it has text ([text-and-links.md](text-and-links.md#text-in-details)).
- **Where the facts come from.** A catalogued document's details come from the catalogue and an
  external one's from the file. What the catalogue does not keep, the version and the text, is read
  from the file for both, once while the document stays where it is, so renaming or tagging it while
  the details are open reads nothing again.
- **The version is read from the file's first bytes**, not with a renderer. The PDF's own metadata and
  the size of its pages are not shown, because nothing reads them yet and `PdfRenderer` is only for
  counting pages outside the content provider.
- **A fact that is not known is left out**, not shown as a dash, since another app's document may have
  no size or page count to give. Whether it has text is always said.

### Loading and errors

- **Errors** show an icon, a title and a message chosen from the engine's `PdfLoadException.reason`
  (`ViewerLoadError`), and never the exception's name. The screen offers *Open with another app* only
  when another app could reach the file (not when it is gone or unreadable) and *Back* when the viewer
  shows one. The bottom toolbar hides, and so do Share and Open with for a file the app cannot reach.
- **The catalogue is told how it went** (`DocumentLoaded`, `DocumentFailedToLoad`), whether the file
  was there, was gone, or could not be read for lack of permission, so Recents shows that next time
  instead of failing again. A protected or damaged document was reached and counts as there.

## The external viewer (D5)

`PdfViewerActivity` answers `VIEW` and `SEND` for `application/pdf`, so that other apps can open their
PDFs in Docucraft.

- **Its own task** (`taskAffinity=""`, `autoRemoveFromRecents`). Closing it returns to the app that
  opened it and never closes, or shows, Docucraft's own library.
- **Its own back stack**, rooted at `ExternalPdfViewer` and rendered by the same `DocucraftNavDisplay`,
  so details and *Go to page* work as in the app. Back at the root finishes the activity.
- **It handles rotation itself** (`configChanges`), and the engine keeps the reading position across
  the resize.
- **A `file://` PDF is shown, but never handed on** to another app.
- **The document is registered in the catalogue** as one that belongs to another app, by the ViewModel
  as it opens ([scanning.md](scanning.md#documents-of-other-apps)), which gives it a uuid to note its
  opening and reading position against. If registering fails the document is shown all the same.
- **A document the library already has is said to be there**, once, with *Open*
  (`PdfViewerEffect.AlreadyInLibrary`), a moment after it shows, when its file has been hashed. The
  document handed over stays open, and *Open* puts the library's one, which has the reader's place and
  does not depend on the other app, on top of this stack, so back returns to the one handed over.

**Known gap.** The intent filter accepts `http`/`https` PDFs, but the viewer reads through the
`ContentResolver`, so a remote PDF ends on the error screen. The engine can download
(`PdfSource.Remote`) and the app does not use it yet.

## Analytics

The ViewModel logs a screen view per opened document and each settings change as
`PDF_VIEWER_SETTING_CHANGED`, with the setting's name and value.
