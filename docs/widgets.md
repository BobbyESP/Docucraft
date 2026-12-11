<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Home-screen widgets

The scan widget, which starts a scan from the home screen, and the recent documents widget, which
lists the documents used last. Read this before touching a widget, its layout or its receiver. The
code is in `:feature:widgets`, but the two receivers keep the package they were placed with,
`feature.docscanner.presentation.widgets`.

## How a widget is drawn

The launcher draws a widget in its own process from a `RemoteViews`, a layout id plus a short list of
instructions such as "set this text" or "open this when pressed". A layout can therefore use only the
views the platform allows there (`FrameLayout`, `LinearLayout`, `TextView`, `ImageView`, `ListView` and
a few more), and nothing of Compose. The app's side is an `AppWidgetProvider`, which the system calls
when a widget is placed or resized, after a restart and after an update. The process may start only for
that call and has a few seconds to answer.

## Why not Glance

Both reasons come from crashes of the released app.

- **Glance draws every update in a WorkManager worker** and cannot be told not to. Where WorkManager
  cannot start ([scanning.md](scanning.md#reading-the-text-of-pages)), every update would end the
  process.
- **Glance adds its own activities, receivers and services**, and one throws when started without the
  data Glance gives it. Nothing in the app can catch that.

The cost is not writing widgets as composables. The gain is that a widget showing nothing that changes
runs no code between being placed and being pressed.

## Rules

- **The receiver's class name is the widget's identity.** Renaming or moving it removes the widgets
  people placed.
- **A receiver never lets an exception out.** It would end the process, and a widget is the one part
  of the app that runs when the user is not looking.
- **A press opens an activity directly** (`PendingIntent.getActivity`), because a press through a
  receiver can be refused as a background launch and then does nothing.
- **Every press is built in `WidgetIntents`.** Two pending intents that differ only in their extras are
  the same to the system, so a press naming a document also carries its uuid in the Intent's data.
- **There is no periodic update** (`updatePeriodMillis="0"`). The app updates a widget whose content
  changes when it does.
- **What a widget shows is chosen from its size, in plain logic** (`ScanWidgetLayout`,
  `RecentWidgetLayout`). From Android 12 the launcher reports every size and gets views for each, and
  before that it reports a range and gets portrait and landscape views. `WidgetSizes` reads either.
- **Every word is set by the receiver** (`setTextViewText`, `setContentDescription`), never left to
  `android:text`. The launcher reads a layout's strings in the system language while the app can have
  its own (Android 13+), and mixing them would show two languages at once. A language change redraws
  the widgets through `ACTION_LOCALE_CHANGED`, which the system also sends for the app's own language.
- **A title that may not fit shrinks before it is cut** (`autoSizeTextType`, Android 8+), since the
  scan widget's title is much longer outside English in a space of two cells.
- **Colors are `widget_*` resources.** They are the wallpaper's on Android 12+ (`values-v31`,
  `values-night-v31`) and the app's default palette before that. A widget cannot follow the color
  picked in settings, since the launcher draws it from resources.
- **An icon is tinted with `android:tint`**, and the layout tells lint (`UseAppTint`), because the
  launcher inflates the layout without AppCompat and would ignore `app:tint`.
- **Corners are `@dimen/widget_corner_radius`**, and each layout's root is `@android:id/background`,
  which the launcher animates from when the widget opens the app.

## What a press asks for

A widget asks `MainActivity` with one of the Intents in `EntryIntents.kt`, to start a scan, open a
document or open the search ([navigation.md](navigation.md#requests-from-outside-the-ui)). The activity
is exported, so these are not only the widgets' to send, and none carries more than a document's uuid,
which is only looked up in the catalogue.

## Widgets that show the library

A widget is a picture the launcher keeps, so one that lists documents must be told when the library
changes. Three pieces do it, and none knows what a widget looks like.

- **`ObserveWidgetDocumentsUseCase`** gives the library's own documents, used last, as
  `WidgetDocument`. It is narrower than Recents. Another app's document is left out because anyone
  holding the phone can read a home screen, and one whose file is missing is left out because a row has
  no room to say why it would not open.
- **`KeepWidgetsCurrentUseCase`**, started by `App`, asks for a refresh once what a widget lists has
  changed and stayed still for a moment. Saving a scan writes the document several times, and each
  refresh is the launcher redrawing every widget.
- **`HomeScreenWidgets`** is the port it asks. `AppWidgetHomeScreenWidgets` sends each library widget's
  receiver the same update broadcast the system sends, so one piece of code draws a widget whoever
  asks. The receivers are listed where it is bound, in `WidgetsModule`.

## The recent documents widget

`RecentDocumentsWidgetRenderer` reads the documents, loads their previews and sends the launcher the
views that `RecentDocumentsWidgetViews` builds. Because it reads the library, the receiver asks the
system to wait (`goAsync`) and gives up before its few seconds run out, leaving the widget as it was.

- **It does not scroll.** It shows the rows that fit its height (`RecentWidgetLayout.rowsFor`). A
  scrolling list needs a service the launcher binds to, differently before and after Android 12, while
  rows that are part of the widget draw the same way everywhere.
- **A row shows a date, never "2 hours ago".** The widget is drawn when the library changes, so a
  relative time would go on saying what was true then. It also shows the first page, the name and the
  page count.
- **Previews come from `DocumentThumbnails`**, made small and rounded with the app's image loader. One
  not ready in time is left out and its row shows a placeholder.
- **Presses.** A row opens its document, the header's buttons open the search and start a scan, and the
  title opens the app as it was left. With no document to list it says so and the scan button remains.
- **The widget picker shows rows naming no document** (`widget_recents_preview`), since a picker cannot
  be given the library and an invented name would need writing in every language.

## The scan widget

`ScanDocumentWidgetReceiver` sends `ACTION_SCAN_DOCUMENT` to `MainActivity`, which
[scanning.md](scanning.md#entry-points) follows. `ScanWidgetViews` picks one of three layouts.

| Layout | When | Shows |
|---|---|---|
| `widget_scan_small` | Narrower than two cells | The icon |
| `widget_scan_wide` | Two cells wide or more, one tall | The icon and the title |
| `widget_scan_large` | Two cells or more each way | The title, and the button in the corner |

## Tests

- **Sizes, lists and presses are plain code tested on the JVM.** `ScanWidgetLayoutTest`,
  `RecentWidgetLayoutTest`, `WidgetUseCasesTest`, and the requests a press becomes (`ScanRequestBusTest`,
  `LibraryEntryRequestsTest`, `EnterFromHomeTest`).
- **The views are inflated on a device as a launcher inflates them** (`WidgetViewsTest`), because a
  layout using something a launcher refuses compiles, installs and shows "Can't load widget". The views
  are built apart from the receivers so a test needs no placed widget, and it also applies an update
  over views already inflated, which is how leftover rows would show.
- **`WidgetSizesTest`** reads what a launcher says about size in both ways it is said, and
  **`WidgetRegistrationTest`** writes the receivers' names out so it fails when one is renamed or
  moved, and checks that each press is a pending intent of its own.
- **They run on API 24 as well as a recent version** ([testing.md](testing.md#running)), because what a
  launcher accepts in a layout and how it reports sizes are what changed between them.
- **No test sees the widget on a home screen.** Its colors over a wallpaper, its text in the space a
  launcher really gives it and a press are checked by hand, by placing it.
