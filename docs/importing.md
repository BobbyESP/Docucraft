# Importing documents

Bringing PDFs that are already on the device into the library. The screen and the work in progress
are in `:feature:importing`, the rules in `library.domain.importing` and the device's files in
`library.data.importing`. Saving a document of another app from the viewer is another way in, and is
in [scanning.md](scanning.md#documents-of-other-apps).

## Where from

- **Files picked one by one**, several at a time, in the system's picker.
- **A folder**, which the app searches along with every folder inside it. What it finds is a list
  the user chooses from, and choosing does not wait for the search to end.
- **Never the whole storage.** That takes the *All files access* permission, which Google Play grants
  only to apps whose purpose needs it. From Android 11 the picker also refuses the storage's root and
  the `Download` folder itself, though not the folders inside it, so the screen says to pick those
  files instead.

The screen opens from Home, from an empty library and from a folder, and then the documents go in that
folder. The folders of the device are not made again in the library.

## Searching a folder

`SafDeviceDocuments` reads each folder with **one query** of `DocumentsContract`, which answers the
names, types and sizes of everything in it. `DocumentFile` asks again for each of those, file by file,
and a large folder then takes minutes. The PDFs of each folder are emitted as it is read.

- A PDF is known by its type or its name, because some apps give one type to every file.
- What starts with a dot is passed over, as are the folders inside that cannot be read.
- Each folder is read once, since a provider can list a folder inside itself.

## What importing does

`ImportDocumentsUseCase` takes each file in turn, **its file first and the catalogue after**, as when a
scan is saved. The document has origin `IMPORT`, no date of capture, and the name of its file without
the extension. If the folder it was for is gone by then, it is in none.

| The file | What happens |
|---|---|
| Is new | It is copied, added and queued to have its text read |
| Has the content of a document of the library, or of one just imported | It is left out. The bin does not count |
| Is damaged, has a password or cannot be reached | It is left out and named in the report |
| Does not fit | It is left out and named in the report, and smaller ones go on |

- **One that fails never stops the rest**, and cancelling keeps what was already imported.
- **The originals are only read.**
- **The work belongs to the process** (`ImportSession`), not to the screen. Leaving does not stop it,
  and if it ends with nobody watching, a message says how. After a process death it does not go on,
  and importing the same files again adds only what was missing.
