package at.linuxio.brotikett.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.linuxio.brotikett.label.CodeKind
import at.linuxio.brotikett.label.Element
import at.linuxio.brotikett.label.Label
import at.linuxio.brotikett.link.State

fun title(label: Label): String = label.name.ifBlank {
    label.elements.firstNotNullOfOrNull { (it as? Element.Text)?.text?.lineSequence()?.first()?.takeIf(String::isNotBlank) }
        ?: label.elements.firstNotNullOfOrNull { (it as? Element.Code)?.content?.takeIf(String::isNotBlank) }
        ?: "Label"
}

/** The words about the state of the printer, short. */
@Composable
fun printerLine(): String {
    val shell = shell
    val state by shell.app.printer.state.collectAsState()
    val settings by shell.app.store.settings.collectAsState()
    val name = settings.printer?.name ?: return "No printer chosen. Labels are made for ${settings.model}."
    return when (val s = state) {
        State.Off -> "$name · not connected"
        State.Connecting -> "$name · connecting…"
        is State.Ready -> if (s.status == null) "$name · ready" else "$name · " + (s.status.problems(shell.model.head.ql).firstOrNull() ?: "ready")
        is State.Printing -> "$name · printing ${s.page} of ${s.of}"
        is State.Failed -> "$name · ${s.why}"
    }
}

@Composable
fun LabelsPage() {
    val shell = shell
    val all by shell.app.library.list.collectAsState()
    var search by rememberSaveable { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Label?>(null) }
    val found = remember(all, search) {
        all.filter { label ->
            search.isBlank() || title(label).contains(search.trim(), true) || label.elements.any { (it as? Element.Text)?.text?.contains(search.trim(), true) == true }
        }.sortedByDescending { it.favorite }
    }
    Column(Modifier.fillMaxSize()) {
        MainBar("Brotikett")
        if (all.isEmpty()) {
            Empty(Icons.Tags, "No labels yet", "Make one with the + button. It is kept here to print again.", "New label", Modifier.weight(1f)) { shell.adding = true }
        } else LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = Sizes.edge, end = Sizes.edge, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Box(Modifier.heightIn(min = 54.dp).fillMaxWidth().background(look.surface, Shapes.round)) {
                    SearchLine(search) { search = it }
                }
            }
            item {
                Card(onClick = { shell.nav.choose(Page.Printers) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Printer)
                        Column(Modifier.weight(1f)) {
                            Text(shell.model.name, style = Type.row)
                            Text(printerLine(), color = look.muted, style = Type.small)
                        }
                        Pic(Icons.Next, look.muted, 18.dp)
                    }
                }
            }
            if (found.isEmpty()) item { Muted("Nothing is called “${search.trim()}”.", Modifier.padding(12.dp)) }
            items(found, key = { it.id }) { label -> LabelCard(label, { shell.open(label.id) }, { chosen = label }) }
        }
    }
    LabelSheet(chosen) { chosen = null }
}

@Composable
private fun SearchLine(value: String, onChange: (String) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Pic(Icons.Search, look.muted)
    androidx.compose.foundation.text.BasicTextField(
        value, onChange, Modifier.weight(1f).semantics { contentDescription = "Search labels" }, singleLine = true,
        textStyle = Type.label.copy(color = look.text), cursorBrush = androidx.compose.ui.graphics.SolidColor(look.accent),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text("Search labels", color = look.hint)
                inner()
            }
        },
    )
    if (value.isNotEmpty()) IconButton(Icons.Close, "Clear search", tint = look.muted) { onChange("") }
}

@Composable
private fun LabelCard(label: Label, onClick: () -> Unit, onHold: () -> Unit) {
    val shell = shell
    val settings by shell.app.store.settings.collectAsState()
    val model = shell.model
    val media = shell.mediaFor(label, model)
    val picture = shown(label, media, model, settings)
    Column(
        Modifier.fillMaxWidth().tap(Shapes.round, look.surface, onHold = onHold, onTap = onClick).padding(Sizes.pad)
            .semantics(mergeDescendants = true) { contentDescription = title(label) },
        Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(72.dp).clip(Shapes.small).background(look.surface2).padding(8.dp), Alignment.Center) {
            if (picture != null) Image(
                picture.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.Low,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (label.favorite) Pic(Icons.Star, look.accent, 18.dp)
            Text(title(label), Modifier.weight(1f), style = Type.row, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(media.name, color = look.muted, style = Type.small)
        }
    }
}

@Composable
private fun LabelSheet(label: Label?, onClose: () -> Unit) {
    val shell = shell
    BottomSheet(label, { title(it) }, onClose) { what ->
        SheetRow(Icons.Edit, "Edit") { onClose(); shell.open(what.id) }
        SheetRow(Icons.Copy, "Duplicate") { onClose(); shell.duplicate(what) }
        SheetRow(Icons.Star, if (what.favorite) "No longer a favourite" else "Favourite", "Favourites stand first") {
            onClose()
            shell.app.library.save(what.copy(favorite = !what.favorite))
        }
        SheetRow(Icons.Share, "Share as a picture") {
            onClose()
            shareImage(shell, what)
        }
        SheetRow(Icons.Trash, "Delete", danger = true) { onClose(); shell.delete(what) }
    }
}

@Composable
fun SheetRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, hint: String? = null, chosen: Boolean = false, danger: Boolean = false, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).tap(Shapes.small, if (chosen) look.accentSoft else null, onTap = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    IconTile(icon, tint = if (danger) look.danger else look.accent)
    Column(Modifier.weight(1f)) {
        Text(text, color = if (danger) look.danger else look.text, style = Type.row)
        if (hint != null) Text(hint, color = look.muted, style = Type.small)
    }
    if (chosen) Pic(Icons.Check, look.accentText)
}

/** A starting point for a new label. */
internal class Start(val icon: androidx.compose.ui.graphics.vector.ImageVector, val name: String, val hint: String, val make: (Label) -> Label)

internal fun starts(): List<Start> = listOf(
    Start(Icons.Letters, "Text", "One or two lines") { it.copy(elements = listOf(Element.Text(1, 1f, 0f, it.heightMm, "Text"))) },
    Start(Icons.Qr, "QR code", "A link, with words beside it") {
        it.copy(
            elements = listOf(
                Element.Code(1, 1f, 0f, it.heightMm, "https://"),
                Element.Text(2, it.heightMm + 2.5f, it.heightMm * 0.25f, it.heightMm * 0.5f, "Scan me"),
            ),
        )
    },
    Start(Icons.Barcode, "Barcode", "Code 128, EAN and others") {
        it.copy(elements = listOf(Element.Code(1, 2f, 0f, it.heightMm, "123456789", CodeKind.CODE_128)), paddingMm = 2f)
    },
    Start(Icons.Box, "Storage box", "A sign and a name") {
        it.copy(
            elements = listOf(
                Element.Symbol(1, 1f, 0f, it.heightMm, "box"),
                Element.Text(2, it.heightMm + 2f, it.heightMm * 0.12f, it.heightMm * 0.76f, "Cables", bold = true),
            ),
        )
    },
    Start(Icons.Plug, "Cable flag", "Twice the text, to fold around a cable") {
        val width = 25f
        val h = it.heightMm * 0.7f
        it.copy(
            lengthMm = width * 2 + 12f,
            elements = listOf(
                Element.Text(1, 1f, (it.heightMm - h) / 2, h, "LAN 1", bold = true),
                Element.Text(2, width + 13f, (it.heightMm - h) / 2, h, "LAN 1", bold = true),
                Element.Box(3, width + 6f, 0f, it.heightMm, 0.3f, filled = true),
            ),
        )
    },
    Start(Icons.Calendar, "Date", "What was opened or made today") {
        it.copy(elements = listOf(Element.Text(1, 1f, it.heightMm * 0.1f, it.heightMm * 0.8f, "Made {date}")))
    },
    Start(Icons.Hash, "Numbered", "A run of numbers: 001, 002, 003") {
        it.copy(
            counter = it.counter.copy(digits = 3),
            elements = listOf(Element.Text(1, 1f, it.heightMm * 0.1f, it.heightMm * 0.8f, "No. {n}", bold = true)),
        )
    },
    Start(Icons.Table, "From a table", "One label for each line of a CSV file") {
        it.copy(elements = listOf(Element.Text(1, 1f, it.heightMm * 0.1f, it.heightMm * 0.8f, "{name}")))
    },
    Start(Icons.Mail, "Address", "Three lines; across a wide roll") {
        val words = "Name\nStreet 1\n1234 Town"
        // on a narrow tape lines that run across would be too small to read
        if (it.heightMm < 25f) it.copy(elements = listOf(Element.Text(1, 1f, 0f, it.heightMm, words)))
        else it.copy(turned = true, elements = listOf(Element.Text(1, 1f, 1f, (it.heightMm * 0.45f).coerceAtMost(24f), words)))
    },
    Start(Icons.Frame, "Empty", "Start from nothing") { it },
)

/** Behind the + button: what kind of label it is going to be. */
@Composable
fun AddSheet() {
    val shell = shell
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? -> if (uri != null) shell.receive(null, uri) }
    BottomSheet(Unit.takeIf { shell.adding }, { "New label" }, { shell.adding = false }) {
        val all = starts()
        Column(Modifier.padding(horizontal = Sizes.edge), Arrangement.spacedBy(10.dp)) {
            val tiles = all + Start(Icons.Image, "Picture", "A logo or a drawing") { it }
            for (two in tiles.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (start in two) Column(
                    Modifier.weight(1f).heightIn(min = 120.dp).tap(Shapes.round, look.surface) {
                        shell.adding = false
                        if (start.name == "Picture") picker.launch("image/*") else shell.create(start.make(shell.blank()))
                    }.padding(14.dp),
                    Arrangement.spacedBy(8.dp),
                ) {
                    IconTile(start.icon)
                    Text(start.name, style = Type.row)
                    Text(start.hint, color = look.muted, style = Type.small)
                }
                if (two.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}
