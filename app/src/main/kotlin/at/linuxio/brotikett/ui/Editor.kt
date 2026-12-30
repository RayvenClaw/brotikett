package at.linuxio.brotikett.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import at.linuxio.brotikett.label.Align
import at.linuxio.brotikett.label.CodeKind
import at.linuxio.brotikett.label.Element
import at.linuxio.brotikett.label.Face
import at.linuxio.brotikett.label.Label
import at.linuxio.brotikett.link.State
import at.linuxio.brotikett.print.Media
import at.linuxio.brotikett.print.Model
import at.linuxio.brotikett.render.Symbols
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun EditorPage(id: String) {
    val shell = shell
    val spot = LocalSpot.current
    val editing = remember(id) { shell.editing?.takeIf { it.id == id } ?: shell.app.library.get(id)?.let(shell::edit) }
    if (editing == null) {
        LaunchedEffect(Unit) { shell.nav.leave(spot) }
        return
    }
    val label = editing.label
    val settings by shell.app.store.settings.collectAsState()
    val state by shell.app.printer.state.collectAsState()
    val model = shell.model
    val media = shell.mediaFor(label, model)
    var medias by remember { mutableStateOf(false) }
    var symbols by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var printing by remember { mutableStateOf<Editing?>(null) }
    val picture = shown(label, media, model, settings)

    Column(Modifier.fillMaxSize()) {
        TopBar(title(label), {
            shell.closeEditor()
            shell.nav.back()
        }) {
            IconButton(Icons.Undo, "Undo", enabled = editing.canUndo) { editing.undo() }
            IconButton(Icons.Redo, "Redo", enabled = editing.canRedo) { editing.redo() }
            IconButton(Icons.Edit, "Name the label") {
                shell.question = Question("Name", "", "Save", field = "Name of the label", typed = Typed.TEXT, start = label.name) { name ->
                    editing.change { it.copy(name = name.trim()) }
                }
            }
        }
        if (picture != null) Tape(editing, picture, media, model) else Box(Modifier.fillMaxWidth().height(TAPE + 24.dp))
        ChipLine {
            Chip(media.name, icon = Icons.Tags, more = true) { medias = true }
            if (media.continuous) {
                Chip(label.lengthMm?.let(::mm) ?: "Auto length", icon = Icons.Frame, more = true) {
                    shell.question = Question(
                        "Length", "In millimetres. Leave it at 0 and the label is as long as what is on it.", "Set", field = "Millimetres", typed = Typed.NUMBER,
                        start = label.lengthMm?.let { "%.0f".format(java.util.Locale.ROOT, it) } ?: "0",
                    ) { text ->
                        val value = text.trim().replace(',', '.').toFloatOrNull()
                        if (value == null || value < 0 || value > 1000) shell.say("Enter a length from 0 to 1000 mm")
                        else editing.change { it.copy(lengthMm = value.takeIf { v -> v >= 4f }) }
                    }
                }
            }
            Chip(if (label.turned) "Across" else "Along", icon = Icons.Turn) { editing.change { it.copy(turned = !it.turned) } }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = Sizes.edge, end = Sizes.edge, top = 12.dp, bottom = 16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            val s = state
            if (s is State.Printing) Card {
                Text("Printing ${s.page} of ${s.of}")
                Bar(if (s.of > 1) s.page.toFloat() / s.of else null)
            }
            val element = editing.element
            picture?.rendered?.problems?.values?.firstOrNull()?.let { Notice(it, danger = true) }
            if (element == null) AddTiles(editing, { symbols = it })
            else key(element.id) { Properties(editing, element, model, settings.twoColorMedia, { symbols = it }) }
        }
        BottomAction {
            Button("Print", Modifier.weight(1f), Icons.Printer, primary = true, enabled = label.elements.isNotEmpty() && state !is State.Printing) {
                editing.save()
                printing = editing
            }
        }
    }
    MediaSheet(medias, model, media.id, { medias = false }) { chosen ->
        editing.change { it.copy(media = chosen.id, heightMm = heightOf(chosen, model)).scaled(heightOf(chosen, model) / it.heightMm) }
    }
    BottomSheet(symbols, { "Symbol" }, { symbols = null }) { pick ->
        Column(Modifier.padding(horizontal = Sizes.edge), Arrangement.spacedBy(4.dp)) {
            for (row in Symbols.all.entries.chunked(5)) Row {
                for ((name, icon) in row) Box(
                    Modifier.weight(1f).heightIn(min = 56.dp).tap(Shapes.small) {
                        symbols = null
                        pick(name)
                    }.semantics { contentDescription = name }, Alignment.Center,
                ) { Pic(icon(), look.text, 30.dp) }
                repeat(5 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    PrintSheet(printing) { printing = null }
}

/** Everything grows or shrinks together when the tape changes. */
private fun Label.scaled(by: Float): Label = if (abs(by - 1f) < 0.01f) this else copy(
    elements = elements.map { element ->
        val moved = element.moved(element.x * by, element.y * by)
        when (moved) {
            is Element.Text -> moved.copy(h = moved.h * by)
            is Element.Code -> moved.copy(h = moved.h * by)
            is Element.Picture -> moved.copy(h = moved.h * by, w = moved.w * by)
            is Element.Symbol -> moved.copy(h = moved.h * by)
            is Element.Box -> moved.copy(h = moved.h * by, w = moved.w * by)
        }
    },
    lengthMm = lengthMm?.let { it * by },
)

private val TAPE = 132.dp

/** The label on its tape, as large as fits. An element is chosen by a tap, moved by dragging and sized by its corner. */
@Composable
private fun Tape(editing: Editing, picture: Shown, media: Media, model: Model) {
    val rendered = picture.rendered
    val density = LocalDensity.current
    val accent = look.accent
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        val room = with(density) { (maxWidth - Sizes.edge * 2).toPx() }
        // the printer cannot reach the edges of the tape: they are shown, so that it is seen why
        val tapeMm = if (media.widthMm > 0) media.widthMm.toFloat() else heightOf(media, model)
        val printMm = heightOf(media, model)
        val edgeShare = max(0f, (tapeMm - printMm) / 2 / printMm)
        val high = with(density) { (if (editing.label.turned) 220.dp else TAPE).toPx() }
        var scale = high / (rendered.height + if (editing.label.turned) 0f else 2 * edgeShare * rendered.height)
        if (editing.label.turned) scale = min(scale, room / (rendered.width * (1 + 2 * edgeShare)))
        val edge = edgeShare * (if (editing.label.turned) rendered.width else rendered.height) * scale
        val edgeX = if (editing.label.turned) edge else 0f
        val edgeY = if (editing.label.turned) 0f else edge
        val wide = rendered.width * scale + 2 * edgeX
        val tall = rendered.height * scale + 2 * edgeY
        // room behind the label, so that something can be dragged there and makes it longer
        val tail = if (!editing.label.turned && media.continuous && editing.label.lengthMm == null) with(density) { 32.dp.toPx() } else 0f

        val now = rememberUpdatedState(Triple(rendered, scale, Offset(edgeX, edgeY)))

        Box(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Sizes.edge),
        ) {
            Box(Modifier.widthIn(min = with(density) { room.toDp() }), Alignment.Center) {
                Canvas(
                    Modifier.size(with(density) { (wide + tail).toDp() }, with(density) { tall.toDp() })
                        .semantics { contentDescription = "The label. Tap an element to choose it, drag to move it." }
                        .pointerInput(editing) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val (seen, s, at) = now.value
                                val point = (down.position - at) / s
                                val slop = 20.dp.toPx() / s
                                val chosen = seen.places.firstOrNull { it.id == editing.selected }
                                val corner = chosen != null && abs(point.x - chosen.box.right) < slop && abs(point.y - chosen.box.bottom) < slop
                                val inside = chosen != null && chosen.box.let { point.x >= it.left - slop / 2 && point.x <= it.right + slop / 2 && point.y >= it.top - slop / 2 && point.y <= it.bottom + slop / 2 }
                                if (corner || inside) {
                                    // on the chosen one: this finger moves or sizes it, and nothing else scrolls
                                    down.consume()
                                    val start = editing.element ?: return@awaitEachGesture
                                    var total = Offset.Zero
                                    var moved = false
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        total += change.positionChange()
                                        change.consume()
                                        if (!moved && total.getDistance() < viewConfiguration.touchSlop) continue
                                        moved = true
                                        val (live, k, _) = now.value
                                        // dots of the picture to millimetres of the design
                                        val dx = total.x / s / seen.perMm
                                        val dy = total.y / s / seen.perMm
                                        val next = if (corner) sized(start, dx, dy) else {
                                            val box = live.places.firstOrNull { it.id == start.id }?.box
                                            var x = max(0f, start.x + dx)
                                            var y = start.y + dy
                                            if (box != null) {
                                                // it holds on to the edges and the middle
                                                val own = box.height() / live.perMm
                                                val across = live.height / live.perMm
                                                val near = 8.dp.toPx() / k / live.perMm
                                                if (!editing.label.turned) listOf(0f, (across - own) / 2, across - own).firstOrNull { abs(it - y) < near }?.let { y = it }
                                                else {
                                                    val width = box.width() / live.perMm
                                                    val all = live.width / live.perMm
                                                    listOf(0f, (all - width) / 2, all - width).firstOrNull { abs(it - x) < near }?.let { x = it }
                                                }
                                            }
                                            start.moved(x, y)
                                        }
                                        editing.set(next, "drag")
                                    }
                                } else {
                                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                                    val hit = (up.position - at) / s
                                    // the smallest one under the finger, so that what lies inside of a frame can be chosen
                                    editing.selected = seen.places.filter { p -> hit.x >= p.box.left - slop / 2 && hit.x <= p.box.right + slop / 2 && hit.y >= p.box.top - slop / 2 && hit.y <= p.box.bottom + slop / 2 }
                                        .minByOrNull { it.box.width() * it.box.height() }?.id
                                }
                            }
                        },
                ) {
                    drawRect(Color(picture.paper.toInt()), size = Size(wide, tall))
                    drawImage(
                        picture.image, srcOffset = IntOffset.Zero, srcSize = IntSize(picture.image.width, picture.image.height),
                        dstOffset = IntOffset(edgeX.roundToInt(), edgeY.roundToInt()),
                        dstSize = IntSize((rendered.width * scale).roundToInt(), (rendered.height * scale).roundToInt()),
                        filterQuality = FilterQuality.None,
                    )
                    // what the printer does not reach
                    val shade = Color(0x18000000)
                    drawRect(shade, size = Size(if (edgeX > 0) edgeX else wide, if (edgeY > 0) edgeY else tall))
                    drawRect(shade, Offset(if (edgeX > 0) wide - edgeX else 0f, if (edgeY > 0) tall - edgeY else 0f), Size(if (edgeX > 0) edgeX else wide, if (edgeY > 0) edgeY else tall))
                    rendered.places.firstOrNull { it.id == editing.selected }?.let { place ->
                        val box = Rect(edgeX + place.box.left * scale, edgeY + place.box.top * scale, edgeX + place.box.right * scale, edgeY + place.box.bottom * scale)
                        drawRect(accent, box.topLeft, box.size, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
                        drawCircle(Color.White, 9.dp.toPx(), box.bottomRight)
                        drawCircle(accent, 7.dp.toPx(), box.bottomRight)
                    }
                }
            }
        }
    }
}

/** An element sized by dragging its corner by so many millimetres. */
private fun sized(start: Element, dx: Float, dy: Float): Element {
    val odd = start.turns % 2 != 0
    // turned by a quarter, its height lies along the tape
    val dh = if (odd) dx else dy
    val dw = if (odd) dy else dx
    return when (start) {
        is Element.Box -> start.copy(h = tidy(start.h + dh), w = tidy(start.w + dw))
        is Element.Picture -> {
            val h = tidy(start.h + dh)
            start.copy(h = h, w = start.w * h / start.h)
        }
        is Element.Text -> start.copy(h = tidy(start.h + dh))
        is Element.Code -> start.copy(h = tidy(start.h + dh))
        is Element.Symbol -> start.copy(h = tidy(start.h + dh))
    }
}

private fun tidy(mm: Float) = ((mm * 10).roundToInt() / 10f).coerceIn(0.3f, 300f)

/** What can be put on a label. */
@Composable
private fun AddTiles(editing: Editing, pickSymbol: ((String) -> Unit) -> Unit) {
    val shell = shell
    val scope = rememberCoroutineScope()
    val label = editing.label
    val h = label.heightMm
    // behind what is there already, along the direction of the writing
    fun free(): Pair<Float, Float> {
        val end = label.elements.maxOfOrNull { element ->
            if (label.turned) element.y + element.h else element.x + when (element) {
                is Element.Box -> element.w
                is Element.Picture -> element.w
                is Element.Text -> element.h * 0.5f * element.text.lineSequence().maxOf { it.length } / element.text.lineSequence().count()
                else -> element.h
            }
        } ?: 0f
        return if (label.turned) 1f to end + 1f else end + 1f to 0f
    }
    val size = if (label.turned) min(h, 12f) else h
    val image = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val taken = shell.takePicture(uri) ?: return@launch shell.say("This picture cannot be read")
            val (x, y) = free()
            editing.add { Element.Picture(it, x, y, size, taken.first, size * taken.second) }
        }
    }
    Muted(if (label.elements.isEmpty()) "Put something on the label:" else "Tap something on the label to change it, or add:")
    val tiles: List<Triple<androidx.compose.ui.graphics.vector.ImageVector, String, () -> Unit>> = listOf(
        Triple(Icons.Letters, "Text") { val (x, y) = free(); editing.add { Element.Text(it, x, y, size, "Text") } },
        Triple(Icons.Qr, "QR code") { val (x, y) = free(); editing.add { Element.Code(it, x, y, size, "https://") } },
        Triple(Icons.Barcode, "Barcode") { val (x, y) = free(); editing.add { Element.Code(it, x, y, size, "123456789", CodeKind.CODE_128) } },
        Triple(Icons.Image, "Picture") { image.launch("image/*") },
        Triple(Icons.Star, "Symbol") { pickSymbol { name -> val (x, y) = free(); editing.add { Element.Symbol(it, x, y, size, name) } } },
        Triple(Icons.Frame, "Frame") { editing.add { Element.Box(it, 0f, 0f, h, max(20f, h), strokeMm = 0.4f, cornerMm = 1f) } },
        Triple(Icons.Line, "Line") { val (x, y) = free(); editing.add { Element.Box(it, x, y, if (label.turned) 0.4f else h, if (label.turned) h - 2f else 0.4f, filled = true) } },
        Triple(Icons.Calendar, "Date") { val (x, y) = free(); editing.add { Element.Text(it, x, y, size * 0.6f, "{date}") } },
    )
    for (row in tiles.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((icon, name, onClick) in row) Column(
            Modifier.weight(1f).heightIn(min = 76.dp).tap(Shapes.radius, look.surface, onTap = onClick).padding(vertical = 10.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
        ) {
            Pic(icon, look.accentText)
            Text(name, style = Type.tag.atMost(16.dp), maxLines = 1)
        }
    }
}

/** All there is to set about the chosen element. */
@Composable
private fun Properties(editing: Editing, element: Element, model: Model, twoColorMedia: Boolean, pickSymbol: ((String) -> Unit) -> Unit) {
    val shell = shell
    val label = editing.label
    Card {
        when (element) {
            is Element.Text -> {
                Field(element.text, { editing.set(element.copy(text = it), "text") }, "Text", typed = Typed.TEXT, lines = 2, now = element.text == "Text")
                Inserts(label) { editing.set(element.copy(text = if (element.text == "Text") it else element.text + it)) }
                ChipLine(Modifier.padding(horizontal = 0.dp)) {
                    for (face in Face.entries) Chip(face.name.lowercase().replaceFirstChar(Char::uppercase), element.face == face) { editing.set(element.copy(face = face)) }
                }
                Chips {
                    Chip("Bold", element.bold, Icons.Bold) { editing.set(element.copy(bold = !element.bold)) }
                    Chip("Italic", element.italic, Icons.Italic) { editing.set(element.copy(italic = !element.italic)) }
                    Chip("Underline", element.underline, Icons.Underline) { editing.set(element.copy(underline = !element.underline)) }
                    Chip("White on black", element.inverted) { editing.set(element.copy(inverted = !element.inverted)) }
                }
                if ('\n' in element.text) Segments(listOf("Left", "Centre", "Right"), element.align.ordinal) { editing.set(element.copy(align = Align.entries[it])) }
                Height(editing, element) { element.copy(h = it) }
            }
            is Element.Code -> {
                Field(element.content, { editing.set(element.copy(content = it), "content") }, "Content", typed = Typed.CODE, lines = 1)
                Inserts(label) { editing.set(element.copy(content = element.content + it)) }
                Chips { for (kind in CodeKind.entries) Chip(kind.title, element.kind == kind) { editing.set(element.copy(kind = kind)) } }
                Height(editing, element) { element.copy(h = it) }
                if (!element.kind.twoDimensional) {
                    Toggle("Content in letters below", element.caption) { editing.set(element.copy(caption = it)) }
                    Stepper("Narrowest bar", mm2(element.moduleMm), { editing.set(element.copy(moduleMm = (element.moduleMm - 0.08f).coerceAtLeast(0.17f))) }, { editing.set(element.copy(moduleMm = (element.moduleMm + 0.08f).coerceAtMost(1.2f))) })
                }
            }
            is Element.Picture -> {
                Height(editing, element) { element.copy(h = it, w = element.w * it / element.h) }
                Stepper("Darkness", "${(element.threshold * 100).roundToInt()} %", { editing.set(element.copy(threshold = (element.threshold - 0.05f).coerceAtLeast(0.05f))) }, { editing.set(element.copy(threshold = (element.threshold + 0.05f).coerceAtMost(0.95f))) })
                Toggle("Shades as dots", element.dither, hint = "For photos; switch off for logos and drawings") { editing.set(element.copy(dither = it)) }
                Toggle("Inverted", element.inverted) { editing.set(element.copy(inverted = it)) }
            }
            is Element.Symbol -> {
                NavRow("Symbol", element.symbol, Symbols.all[element.symbol]?.invoke() ?: Icons.Star) { pickSymbol { editing.set(element.copy(symbol = it)) } }
                Height(editing, element) { element.copy(h = it) }
            }
            is Element.Box -> {
                Stepper("Width", mm(element.w), { editing.set(element.copy(w = tidy(element.w - step(element.w))), "w") }, { editing.set(element.copy(w = tidy(element.w + step(element.w))), "w") })
                Height(editing, element) { element.copy(h = it) }
                Toggle("Filled", element.filled) { editing.set(element.copy(filled = it)) }
                if (!element.filled) Stepper("Line", mm(element.strokeMm), { editing.set(element.copy(strokeMm = tidy(element.strokeMm - 0.1f))) }, { editing.set(element.copy(strokeMm = tidy(element.strokeMm + 0.1f))) })
                Stepper("Round corners", mm(element.cornerMm), { editing.set(element.copy(cornerMm = (element.cornerMm - 0.5f).coerceAtLeast(0f))) }, { editing.set(element.copy(cornerMm = (element.cornerMm + 0.5f).coerceAtMost(20f))) })
            }
        }
        if (model.twoColor && twoColorMedia) Toggle("Red", element.red) { editing.set(element.with(red = it)) }
    }
    Card(title = "Place") {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            fun nudge(dx: Float, dy: Float) = editing.set(element.moved(max(0f, ((element.x + dx) * 10).roundToInt() / 10f), ((element.y + dy) * 10).roundToInt() / 10f), "nudge")
            IconButton(Icons.ArrowLeft, "Move left", ground = look.surface2) { nudge(-0.5f, 0f) }
            IconButton(Icons.ArrowRight, "Move right", ground = look.surface2) { nudge(0.5f, 0f) }
            IconButton(Icons.ArrowUp, "Move up", ground = look.surface2) { nudge(0f, -0.5f) }
            IconButton(Icons.ArrowDown, "Move down", ground = look.surface2) { nudge(0f, 0.5f) }
            IconButton(Icons.Turn, "Turn", ground = look.surface2) { editing.set(element.with(turns = (element.turns + 1) % 4)) }
            IconButton(Icons.Layers, "Bring to the front", ground = look.surface2) { editing.change { it.copy(elements = it.elements - element + element) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Done", Modifier.weight(1f)) { editing.selected = null }
            Button("Copy", Modifier.weight(1f)) {
                editing.add { element.with(id = it).moved(element.x + 2f, element.y) }
            }
            Button("Remove", Modifier.weight(1f), danger = true) {
                editing.remove(element)
                shell.say("Removed", "Undo") { editing.undo() }
            }
        }
    }
}

private fun mm2(value: Float) = "${(value * 100).roundToInt() / 100f} mm"

private fun step(mm: Float) = if (mm < 3f) 0.1f else if (mm < 20f) 0.5f else 1f

@Composable
private fun Height(editing: Editing, element: Element, with: (Float) -> Element) {
    val full = editing.label.heightMm
    Stepper(
        if (element is Element.Text) "Size" else "Height", mm(element.h),
        { editing.set(with(tidy(element.h - step(element.h))), "h") }, { editing.set(with(tidy(element.h + step(element.h))), "h") },
    )
    if (!editing.label.turned && abs(element.h - full) > 0.05f && element.turns % 2 == 0) TextButton("Fill the height of the tape") { editing.set(with(full).moved(element.x, 0f)) }
}

/** Places that are filled in when printing. */
@Composable
private fun Inserts(label: Label, insert: (String) -> Unit) = ChipLine(Modifier.padding(horizontal = 0.dp)) {
    Chip("Date", icon = Icons.Plus) { insert("{date}") }
    Chip("Time", icon = Icons.Plus) { insert("{time}") }
    Chip("Number", icon = Icons.Plus) { insert("{n}") }
    Chip("In 14 days", icon = Icons.Plus) { insert("{date+14}") }
}
