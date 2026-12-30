package at.linuxio.brotikett

import at.linuxio.brotikett.print.*
import java.util.zip.GZIPInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The raster lines are held against those of another free driver that is used with these printers, brother_ql. Its
 * output is made by scripts/brother-ql-fixtures.py.
 */
class CompareTest {
    private fun on(x: Int, y: Int) = (x * 31 + y * 17) % 23 == 0 || (y < 3 && x < 9)

    private fun check(name: String, media: String, along: Int) {
        val model = Models.byName(name)!!
        val medium = Medias.byId(model, media)!!
        val theirs = Decoded(GZIPInputStream(javaClass.getResourceAsStream("/${name}_$media.bin.gz")!!).readBytes()).pages.single()
        val picture = Mono(along, medium.across)
        for (x in 0 until along) for (y in 0 until medium.across) if (on(x, y)) picture[x, y] = true
        val ours = Decoded(Encoder.encode(model, medium, listOf(Page(picture)), Options()).bytes()).pages.single()
        assertEquals("$name $media: lines", theirs.black.size, ours.black.size)
        for (x in 0 until along) {
            val line = ours.black[x].let { if (it.isEmpty()) ByteArray(model.head.bytes) else it }
            assertArrayEquals("$name $media line $x", theirs.black[x], line)
        }
        // margin, and what is said about the label
        val command = { page: Decoded.Page, start: String -> page.commands.single { it.startsWith(start) } }
        if (medium.continuous) assertEquals("$name $media", "id 23 00", command(ours, "id"))
        assertEquals("$name $media", command(theirs, "id").takeIf { medium.continuous } ?: "id 00 00", command(ours, "id"))
        // kind, width, length and number of lines
        assertEquals("$name $media", command(theirs, "iz").split(' ').subList(2, 9), command(ours, "iz").split(' ').subList(2, 9))
    }

    @Test fun ql820Roll() = check("QL-820NWB", "dk-62", 200)
    @Test fun ql820Label() = check("QL-820NWB", "dk-62x29", 271)
    @Test fun ql700Label() = check("QL-700", "dk-29x90", 991)
    @Test fun ql570Narrow() = check("QL-570", "dk-12", 160)
    @Test fun ql810Round() = check("QL-810W", "dk-d24", 236)
    @Test fun ql800Small() = check("QL-800", "dk-17x54", 566)
    @Test fun ql1100Wide() = check("QL-1100", "dk-102", 320)
    @Test fun ql1100Usual() = check("QL-1100", "dk-62", 320)
    @Test fun ql1060Parcel() = check("QL-1060N", "dk-102x152", 1660)
}
