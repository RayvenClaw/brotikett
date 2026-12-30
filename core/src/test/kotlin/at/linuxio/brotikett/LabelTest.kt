package at.linuxio.brotikett

import at.linuxio.brotikett.label.*
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelTest {
    private val now = LocalDateTime.of(2026, 12, 30, 14, 5)

    @Test fun placeholders() {
        val fill = Fill(now, Counter(start = 7, step = 2, digits = 3), index = 2, row = mapOf("Name" to "Rex"), locale = Locale.GERMANY)
        assertEquals("Rex 011 30.12.2026", fill.apply("{name} {n} {date:dd.MM.yyyy}"))
        assertEquals("13.01.27", fill.apply("{date+14:dd.MM.yy}"))
        assertEquals("14:05", fill.apply("{time}"))
        // what is not known, or cannot be written, stays
        assertEquals("{Ort} {date:qqqqqqq} {}", fill.apply("{Ort} {date:qqqqqqq} {}"))
    }

    @Test fun theColumnsALabelAsksFor() {
        val label = Label(
            "a",
            elements = listOf(Element.Text(1, 0f, 0f, 5f, "{Name} {date} {n}"), Element.Code(2, 0f, 0f, 5f, "{id}{Name}")),
        )
        assertEquals(listOf("Name", "id"), Fill.columns(label))
        assertTrue(Fill.counts(label))
    }

    @Test fun tables() {
        val table = Csv.parse("\uFEFFName;Room;Note\r\nRex;\"Hall; left\";\"say \"\"hi\"\"\"\n\nMimi;Bath\n")
        assertEquals(listOf("Name", "Room", "Note"), table.columns)
        assertEquals(2, table.rows.size)
        assertEquals("Hall; left", table.row(0)["Room"])
        assertEquals("say \"hi\"", table.row(0)["Note"])
        assertEquals("", table.row(1)["Note"])
        assertEquals(listOf("a", "b"), Csv.parse("a,b\n1,2").columns)
        assertEquals(0, Csv.parse("").rows.size)
    }

    @Test fun aLabelIsReadAsItWasWritten() {
        val label = Label(
            "a", "Jar", elements = listOf(
                Element.Text(1, 1f, 2f, 3f, "Jam", bold = true),
                Element.Code(2, 1f, 2f, 3f, "x", CodeKind.EAN_13),
                Element.Box(3, 0f, 0f, 9f, 20f),
                Element.Picture(4, 0f, 0f, 9f, "p.png", 9f),
                Element.Symbol(5, 0f, 0f, 9f, "heart"),
            ),
        )
        assertEquals(label, Label.json.decodeFromString<Label>(Label.json.encodeToString(label)))
        assertEquals(6, label.nextId())
    }

    @Test fun codes() {
        assertEquals(21, Codes.modules(CodeKind.QR, "HELLO").getOrThrow().width)
        val ean = Codes.modules(CodeKind.EAN_13, "4006381333931").getOrThrow()
        assertEquals(95 to 1, ean.width to ean.height)
        for (kind in CodeKind.entries) assertTrue(kind.title, Codes.modules(kind, if (kind == CodeKind.EAN_8) "96385074" else if (kind == CodeKind.UPC_A) "036000291452" else "123456789012").isSuccess)
        assertTrue(Codes.modules(CodeKind.EAN_13, "abc").isFailure)
        assertTrue(Codes.modules(CodeKind.QR, "").isFailure)
    }
}
