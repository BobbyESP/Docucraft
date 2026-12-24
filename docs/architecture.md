<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Architecture

How the app is put together, and why. Where each piece lives is in [`AGENTS.md`](../AGENTS.md), and
each subsystem has its own document, listed in the [index](README.md).

## Modules

```
:app  the shell ─────────────┬──> :feature:home, :search, :organization, :bin, :scan,
  │                          │      :document-actions, :pdfviewer, :settings, :backup, :importing, :widgets
  │                          │        (never another feature)
  │                          ├──> :library:ui ──> :library:domain   (plain Kotlin)
  │                          ├──> :library:data ──> :library:domain, :core:data
  │                          └──> :core:ui ──> :core:navigation ──> :core:designsystem ──> :core:domain
  │
  └──> engines, bound only here: :scanner:mlkit ──> :scanner:api
                                 :content:platform, :content:mlkit ──> :content:api
                                 :composepdf
```

The module graph and the build that checks it enforce what conventions would only ask for.

- **Domains are plain Kotlin.** `:core:domain` and `:library:domain` are JVM modules, so an Android
  or Compose import does not compile and every rule they hold is testable on the JVM.
- **Screens do not reach storage.** Only the app depends on `:library:data` and `:core:data`, and a
  feature sees the catalogue through the ports of `:library:domain`, bound by the app's DI.
- **Features do not know each other.** A feature opens another by a key, and those keys live in
  `:core:navigation`, which every feature depends on. Two features that open each other, as Home
  and folders do by way of the document actions, would otherwise be a cycle Gradle refuses. Keys
  are plain data, uuids at most, so one place for all of them costs nothing, and a change inside a
  feature recompiles that feature and the app, nothing else.
- **The build refuses what breaks these rules.** Every feature applies `docucraft.android.feature`,
  which lists what a feature may depend on, namely `:core:*` and `:library:*` except their `:data`,
  the engines' contracts (`*:api`) and `:composepdf`. Anything else fails the build with the rule it
  breaks. Because it is a list of what is allowed, a new module is refused until someone decides a
  feature may see it.
- **Engines are replaceable.** `:scanner:mlkit` and `:content:mlkit` depend on ML Kit as
  `implementation`, and `:content:platform` is the only module using the platform's content APIs.
  Only the app names them, in `DocumentScannerModule` and `PageContentModule`, so swapping an engine
  means another module and one line of DI. An engine is a folder with its contract (`:api`) beside
  its implementations, so the name alone tells a feature what it may see.
- **The engine stays generic.** `:composepdf` knows nothing of the app, neither text nor links nor
  Koin. The viewer extends it through public hooks ([pdf-engine.md](pdf-engine.md)).

A module's code lives under its namespace (`core.ui`, `library.data`, `feature.home`…), so a package
names its module. Four classes keep their old package (`feature.docscanner.*`) because their names
are stored outside the code, and for the same reason `AutomaticBackupWorker` stays where it is. The widgets people placed know their receivers by name, and WorkManager
stores the class of queued work, so a new name would remove the widgets or leave the work failing.

The build logic is the included build `build-logic`, with one convention plugin per kind of module
(Android library, Compose, feature, Room, plain Kotlin), so a module's build file names only what is
its own.

## Layers inside a feature

```
presentation   screen ─ intents ─> ViewModel ─ state/effects ─> screen
                                       │
domain         use cases ─ ports (interfaces) ─ models          plain Kotlin
                                       │
data           port implementations: Room, DataStore, files, platform APIs, other apps
```

- **The domain is plain Kotlin.** A location is a `ContentRef` (a URI as a string), never an
  `android.net.Uri`, which cannot be built in a plain JVM test. A model is not annotated for
  Compose, because strong skipping (on by default) lets a composable that takes it skip when the
  instance is the same.
- **Anything the framework does goes behind a port.** The interface lives in the domain and is
  implemented in data (`DocumentStorage`, `SearchIndex`, `DocumentSharer`, `LinkOpener`,
  `PageContentProvider`, `DocumentScanner`…), and tests use fakes, not mocks of the framework.
- **A port that needs an `Activity`** (printing, opening a link) is a Koin `factory` given the
  activity through `parametersOf`. The ViewModel emits an effect, and the screen, which has the
  activity, calls the port.

### Results, not exceptions

When the user can cause it, or it is simply how things are, the answer is a sealed result. A
cancelled scan or export, a page that is only an image, a device too old to read a PDF's text and a
link not safe to open are `ScanOutcome`, `ExportOutcome`, `PageContentResult` and `LinkAction`. A
generic `Result<T>` would put "the user changed their mind" in the same bucket as "the disk is
full".

## ViewModels (MVI)

Every screen's ViewModel extends `core/ui/viewmodel/BaseViewModel<Intent, State, Effect>`.

| Channel | For | When nobody is listening |
|---|---|---|
| `state` (`StateFlow`) | what the screen shows | always has a value |
| `effects` (`SharedFlow`, no replay) | commands for whoever is on screen *now*: print, open a link, scroll | **dropped** |
| `defaultEvents` (buffered `Channel`) | messages for the user | **kept** until shown |

The asymmetry is deliberate, since a lost message is a silent failure, while a command carried out
later, against whatever the user is doing by then, is a wrong action.

- **ViewModels never hold a `Context`.** Text comes from `StringProvider`.
- **UI-only state stays in the composition.** Scroll, zoom and whether bars show are not the
  ViewModel's, and the viewer's `PdfViewerState` is to a PDF what `LazyListState` is to a list.
- **What must survive process death goes in the entry's `SavedStateHandle`.** Navigation 3's entry
  decorators give each destination its own ViewModel and saved state.

## Dependency injection

Koin, started in `App.kt`. Each feature binds its ViewModels in a module of its own, the library
binds its ports in `:library:data`, and the app binds app-wide services and the engines. A new
module is added to the list in `App.kt`.

**Swapping an implementation is always one binding.** That holds for the scanner
(`DocumentScannerModule.kt`), for where page text comes from (`PageContentModule.kt`) and for how the
library is searched (the `SearchIndex` binding in `ScannedDocumentModule.kt`). If a swap needs more,
the design is not finished.

## App-wide services in the UI

Composition locals in `core/ui/common/CompositionLocals.kt` (`LocalDarkTheme`,
`LocalSettingsRepository`, `LocalNotificationsService` and `LocalAnalyticsHelper`) give screens the
app's services without injecting them again.

## Theme

`DocucraftTheme` is Material 3 Expressive, with colors from the wallpaper or generated from the
user's seed color, and a packaged font for every default role. A theme change moves the scheme in a
fixed number of steps, a screen with a color of its own nests an accent theme, and components
animate their own state rather than theme colors. The rules and their reasons are in
[design-system.md](design-system.md#theme-rules), and the motion of a change in
[motion.md](motion.md#theme-transition).

### Blur

A surface floating over content that moves beneath it is frosted and an element floating over
content is lifted by a blur halo, both on Haze, and content that should be out of focus uses
`Modifier.blur`. Below Android 12 nothing blurs, and the halo needs Android 13. The APIs, tokens,
fallbacks and rules are in [blur.md](blur.md).

## Integrations

- **Firebase.** Analytics and Crashlytics sit behind `AnalyticsHelper`
  (`core/data/di/AnalyticsModule.kt`).
- **FileProvider.** `${applicationId}.fileprovider` serves every document the app shares. It is
  `CatalogueFileProvider`, which names a document as the catalogue does, not by its file.
