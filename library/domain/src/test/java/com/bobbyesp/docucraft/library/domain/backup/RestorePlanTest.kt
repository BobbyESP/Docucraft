/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.library.testing.testFolderSnapshot
import com.bobbyesp.docucraft.library.testing.testSnapshot
import com.bobbyesp.docucraft.library.testing.testTagSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePlanTest {

    @Test
    fun `an empty library gets the backup as it is`() {
        val backup =
            LibrarySnapshot(
                folders =
                    listOf(
                        testFolderSnapshot("child", parentUuid = "parent"),
                        testFolderSnapshot("parent"),
                    ),
                tags = listOf(testTagSnapshot("tag", color = "blue", homePosition = 0)),
                documents =
                    listOf(testSnapshot("one", folderUuid = "child", tagUuids = listOf("tag"))),
            )

        val plan = plan(LibrarySnapshot(), backup)

        assertEquals(listOf("parent", "child"), plan.folders.map { it.uuid })
        assertEquals(backup.tags, plan.tags)
        assertEquals(backup.documents, plan.additions.map { it.document })
        assertTrue(plan.updates.isEmpty())
    }

    @Test
    fun `what is only here is left alone`() {
        val mine =
            LibrarySnapshot(
                folders = listOf(testFolderSnapshot("mine")),
                tags = listOf(testTagSnapshot("mine")),
                documents = listOf(testSnapshot("mine")),
            )

        assertNothingToDo(plan(mine, LibrarySnapshot()))
    }

    @Test
    fun `restoring a backup of this same library changes nothing`() {
        val library =
            LibrarySnapshot(
                folders = listOf(testFolderSnapshot("folder")),
                tags = listOf(testTagSnapshot("tag")),
                documents =
                    listOf(
                        testSnapshot("one", folderUuid = "folder", tagUuids = listOf("tag")),
                        testSnapshot("binned", trashedAt = 5L),
                    ),
            )

        val comparison = LibraryComparison.between(library, library)

        assertEquals(2, comparison.unchanged)
        for (choice in ConflictChoice.entries) {
            assertNothingToDo(RestorePlan.of(comparison, RestoreDecisions(choice), NOW))
        }
    }

    @Test
    fun `the newest version of a document stays`() {
        val mine = library(testSnapshot("one", title = "Mine", updatedAt = 10))
        val newer = library(testSnapshot("one", title = "Theirs", updatedAt = 20))
        val older = library(testSnapshot("one", title = "Theirs", updatedAt = 5))

        assertEquals(listOf("Theirs"), plan(mine, newer).updates.map { it.title })
        assertEquals(20L, plan(mine, newer).updates.single().updatedAt)
        assertNothingToDo(plan(mine, older))
    }

    @Test
    fun `a conflict is decided by its own choice before the general one`() {
        val mine =
            library(testSnapshot("one", title = "Mine 1"), testSnapshot("two", title = "Mine 2"))
        val backup =
            library(
                testSnapshot("one", title = "Theirs 1"),
                testSnapshot("two", title = "Theirs 2"),
            )

        val plan =
            plan(
                mine,
                backup,
                RestoreDecisions(
                    default = ConflictChoice.BACKUP,
                    perDocument = mapOf("one" to ConflictChoice.MINE),
                ),
            )

        assertEquals(listOf("two"), plan.updates.map { it.uuid })
    }

    @Test
    fun `keeping both adds the backup's version once`() {
        val mine = library(testSnapshot("one", title = "Mine"))
        val backup = library(testSnapshot("one", title = "Theirs"))

        val plan = plan(mine, backup, RestoreDecisions(ConflictChoice.BOTH))
        val added = plan.additions.single()
        val again =
            LibraryComparison.between(library(mine.documents.single(), added.document), backup)

        assertTrue(plan.updates.isEmpty())
        assertEquals("one", added.sourceUuid)
        assertEquals("Theirs", added.document.title)
        assertTrue(added.document.uuid != "one")
        assertTrue(again.conflicts.isEmpty())
        assertTrue(again.added.isEmpty())
    }

    @Test
    fun `taking the backup's version keeps where the reader is here`() {
        val mine = library(testSnapshot("one", title = "Mine").copy(readingPage = 7))
        val backup = library(testSnapshot("one", title = "Theirs").copy(readingPage = 2))

        val plan = plan(mine, backup, RestoreDecisions(ConflictChoice.BACKUP))

        assertEquals(7, plan.updates.single().readingPage)
    }

    @Test
    fun `reading a document is not a difference`() {
        val mine = library(testSnapshot("one").copy(readingPage = 7, lastOpenedAt = 9))

        assertEquals(1, LibraryComparison.between(mine, library(testSnapshot("one"))).unchanged)
    }

    @Test
    fun `every detail the user can change is a difference`() {
        val mine = library(testSnapshot("one"))
        val theirs =
            testSnapshot(
                    "one",
                    title = "Title",
                    folderUuid = "folder",
                    tagUuids = listOf("tag"),
                    isFavorite = true,
                    ocrEnabled = true,
                )
                .copy(description = "Description")
        val backup =
            LibrarySnapshot(
                folders = listOf(testFolderSnapshot("folder")),
                tags = listOf(testTagSnapshot("tag")),
                documents = listOf(theirs),
            )

        assertEquals(
            DocumentDifference.entries.toSet(),
            LibraryComparison.between(mine, backup).conflicts.single().differences,
        )
    }

    @Test
    fun `the same content under another uuid is the same document`() {
        val mine = library(testSnapshot("here", contentHash = "same"))
        val backup =
            library(
                testSnapshot("there", contentHash = "same"),
                testSnapshot("copy", contentHash = "same"),
            )

        val comparison = LibraryComparison.between(mine, backup)

        // One here is one there, so the second copy is another document.
        assertEquals(1, comparison.unchanged)
        assertEquals(listOf("copy"), comparison.added.map { it.document.uuid })
    }

    @Test
    fun `a uuid taken by another content does not lose the backup's document`() {
        val mine = library(testSnapshot("one", contentHash = "a"))
        val backup = library(testSnapshot("one", contentHash = "b"))

        val added = LibraryComparison.between(mine, backup).added.single()

        assertTrue(added.document.uuid != "one")
        val again =
            LibraryComparison.between(library(mine.documents.single(), added.document), backup)
        assertTrue(again.added.isEmpty())
    }

    @Test
    fun `what is in the bin here comes back only if asked`() {
        val mine = library(testSnapshot("one", trashedAt = 5))
        val backup = library(testSnapshot("one"))

        assertEquals(listOf("one"), plan(mine, backup).recover)
        assertNothingToDo(plan(mine, backup, RestoreDecisions(recoverBinned = false)))
    }

    @Test
    fun `the backup's bin sends nothing to the bin here`() {
        val mine = library(testSnapshot("one", title = "Mine"))
        val backup =
            library(testSnapshot("one", title = "Theirs", trashedAt = 5, updatedAt = 9_000))

        assertNothingToDo(plan(mine, backup, RestoreDecisions(ConflictChoice.BACKUP)))
    }

    @Test
    fun `a document of the backup's bin has all its days again`() {
        val plan = plan(LibrarySnapshot(), library(testSnapshot("one", trashedAt = 5)))

        assertEquals(NOW, plan.additions.single().document.trashedAt)
    }

    @Test
    fun `a document that lost its file gets it back`() {
        val mine = library(testSnapshot("one", file = null))

        val plan = plan(mine, library(testSnapshot("one")))

        assertEquals("one", plan.repairs.single().documentUuid)
        assertEquals("documents/one.pdf", plan.repairs.single().entry)
    }

    @Test
    fun `a document the backup has no file of is counted and not added`() {
        val comparison =
            LibraryComparison.between(LibrarySnapshot(), library(testSnapshot("one", file = null)))

        assertEquals(1, comparison.withoutFile)
        assertTrue(comparison.added.isEmpty())
    }

    @Test
    fun `folders with the same name in the same place are one`() {
        val mine =
            LibrarySnapshot(
                folders =
                    listOf(
                        testFolderSnapshot("bills", "Facturas"),
                        testFolderSnapshot("year", "2026", parentUuid = "bills"),
                    )
            )
        val backup =
            LibrarySnapshot(
                folders =
                    listOf(
                        testFolderSnapshot("b", "facturas "),
                        testFolderSnapshot("y", "2026", parentUuid = "b"),
                        testFolderSnapshot("z", "2026"),
                    ),
                documents = listOf(testSnapshot("one", folderUuid = "y")),
            )

        val plan = plan(mine, backup)

        assertEquals(listOf("z"), plan.folders.map { it.uuid })
        assertEquals("year", plan.additions.single().document.folderUuid)
    }

    @Test
    fun `a folder that is here keeps its place and takes the newest looks`() {
        val mine =
            LibrarySnapshot(
                folders =
                    listOf(
                        testFolderSnapshot("top"),
                        testFolderSnapshot("one", "Old", parentUuid = "top", updatedAt = 10),
                    )
            )
        val backup =
            LibrarySnapshot(
                folders = listOf(testFolderSnapshot("one", "New", color = "red", updatedAt = 20))
            )

        val folder = plan(mine, backup).folders.single()

        assertEquals("top", folder.parentUuid)
        assertEquals("New", folder.name)
        assertEquals("red", folder.color)
        assertNothingToDo(plan(mine, backup, RestoreDecisions(ConflictChoice.MINE)))
    }

    @Test
    fun `no two folders end with the same name in the same place`() {
        val mine =
            LibrarySnapshot(
                folders = listOf(testFolderSnapshot("a", "A"), testFolderSnapshot("b", "B"))
            )
        // `a` was renamed in the backup to the name `b` has here, and `c` has the one `a` has.
        val backup =
            LibrarySnapshot(
                folders =
                    listOf(
                        testFolderSnapshot("a", "B"),
                        testFolderSnapshot("b", "Other", parentUuid = "c"),
                        testFolderSnapshot("c", "A"),
                    )
            )

        val plan = plan(mine, backup, RestoreDecisions(ConflictChoice.BACKUP))
        val result = mine.folders.associateBy { it.uuid } + plan.folders.associateBy { it.uuid }

        val places = result.values.map { it.parentUuid to it.name }
        assertEquals(places.size, places.toSet().size)
    }

    @Test
    fun `folders inside each other are cut loose`() {
        val backup =
            LibrarySnapshot(
                folders =
                    listOf(
                        testFolderSnapshot("a", parentUuid = "b"),
                        testFolderSnapshot("b", parentUuid = "a"),
                        testFolderSnapshot("self", parentUuid = "self"),
                        testFolderSnapshot("orphan", parentUuid = "nowhere"),
                    )
            )

        val folders = plan(LibrarySnapshot(), backup).folders

        val written = mutableSetOf<String?>(null)
        for (folder in folders) {
            assertTrue("${folder.uuid} before its parent", folder.parentUuid in written)
            written += folder.uuid
        }
        assertEquals(4, folders.size)
    }

    @Test
    fun `tags with the same name are one and keep their color here`() {
        val mine = LibrarySnapshot(tags = listOf(testTagSnapshot("mine", "Casa", color = "red")))
        val backup =
            LibrarySnapshot(
                tags = listOf(testTagSnapshot("theirs", "casa", color = "blue")),
                documents = listOf(testSnapshot("one", tagUuids = listOf("theirs"))),
            )

        assertTrue(plan(mine, backup).tags.isEmpty())
        assertEquals(listOf("mine"), plan(mine, backup).additions.single().document.tagUuids)
        assertEquals(
            "blue",
            plan(mine, backup, RestoreDecisions(ConflictChoice.BACKUP)).tags.single().color,
        )
    }

    @Test
    fun `the sections of new tags go after those of Home`() {
        val mine = LibrarySnapshot(tags = listOf(testTagSnapshot("mine", homePosition = 3)))
        val backup =
            LibrarySnapshot(
                tags =
                    listOf(
                        testTagSnapshot("second", homePosition = 1),
                        testTagSnapshot("none"),
                        testTagSnapshot("first", homePosition = 0),
                    )
            )

        val positions = plan(mine, backup).tags.associate { it.uuid to it.homePosition }

        assertEquals(mapOf("first" to 4, "second" to 5, "none" to null), positions)
    }

    @Test
    fun `references to what the backup does not hold are dropped`() {
        val backup = library(testSnapshot("one", folderUuid = "gone", tagUuids = listOf("gone")))

        val document = plan(LibrarySnapshot(), backup).additions.single().document

        assertEquals(null, document.folderUuid)
        assertTrue(document.tagUuids.isEmpty())
    }

    private fun library(vararg documents: DocumentSnapshot) =
        LibrarySnapshot(documents = documents.toList())

    private fun plan(
        mine: LibrarySnapshot,
        backup: LibrarySnapshot,
        decisions: RestoreDecisions = RestoreDecisions(),
    ) = RestorePlan.of(LibraryComparison.between(mine, backup), decisions, NOW)

    private fun assertNothingToDo(plan: RestorePlan) =
        assertEquals(
            RestorePlan(
                folders = emptyList(),
                tags = emptyList(),
                updates = emptyList(),
                recover = emptyList(),
                additions = emptyList(),
                repairs = emptyList(),
            ),
            plan,
        )

    private companion object {
        const val NOW = 1_000_000L
    }
}
