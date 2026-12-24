<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Analytics and crash reports

Docucraft reports a small set of usage events to Firebase Analytics and its crashes to Crashlytics.
Read this before logging a new event, changing what an event carries, or touching the Firebase
setup. The analytics stabilization is still pending ([README.md](README.md#status)), so this
document describes what the code does, including what it does not yet do.

## What is reported

- **Events say what the user did, never what the document is.** Every parameter in the catalogue is
  a count, a length or a fixed identifier. No event carries a document's name, title, text, uuid,
  location, or what the user typed. The README promises the same to users.
- **Crashlytics collects crashes on its own.** The app adds no custom keys, logs or user id. It
  records one kind of survived failure, an engine failure of a scan, through `ErrorReporter`, so
  that the cause (its class, message and stack trace) can be diagnosed there and not in an event.
- **Firebase's own automatic events and identifiers are on**, such as `first_open`, `session_start`
  and the app instance id. The app does not turn automatic screen tracking off.
- **There is no consent or opt-out.** No setting stops collection, and the app never calls
  `setAnalyticsCollectionEnabled`. Debug builds report too.

## How it works

| Piece | Where | Role |
|---|---|---|
| `AnalyticsHelper` | `:core:domain`, `repository/` | The port: `logEvent(AnalyticsEvent)`, and the extension `logScreenView(name)`. |
| `ErrorReporter` | `:core:domain`, `repository/` | The port for a failure the app survived: `recordNonFatal(cause)`. `CrashlyticsErrorReporter` in `:core:data` implements it. |
| `AnalyticsEvent` | `:core:domain`, `analytics/` | `type` and a list of `Param(key, value)`, both plain strings. `Types` and `ParamKeys` name the ones in use. |
| `FirebaseAnalyticsHelperImpl` | `:core:data`, `remote/analytics/` | Sends the event to Firebase, cutting a key to 40 characters and a value to 100. Also writes it to logcat with `Log.d("Analytics", …)`. |
| `analyticsModule` | `:core:data`, `di/AnalyticsModule.kt` | Binds `FirebaseAnalytics`, `FirebaseCrashlytics` and the two helpers as singletons. Registered in `App.kt`. |
| `LocalAnalyticsHelper` | `:core:ui`, `CompositionLocals.kt` | Gives a screen the helper. |

- **A ViewModel logs what it decides.** It takes `AnalyticsHelper` through its constructor, bound in
  its feature's Koin module. A screen uses `LocalAnalyticsHelper` only for what no ViewModel sees.
- **Both activities report.** `MainActivity` and `PdfViewerActivity` provide the same helper, so
  another app's PDF opened in the viewer logs the same events.
- **The helper is the swap point**, as for every port. Tests use a relaxed mock or a recording fake
  (`PdfViewerViewModelTest`), and the store screenshots bind a silent one (`StoreCaptureGraph`).

## Events

| Event | When | Parameters |
|---|---|---|
| `screen_view` | The viewer's ViewModel is created (a document opened), and the Settings button is pressed in Home | `screen_name`: `PdfViewer` or `Settings` |
| `scan_started` | The scanner is launched, from Home, a folder or the scan widget | none |
| `scan_completed` | A scan is saved to the catalogue | `page_count` |
| `scan_cancelled` | The user leaves the scanner | none |
| `scan_failed` | The scanner reports an error | `status`: `engine_unavailable`, `permission_denied`, `no_output_produced` or `engine_error`; `error_code`, only with `engine_error`, the engine's numeric status when it gives one |
| `document_shared` | A document is handed to the share sheet | none |
| `document_exported` | A document is saved to a place the user chose | none |
| `document_deleted` | A document is sent to the bin | none |
| `search_performed` | The query in the search screen changes and has at least 3 characters | `query_length` |
| `filter_applied` | Home's sort or filter changes | `sort_by` (such as `DATE_DESC`, from `SortOption`) for a sort, `filter_type` (`complex_filter`) for a filter |
| `pdf_viewer_setting_changed` | The fit mode or night mode is changed in the viewer | `setting_name` and `setting_value`: `fit_mode` with `WIDTH`, `HEIGHT`, `BOTH` or `PROPORTIONAL`, or `night_mode` with `true` or `false` |
| `backup_finished` | A backup made by hand ends | `status`: `created` or `failed`; `document_count`, only with `created` |
| `restore_finished` | The restoration of a backup ends | `status`: `restored`, `not_enough_space` or `failed`; with `restored`, `document_count` (the documents added) and `conflict_count` (the documents that differed) |
| `documents_imported` | An import ends or is cancelled | `status`: `complete`, `incomplete` (some could not be imported) or `cancelled`; `document_count`, the documents added |
| `selection_used` | Something is done to the documents selected in a list | `status`: `moved`, `tagged`, `untagged`, `favorited`, `unfavorited`, `shared` or `deleted`; `document_count`, how many they were |
| `automatic_backup_changed` | The automatic backup is turned on or off, or its folder or frequency changed | `setting_value`: `daily`, `weekly` or `monthly`, how often it runs, or `off` |

- **`search_performed` is logged on every change of the query**, so typing a word logs it once per
  character from the third on. It sends the length only.
- **`filter_applied` is logged for a sort too**, under the same event name.
- **The viewer's setting names and values are the engine's** (`ViewerFitMode` keeps the names
  analytics receives), so renaming one changes what is reported.
- **An engine failure is one status, `engine_error`, whatever its cause**, because the cause is
  free-form text from the scanning engine or the platform. Its detail goes to Crashlytics as a
  non-fatal, and `error_code` (Play Services' status code, a number) tells the failures apart in
  the event. The user still sees the message, through `StringProvider`.
- **Some constants have no caller.** `select_item`, `button_click`, `submit_rating`,
  `button_id`, `item_id`, `item_name`, `rating_type`, `rating_content` and `file_size` are declared in
  `AnalyticsEvent` and logged nowhere.

## Setting up Firebase

- **The Google services plugin needs `app/google-services.json`**, which is not in the repository
  (it is git-ignored). Without it the build, the unit tests and lint all fail. A developer registers
  `com.bobbyesp.docucraft` and `com.bobbyesp.docucraft.debug` in their own Firebase project.
- **CI writes a placeholder** (`.github/actions/setup-build`, input `firebase-placeholder`) with both
  package names and keys that reach nothing, so Gradle runs. Events logged by a CI run go nowhere.
- **A release brings the real file** from the `GOOGLE_SERVICES_JSON_BASE64` secret
  (`release.yml`, `firebase-placeholder: 'false'`).
- **The Firebase libraries are in `:app` and `:core:data`**, and the plugins (`google-gms` and
  `firebase-crashlytics`) only in `:app`. Versions come from the Firebase BoM in
  `gradle/libs.versions.toml`.

## Debugging

Debug builds have the application id `com.bobbyesp.docucraft.debug`.

- **Every event is written to logcat** by the helper in debug builds:
  `adb logcat -s Analytics`. R8 removes `Log.d` in release (`proguard-rules.pro`), so a release build
  logs nothing there.
- **To see events in Firebase's DebugView**, turn debug mode on for the app and off again afterwards.

```bash
adb shell setprop debug.firebase.analytics.app com.bobbyesp.docucraft.debug
adb shell setprop debug.firebase.analytics.app .none.
```

- **Firebase's own log** shows what the SDK sends:
  `adb shell setprop log.tag.FA VERBOSE`, then `adb logcat -s FA FA-SVC`.

## Adding an event

1. Reuse an event or a parameter if it already answers the question.
2. Add the type to `AnalyticsEvent.Types` and any new key to `ParamKeys`, in snake_case, within
   Firebase's limits of 40 characters for a name and 100 for a value. Avoid
   [reserved names](https://support.google.com/analytics/answer/9267744).
3. Log it from the ViewModel that decides the outcome, and assert it in that ViewModel's test
   (`HomeViewModelTest` and `DocumentSearchViewModelTest` verify the helper's call).
4. Send a count, a length or a fixed identifier. A value that comes from the user or from a document
   (a name, a title, a query, a path, an exception message) does not belong in an event.
5. Add the event to the catalogue above, and register a new parameter as a custom dimension in
   Google Analytics before it ships, because GA4 only fills it from the day it is registered.

Never rename or reuse a released event, parameter or value, because it splits its history. If a
new kind of data is collected, update the README's privacy statement and the Play Console's data
safety form.
