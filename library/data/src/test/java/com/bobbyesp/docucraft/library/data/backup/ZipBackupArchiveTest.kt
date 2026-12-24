/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.backup

import com.bobbyesp.scanner.ContentRef
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipFile
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ZipBackupArchiveTest {

    @get:Rule val folder = TemporaryFolder()

    private lateinit var archive: ZipBackupArchive
    private val backup
        get() = File(folder.root, "backup.zip")

    private val location
        get() = ContentRef(backup.path)

    @Before
    fun setUp() {
        archive =
            ZipBackupArchive(
                object : ArchiveFiles {
                    override fun openToWrite(archive: ContentRef): OutputStream =
                        File(archive.value).outputStream()

                    override fun openToRead(archive: ContentRef): InputStream =
                        File(archive.value).inputStream()

                    override fun delete(archive: ContentRef) {
                        File(archive.value).delete()
                    }

                    override fun documentAt(filePath: String) = File(folder.root, filePath)
                }
            )
    }

    @Test
    fun `what is written is read back in order`() = runTest {
        val pdf = Random(1).nextBytes(300_000)
        File(folder.root, "one.pdf").writeBytes(pdf)

        archive.write(location) {
            text("manifest.json", "{\"name\":\"Áéí\"}")
            assertEquals(300_000L, file("documents/Año/Ñu.pdf", "one.pdf")?.sizeBytes)
            assertNull(file("documents/lost.pdf", "lost.pdf"))
            text("last.json", "{}")
        }

        val entries = mutableListOf<Pair<String, ByteArray>>()
        archive.read(location) {
            entries += it.name to it.content.readBytes()
            true
        }
        assertEquals(
            listOf("manifest.json", "documents/Año/Ñu.pdf", "last.json"),
            entries.map { it.first },
        )
        assertEquals("{\"name\":\"Áéí\"}", entries[0].second.decodeToString())
        assertArrayEquals(pdf, entries[1].second)
    }

    // Other programs open an archive by the directory at its end, which reading it from the start
    // never looks at.
    @Test
    fun `other programs can open it`() = runTest {
        File(folder.root, "one.pdf").writeText("content")

        archive.write(location) { file("documents/one.pdf", "one.pdf") }

        ZipFile(backup).use { zip ->
            val entry = zip.getEntry("documents/one.pdf")
            assertEquals("content", zip.getInputStream(entry).readBytes().decodeToString())
        }
    }

    @Test
    fun `reading stops when it is told to`() = runTest {
        archive.write(location) { repeat(3) { text("$it.json", "{}") } }

        val names = mutableListOf<String>()
        archive.read(location) {
            names += it.name
            names.size < 2
        }

        assertEquals(listOf("0.json", "1.json"), names)
    }

    @Test
    fun `an archive that is cut fails to be read`() = runTest {
        File(folder.root, "one.pdf").writeBytes(Random(1).nextBytes(300_000))
        archive.write(location) { file("one.pdf", "one.pdf") }
        backup.writeBytes(backup.readBytes().copyOf(100_000))

        val result = runCatching { archive.read(location) { it.content.readBytes().size >= 0 } }

        assertThrows(IOException::class.java) { result.getOrThrow() }
    }
}
