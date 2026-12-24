<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# The catalogue's database

What the catalogue keeps, the rules it keeps it by, and the decisions behind both. Read this before
changing a table, a migration, the bin or the upkeep. The code is in `:library:data` (`db/` and the
repositories over it) with the ports in `:library:domain`. How documents get in is in
[scanning.md](scanning.md), and how they are arranged in [organization.md](organization.md).

## What is kept

`DocumentsDatabase` is at version 5, in `scanned_pdfs.db`. The file keeps the name it had when the
catalogue was a list of scans, because under another name the app would open an empty database beside
the real one.

| Table | One row is | Why a table of its own |
|---|---|---|
| `documents` | A document the app keeps (`MANAGED`) or one of another app that is only referred to (`LINKED`) | Recents lists both, so one table has a `custody` column |
| `document_activity` | Last opened, last activity, reading position, whether the file was reached | Reading writes it, and in `documents` each write would re-index the document and make every list emit |
| `pages` | A page and how far reading its text has got | A search says which page matched |
| `page_texts` | The text of a page and its origin, embedded or recognized | Recognized text is deleted on its own when recognition is turned off |
| `page_layouts` | Where each word of a recognized page is | Only the viewer wants it, and it is large |
| `folders` | A folder, with its parent | |
| `tags`, `document_tags` | A tag, and which documents carry it | |
| `documents_fts`, `page_texts_fts` | Full-text indexes over what a document is called and what its pages say | FTS4, kept in step by triggers |

Two views complete it. `library_documents` is the kept documents not in the bin, which almost every
query wants, and `document_text_status` is how much of a document has been read.

- **A document is identified by its `uuid`**, which never changes. The row id never leaves the data
  layer.
- **A file is named after its uuid** (`documents/<uuid>.pdf`) and the catalogue keeps the path relative
  to the files directory, never a `FileProvider` URI or an absolute path. Renaming touches no file,
  documents never collide, and the database stays valid if the app's directory moves. Older documents
  stay in `scans/pdf/`.
- **Column names are the schema**, in English (DB11), and `mapper/DocumentMapper.kt` translates them to
  the domain's `Document`.

## Rules the tables cannot state

Room cannot declare a `CHECK`, so what a table cannot say is a trigger in `DatabaseTriggers.ALL`. It
is the one list that a new database is created with and a migration applies, so the two cannot
differ, and `SchemaParityTest` compares them.

- **Custody is consistent.** A `MANAGED` document has a file path and an origin. A `LINKED` one has a
  URI and none of what only a kept document has: a folder, a favorite mark, text recognition or a
  date in the bin.
- **Only kept documents are tagged.**
- **A folder is not its own parent, and no two siblings share a normalized name**, the root's
  included, because a `UNIQUE` index does not see two `NULL` parents as equal.
- **A repository checks a rule and changes in one transaction.** What the user can cause comes back as
  an answer (`FolderChange`, `TagChange`), with the triggers as the net under it. A longer loop of
  folders is stopped by the repository (`FolderTree.wouldContainItself`), since a trigger cannot walk
  ancestors in SQLite 3.9.
- **The SQL runs on API 24's SQLite (3.9).** There is no UPSERT, window function, generated column or
  `RENAME COLUMN`, and no `WITH` inside a trigger.

## Migrations

They are in `DocumentsDatabaseMigrations.kt`, with schemas exported to `library/data/schemas/`. A
schema change means bumping the version, adding the migration and committing the new schema JSON.

- **No destructive fallback.** A version nothing migrates from stops the app instead of emptying the
  library. Build the database with `DocumentsDatabase.builder`, in tests too.
- **A migration keeps every document and its uuid** and only touches the database, moving no file.
- **An old migration is written against a frozen schema.** `Migration4To5` uses `SchemaVersion5`, so a
  later change to an entity cannot change what it does.

## The life of a document

```
            save, import                    delete                    30 days, or emptied
  nothing ───────────────▶ in the library ─────────▶ in the bin ─────────────────────▶ gone
                                  ▲                       │
                                  └────── restore ────────┘
```

**Deleting is reversible, and nothing automatic deletes a document of the library.** Every process
below answers to that invariant.

- **Deleting sends a document to the bin** (`MoveDocumentToBinUseCase`). Only `trashed_at` is written,
  so it keeps its folder, tags, text and file. It leaves the library, search and Recents, which read
  `library_documents` or filter on `trashed_at`, and `observeDocument` emits `null` for it, which
  closes a viewer or sheet open on it.
- **Restoring returns it to the folder it is in** (`RestoreDocumentUseCase`). That folder exists,
  because deleting a folder moves what it holds, the bin's documents too, to the folder above. Its
  text is not read while in the bin, so restoring queues it to be read.
- **Only the bin deletes for good** (`DeleteFromBinUseCase`), by the user (one document or the whole
  bin) or after `BinRetention.DAYS`. The statement (`DocumentDao.deleteFromBin`) matches only a
  document in the bin, so no caller can reach the library with it. The row goes first, cascading to
  its activity, pages, text, layouts and tags, then the file unless another document still has it,
  then the previews. A row pointing at a missing file is visible to the user while a file nothing
  points at is not, and the reconciliation removes it.
- **Deleting a folder deletes no document** (`FoldersRepository.delete`). Deleting it with what it
  holds is another action, asked for by name (`deleteWithContents`), and its documents go to the bin,
  not further.

Restoring a backup adds and changes documents and deletes none ([backup.md](backup.md#restoring)).

## Upkeep

`WorkManagerLibraryMaintenance` (`LibraryMaintenance`) schedules two independent steps daily, from
`App`.

- **Purge.** `PurgeExpiredBinUseCase` deletes what has been in the bin for 30 days.
- **Reconciliation.** `ReconcileStorageUseCase` makes the catalogue and the files agree.
  - **A file no document refers to** is removed once it is a day old. A document is stored before it
    is catalogued, so a new file without a row may be one being saved now, while an old one comes from
    a save that died half way or a delete that could not remove its file.
  - **A document whose file is missing** is marked `NOT_FOUND` in `document_activity` and shown faded
    with *File not found*, and it is available again if the file returns. It is never deleted, because
    the file may come back (the app restored on another device without its files) and deleting is the
    user's decision.
  - **Previews are a cache**, so those of documents that are gone are dropped.

## Decisions

Named in code comments as DB1 to DB11, apart from the viewer's D1 to D5.

| | Decision | Where it shows |
|---|---|---|
| DB1 | Search is Room's FTS4 with `unicode61`, behind a port (`SearchIndex`). It works from API 24 with no new dependency | [scanning.md](scanning.md#search) |
| DB2 | A document is recent because it was opened or because it is new, and `last_activity_at` stores the later of the two so it can be indexed | [scanning.md](scanning.md#recents) |
| DB3 | Of another app's PDF only the reference is kept, and *Save to Docucraft* keeps it for good | [scanning.md](scanning.md#documents-of-other-apps) |
| DB4 | Folders nest. The database sets no depth limit and the app does (`FolderDepth.MAX`) | [organization.md](organization.md#the-three-ways-to-organize) |
| DB5 | Home has a fixed section of pinned folders and a section for each tag the user chooses and orders (`tags.home_position`) | [organization.md](organization.md#home) |
| DB6 | The bin keeps a document for 30 days | [The life of a document](#the-life-of-a-document) |
| DB7 | Text recognition is the user's choice per document (`documents.ocr_enabled`), changeable later | [scanning.md](scanning.md#reading-the-text-of-pages) |
| DB8 | The database and the documents are left out of Auto Backup, because a database restored without its files would be a library of unopenable documents. The app makes its own backups, of both | `backup_rules.xml`, `data_extraction_rules.xml`, [backup.md](backup.md) |
| DB9 | No more than 50 documents of other apps are remembered | [scanning.md](scanning.md#documents-of-other-apps) |
| DB10 | Where a document was left is remembered per document, and the user can turn it off | [pdf-viewer.md](pdf-viewer.md#reading-position) |
| DB11 | Everything in the code is in English, from tables and columns to the triggers' messages | this document |

## Not done

- **Importing a PDF from inside the app.** Apart from scanning, the only way in is *Save to Docucraft*
  in the external viewer.
- **A PDF's own metadata and date.** The columns for author, subject, keywords and the document's own
  date exist and search weighs the metadata, but nothing fills them because the platform does not
  expose them.
