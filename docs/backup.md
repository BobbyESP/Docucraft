<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Backing the library up

How the library is saved to a file and brought back, alone or on top of another library. Read this
before changing the format, what a restoration does or the automatic backup. The rules are in
`:library:domain` (`backup/`), the archive and the catalogue's side in `:library:data` (`backup/`)
and the screens in `:feature:backup`.

The system's own backup leaves the library out (DB8 in [database.md](database.md#decisions)), so this
is the only way a library survives a lost phone.

## The file

A backup is a ZIP called `Docucraft-<date>-<time>.zip`, with its entries in this order.

| Entry | Holds |
|---|---|
| `manifest.json` | What the file is, the version of the format, the oldest version that can read it, the app's version, the date and the counts |
| `catalogue.json` | Folders, tags and documents, with everything the user set and every date |
| `settings.json` | The preferences |
| `documents/<folder>/<name>.pdf` | The documents, under the names and folders the user sees |
| `text/<uuid>.json` | What text recognition read in a document, right after it, with where each word is |

- **The PDFs have readable names, so a backup is useful without the app.** `catalogue.json` says which
  document each one is. The name of an entry never decides where a file is written when it is
  restored, which is always `documents/<uuid>.pdf` with a uuid that was validated.
- **The format has its own classes** (`LibrarySnapshot`, `SettingsSnapshot`), not the database's, so a
  migration does not touch it. Enums are stored by name, and one this version does not know is left
  out instead of making the file unreadable.
- **The metadata goes first**, so what a backup holds is known by reading its start, however large it
  is. A PDF is stored as it is, because it is compressed inside already.
- **It is not encrypted**, and the screen says so.

### What is left out

- **Documents of other apps.** Only a reference to them is kept, and the permission behind it does not
  leave the phone.
- **What can be made again**, namely thumbnails and the text a PDF has of its own.
- **What is about the installation**, namely the onboarding and the automatic backup's folder.

### Changing the format

- **Adding a field** needs a default value and nothing else. Older apps ignore it.
- **A field is never renamed or removed**, nor given another meaning.
- **`BackupFormat.MINIMUM_READER_VERSION` rises only** when an older app would restore the file
  wrongly. That app then asks the user to update.
- **The sample in `library/data/src/test/resources/backup/` is never made again.** `EarlierBackupsTest`
  reads it as every version of the app has to. A new version of the format adds its own sample.

## Making one

`CreateBackupUseCase` reads the catalogue at one moment and writes straight to the place the user
chose, so it needs no space of its own.

- **It is done once it has been read back.** Every entry is read again and compared by its SHA-256, and
  anything that fails removes the file. A backup nobody checked is worse than none.
- **A document whose file is missing does not stop it.** It is listed without a file, and the user is
  told how many there are.
- **The hash of an older document is calculated when it is first needed** (`ReadLibraryUseCase`) and
  kept, which does not count as a change to the document.

## Restoring

`OpenBackupUseCase` reads the start of the file, `CompareBackupUseCase` compares the two libraries and
`RestorePlan.of` turns the differences and the user's choices into what to do. The three are pure or
only read, so the screen shows everything before anything changes. `RestoreBackupUseCase` carries it
out.

A document is the same one if it has the same uuid or, failing that, the same content.

| | What is done |
|---|---|
| Only in the backup | Added |
| Only here | Left as it is |
| The same in both | Skipped |
| Different in each | The user chooses the newest (unless told otherwise), mine, the backup's, or both |
| Here without its file, which the backup has | Its file comes back |
| In the bin here, in the library of the backup | Comes back from the bin, unless the user turns that off |
| In the bin of the backup, not here | Goes to the bin, with its 30 days from today |
| The same folder, by uuid or by name in the same place | They become one, in its place here |
| The same tag, by uuid or by name | They become one, with the color it has here unless the backup's is chosen |

- **Restoring never deletes a document.** There is no mode that replaces the library, and on an empty
  one the result is already what the backup had. A file is named after its document, so a uuid that
  is taken here is never written to, whatever the comparison said (`BackupCatalogue.holds`).
- **The preferences are a choice of their own**, on from the start only when the library is empty.
- **Each document is its file first and the catalogue after**, as when a scan is saved. One that was
  interrupted leaves whole documents, and restoring the same file again goes on from there, because
  what is already here is found to be the same. Keeping both gives the copy a uuid that depends on the
  version it comes from, so it is not added twice either.
- **Tagging counts as a change to a document** (`updated_at`), or the newest would be the wrong one.
- **The file is not trusted.** The JSON has a size limit, a document has to match its hash, the free
  space is checked first, and folders inside themselves, repeated uuids and names out of place are
  put right by the comparison. A damaged PDF is named in the report and the rest go on.

## The automatic backup

It is off until the user picks a folder. `RunAutomaticBackupUseCase` has a turn every day, whatever the
frequency (weekly unless changed), and decides there whether to use it, so one that failed is tried
again the next day.

- **Nothing is written if nothing changed** since the last one.
- **It writes under an unfinished name** and takes its own after being checked. Only then do the oldest
  go, down to the number the user keeps (3), and **only the ones it wrote itself**.
- **A failure is told in the backup's screen and with a message the next time the app is opened**
  (`AutomaticBackupNotice`). The app asks for no permission to notify.
- **`AutomaticBackupWorker` never moves or changes its name**, because WorkManager stores it. Where
  WorkManager cannot start, the turn is each start of the app.
- **The system stops background work after 10 minutes**, so a very large library may only fit in a
  backup made by hand. One that was interrupted waits at least 12 hours.
- **A cloud app may not offer its folders** to be written in, as Google Drive does not, though it can
  be the place of a backup made by hand. The screen recommends keeping one out of the phone.

## The screens

`BackupSession` is process-wide and holds the backup being made and the one being restored, so leaving
the screen stops neither and a `NavKey` carries only the uuid of a document. If the system kills the
app, the user picks the file again. `BackupLock` lets only one of the two run at a time, the automatic
backup included.

The user gets there from Settings, and *Restore a backup* is also in Home while the library is empty.

## Tests

- `RestorePlanTest` has the table above, row by row, and `BackupUseCasesTest` and `AutomaticBackupTest`
  the order of the steps and what a failure leaves.
- `ZipBackupArchiveTest` has cut and altered files, and `EarlierBackupsTest` the sample.
- `BackupRoundTripTest` runs on a device, API 24 included, and compares a library before and after
  being restored on an empty catalogue.
