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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.linuxio.brotikett.label.Counter
import at.linuxio.brotikett.label.Csv
import at.linuxio.brotikett.label.Fill
import at.linuxio.brotikett.label.Label
import at.linuxio.brotikett.label.Table
import at.linuxio.brotikett.print.Encoder
import at.linuxio.brotikett.print.Media
import at.linuxio.brotikett.print.Options
import at.linuxio.brotikett.print.Page as Printed
import java.time.LocalDateTime
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** More than this in one go is surely a mistake, and would fill the memory of the phone. */
const val MOST_LABELS = 500

/**
 * Prints [label] once for every item, a row of a table and a number of the counter, each [copies] times.
 * [done] is called when the printer has taken everything.
 */
fun printLabels(
    shell: Shell, label: Label, media: Media, items: List<Pair<Map<String, String>, Int>>, copies: Int, options: Options, done: () -> Unit = {},
) = shell.print(shell.settings.printer) { chosen ->
    val model = shell.model
    val job = withContext(Dispatchers.Default) {
        require(items.size * copies <= MOST_LABELS) { "At most $MOST_LABELS labels at a time" }
        val now = LocalDateTime.now()
        val two = model.twoColor && options.twoColorMedia
        val pages = items.flatMap { (row, index) ->
            val rendered = shell.app.renderer.render(label, model, media, Fill(now, label.counter, index, row), two)
            rendered.problems.values.firstOrNull()?.let { throw IllegalArgumentException(it) }
            val page = Printed(rendered.black, rendered.red)
            List(copies) { page }
        }
        Encoder.encode(model, media, pages, options)
    }
    val confirmed = shell.app.printer.print(chosen, model, media, job)
    done()
    val count = if (job.pages.size == 1) "" else " ${job.pages.size} labels"
    shell.say(if (confirmed) "Printed$count" else "Sent$count to the printer")
}

@Composable
fun Stepper(name: String, value: String, onLess: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier, hint: String? = null) = Row(
    modifier.fillMaxWidth().heightIn(min = Sizes.control), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(name)
        if (hint != null) Muted(hint)
    }
    IconButton(Icons.Minus, "Less: $name", ground = look.accentSoft, tint = look.accentText, onClick = onLess)
    Box(Modifier.widthIn(min = 72.dp), Alignment.Center) { Text(value, style = Type.row, maxLines = 1) }
    IconButton(Icons.Plus, "More: $name", ground = look.accentSoft, tint = look.accentText, onClick = onMore)
}

fun mm(value: Float): String = ((value * 10).roundToInt() / 10f).let { if (it == it.toInt().toFloat()) "${it.toInt()} mm" else "$it mm" }

@Composable
fun PrintSheet(editing: Editing?, onClose: () -> Unit) = BottomSheet(editing, { "Print" }, onClose) { what ->
    val shell = shell
    val scope = rememberCoroutineScope()
    val settings by shell.app.store.settings.collectAsState()
    val model = shell.model
    val label = what.label
    val media = shell.mediaFor(label, model)
    val columns = remember(label) { Fill.columns(label) }
    val counts = remember(label) { Fill.counts(label) }
    var copies by remember { mutableIntStateOf(1) }
    var amount by remember { mutableIntStateOf(if (counts) 5 else 1) }
    var table by remember { mutableStateOf<Table?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val read = withContext(Dispatchers.IO) {
                runCatching {
                    shell.app.contentResolver.openInputStream(uri)!!.use { input ->
                        // InputStream.readNBytes would be shorter, but only since Android 13
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            require(out.size() + n <= 1_000_000)
                            out.write(buffer, 0, n)
                        }
                        val bytes = out.toByteArray()
                        Csv.parse(bytes.decodeToString())
                    }
                }.getOrNull()
            }
            if (read == null || read.rows.isEmpty()) shell.say("No table with rows can be read from this file") else table = read
        }
    }
    val rows = table?.rows?.size ?: 0
    val items: List<Pair<Map<String, String>, Int>> = table?.let { t -> List(rows) { t.row(it) to it } } ?: List(if (counts) amount else 1) { emptyMap<String, String>() to it }
    val total = items.size * copies

    Column(Modifier.padding(horizontal = Sizes.edge), Arrangement.spacedBy(12.dp)) {
        val picture = shown(label, media, model, settings, items.first().first)
        Box(Modifier.fillMaxWidth().height(88.dp).clip(Shapes.round).background(look.surface2).padding(10.dp), Alignment.Center) {
            if (picture != null) Image(picture.image, "The label as it will be printed", Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.Low)
        }
        Card {
            if (columns.isNotEmpty()) {
                val t = table
                if (t == null) Muted("This label has places to fill: ${columns.joinToString { "{$it}" }}. Choose a CSV file whose first line names these columns.")
                else {
                    Muted("$rows rows with the columns ${t.columns.joinToString()}")
                    val missing = columns.filter { c -> t.columns.none { it.equals(c, true) } }
                    if (missing.isNotEmpty()) Muted("Not in the table, and printed as written: ${missing.joinToString { "{$it}" }}", color = look.danger)
                }
                Button(if (t == null) "Choose a table" else "Choose another table", Modifier.fillMaxWidth(), Icons.Table) { pick.launch("*/*") }
            }
            if (counts) {
                val counter = label.counter
                fun set(new: Counter) = what.change("counter") { it.copy(counter = new) }
                if (table == null) Stepper("Numbers", "$amount", { amount = (amount - 1).coerceAtLeast(1) }, { amount = (amount + 1).coerceAtMost(MOST_LABELS) }, hint = "${counter.at(0)} to ${counter.at(amount - 1)}")
                Stepper("Start at", "${counter.start}", { set(counter.copy(start = counter.start - 1)) }, { set(counter.copy(start = counter.start + 1)) })
                Stepper("Count by", "${counter.step}", { set(counter.copy(step = counter.step - 1)) }, { set(counter.copy(step = counter.step + 1)) })
                Stepper("Digits", "${counter.digits}", { set(counter.copy(digits = (counter.digits - 1).coerceAtLeast(1))) }, { set(counter.copy(digits = (counter.digits + 1).coerceAtMost(12))) })
                TextButton("Enter the start number") {
                    shell.question = Question("Start at", "", "Set", field = "Number", typed = Typed.NUMBER, start = counter.start.toString()) { text ->
                        text.trim().toIntOrNull()?.let { set(counter.copy(start = it)) } ?: shell.say("That is not a whole number")
                    }
                }
            }
            Stepper("Copies", "$copies", { copies = (copies - 1).coerceAtLeast(1) }, { copies = (copies + 1).coerceAtMost(MOST_LABELS) })
        }
        Card(spacing = 4.dp) {
            fun set(change: (at.linuxio.brotikett.data.Settings) -> at.linuxio.brotikett.data.Settings) = shell.app.store.change(change)
            if (model.autoCut) Toggle("Cut the labels off", settings.cut) { v -> set { it.copy(cut = v) } }
            if (model.halfCut) Toggle("Half cut between labels", settings.halfCut, hint = "Cuts the tape but not its backing") { v -> set { it.copy(halfCut = v) } }
            if (media.continuous) {
                Toggle("Keep the last label in the printer", settings.chain, hint = "Saves tape when more labels follow") { v -> set { it.copy(chain = v) } }
                Stepper("Margin", mm(settings.marginMm), { set { it.copy(marginMm = (it.marginMm - 0.5f).coerceAtLeast(1f)) } }, { set { it.copy(marginMm = (it.marginMm + 0.5f).coerceAtMost(20f)) } })
            }
            if (!model.head.ql) Toggle("Mirrored", settings.mirror, hint = "For clear tape that is read through the glass") { v -> set { it.copy(mirror = v) } }
            if (model.highRes) Toggle("Fine", settings.highRes, hint = "Twice the dots along the tape, and slower") { v -> set { it.copy(highRes = v) } }
        }
        Text(printerLine(), color = look.muted, style = Type.small)
        val ready = columns.isEmpty() || table != null
        Button(
            if (total == 1) "Print" else "Print $total labels", Modifier.fillMaxWidth().semantics { contentDescription = "Print now" }, Icons.Printer,
            primary = true, enabled = ready && total <= MOST_LABELS,
        ) {
            onClose()
            val start = label.counter.start
            printLabels(shell, label, media, items, copies, settings.options()) {
                // the next run of numbers begins where this one ended
                if (counts) what.change { it.copy(counter = it.counter.copy(start = start + items.size * it.counter.step)) }
                what.save()
            }
        }
    }
}
