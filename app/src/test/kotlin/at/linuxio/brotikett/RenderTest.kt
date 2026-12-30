package at.linuxio.brotikett

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.linuxio.brotikett.label.CodeKind
import at.linuxio.brotikett.label.Element
import at.linuxio.brotikett.label.Fill
import at.linuxio.brotikett.label.Label
import at.linuxio.brotikett.print.Encoder
import at.linuxio.brotikett.print.Medias
import at.linuxio.brotikett.print.Models
import at.linuxio.brotikett.print.Mono
import at.linuxio.brotikett.print.Options
import at.linuxio.brotikett.print.Page
import at.linuxio.brotikett.render.Symbols
import at.linuxio.brotikett.ui.heightOf
import at.linuxio.brotikett.ui.starts
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** From a label to the dots, drawn by Android's own code. */
@RunWith(AndroidJUnit4::class)
class RenderTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val fill = Fill(LocalDateTime.of(2026, 3, 1, 12, 0))

    private fun Mono.count(): Int = (0 until length).sumOf { x -> (0 until across).count { y -> this[x, y] } }

    @Test fun everyTemplateCanBePrintedOnEveryModel() {
        for (model in Models.all) {
            val media = Medias.usual(model)
            for (start in starts()) {
                val label = start.make(Label("x", media = media.id, heightMm = heightOf(media, model)))
                val rendered = app.renderer.render(label, model, media, fill)
                assertTrue("${start.name} on ${model.name}: ${rendered.problems}", rendered.problems.isEmpty())
                if (label.elements.isNotEmpty()) assertTrue("${start.name} on ${model.name} is white", rendered.black.count() > 0)
                Encoder.encode(model, media, listOf(Page(rendered.black)), Options())
            }
        }
    }

    @Test fun everySymbolHasSomethingToDraw() {
        for (name in Symbols.all.keys) assertTrue(name, Symbols.paths(name).isNotEmpty())
    }

    @Test fun aQrCodeCanBeReadBackFromTheDots() {
        val model = Models.byName("PT-P710BT")!!
        val media = Medias.byId(model, "tze-24.0") ?: Medias.of(model).last { it.id.startsWith("tze") }
        val height = heightOf(media, model)
        val label = Label("x", media = media.id, heightMm = height, elements = listOf(Element.Code(1, 3f, 0f, height, "https://example.org/a", CodeKind.QR)))
        val bitmap = app.renderer.render(label, model, media, fill).bitmap(-1, 0xff000000.toInt())
        // with white around it, as on the tape
        val w = bitmap.width + 40
        val h = bitmap.height + 40
        val pixels = IntArray(w * h) { -1 }
        bitmap.getPixels(pixels, 20 * w + 20, w, 0, 0, bitmap.width, bitmap.height)
        val read = MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, pixels))))
        assertEquals("https://example.org/a", read.text)
    }

    @Test fun aTurnedLabelRunsAcrossTheTape() {
        val model = Models.byName("QL-820NWB")!!
        val media = Medias.byId(model, "dk-62")!!
        val label = Label("x", media = media.id, heightMm = 58f, turned = true, elements = listOf(Element.Text(1, 1f, 1f, 10f, "Across")))
        val rendered = app.renderer.render(label, model, media, fill)
        assertEquals(media.across, rendered.width)
        assertEquals(media.across, rendered.black.across)
        assertEquals(rendered.height, rendered.black.length)
    }

    @Test fun aDieCutLabelHasItsOwnLength() {
        val model = Models.byName("QL-800")!!
        val media = Medias.byId(model, "dk-62x29")!!
        val label = Label("x", media = media.id, heightMm = heightOf(media, model), elements = listOf(Element.Text(1, 0f, 0f, 10f, "A very long line that is wider than the label it is put on, by far")))
        val rendered = app.renderer.render(label, model, media, fill)
        assertEquals(media.along, rendered.width)
    }
}
