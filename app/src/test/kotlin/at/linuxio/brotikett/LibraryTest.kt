package at.linuxio.brotikett

import at.linuxio.brotikett.data.Library
import at.linuxio.brotikett.label.Element
import at.linuxio.brotikett.label.Label
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryTest {
    @get:Rule val folder = TemporaryFolder()
    private var now = 1_000_000_000_000L
    private fun library(name: String) = Library(folder.root.resolve(name), { now++ })
    private val label = Label("one", "Box", elements = listOf(Element.Text(1, 0f, 0f, 9f, "Hello")))

    @Test fun savedDeletedAndBack() {
        val library = library("a")
        library.save(label)
        library.delete("one")
        assertTrue(library.list.value.isEmpty())
        library.restore("one")
        assertEquals("Box", library("a").get("one")?.name)
    }

    @Test fun aBackupIsReadAgain() {
        val from = library("a")
        from.save(label)
        File(from.pictures, "p.png").writeBytes(byteArrayOf(1, 2, 3))
        val out = ByteArrayOutputStream()
        from.export(out)
        val to = library("b")
        assertEquals(1, to.restoreAll(ByteArrayInputStream(out.toByteArray())))
        assertEquals(from.get("one"), to.get("one"))
        assertTrue(File(to.pictures, "p.png").exists())
        assertEquals(0, to.restoreAll(ByteArrayInputStream(out.toByteArray())))
    }

    @Test fun namesInABackupCannotLeaveTheFolders() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for (name in listOf("labels/../../evil", "pictures/../evil", "pictures/..", "../evil", "labels/x.json")) {
                zip.putNextEntry(ZipEntry(name))
                zip.write("""{"id":"../../evil"}""".toByteArray())
                zip.closeEntry()
            }
        }
        runCatching { library("c").restoreAll(ByteArrayInputStream(out.toByteArray())) }
        assertFalse(folder.root.walk().any { it.name.startsWith("evil") })
    }
}
