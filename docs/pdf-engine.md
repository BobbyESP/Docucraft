<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# The PDF engine (`:composepdf`)

A Compose PDF viewer on top of Android's `PdfRenderer`. It renders pages, lays them out and handles
every gesture, and it knows pages, pixels and fingers, never text or links, which the app adds through
the hooks below. Read it before touching rendering, gestures or anything the viewer plugs into.

Public API: `composepdf/src/main/kotlin/com/composepdf/`. Internals: `…/internal/`.

## Using it

```kotlin
val state = rememberPdfViewerState()
PdfViewer(
    source = PdfSource.Uri(uri),
    state = state,
    layout = PdfLayoutSpec(fitMode = FitMode.WIDTH, contentPadding = PaddingValues(top = 64.dp)),
    style = PdfViewerDefaults.style(nightMode = true),
    interactionHandler = handler,   // claim gestures (E3)
    overlay = { … },                // draw and place in page coordinates (E4)
)
```

| Piece | What it holds |
|---|---|
| `PdfSource` | `File`, `Asset`, `Bytes`, `Stream`, `Uri` (through the `ContentResolver`) and `Remote` (downloaded into a disk cache first). The app only uses `Uri`. |
| `PdfLayoutSpec` | Scroll direction, fit mode (`WIDTH`, `HEIGHT`, `BOTH`, `PROPORTIONAL`), page spacing and snapping, content padding. |
| `PdfZoomSpec`, `PdfGestureSpec`, `PdfRenderSpec` | Zoom limits and double-tap zoom; which gestures are on; render quality and prefetch. |
| `PdfViewerStyle` | Colours, page decoration, night mode, the passive scroll indicator. |
| `PdfViewerState` | The hoisted state: observable `currentPage`, `pageCount`, `zoom`, `panX`/`panY`, `isLoaded` and `error`, plus the commands below. |

- **State commands.** `scrollToPage` and `animateScrollToPage` centre a page, the zoom commands
  (`setZoom`, `animateZoomTo`, `zoomIn`, `zoomOut`, `animateResetZoom`) change the magnification, and
  `panBy` moves the document at once within bounds, for a caller that owns the gesture. `hitTest`
  gives the page and page point under a viewer point, `pageRectInViewer` and `visiblePages` give
  geometry for overlays, and `animateScrollTo(page, position)` is E5. Every animation and touch goes
  through one `MutatorMutex`, so starting one interrupts the other cleanly.
- **Load errors** arrive as `state.error: PdfLoadException` with a `reason` (`NOT_FOUND`,
  `ACCESS_DENIED`, `PASSWORD_PROTECTED`, `DAMAGED` or `UNKNOWN`). The platform throws the same
  `SecurityException` for a revoked permission and an encrypted file, so the engine tells them apart
  where it still knows which step failed, opening the file or parsing it.

## Inside

```
PdfViewer (Compose) ─ gestures (PdfGestures) ─┐
      │                                       ▼
      │                 PdfViewerController ── ViewerViewportCoordinator ── PageLayoutSnapshot (pure geometry)
      │                        │
      ▼                        ▼
PdfDocumentCanvas ◀── RenderEngine: PlanComputer ─ WorkQueue ─ workers ─ TileStore / PageBitmapStore
 (draws bitmaps)               │                                   ▲
                               ▼                                   │
                      PdfDocumentManager (2 PdfRenderers) ── BitmapPool
```

- **Geometry is pure.** `PageLayoutSnapshot` places pages in a corridor along the scroll axis, fits
  them to the content area, clamps pan and converts between screen, document and page coordinates.
  It is tested on the JVM, and `ViewerViewportCoordinator` rebuilds it when the viewport, pages or
  config change.
- **Rendering is planned, not requested.** Every viewport change asks for a plan through a conflated
  channel, so the planner always works from the latest viewport.
  - `PlanComputer` is pure and O(visible tiles). It decides which base pages and 512 px tiles should
    exist, in four priority bands (visible base pages, visible tiles, look-ahead tiles, prefetched pages).
  - Each plan replaces the work queue, so what is no longer wanted stops existing. Workers re-check
    each tile against the live plan before rasterizing, and an epoch counter discards results from
    before an invalidation.
- **Two stores.** `PageBitmapStore` keeps one base bitmap per visible page, so a page never shows
  blank, and `TileStore` keeps sharp tiles on top.
- **Zoom levels are discrete.** Tiles render at steps of √2, rounded up, so caches stay reusable
  while pinching and content is always downscaled, never upscaled.
- **A page is tiled when its base bitmap falls short, not past a fixed zoom.** The base bitmap is the
  page at the render quality (1.5×) capped at 2048 px a side. A page much taller than wide (a OneNote
  or whiteboard export) or laid out wider than the cap (a tablet, a phone held sideways) gets a base
  far below what it asked for and would stay blurry at zoom 1, so it is tiled as soon as tiles would
  be sharper than its base (`PlanComputer.tilesSharpen`).
- **Memory.** Bitmaps are recycled through a 32 MB `BitmapPool` (`Bitmap.reconfigure`), and one that
  may still be on screen is parked briefly before reuse.
- **Two renderers, two workers.** `PdfDocumentManager` opens the document twice (duplicated file
  descriptor) because `PdfRenderer` allows one open page at a time. Tiles of the same page render
  under a single page open.
- **Night mode and scaling are applied when drawing**, never baked into bitmaps.

### Android 7

Android 7 (API 24 and 25) has two faults in its `PdfRenderer`. Each kills the process in native code,
where nothing can catch it, and Android 8 fixed both. `PdfRenderers` is public because the app opens
renderers of its own for previews and page counts, and it does nothing from Android 8 on.

- **Every renderer is opened through `PdfRenderers`**, never with the constructor. The platform counts
  the renderers using its PDF library, starting it for the first and shutting it down after the last.
  A renderer that fails to open (password, damaged file, not a PDF) is counted out twice, the second
  time by its finalizer, so the count ends one short and the library is shut down under an open
  document or never started for the next.
  - The count cannot be corrected, so it is offset. A one-page document of the engine's own is opened
    before the real one. If the real one opens, it is closed again, and if not, it is never closed,
    standing for the count the finalizer is about to take away.
- **Every call into a renderer or a page takes one lock.** The PDF library is not made for two threads
  and Android 7 does not keep them apart, so two renderers drawing text at once corrupt the font cache
  they share. The engine's own two renderers suffice, and so do two previews.
  - `PdfRenderers.use` opens, hands over and closes a renderer under that lock, for the app's one-off
    uses. The engine keeps its renderers, so `PdfDocumentManager` and `PageRenderer` take the lock
    call by call, as the platform itself does from Android 8.

### Gestures

`PdfGestures` is one state machine, so gestures hand over to each other without dead frames. It covers
pan, fling, pinch, double tap, quick scale (double tap and drag), tap and long press.

- **Nested scroll and overscroll.** Pan deltas go through nested scrolling, which the app's bars watch,
  and drive the platform's overscroll stretch.
- **Rubber-band zoom.** Zoom beyond the limits is resisted logarithmically and springs back on release.
- **The viewer yields to its overlay (E2).** Overlay children see events first. If one consumes a
  down, or any event while the viewer is undecided, the gesture is the child's and the pages do not
  move, which keeps selection handles and link previews draggable and tappable.

## Extension points

The only ways the app extends the engine. New engine API stays as generic as these.

- **E3 · `PdfInteractionHandler` claims gestures.** `onLongPress(event)` returns `true` to claim the
  gesture, and the finger's movement then goes to `onDrag` while nothing pans, pinches or flings
  (`onDragEnd` always runs, also on cancellation). `claimsTap(event)` and `onTap(event)` deliver a
  claimed tap at once, without waiting to see whether a double tap follows, and elsewhere double tap
  still zooms.
- **E4 · `PdfOverlayScope` is the overlay's receiver.** A `BoxScope` that draws on every visible page
  (`DrawOnPages`, clipped to each page), places an element at a point on a page
  (`Modifier.anchorTo(page, position, alignment, stayInside)`) and sizes an element to an area of a
  page (`Modifier.coverArea(page, area)`). Positions are page-normalized (`[0,1]²`, as displayed) and
  follow pan and zoom in the draw, placement and measure phases, never recomposing.
- **E5 · `animateScrollTo(page, position)`.** Brings a page point to the start of the content area,
  where readers put a link's target. The other axis moves only if the point would be off screen, and
  the target is clamped first, so the animation stops where the document ends.

## Reading position

Pan values mean nothing once the viewport or page sizes change, so the engine keeps positions as a
`PageAnchor`, a page plus a fraction along it.

- **The anchor is the centre of the content area**, which is also where the current page is read.
  Anchoring at the top edge would change the current page across a rotation.
- **Restoring after recreation (E1).** The saver stores the anchor and the zoom, and the position is
  applied only once the document is laid out, since the first load would lose it.
- **The host can keep it longer.** `PdfViewerState.readingPosition` is the anchor as a public
  `PdfReadingPosition`, and `rememberPdfViewerState(initialPosition = …)` opens a document at one
  through the path a restored position takes. Where and how long it is kept is the host's business,
  and a position past the end opens on the last page.
- **Layout changes without recreation** (a resize, a rotation the activity handles, a new fit mode or
  padding) take the anchor before and return to it after, only when page sizes actually change, so a
  zoomed page panned sideways is not re-centred when only the height changes.
- **Content padding (E6).** `PdfLayoutSpec.contentPadding` is space kept clear for the host's bars.
  Pages fit and settle inside it and still draw underneath while scrolling, like `LazyColumn`'s
  padding, and the bars never resize the viewport, which would relay the document out on every frame
  of their animation.

**Known limit.** Across the scroll axis the position is not restored, so a zoomed document comes back
centred horizontally.

## Tests

- **JVM.** Layout geometry (`PageLayoutSnapshotTest`), tile planning, zoom steps, the viewport
  coordinator and load-error classification.
- **Instrumented.** Fixtures (`PdfFixturesTest`), what Android 7's renderer does not survive
  (`PdfRenderersTest`, only meaningful on API 24 and 25), restoration and layout changes, the reading
  position a host reads and starts from (`PdfReadingPositionTest`), content padding, gestures and
  their consumption, the three extension points, scroll-to, load errors, and what the platform's
  content APIs report (`PlatformContentTest`).

See [testing.md](testing.md).
