package at.linuxio.brotikett

import at.linuxio.brotikett.print.*
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EncoderTest {
    private fun model(name: String) = Models.byName(name)!!
    private fun media(model: Model, id: String) = Medias.byId(model, id)!!

    /** A corner and a diagonal: anything that is mirrored or shifted shows. */
    private fun picture(length: Int, across: Int) = Mono(length, across).also {
        for (x in 0 until length) it[x, x % across] = true
        it[0, 0] = true
        it[0, across - 1] = true
    }

    private fun length(model: Model, media: Media) = if (media.continuous) Encoder.shortest(model) + 9 else media.along

    @Test fun packBitsAsInBrothersExample() {
        val line = ByteArray(20) + byteArrayOf(0x22, 0x22) + intArrayOf(0x23, 0xBA, 0xBF, 0xA2, 0x22, 0x2B).map(Int::toByte).toByteArray()
        val expected = intArrayOf(0xED, 0x00, 0xFF, 0x22, 0x05, 0x23, 0xBA, 0xBF, 0xA2, 0x22, 0x2B).map(Int::toByte).toByteArray()
        assertArrayEquals(expected, PackBits.pack(line))
        assertArrayEquals(line, PackBits.unpack(expected))
    }

    @Test fun packBitsGoesThereAndBackAndNeverGrowsByMoreThanOneByte() {
        val random = java.util.Random(1)
        for (size in listOf(16, 70, 90, 162)) repeat(400) { round ->
            val line = ByteArray(size) { if (random.nextInt(1 + round % 5) == 0) random.nextInt(256).toByte() else 0 }
            val packed = PackBits.pack(line)
            assertTrue(packed.size <= size + 2)
            assertArrayEquals(line, PackBits.unpack(packed))
        }
    }

    @Test fun aLineThatDoesNotCompressIsCutIntoRunsThePrinterCanRead() {
        val line = ByteArray(162) { (it % 251).toByte() }
        assertArrayEquals(line, PackBits.unpack(PackBits.pack(line)))
        assertEquals(164, PackBits.pack(line).size)
    }

    @Test fun everyMediumLiesOnTheHead() {
        for (model in Models.all) for (media in Medias.of(model)) {
            assertTrue("${model.name} ${media.id}", media.lead >= 0 && media.across > 0 && media.lead + media.across <= model.head.pins)
            assertTrue("${model.name} ${media.id}", media.continuous == (media.along == 0))
        }
    }

    @Test fun everyDotArrivesOnItsPin() {
        for (model in Models.all) for (media in Medias.of(model)) {
            val picture = picture(length(model, media), media.across)
            val page = Decoded(Encoder.encode(model, media, listOf(Page(picture)), Options()).bytes()).pages.single()
            assertEquals("${model.name} ${media.id}", picture.length, page.black.size)
            for ((x, line) in page.black.withIndex()) {
                if (line.isNotEmpty()) assertEquals(model.head.bytes, line.size)
                val expected = (0 until media.across).filter { picture[x, it] }.map { media.lead + it }
                assertEquals("${model.name} ${media.id} line $x", expected, line.pins())
            }
        }
    }

    /** The example of the reference for PT-E550W: 100 mm on 24 mm tape, cut, 2 mm margins, compressed. */
    @Test fun theStartOfAPtPageIsAsBrotherWritesIt() {
        val model = model("PT-E550W")
        val job = Encoder.encode(model, media(model, "tze-24.0"), listOf(Page(Mono(682, 128))), Options()).bytes()
        val decoded = Decoded(job)
        assertEquals(100, decoded.invalidate)
        assertEquals(
            listOf("ia 01", "iz 84 00 18 00 aa 02 00 00 00 00", "iM 40", "iA 01", "iK 08", "id 0e 00", "M 02"),
            decoded.pages.single().commands,
        )
        assertEquals(0x1a, decoded.pages.single().end)
    }

    @Test fun twoLabelsOnAQlAreCutAsBrotherWritesIt() {
        val model = model("QL-820NWB")
        val media = media(model, "dk-62x29")
        val page = Page(Mono(media.along, media.across))
        val decoded = Decoded(Encoder.encode(model, media, listOf(page, page), Options()).bytes())
        assertEquals(400, decoded.invalidate)
        // die cut: kind 0b, 62 x 29 mm, 271 lines, no margin
        assertEquals(listOf("ia 01", "iz ce 0b 3e 1d 0f 01 00 00 00 00", "iM 40", "iA 01", "iK 08", "id 00 00", "M 02"), decoded.pages[0].commands)
        assertEquals("iz ce 0b 3e 1d 0f 01 00 00 01 00", decoded.pages[1].commands[1])
        assertEquals(listOf(0x0c, 0x1a), decoded.pages.map { it.end })
    }

    @Test fun redAndBlackGoLineByLine() {
        val model = model("QL-820NWB")
        val media = media(model, "dk-62")
        val black = picture(150, media.across)
        val red = Mono(150, media.across).also { it[7, 3] = true }
        val page = Decoded(Encoder.encode(model, media, listOf(Page(black, red)), Options(twoColorMedia = true)).bytes()).pages.single()
        assertEquals(150, page.black.size)
        assertEquals(150, page.red.size)
        assertEquals(listOf(media.lead + 3), page.red[7].pins())
        assertTrue("iK 09" in page.commands)
        // without the red paper the same label is black only
        val plain = Decoded(Encoder.encode(model, media, listOf(Page(black, red)), Options()).bytes()).pages.single()
        assertTrue(plain.red.isEmpty())
    }

    @Test fun theD460KindHasItsOwnOrder() {
        val model = model("PT-D460BT")
        val media = media(model, "tze-12.0")
        val page = Page(picture(100, media.across))
        val decoded = Decoded(Encoder.encode(model, media, listOf(page, page), Options()).bytes())
        assertEquals(listOf("ia 01", "iz 00 00 0c 00 64 00 00 00 02 00", "iM 40", "id 0e 00", "M 00"), decoded.pages[0].commands)
        assertEquals(listOf(0x1a, 0x1a), decoded.pages.map { it.end })
        val chained = Decoded(Encoder.encode(model, media, listOf(page), Options(chain = true)).bytes())
        assertTrue("iK 00" in chained.pages.single().commands)
    }

    @Test fun whatAPrinterCannotDoIsNotAskedOfIt() {
        val model = model("QL-500")
        val commands = Decoded(Encoder.encode(model, media(model, "dk-62"), listOf(Page(Mono(150, 696))), Options()).bytes()).pages.single().commands
        assertEquals(listOf("iz ce 0a 3e 00 96 00 00 00 00 00", "id 23 00"), commands)
    }

    @Test fun aShortLabelGetsLongEnoughAndStaysInTheMiddle() {
        val model = model("QL-700")
        val media = media(model, "dk-62")
        val dot = Mono(10, media.across).also { it[0, 0] = true }
        val page = Decoded(Encoder.encode(model, media, listOf(Page(dot)), Options()).bytes()).pages.single()
        assertEquals(150, page.black.size)
        assertEquals(listOf(media.lead), page.black[70].pins())
    }

    @Test fun mirrorAndHighResolution() {
        val model = model("PT-P900")
        val media = media(model, "tze-12.0")
        val one = Mono(60, media.across).also { it[1, 0] = true }
        val page = Decoded(Encoder.encode(model, media, listOf(Page(one)), Options(mirror = true, highRes = true)).bytes()).pages.single()
        assertEquals(120, page.black.size)
        assertEquals(listOf(116, 117), page.black.indices.filter { page.black[it].pins().isNotEmpty() })
        assertTrue("iK 48" in page.commands)
    }

    @Test fun picturesThatDoNotFitAreRefused() {
        val model = model("QL-800")
        val media = media(model, "dk-62x29")
        assertThrows(IllegalArgumentException::class.java) { Encoder.encode(model, media, listOf(Page(Mono(100, media.across))), Options()) }
        assertThrows(IllegalArgumentException::class.java) { Encoder.encode(model, media, listOf(Page(Mono(media.along, 10))), Options()) }
    }

    private fun status(width: Int, type: Int, length: Int = 0, errors: Int = 0, kind: Int = 0) = ByteArray(32).also {
        it[0] = 0x80.toByte()
        it[1] = 0x20
        it[2] = 0x42
        it[8] = errors.toByte()
        it[9] = (errors shr 8).toByte()
        it[10] = width.toByte()
        it[11] = type.toByte()
        it[17] = length.toByte()
        it[18] = kind.toByte()
    }

    @Test fun whatIsInThePrinterIsFound() {
        val pt = model("PT-P710BT")
        assertEquals("tze-12.0", Medias.of(pt, Status.parse(status(12, 1))!!)!!.id)
        assertEquals("tze-3.5", Medias.of(pt, Status.parse(status(4, 1))!!)!!.id)
        assertEquals("hs-9.0", Medias.of(pt, Status.parse(status(9, 0x17))!!)!!.id)
        assertEquals("hs-8.8", Medias.of(pt, Status.parse(status(8, 0x11))!!)!!.id)
        val ql = model("QL-1100")
        assertEquals("dk-62x29", Medias.of(ql, Status.parse(status(62, 0x4B, 29))!!)!!.id)
        assertEquals("dk-103", Medias.of(ql, Status.parse(status(104, 0x4A))!!)!!.id)
        assertNull(Medias.of(ql, Status.parse(status(0, 0))!!))
        assertNull(Status.parse(ByteArray(32)))
        assertNull(Status.parse(ByteArray(12)))
    }

    @Test fun errorsHaveWords() {
        val status = Status.parse(status(12, 1, errors = 0x1001, kind = 2))!!
        assertTrue(status.failed)
        assertEquals(listOf("No tape or roll is in the printer", "The cover is open"), status.problems(ql = false))
    }

    @Test fun printersAreKnownByTheirNames() {
        assertEquals("PT-P300BT", Models.inName("PT-P300BT4207")!!.name)
        assertEquals("QL-1110NWB", Models.inName("Brother QL-1110NWB")!!.name)
        assertEquals("PT-P900W", Models.inName("pt-p900w1234")!!.name)
        assertNull(Models.inName("JBL Flip"))
        assertEquals(Models.all.size, Models.all.map { it.name }.toSet().size)
    }
}
