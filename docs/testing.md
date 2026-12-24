<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Testing

What is tested where, how the tests are written and run, and what still has to be checked by hand.
Read it before adding a test or cutting a release. CI runs only the JVM tests ([ci.md](ci.md)).

## What is tested where

| Module | JVM (`src/test`) | On a device (`src/androidTest`) |
|---|---|---|
| `:app` | that every key serializes, which document the list highlights, the requests from outside the UI, the widgets' entry | the platform content provider against the fixtures; saving and deleting a scan through the whole graph; the file provider, which reads the graph; the store's screenshots (skipped in any other run) |
| `:library:domain`, `:library:data` | use cases; the path a migration gives an old document, search ranking, layered content, the backup's archive and a sample of each version of its format | the catalogue: migrations from every exported schema, a migrated schema against a new one, the triggers, search, the repositories, storage, thumbnails, searching a storage app's folders, and a library before and after being backed up and restored |
| `:feature:*` | ViewModels, the D2 settings table, link resolution, selection decisions, what a widget shows for its size and what it lists | `:feature:widgets`: the widgets' views, inflated as a launcher does |
| `:core:*` | navigation rules and scene strategies, the theme's transitions, `BaseViewModel` | none |
| `:content:platform` | text splitting | none |
| `:composepdf` | layout geometry, tile planning, zoom steps, viewport, load-error classification | fixtures, restoration, layout changes, content padding, gestures, extension points, scroll-to, load errors, platform content APIs |
| `:content:api` | selection (carets, runs, layouts, right-to-left, across pages) and text search | none |
| `:scanner:mlkit` | the scan result decision table, the activity-result host and process death | none |

- **Decisions are pure and go on the JVM.** What a touch selects, what a link does and what a result
  means need no device.
- **Device tests check what only the platform can answer.** That is what `PdfRenderer` reports, how
  Compose delivers gestures, how the engine draws, and what the device's SQLite does with a query,
  a trigger or a migration.
- **A port is tested with a fake**, never with a mock of the framework.

## Conventions

- **A test sits in the package of the class it tests**, so it reaches `internal` code and is found
  beside it.
- **Shared doubles and fixtures live in one place**, and are not copied.
  - `:library:testing`, which every module's tests may depend on, holds `FakeDocumentStorage`,
    `FakeDocumentsRepository`, `FakeDocumentThumbnails`, `FakeSearchIndex`, `testDocument`,
    `FakePageContentProvider` and `textPage`.
  - `:library:data` on a device has `MigrationTestSupport.kt`, which builds an old catalogue
    version from its exported schema and fills it with rows as that version stored them.
  - `:core:navigation` on the JVM has `StandInKeys.kt`, keys shaped like the app's, so navigation is
    tested without the features that own the real ones.
  - `:composepdf` on the JVM has `layoutOf` and `threePages`, which build a `PageLayoutSnapshot` as
    the real layout does.
  - `:composepdf` on a device has `LongDocument` and `waitUntilLoaded` (`ViewerTestSupport.kt`) and
    the gesture timings (`GestureTimings.kt`).
- **Names say the behaviour.** The JVM uses backtick sentences. Device tests use camelCase because
  their names cannot hold spaces, and so does `:composepdf`, which is mostly device tests.
- **Comments explain why a case matters**, in the present tense ([comments.md](comments.md)).

## The device test that tests nothing

`StoreCaptureTest` (`:app`, package `store`) takes the app's screens for the Google Play
screenshots, which only a device can show over a sample library. It is skipped unless `storeCaptures=true` is passed, which only `scripts/store/capture.mjs` does, so
`connectedDebugAndroidTest` neither takes screenshots nor touches the status bar
([details](../scripts/store/README.md#the-apps-screens)). It starts the app's graph anew
(`appModules`, with the catalogue and settings replaced), so it must not share a run with the tests
that read the graph the app started.

## Running

```sh
./gradlew testDebugUnitTest   # every JVM test, in every module
./gradlew connectedDebugAndroidTest         # every module with device tests
./gradlew :composepdf:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=com.composepdf.gesture.PdfGesturesTest
```

- **Device tests run on every attached device**, and so does `installDebug`. A phone paired over
  wireless ADB counts even when nothing shows it, so target one with `ANDROID_SERIAL`
  (`ANDROID_SERIAL=emulator-5554`) and prefer the emulator unless a real device is needed.
- **The platform's text APIs need API 35 or later.** Tests that use them carry
  `@SdkSuppress(minSdkVersion = 35)`.
- **The catalogue's tests also run on API 24**, whose SQLite (3.9) is the oldest the app meets and
  can fail on SQL that works elsewhere. The AVD is a Google APIs image of API 24.
- **So do the widgets' tests**, because a launcher of that age refuses layout attributes a recent
  one takes and reports a widget's size differently ([widgets.md](widgets.md#tests)).
- **So do the tests that open PDFs.** Android 7's renderer crashes the process, and the whole run,
  after a document that fails to open or when two are drawn at once
  ([pdf-engine.md](pdf-engine.md#android-7)). A test opens its renderers through `PdfRenderers`, as
  the app does, or the first protected fixture takes down every test after it.
- **A run can pass without running anything.** If a copy of the app is already installed, the
  task's own install fails on API 24, no test runs and the build still succeeds. Uninstall
  `com.bobbyesp.docucraft.debug` and `com.bobbyesp.docucraft.debug.test` first, and read the number
  of tests in `app/build/outputs/androidTest-results/connected/debug/TEST-*.xml` rather than the
  build result.
- **To read an app file after a test**, pass
  `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true` and use
  `adb shell run-as <package> …`.

## Fixtures

The viewer's test PDFs and their `manifest.json`, with the expected position of every word and
link, are in `composepdf/src/androidTest/assets/fixtures/`. What each covers and how to regenerate
them is in [`testing/pdf-fixtures/README.md`](../testing/pdf-fixtures/README.md).

**Never commit a document with personal data as a fixture.** Build an equivalent with invented
content.

## Checking by hand on the emulator

Some behaviour only shows on a screen, such as selecting, handles, auto-scroll, link previews and
Custom Tabs.

```sh
adb -s emulator-5554 push composepdf/src/androidTest/assets/fixtures/text-and-links.pdf /sdcard/Download/
adb -s emulator-5554 shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/text-and-links.pdf
adb -s emulator-5554 shell content query --uri content://media/external/downloads --projection _id:_display_name
adb -s emulator-5554 shell am start -a android.intent.action.VIEW -t application/pdf \
    -d content://media/external/downloads/<id> --grant-read-uri-permission \
    -n com.bobbyesp.docucraft.debug/com.bobbyesp.docucraft.feature.pdfviewer.presentation.PdfViewerActivity
```

- **Use `input swipe` for a long press** and `input motionevent DOWN/MOVE/UP` for a drag that holds.
- **Find things with the accessibility dump** (`uiautomator dump`) rather than fixed coordinates,
  which drift because the viewer restores its scroll position. Each link on the page appears there
  as "Link: …".
- **Check what was copied** by pasting it into a text field, such as Settings' search, and reading
  the field back from the dump.
- **The system text toolbar is not in the dump**, so take a screenshot (`exec-out screencap -p`).
  After a reboot the downloads may be empty, so push the fixtures again.

## Device verification checklist

What the JVM tests and the emulator cannot show is checked on a phone and a tablet before a release.

- **Process death while scanning.** Kill the app during a scan, with and without "Don't keep
  activities", and before the scanner shows
  ([scanning.md](scanning.md#not-yet-verified-on-a-device)).
- **The whole viewer on a phone and a tablet**, with TalkBack end to end
  ([pdf-viewer.md](pdf-viewer.md)).
- **Opening a link with no Custom Tabs** ([text-and-links.md](text-and-links.md#opening-d4)).
- **The search toolbar above the keyboard below API 30**, where the keyboard's insets may not reach
  the activity ([pdf-viewer.md](pdf-viewer.md#search)).
- **A backup in a cloud app** made by hand, and restoring it on another phone ([backup.md](backup.md)).
- **An upgrade from catalogue version 4** with real documents, and the catalogue on API 24
  ([database.md](database.md)).
- **Text recognition below API 35** ([text-and-links.md](text-and-links.md#providers)).
