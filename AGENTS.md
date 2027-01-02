# AGENTS.md

Docucraft is a local-first Android app. It scans documents to PDF with ML Kit, keeps them in a
local catalogue, and reads PDFs, its own and any other app's, in an in-house viewer with text
selection and safe links. Nothing leaves the device unless the user shares it, and the app
reports how it is used through Firebase (see [docs/analytics.md](docs/analytics.md)).

This file is the map and the rules. How each part works, and why, is in [`docs/`](docs/README.md),
and each rule group below names the document to read before changing that area.

---

## 1. Modules

```
:app                                the shell: App, MainActivity, the one back stack, the engines' bindings
 ├─ :feature:<name>                 a feature's screens, ViewModels, its own domain and data if any, its DI
 ├─ :library:{domain,data,ui}        the catalogue: its rules, Room and files, the UI several features share
 ├─ :core:{domain,data,designsystem,navigation,ui}   :core:navigation also holds the keys features open each other by
 └─ engines: :composepdf, :scanner:{api,mlkit}, :content:{api,platform,mlkit}
```

| Module | What it is | Rule |
|---|---|---|
| `:app` | The shell: `App`, `MainActivity`, `DocucraftApp` (the back stack and `docucraftSections`), the requests from outside the UI, and the engines' bindings (`DocumentScannerModule`, `PageContentModule`). | Depends on everything; nothing depends on it. The only module that sees the engines' implementations. |
| `:feature:*` | `home`, `search`, `organization` (folders, tags), `bin`, `scan` (running a scan and its review), `document-actions`, `pdfviewer`, `settings`, `backup`, `importing`, `widgets`. Screens, ViewModels and a Koin module each; the viewer and the widgets also hold their own domain and data. | Depends on `:library:*` and `:core:*` (never their `:data`), the engines' `:api` and `:composepdf`, **never on another feature**: it opens another by a key of `:core:navigation`. `docucraft.android.feature` fails the build otherwise. |
| `:library:domain` | The catalogue's models, ports and use cases. | Plain Kotlin (JVM module). |
| `:library:data` | Room and its schemas (`library/data/schemas/`), files, thumbnails, the search index, text indexing, the bin's upkeep, the backups' archive. | Only `:app` depends on it. |
| `:library:ui` | UI several library features draw: a document's card, folder and tag badges, the details form, the search bar's button. | |
| `:library:testing` | Fakes of the library's ports, for every module's tests. | Test dependency only. |
| `:core:domain` | `SettingsRepository`, `StringProvider`, notifications and analytics ports, preferences models. | Plain Kotlin (JVM module). |
| `:core:data` | DataStore preferences, Firebase analytics. | Only `:app` and `:library:data` depend on it. |
| `:core:designsystem` | The theme, blur, shared components, fonts, and the strings used across modules. | Knows no feature and no navigation. |
| `:core:navigation` | `Navigator`, the display, overlay and pane strategies, transitions, and the keys features open each other by (`keys/`). | Keys are plain `@Serializable` `NavKey`s, with uuids at most. |
| `:core:ui` | `BaseViewModel` and its events, composition locals, in-app notifications, `MainViewModel`. | |
| `:composepdf` | The PDF engine: rendering, layout, gestures. Public API in `com.composepdf`, internals in `com.composepdf.internal`. | Generic. It knows pages, pixels and fingers, **never** text or links. |
| `:scanner:api` / `:scanner:mlkit` | The scanning contract, and ML Kit's implementation of it. | The contract is plain Kotlin with zero dependencies. ML Kit is an `implementation` dependency, so no ML Kit type leaves `:scanner:mlkit`. |
| `:content:api` / `:content:platform` / `:content:mlkit` | What is on a document's pages (words with their boxes, links) and the pure text-selection logic; the PDF's own text layer (API 35+); ML Kit's text recognition. | The contract is plain Kotlin. `:content:platform` is the only module that uses the platform's content APIs; no ML Kit type leaves `:content:mlkit`. |

- **A module's code lives under its namespace**, `com.bobbyesp.docucraft` plus the module's path
  (`core.designsystem`, `library.data`, `feature.documentactions`…), then the layer packages.
  Engines keep their own roots (`com.composepdf`, `com.bobbyesp.scanner`,
  `com.bobbyesp.documentcontent`), with the implementation's name after it.
- **An engine is a folder**, with its contract (`:api`) beside its implementations, each named after what
  it is built on. A feature may see an `:api`, never what is beside it.
- **Five classes never move or rename**, because the system stores their names: the widget receivers
  (`ScanDocumentWidgetReceiver`, `RecentDocumentsWidgetReceiver`) and the workers
  (`IndexDocumentWorker`, `LibraryMaintenanceWorker`), which stay in `feature.docscanner.*`, and
  `AutomaticBackupWorker`, in `library.data.backup`.
- **Build setup.** `build-logic` (an included build) holds the convention plugins every module
  applies instead of configuring Android or Kotlin itself: `docucraft.android.application` /
  `.library`, `docucraft.android.compose`, `docucraft.android.feature` (the only one a feature
  applies), `docucraft.android.room` and `docucraft.jvm.library` (which also answers to
  `testDebugUnitTest`). SDKs are in `ProjectConfig.kt` (minSdk 24, compile 37.2, target 37, Java 17),
  library versions in `gradle/libs.versions.toml`, the app's version in the root `build.gradle.kts`.

## 2. Where things live

Inside its namespace, a module is split into `domain/` (models, ports, use cases), `data/` (the
ports' implementations), `presentation/` (ViewModels, screens, components), `di/` and `navigation/`
(keys only that feature opens).

- **Koin.** A feature binds its ViewModels in its own module (`homeViewModels`, `pdfViewerModule`…),
  the library its ports in `ScannedDocumentModule` (`:library:data`), the app its services in
  `di/CoreModules.kt`. Every module is listed in `appModules` (`App.kt`).
- **Destinations.** Every one is registered in `docucraftSections` (`DocucraftApp.kt`); a feature
  registers only its own, in its section.
- **Resources** live in the module that uses them, or in the lowest module all users depend on
  (`:core:designsystem`, `:library:ui`), read through that module's `R` imported with an alias
  (`import …core.designsystem.R as DesignsystemR`).
- **Manifest components** are declared in their module's manifest (the viewer's activity and
  `<queries>`, the widgets' receivers, the file provider). The app's keeps the application,
  `MainActivity`, and WorkManager's startup override, which lint requires beside `App`.

## 3. Rules

### Layers (read [docs/architecture.md](docs/architecture.md))

- **Domains are plain Kotlin.** An Android or Compose import in `:core:domain` or `:library:domain`
  does not compile; a feature's own `domain/` follows the same rule by convention. Locations are
  `ContentRef` or URI strings, never `android.net.Uri`.
- **Business logic is a use case** in a `domain/usecase` package, bound in its module's Koin module.
- **Framework work goes behind a port** (`DocumentStorage`, `SearchIndex`, `DocumentSharer`,
  `LinkOpener`, `PageContentProvider`…), declared in the domain and implemented in data. A port that
  needs an `Activity` is a Koin `factory` taking it through `parametersOf(activity)`, called by the
  screen in response to an effect.
- **What the user can cause is a result, not an exception** (`ScanOutcome`, `ExportOutcome`,
  `PageContentResult`, `LinkAction`).
- **Test a port with a fake** from `:library:testing`, never with a mock of the framework.

### ViewModels

- **MVI on `BaseViewModel<Intent, State, Effect>`.** `state` is a `StateFlow`; `effects` are commands
  for whoever is on screen now and are dropped if nobody listens; `defaultEvents` are messages for
  the user, buffered until shown.
- **A ViewModel never holds a `Context`.** Text comes from `StringProvider`.
- **Pure UI state stays in the composition** (scroll, zoom, whether the viewer's bars show).
  `PdfViewerState` plays the role of a `LazyListState`.
- **What must survive process death goes in the `SavedStateHandle`** (`scan_in_flight`, the viewer's
  display settings). See [docs/performance.md](docs/performance.md#process-death).

### Navigation (read [docs/navigation.md](docs/navigation.md) and [docs/motion.md](docs/motion.md))

- **One back stack, one Navigation 3 `NavDisplay`** (`DocucraftApp.kt`, rendered by
  `DocucraftNavDisplay`). `PdfViewerActivity` reuses that display with its own stack.
- **Keys are typed and `@Serializable`.** A key one feature opens another by lives in
  `core/navigation/keys/`, one file per owning feature, and carries uuids at most. Keys nobody else
  opens stay in their feature (`HomeKey.kt`, the viewer's `ViewerKeys.kt`). **A key's class is never
  renamed or moved**, because the saved stack is read back by class name and a rename crashes only
  after a process death in release builds.
- **Features never touch the stack.** They get a `Navigator` (`goTo`, `goBack`, `goBackWhile`,
  `removeDestination`).
- **A sheet or dialog the user can reach, leave and come back to is a destination** on that same
  stack, and `OverlaySceneStrategy` chooses its container. **Never put a `NavDisplay` inside a sheet
  or dialog**, the decision that caused the most bugs here
  ([why](docs/navigation.md#modal-destinations)). Popups anchored to content, such as a dropdown or
  a link's preview, are UI state, not destinations.
- **A destination is told about its surroundings and never measures them.** `LocalPaneContext` says
  whether it shares the window, and `LocalOverlayContext` which container it landed in and whether
  it has room to stack (`hasRoomToStack`, never the orientation). Reading
  `currentWindowAdaptiveInfo`, the configuration or the orientation from a screen is a bug.
- **Transitions live in `NavigationMotion.kt`.** Screens contribute nothing to them; a shared element
  uses `SharedElementMotion` and `Modifier.sharedBoundsAcrossDestinations`, and a destination that
  interrupts the user uses `RisingMotion`.
- **What is done to several documents reads them from `DocumentSelection`**, never from a key
  ([why](docs/organization.md#several-documents-at-once)).
- **Anything outside the UI that needs a destination leaves a standing request** (`ScanRequestBus`,
  `LibraryEntryRequests`, `ViewerPageRequests`) that the shell acts on, never a one-shot event.
- **App-wide services reach the UI as composition locals** (`CompositionLocals.kt`).

### UI, theme and blur (read [docs/design-system.md](docs/design-system.md) before building or changing any UI)

- **Use the design system's components**, picked from the selection matrix in
  [docs/design-system.md](docs/design-system.md#component-selection), rather than restyling
  Material ones per screen. That document wins over the generic `material-3` skill.
- **A new overlay's body is `OverlayForm`**, and a message to the user goes through
  `LocalNotificationsService`, never a `Snackbar`.
- **Grouped rows use `segmentedListItemShapes(index, count)`** and are separated by the segmented
  gap, never by dividers.
- **A theme change moves the color scheme itself, in a fixed number of steps** (`ThemeTransition.kt`).
  Never pass `animate = true` to MaterialKolor, animate a `ColorScheme` frame by frame, or fade a
  picture of the screen.
- **A screen with a color of its own nests a theme** (`LabelColorTheme`, `DocucraftAccentTheme`); it
  never changes the app's.
- **Components animate their own state, never theme colors.** Animate a fraction and `lerp` between
  colors read from `MaterialTheme`; never `animateColorAsState` to a theme color.
- **A motion scheme returns the same spec object on every call**, or buttons jump to their pressed
  shape ([docs/motion.md](docs/motion.md)).
- **A color or icon the user picks is a key of a closed palette** (`LabelColor`, `FolderIcon`),
  never a color value or a resource id ([docs/organization.md](docs/organization.md#colors-and-icons)).
- **Color schemes are built only when their inputs change, off the main thread**, except the first.
- **A surface floating over moving content is frosted, not shadowed, and a floating element is
  lifted by a halo.** Read [docs/blur.md](docs/blur.md) before adding either. The `hazeSource` is a
  sibling of what frosts it, never an ancestor, and the list beneath takes the scaffold's padding as
  `contentPadding`. Where `isHaloSupported` is false the element keeps Material's shadow.

### Catalogue and files (read [docs/database.md](docs/database.md) and [docs/scanning.md](docs/scanning.md))

- **Nothing automatic deletes a document.** Deleting sends it to the bin
  (`MoveDocumentToBinUseCase`); only the bin deletes for good (`DeleteFromBinUseCase`), by the user
  or after 30 days. The reconciliation marks a missing file as not found and never removes the row.
- **`DocumentsDatabase`** (version 5, file `scanned_pdfs.db`) is built with
  `DocumentsDatabase.builder`, in tests too. A schema change bumps the version, adds a migration to
  `DocumentsDatabaseMigrations.kt` and commits the schema JSON. **Never a destructive fallback**, and
  a migration moves no files.
- **Rules the tables cannot state are triggers in `DatabaseTriggers.ALL`**, the one list used for a
  new database and by migrations (`SchemaParityTest` compares them).
- **A statement with a list of values gets it in parts of `MaxValuesPerStatement`**, inside one
  transaction, because SQLite takes 999 up to Android 11.
- **SQL runs on API 24's SQLite (3.9)**: no UPSERT, window functions, generated columns,
  `RENAME COLUMN`, or `WITH` inside a trigger.
- **Paths are stored relative to the files directory**, never as `FileProvider` URIs or absolute
  paths. Only `content://` locations are handed to another app (`canBeHandedOff`).

### Importing (read [docs/importing.md](docs/importing.md))

- **A folder of the device is read with one `DocumentsContract` query**, never with `DocumentFile`.
- **One file that fails never stops the rest**, and the originals are only read.

### Backups (read [docs/backup.md](docs/backup.md))

- **The format outlives the app.** A field of `LibrarySnapshot`, `SettingsSnapshot` or `BackupManifest`
  is never renamed or removed, and a new one has a default value. The sample in
  `library/data/src/test/resources/backup/` is never made again.
- **What the user can set goes in the backup.** A new column or preference of theirs needs its field in
  the snapshot, in `RoomBackupCatalogue` or `SettingsSnapshot`, and in the comparison if two versions
  of a document can differ in it.
- **Restoring never deletes a document**, and nothing of the file is trusted before it is checked.
- **The automatic backup removes only the files it wrote.**

### Scanner

- **The engine is swapped at one line**, the `DocumentScanner` binding in `DocumentScannerModule.kt`.
  ML Kit options are derived from a `ScanRequest` inside `MlKitDocumentScanner`.
- **Suggestions go behind `DocumentSuggester`** (none is bound yet). One runs only on text the
  document's pages gave, never when text recognition is off, and only proposes.

### Widgets (read [docs/widgets.md](docs/widgets.md))

- **Widgets are platform `RemoteViews`, never Glance.** A press opens an activity directly, no widget
  asks for a periodic update, and a receiver never lets an exception out.
- **A widget's views are built apart from its receiver** and inflated in `WidgetViewsTest`, on API 24
  too.
- **A widget that shows the library** lists `WidgetDocument`s and its receiver is in the
  `HomeScreenWidgets` binding, so `KeepWidgetsCurrentUseCase` redraws it.

### PDF viewer and engine (read [docs/pdf-engine.md](docs/pdf-engine.md), [docs/pdf-viewer.md](docs/pdf-viewer.md) and [docs/text-and-links.md](docs/text-and-links.md))

- **`:composepdf` stays generic.** Features plug in through `PdfInteractionHandler` (claim a long
  press or a tap) and `PdfOverlayScope` (`DrawOnPages`, `anchorTo`, `coverArea`), which follow pan and
  zoom without recomposing; never through internals.
- **A `PdfRenderer` is never built with its constructor**, in the app or a test. Use
  `PdfRenderers.open` or `PdfRenderers.use`, or Android 7 crashes in native code
  ([why](docs/pdf-engine.md#android-7)).
- **Page content is bound in `PageContentModule.kt`.** Text recognition is the user's choice per
  document (`ocr_enabled`), and nothing recognizes a page of a document that has it off. Below API 35
  every page is `Unsupported` (D1). The platform's content APIs are used only in
  `PlatformPageContentProvider`.
- **Selection logic is pure and tested in `:content:api`**; the UI only draws it.
- **Nothing opens from a PDF without `ResolveLinkUseCase`.** Only `http`, `https`, `mailto` and `tel`
  are followed, a web link shows the host a browser would really open, the preview comes first (D3),
  and opening goes through `LinkOpener` (D4). A new intent to another app needs its `<queries>` entry.
- **Display settings follow D2**, with optional app-wide defaults and otherwise per-document memory for the
  session; the factory setting is fit to width.

### Usage data (read [docs/analytics.md](docs/analytics.md) before adding an event)

- **How the app is used, never on what.** A parameter is a count, a length or a fixed identifier,
  never a document's name, title, text or path, a query, or an exception message.
- **A failure the app survived goes to `ErrorReporter`** (a Crashlytics non-fatal, with its cause),
  never into an event's parameters.
- **Log from the ViewModel that decides the outcome**, through `AnalyticsHelper`, and assert it in
  that ViewModel's test. A new event goes in the catalogue of `docs/analytics.md`, and a new
  parameter is registered in GA4 before it ships.
- **Names are history.** Never rename or reuse a released event, parameter or value; add another.

### Performance (read [docs/performance.md](docs/performance.md) before touching rendering, lists, images or background work)

- **Rendering is planned by the engine, never requested.** Bitmaps, tiles and caches have fixed
  bounds; change them only with the reasoning in [docs/performance.md](docs/performance.md#memory).
- **Page content is read where the reader stops**, the visible pages ±1 after 150 ms without
  movement, so a fling reads nothing on its way.
- **Background work goes through `WorkManagerGateway`**, which may answer `null` on a device where
  WorkManager cannot start; the work then runs in the app. WorkManager is never started at launch.
- **Saved state holds where the user was, not data.** Keys carry uuids at most, what the user types
  lives in `rememberSaveable`, and a write is never resumed after a process death.

### Known gaps, so they are not mistaken for regressions

- `PdfViewerActivity` advertises `http`/`https` PDFs but loads through the `ContentResolver`, so a
  remote PDF ends on the error screen.
- The platform never reports a PDF's internal links, so `InternalLinkReader` reads them from the file
  ([details](docs/text-and-links.md#internal-links-read-from-the-file)).
- A web link that spans two lines comes as one rectangle that may also cover nearby text.
- `./gradlew :app:lintDebug` fails on `NewApi` in `BlurHalo.kt` (`RuntimeShader.setFloatUniform`).

## 4. Build, test, verify

| What | Command (Windows: `.\gradlew.bat …`) |
|---|---|
| Debug APK | `./gradlew :app:assembleDebug` |
| Unit tests, every module | `./gradlew testDebugUnitTest` |
| Instrumented tests | `./gradlew connectedDebugAndroidTest` |
| Format, then verify | `./gradlew spotlessApply`, then `./gradlew spotlessCheck` |

- **Instrumented tests run on every attached device**, a wireless ADB phone included, and so does
  `installDebug`. Set `ANDROID_SERIAL` and prefer an emulator. See [docs/testing.md](docs/testing.md).
- **Test PDFs** are in `composepdf/src/androidTest/assets/fixtures/` with a `manifest.json`,
  regenerated by `testing/pdf-fixtures/generate_fixtures.py`. **Never commit a document with
  personal data** as a fixture.
- **Spotless** formats Kotlin, `build-logic` included, with ktfmt (Kotlin-lang style, its version
  fixed in `libs.versions.toml`) and adds the license header. Run it before every commit.
- **CI** (`ci.yml`) runs format, unit tests and the debug build on every pull request and on `main`;
  `release.yml` builds the signed APK and bundle by hand. See [docs/ci.md](docs/ci.md).
- **The Google Play listing** is written from `scripts/store` ([README](scripts/store/README.md)).

## 5. Conventions

- **Everything is in English**: code, comments, docs, commits. The app ships English plus twelve
  translations (`res/values-*`); a new string needs all of them, or lint fails on
  `MissingTranslation`.
- **Commits** follow `type(scope): summary` (`feat(pdfviewer): …`); the body explains why.
- **Comments and KDoc** explain why, not what, in fluent prose. Read
  [docs/comments.md](docs/comments.md) before writing them.
- **Docs describe the app as it is now.** When code changes, update the doc that describes it; start
  at [docs/README.md](docs/README.md).
- **Work happens by stabilization**, one subsystem at a time on a `refactor/<subsystem>` branch,
  following [the method](docs/README.md#how-a-subsystem-is-stabilized).

## 6. Release notes

Asked for a version's notes, write both from what changed since the previous release and from what
the user can notice. A release is the commit that sets `currentVersion` in the root
`build.gradle.kts` (`fix(build): update currentVersion to 1.2.0`), or its tag once there are tags. Read `git log <previous release>..HEAD` with the bodies, and `git diff --stat`. A change with no
visible effect goes in one line with the feature it serves.

Save them in one Markdown file in the Windows temp folder
(`$env:TEMP\docucraft-<version>-release-notes.md`): the GitHub notes first, then `---`, then the
Play block in a single `text` fence. Then give PowerShell to copy each part to the clipboard:

```powershell
# The GitHub notes (everything before the first ---)
(Get-Content "$env:TEMP\docucraft-<version>-release-notes.md" -Raw -Encoding UTF8) -split '(?m)^---\s*$' | Select-Object -First 1 | Set-Clipboard
# The Play block (the text fence, tags included)
$t = Get-Content "$env:TEMP\docucraft-<version>-release-notes.md" -Raw -Encoding UTF8
[regex]::Match($t, '(?s)\x60{3}text\r?\n(.*?)\r?\n\x60{3}').Groups[1].Value | Set-Clipboard
```

### GitHub release

English only. The title is `# Docucraft <version>`, then one sentence saying what kind of release
it is. Sections, in this order and only those that apply: `## Highlights` (a big release, with `###`
groups), `## New`, `## Improved`, `## Fixed`, `## Breaking changes`. Each item is a bullet that
starts with a bold phrase naming the change, then what the user sees; a fix says when the problem
happened. End with the issues link and the changelog link:

```markdown
# Docucraft 1.2.0

A feature release.

## New
- **Search inside a document.** The viewer's search button finds every match, page by page, …

Found a problem? [Open an issue](https://github.com/BobbyESP/Docucraft/issues).

**Full Changelog**: https://github.com/BobbyESP/Docucraft/compare/v1.1.0...v1.2.0
```

### Google Play "What's new"

Written in every language the app ships, English included, one tag per language, all in one block
pasted as it is into Play Console:

```text
<en-US>
• New: …
• Fixed …
</en-US>
<es-ES>
…
</es-ES>
```

- **Tags, in this order**, from `scripts/store/locales.json`: `en-US`, `es-ES`, `fr-FR`, `de-DE`,
  `it-IT`, `pt-BR`, `nl-NL`, `ar`, `hi-IN`, `ja-JP`, `ko-KR`, `ru-RU`, `zh-CN`.
- **At most 500 characters per language**, tags not counted. Check each one (PowerShell `.Length`),
  since French and Spanish run longest.
- **Three or four bullets starting with `• `**: the main change, the other improvements, the fix.
  Much shorter than the GitHub notes, with no sections, bold or technical detail.
- **Name a screen or an action as the app does**, copied from that language's `strings.xml`, never
  translated again.
- Say in the reply that the translations are not reviewed by a native speaker.
