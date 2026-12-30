package at.linuxio.brotikett.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import at.linuxio.brotikett.data.Settings
import at.linuxio.brotikett.label.Fill
import at.linuxio.brotikett.label.Label
import at.linuxio.brotikett.print.Media
import at.linuxio.brotikett.print.Model
import at.linuxio.brotikett.print.TapeColors
import at.linuxio.brotikett.render.Rendered
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class Shown(val rendered: Rendered, val image: ImageBitmap, val paper: Long)

/** The colours of what is in the printer: tape and ink for TZe, black on white for paper. */
fun colours(model: Model, settings: Settings): Pair<Long, Long> =
    if (model.head.ql) 0xFFFFFFFF to 0xFF111111 else TapeColors.tape(settings.tapeColor) to TapeColors.text(settings.textColor)

/** A label drawn off the main thread; what was there before stays until the new one is ready. */
@Composable
fun shown(label: Label, media: Media, model: Model, settings: Settings, row: Map<String, String> = emptyMap(), index: Int = 0): Shown? {
    val app = shell.app
    val now = remember(label) { LocalDateTime.now() }
    val state = produceState<Shown?>(null, label, media, model, settings.tapeColor, settings.textColor, settings.twoColorMedia, row, index) {
        value = withContext(Dispatchers.Default) {
            val two = model.twoColor && settings.twoColorMedia
            val rendered = app.renderer.render(label, model, media, Fill(now, label.counter, index, row), two)
            val (paper, ink) = colours(model, settings)
            Shown(rendered, rendered.bitmap(paper.toInt(), ink.toInt()).asImageBitmap(), paper)
        }
    }
    val value by state
    return value
}
