<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Text and links

How the viewer reads what is on a page, lets the reader select, search and copy it, and follows links
safely. Read it before touching a page reader, the selection or search logic, or anything that opens
a link.
`:content:api` holds the contract and the pure selection and search logic, `:content:platform` and
`:content:mlkit` the two readers of a page, `:library:data` (`content/`) the layered provider and the
text recognized for the catalogue, and `:feature:pdfviewer` the ViewModel and the UI.

## The contract (`:content:api`)

Plain Kotlin, so that text recognition (OCR) can implement it from its own module. A
`PageContentProvider` opens a `PageContentSession`, whose `page(index)` returns a `PageContentResult`
(`Available(text, links)`, `NoText`, `Unsupported` or `Failed(cause)`). Words carry their box and,
optionally, one box per character (`glyphs`).

- **Page-normalized coordinates.** Everything is `[0,1]²` over the page as displayed, with the crop box
  and rotation applied and the origin at the top left, the same space the engine's overlay uses.
- **"No text" and "cannot read" are results, not failures**, because the reader is told something
  different for each.
- **`open` never throws for an unreadable document.** Its pages come back `Failed`.

## Providers

They are bound in `PageContentModule.kt`, and nowhere else. The two readers have a name each,
`EMBEDDED_TEXT` and `TEXT_RECOGNITION`, known only to that file, and reading a document to search it
(`IndexDocumentTextUseCase`) is bound there too, with both. The viewer reads with the unnamed binding,
a `LayeredPageContentProvider` of the embedded reader and a `CatalogueRecognizedTextProvider` over the
recognition engine.

- **`PlatformPageContentProvider`** reads the PDF's own text layer through `PdfRenderer`'s content APIs,
  which need API 35+. It opens its own renderer rather than the engine's, so content can be read
  without a screen and never competes with drawing.
  - **Below API 35 every page is `Unsupported`** and the file is not even opened (**D1**). There is no
    second PDF library and no higher `minSdk`, since the degradation is the same path a scanned page
    takes and text recognition covers both.
- **`LayeredPageContentProvider`** tries the embedded text first, and only for a page with none
  (`NoText`, `Unsupported`, or links only) asks `recognized`, opened lazily. Recognized text keeps the
  document's own links.
- **`MlKitTextRecognitionProvider`** reads a page from its image, drawn at about 200 dpi on white and
  recognized on the device. The document is opened for each page with `PdfRenderers.use`, never held,
  because a kept renderer has to take turns with every other one on Android 7. A page read before
  Google Play services' model has arrived fails and is read again later.
- **`CatalogueRecognizedTextProvider`** is what the viewer gets as `recognized`. Recognition is the
  user's choice for each document, so it shows what was already recognized and stored, and recognizes a
  page itself only when the document has recognition on and the background reading has not reached it.

### What the platform really gives (verified on API 37)

`PlatformContentTest`, in `:composepdf`, pins all of this against the fixtures.

- **Text.** `getTextContents()` returns one block per page, lines separated by `\r\n`, and **no
  geometry**.
- **Geometry** comes from `selectContent(start, end)` by character index. The provider measures
  **every character** that way, and a word's box is the union of its characters. If a character cannot
  be measured, the word is measured whole and its characters are spread evenly.
- **Cost.** About 0.1 ms a character. On the densest fixture (about 2,700 characters a page) that is
  180 ms a page on average and 358 ms at worst. It runs off the main thread, and results are cached in
  an LRU of 12 pages per session.
- **Scanned pages.** An image-only page has blank text, which is how `NoText` is detected.
  `getImageContents()` is useless for this.
- **External links.** `getLinkContents()` reports them correctly. A link over two lines comes as **one**
  rectangle enclosing both (`QuadPoints` are ignored), which can cover nearby text.
- **Internal links.** `getGotoLinks()` returns **nothing**, for every form tried (explicit destinations,
  `/GoTo` actions, ReportLab tables of contents), on the emulator and on a Pixel. `PlatformContentTest`
  has a canary that fails the day the platform starts reporting them.

### Internal links, read from the file

Since the platform reports none, `PlatformPageContentProvider` reads them itself with
`InternalLinkReader` (`links/`). It is not a second PDF library (D1 still holds, since nothing is read
below API 35), and it reads only what a link needs.

- **The cross-reference**, in every form writers leave it (tables, streams, revisions chained by
  `/Prev`, objects in object streams). A file whose offsets are wrong is read as renderers read it, by
  finding every `n g obj`, so a document the renderer shows keeps its links.
- **The page tree**, with the boxes and rotation each page inherits, so a link and its target are in
  the platform's normalized space and where a link leads is known without opening the target page.
- **Each page's `/Link` annotations** with explicit destinations, named ones (`/Dests` or `/Names`),
  `/GoTo` actions and `/Named` actions to the next, previous, first or last page. A link over several
  lines gives one box per line from its `/QuadPoints`.
- **Encrypted documents** keep their explicit destinations, but their strings and streams are not
  decrypted, so named destinations and object streams are not read.

The file is opened a second time for it, with a descriptor of its own, and parsed on the first page
asked for. A file it cannot parse has no internal links and the document shows all the same
(`InternalLinkReaderTest`).

## Selection

Pure logic in `:content:api`, tested on the JVM, behaving like the reference viewers (Google Drive's
among them). A long press selects the word under the finger, from then on both ends move character by
character, whether the same finger drags on or a handle is dragged later, and the pressed word stays
selected whichever way the drag goes.

- **`TextSelection` handles one page.** It lays the page out as its text will be pasted (`text`), and a
  selection on it is a `TextSpan`, two half-open carets. What is copied is exactly the characters
  between the handles, in the document's reading order, so a backwards drag, several lines and a
  right-to-left line all come out as read, and a table stored column by column is copied that way, as
  the reference viewers do.
- **`DocumentSelection` runs across pages.** It stores only its two ends (`TextCaret(page, offset)`) and
  each page works out its share when drawn or copied.
- **Geometry works on runs, not lines.** A provider's "line" is not always a strip of the page, since a
  note set along the margin comes as one line as tall as the page and a line can run on from one column
  into the next. A run is the words of one line that sit together and read the same way, in any of four
  directions, taken from its glyphs or from its neighbours for a one-letter word.
  - A finger picks the run nearest across that run's direction, near-ties go to the run nearest along
    it, and within the run it picks the nearest boundary between characters.
  - Highlights are one box per run, as tall as the line. Without glyphs a word's box is shared evenly
    among its characters, which is exact for monospaced text and good enough for OCR's word boxes.

### In the viewer

- **Reading ahead.** The screen reports the visible pages after 150 ms without movement, so a fling only
  reads where it stops, and the ViewModel reads those pages ±1 plus the pages the selection ends on.
- **Deciding a touch.** A long press is decided synchronously from what has been read
  (`SelectionInteraction`), so a page not yet read does not claim it. The engine's claimable long press
  (E3) then hands the drag over and the document stays still.
- **Drawing.** The highlight, the handles and the system text toolbar are drawn in the engine's overlay
  (E4), so they follow pan and zoom without recomposing. Dragging near an edge of the content area
  scrolls the document.
- **Letting go.** A tap, Back or copying clears the selection. Select all takes every page the
  selection touches, not the whole document, because copying a long document means measuring all of it.
- **Night mode** highlights with `inversePrimary`, because the normal selection colour hardly shows on
  inverted pages.
- **Nothing to select.** A long press on a page without text gives a rejection haptic and, once per
  document for each reason, a notice (a scan, or API 35 missing). The press is not claimed, so the
  finger can still pan.

### Text in details

`DetectDocumentTextUseCase` looks at the first 5 pages, and the details dialog shows the answer
(Selectable, Recognized, None for images only, Unsupported, or unknown), with "Checking…" until it
arrives.

## Search in the document

Finding a word in the open document, with matches counted, lit on the pages and stepped through. The
screen is in [pdf-viewer.md](pdf-viewer.md#search), and this is the logic.

### Matching (`:content:api`)

`TextSearch` and `FoldedText` are plain Kotlin, tested on the JVM. A match is a `TextSpan` of the page's
`TextSelection.text`, the same offsets selection uses, so a match is lit with the code that lights a
selection.

- **What counts as the same.** Case, accents, ligatures and whitespace, as in the library's own search,
  so `Résumé` and `RESUME` are one word and `file` finds the ligature `ﬁle`. Line breaks and no-break
  spaces are one space, so a phrase matches across a line.
- **The fold remembers its origin.** Folding changes the text's length (a ligature is two letters, a
  run of whitespace one space), so `FoldedText` keeps where each folded character came from and
  answers in original offsets. Accents and invisible format characters (soft hyphen) fold to nothing.
  A match never ends between a letter and its accent, and matches do not overlap or cross pages.

### Reading the document to search it (`PdfViewerViewModel`)

Reading a page's text costs far more than searching it, since the platform measures every character
([above](#what-the-platform-really-gives-verified-on-api-37)), and a search reads each page with its
geometry, as selection does. Reading only the text would be several times faster on the platform's
layer and has not been needed yet, so the work is arranged around the cost.

- **Nearest first.** Pages are read from the reader's onward, then from the top, so the first match
  appears without waiting. `DocumentSearch.isScanning` says whether it is done, and the counter shows
  it as a progress ring, not a wait.
- **Reading order.** `SearchMatches` keeps matches by page, so "the third of twelve" means the same
  throughout, and holds the next/previous logic, wrapping at either end.
- **Read once.** Each page read is kept folded while the search is open, so typing another letter
  searches those pages at once and reads only the rest.
- **After a pause.** Nothing new is read until the reader stops typing for 250 ms, so the previous
  matches stay lit and do not blink. A first query starts at the reader's page, and typing on stays on
  the current match.
- **Why nothing was found.** When the cause is the document and not the query (images only, or a device
  that cannot read the text, **D1**), the search says so. A page that failed to read is not taken for
  one without text.
- **Closing** drops the matches and everything read for them.

### Lighting the matches

Drawn in the engine's overlay (E4), under the selection and the links, so what the reader chose or can
press stays above what was found. `SearchHighlights` computes the boxes from the pages near the screen
when the matches or those pages change, so panning and zooming only paint. A page with more than 500
matches lights the first 500 (a one-letter query) and always the current one. Bringing a match into
view belongs to the screen (`reveal`, in [pdf-viewer.md](pdf-viewer.md#search)).

## Links

### Deciding (`ResolveLinkUseCase`)

Every link goes through one use case before anything opens. It is a security rule, so it lives in the
domain, with tests, because a PDF link's visible text need not match where it goes.

- **Only four schemes are followed**, `http`, `https`, `mailto` and `tel`. Everything else is refused,
  including `javascript:`, `file:`, `intent:`, `content:` and `data:`.
- **A web link is shown by the host a browser would really open**, parsed as browsers do (WHATWG).
  Userinfo is dropped, so `https://bank.com@evil.com` shows `evil.com`. A backslash ends the host, tabs
  and line breaks are dropped, and the port and the case are not shown. Internationalized names show as
  punycode, so a look-alike (`аpple.com`, with a Cyrillic "а") shows as `xn--pple-43d.com`.
- **Plain `http`** is marked not secure, and **an internal link** to a page the document does not have
  is refused.

### Showing (D3)

A tap on a link is claimed by the viewer (E3), so it answers at once, without the double-tap wait.

- **It never opens anything by itself.** It shows a preview under the link. For the web that is the
  host, the full URL and "Connection not secure" for `http`, with **Copy link** and **Open**. For email
  or phone it is the address or the number, with **Write** or **Call**, and for a refused link it is
  why, with no Open. The preview is not a destination, and any scroll, a tap elsewhere or Back closes
  it.
- **An internal link is followed at once**, since it is reversible, and "Back to page N" returns to the
  exact line the reader was on. While text is selected, a tap is not claimed and lets go of the
  selection.

### Opening (D4)

`LinkOpener` runs from the activity, never from the application context. With a new task, a Custom Tab
would open outside the app and back would not return to the document.

- **Web.** A Custom Tab from a browser that offers them (`androidx.browser`), colored from the theme, in
  the app's own task so back returns to the document. If no browser offers Custom Tabs it falls back to
  `ACTION_VIEW`, and with nothing at all the reader sees "No app can open this link".
- **Email** uses `ACTION_SENDTO`, and **phone** uses `ACTION_DIAL`, which types the number and calls
  nothing.
- **`<queries>`.** The viewer's manifest declares these intents. Since API 30, without them no browser
  would ever seem to offer Custom Tabs.

### Accessibility

Links are drawn into the page, so TalkBack cannot see them. Each link on the visible pages gets an
invisible node over its area, through the overlay's `coverArea`. It is a button described by where it
leads ("Link: example.com", "Phone link: …", "Blocked link"), and it opens the preview. A selection is
announced through a live region.

## Known limits

- A line that mixes directions (bidi) is highlighted from its first selected character to its last.
- Selection follows the document's order, so in a form stored column by column, dragging down a column
  also takes in whatever the document stores in between.
- Search does not find a phrase that a page break splits, nor a word hyphenated at the end of a line
  (the hyphen is a character of the text).
