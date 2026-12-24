<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Organizing the library

How the user arranges the documents the app keeps with folders, tags and favorites, and where each
shows on screen. Read this before changing a folder or tag screen, Home's sections or the palette. The
code is in `:feature:organization` (`presentation/folders`, `presentation/tags`), with the badges and
forms other screens share in `:library:ui` (`organization/`).

Only documents the app keeps are organized. A document of another app is in no folder, carries no tag
and is never a favorite, and the catalogue's triggers refuse it.

## The three ways to organize

| | A document has | Kept in | Shown |
|---|---|---|---|
| **Folder** | one at most, and none is the root | `documents.folder_id` | Home's pinned folders, the folder's own screen |
| **Tag** | any number | `document_tags` | Home's tag sections, the filter chips, the document's tags sheet |
| **Favorite** | yes or no | `documents.is_favorite` | A star after the name, the Favorites filter |

- **Folders nest, with a depth limit set by the app** (DB4). The catalogue has none, and
  `FolderDepth.MAX` (4, a folder in the root is at depth 1) is checked where a folder is created
  (`SaveFolderUseCase`) and moved (`MoveToFolderViewModel`), so the path to a folder always fits in an
  app bar.
- **A name is unique among sibling folders and among all tags**, whatever its case, accents or spaces
  (`normalizedNameOf`). A taken name is an answer (`FolderChange.NameTaken`, `TagChange.NameTaken`)
  shown under the field.
- **Deleting a folder deletes no document.** What it holds goes to its parent, and a subfolder whose
  name is taken there becomes "Name (2)". Deleting it with its contents is a switch in the
  confirmation, off each time, and the documents inside go to the bin. Deleting a tag only takes it off
  its documents.
- **Each folder remembers the order of its documents** (`FoldersRepository.setSort`). The root has no
  folder to remember it in, so its order lasts while its screen does.

## Colors and icons

A folder has a color and an icon, and a tag a color. Both are **keys of a closed palette**
(`LabelColor`, `FolderIcon`, in `library/domain/model/Palette.kt`), never a color value or a drawable
id, because a value would not follow the theme and an id changes between builds. An unknown key reads
as the default.

`LabelPalette.kt` (`:library:ui`) decides how a key looks. A `LabelColor` is a hue harmonized towards
the theme's primary, with accent, container and content tones taken from a Tonal Spot scheme's primary
roles in its chroma (`accentChroma`), lighter in light and darker in dark (`LabelColor.tones()`). No
color clashes with a wallpaper color it was not chosen next to, and a folder's badge matches the screen
it opens (`LabelColorTheme`). No color at all is the theme's primary.

## Home

Top to bottom (`HomeContent.kt`):

1. **Recents**, the documents used last.
2. **Folders**, the pinned ones as cards in their own colors. The section is always present because it
   is also the way into the folders, and with none pinned it says what goes there.
3. **A section for each tag the user chose**, in their order (`tags.home_position`, DB5), as a shelf
   of first pages. *See all* narrows the list below to that tag.
4. **Every document**, sorted and narrowed by the chips above (favorites, and any number of tags that
   a document must all carry).

`ObserveHomeSectionsUseCase` gives 2 and 3. For 4, `ObserveLibraryUseCase` asks the catalogue for the
whole library or what carries the chosen tags, and `ProcessDocumentsUseCase` filters favorites and
sorts. `HomeViewModel` observes the two apart, so a renamed tag does not re-sort the documents.

## Destinations

All are keys of the one back stack, in `core/navigation/keys/` (`OrganizationKeys.kt`, `BinKeys.kt`),
and [navigation.md](navigation.md#modal-destinations) explains why a sheet is a destination. The bin
screens are in `:feature:bin`, entered from the root of the folders because the bin is the library's
([database.md](database.md#the-life-of-a-document)).

| Key | What it is | Container |
|---|---|---|
| `FolderContents(folderUuid?)` | A folder's folders and documents, or the root for no uuid | A list pane, like Home and search |
| `FolderEditor(folderUuid?, parentUuid?)` | Name, color and icon of a folder or a new one | Sheet or dialog |
| `FolderActions(folderUuid)` | Edit, pin, move, delete | Sheet |
| `DeleteFolder(folderUuid)` | Confirmation | Sheet or dialog |
| `MoveToFolder(documentUuid?, folderUuid?, isSelection)` | Choosing where a document, a folder or the selection goes | Sheet or dialog |
| `DocumentTags(documentUuid)`, `SelectionTags` | The tags of a document, or of the selection | Sheet or dialog |
| `DeleteSelection` | Confirmation (`:feature:document-actions`) | Sheet or dialog |
| `ManageTags` | Every tag, and which have a section in Home | A screen |
| `TagEditor(tagUuid?)`, `DeleteTag(tagUuid)` | Name and color, and the confirmation | Sheet or dialog |
| `Bin` | What was deleted, each with the days it has left | A screen |
| `BinDocumentActions(documentUuid)` | Restore, or delete for good | Sheet |
| `DeleteForever(documentUuid)`, `EmptyBin` | Confirmations | Sheet or dialog |

- **A form is written once.** `OverlayForm` (`core/navigation/overlay/`) renders the same heading, body
  and two buttons as a sheet or a dialog, as `LocalOverlayContext` says.
- **What is typed lives in the composition** (`rememberSaveable`), while the ViewModel holds what the
  folder is and what was wrong with the last name.
- **Choosing a destination folder walks the folders inside its sheet.** Where the user is looking is
  that sheet's state in its `SavedStateHandle`, discarded with it, so it is not a destination and not a
  nested `NavDisplay`.
- **An overlay closes itself when what it acts on is gone**, by observing it. Deleting a folder takes
  this path, and the confirmation, the actions sheet under it and the folder's screen each notice.
- **One ViewModel serves one navigation entry.** `FolderViewModel` serves the editor, actions and
  confirmation of one folder, and `TagsViewModel` the tags screen and what acts on one tag.

## Adding to a folder

A folder offers what Home does, and what is added from it goes in it. Its floating button scans
([scanning.md](scanning.md#entry-points)) and its app bar imports ([importing.md](importing.md)) and
makes a folder inside. At the root, the *Folders* screen, the floating button makes a folder, because
making folders is what that screen is for.

## Several documents at once

A long press on a document in Home or in a folder selects it. From then on a tap selects too, the app
bar counts them, and `SelectionToolbar` takes the place of the list's floating button. A document's
own actions are on the button at the end of its row, and going back ends the selection.

- **What is selected is in `DocumentSelection`** (`:library:domain`), one for the process, because
  moving, tagging and deleting are destinations and a key carries no list. It belongs to one list at
  a time (`SelectionPlace`), and selecting in another drops it. It does not survive the process, so a
  destination restored without it closes itself.
- **What leaves a list leaves the selection.** Home and a folder call `retain` with what they show, so
  a filter or a deletion never leaves a document selected that the user cannot see.
- **One ViewModel serves both lists.** `SelectionViewModel` and what it draws are in
  `library/ui/selection/`, and each list builds it with its own place.
- **A change to several is one transaction**, all of them or none. SQLite takes 999 values in a
  statement up to Android 11, so the DAOs are given them in parts (`MaxValuesPerStatement`).
- **A tag that only some have shows a dash.** A tap puts it on all of them, and only a tag that all of
  them have is taken off.
- **Search and the bin have no selection.** A long press there opens the document's actions.

## What every list of documents shares

A document whose file is missing is listed like any other, faded and saying *File not found*
(`ObserveNotFoundDocumentsUseCase`), and never left out, because only the user deletes a document.

Home and a folder's screen are built from the same parts. The large app bar that frosts as the list
scrolls under it and the section header are shared by every list screen
(`core/designsystem/components/ScreenChrome.kt`), the sort menu is theirs alone
(`library/ui/list/DocumentListChrome.kt`), and a button floated over a list is lifted with a blur halo
([architecture.md](architecture.md#blur)).

## Not done yet

- **Tags are not shown on a document's row**, because a row would need its tags and the lists do not
  ask for them.
- **Moving a folder does not check the depth of what it holds.** It goes where a folder can be
  created, so one that holds others can leave some deeper than `FolderDepth.MAX`. They are still
  reached and shown, and only no folder can be created in them.
