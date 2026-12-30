package at.linuxio.brotikett.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import at.linuxio.brotikett.data.Chosen
import at.linuxio.brotikett.data.Way
import at.linuxio.brotikett.label.Element
import at.linuxio.brotikett.link.Finder
import at.linuxio.brotikett.link.State
import at.linuxio.brotikett.print.Media
import at.linuxio.brotikett.print.Medias
import at.linuxio.brotikett.print.Model
import at.linuxio.brotikett.print.Models
import at.linuxio.brotikett.print.Source
import at.linuxio.brotikett.print.TapeColors
import kotlinx.coroutines.launch

private fun icon(way: Way) = when (way) {
    Way.BLUETOOTH, Way.BLE -> Icons.Bluetooth
    Way.USB -> Icons.Usb
    Way.WIFI -> Icons.Wifi
}

fun sourceWords(source: Source) = when (source) {
    Source.BROTHER -> "Made after Brother's reference"
    Source.DRIVER -> "Made after a free driver"
    Source.REPORT -> "Untested: reports of users only"
}

/** Takes a printer as the one in use, learns its model from its name, and asks it how it is. */
fun Shell.use(printer: Chosen) {
    if (printer.way != Way.WIFI || Models.inName(printer.name) != null) return take(printer)
    // only an address was typed: the printer is asked what it is, or a QL would be sent what a P-touch wants
    app.work.launch {
        val said = app.printer.identify(printer.address)
        if (said != null && Models.inName(said) == null) return@launch say("$said is not a label printer the app knows")
        take(printer.copy(name = "${said ?: "Network printer"} (${printer.address})"))
        if (said == null) say("The printer does not say which model it is. Check the model below.")
    }
}

private fun Shell.take(printer: Chosen) {
    val model = Models.inName(printer.name)
    app.store.change { it.copy(printer = printer, model = model?.name ?: it.model, media = model?.let { m -> if (Medias.byId(m, it.media) != null) it.media else Medias.usual(m).id } ?: it.media) }
    ask()
}

/** Asks the printer what is in it, and takes that over. */
fun Shell.ask() {
    val chosen = settings.printer ?: return
    app.work.launch {
        val asked = model
        app.printer.refresh(chosen, asked)
        val status = (app.printer.state.value as? State.Ready)?.status ?: return@launch
        val media = Medias.of(asked, status)
        app.store.change {
            it.copy(
                media = media?.id ?: it.media,
                tapeColor = status.tapeColor.takeIf { code -> TapeColors.tapeName(code) != null } ?: it.tapeColor,
                textColor = status.textColor.takeIf { code -> TapeColors.textName(code) != null } ?: it.textColor,
            )
        }
    }
}

@Composable
fun PrinterPage() {
    val shell = shell
    val context = LocalContext.current
    val settings by shell.app.store.settings.collectAsState()
    val state by shell.app.printer.state.collectAsState()
    val model = shell.model
    val media = Medias.byId(model, settings.media) ?: Medias.usual(model)
    var allowed by remember { mutableStateOf(Finder.allowed(context)) }
    var on by remember { mutableStateOf(Finder.bluetoothOn(context)) }
    var paired by remember { mutableStateOf(listOf<Chosen>()) }
    var plugged by remember { mutableStateOf(listOf<Chosen>()) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val found = remember { mutableStateListOf<Chosen>() }
    var models by remember { mutableStateOf(false) }
    var medias by remember { mutableStateOf(false) }

    fun look() {
        allowed = Finder.allowed(context)
        on = Finder.bluetoothOn(context)
        paired = if (allowed) Finder.paired(context) else emptyList()
        plugged = Finder.plugged(context)
    }
    LifecycleResumeEffect(Unit) {
        look()
        onPauseOrDispose { }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        look()
        if (!allowed) shell.say("Without this permission Bluetooth printers cannot be used")
    }
    // Android 17 asks before an app may reach anything in the home network
    var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    val local = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) shell.say("Without this permission network printers cannot be reached")
        then?.invoke()
        then = null
    }
    fun withNetwork(after: () -> Unit) {
        val permission = "android.permission.ACCESS_LOCAL_NETWORK"
        if (android.os.Build.VERSION.SDK_INT < 37 || context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) after()
        else {
            then = after
            local.launch(permission)
        }
    }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { look() }
    if (searching) {
        LaunchedEffect(allowed, on) {
            if (allowed && on) Finder.nearby(context).collect { p -> if (found.none { it.address == p.address }) found.add(p) }
        }
        LaunchedEffect(Unit) {
            Finder.network(context).collect { p -> if (found.none { it.address == p.address }) found.add(p) }
        }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(30_000)
            searching = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        MainBar("Printer")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = Sizes.edge, end = Sizes.edge, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
            val chosen = settings.printer
            Column(Modifier.fillMaxWidth().background(look.header, Shapes.round).padding(Sizes.pad).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(4.dp)) {
                Text(chosen?.name ?: model.name, color = Color.White, style = Type.sheet)
                Text(printerLine(), color = Color.White, style = Type.muted)
            }
            if (chosen != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button("Ask again", Modifier.weight(1f), Icons.Repeat, enabled = state != State.Connecting && state !is State.Printing) { shell.ask() }
                Button("Forget", Modifier.weight(1f), Icons.Close) {
                    shell.app.work.launch { shell.app.printer.disconnect() }
                    shell.app.store.change { it.copy(printer = null) }
                }
            }

            Card(title = "What is in it", spacing = 4.dp) {
                NavRow(model.name, sourceWords(model.source), Icons.Printer) { models = true }
                NavRow(media.name, if (state is State.Ready && (state as State.Ready).status != null) "As the printer says" else "Choose what you have put in", Icons.Tags) { medias = true }
                if (!model.head.ql) {
                    Muted("Colour of the tape, for the preview", Modifier.padding(top = 6.dp))
                    Swatches(listOf(0x01, 0x03, 0x06, 0x04, 0x05, 0x07, 0x08, 0x22, 0x23), settings.tapeColor, { TapeColors.tape(it) }, { TapeColors.tapeName(it)!! }) { c -> shell.app.store.change { it.copy(tapeColor = c) } }
                    Muted("Colour of the print")
                    Swatches(listOf(0x08, 0x01, 0x04, 0x05, 0x0A), settings.textColor, { TapeColors.text(it) }, { TapeColors.textName(it)!! }) { c -> shell.app.store.change { it.copy(textColor = c) } }
                }
                if (model.twoColor) Toggle("Black and red roll", settings.twoColorMedia, hint = "DK-22251. Red elements are printed red.") { v -> shell.app.store.change { it.copy(twoColorMedia = v) } }
                Button("Test print", Modifier.fillMaxSize().padding(top = 6.dp), Icons.Printer) { testPrint(shell) }
            }

            if (!allowed) Banner("To find and use Bluetooth printers the app needs your permission.", action = "Allow") { permissions.launch(Finder.bluetoothPermissions) }
            else if (!on) Banner("Bluetooth is switched off.", action = "Switch on") { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }

            val known = paired + plugged
            if (known.isNotEmpty()) Card(title = "Paired and plugged in", spacing = 2.dp) {
                for (printer in known) PrinterRow(printer, chosen) { shell.use(printer) }
            }
            Card(title = "Find a printer", spacing = 2.dp) {
                for (printer in found.filter { f -> known.none { it.address == f.address } }) PrinterRow(printer, chosen) { shell.use(printer) }
                if (searching) {
                    Muted("Searching Bluetooth LE and the network. The printer has to be on and close by.")
                    Bar(null)
                } else Button("Search", Modifier.fillMaxSize(), Icons.Search) {
                    found.clear()
                    withNetwork {
                        if (!allowed) permissions.launch(Finder.bluetoothPermissions)
                        searching = true
                    }
                }
                NavRow("Pair a Bluetooth printer", "In the phone's settings, then come back", Icons.Bluetooth) {
                    runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                }
                NavRow("Enter a network address", "For a printer on Wi-Fi or cable", Icons.Network) {
                    withNetwork { shell.question = Question("Network printer", "The IP address or name of the printer.", "Use", field = "Address", typed = Typed.CODE) { text ->
                        shell.use(Chosen(Way.WIFI, text.trim(), text.trim()))
                    } }
                }
            }
            Card(title = "If something does not work") {
                Muted("The record shows what was sent to the printer and what it answered. It stays on the phone until you share it.")
                Button("Share the record", Modifier.fillMaxSize(), Icons.Share) { shareRecord(shell) }
            }
        }
    }
    ModelSheet(models, { models = false })
    MediaSheet(medias, model, settings.media, { medias = false }) { chosen -> shell.app.store.change { it.copy(media = chosen.id) } }
}

@Composable
private fun PrinterRow(printer: Chosen, chosen: Chosen?, onClick: () -> Unit) {
    val here = chosen?.address == printer.address && chosen.way == printer.way
    NavRow(printer.name, "${printer.way.title} · ${printer.address}" + if (here) " · in use" else "", icon(printer.way), onClick = onClick)
}

@Composable
private fun Swatches(codes: List<Int>, current: Int, colour: (Int) -> Long, name: (Int) -> String, onSelect: (Int) -> Unit) = Chips {
    for (code in codes) Box(
        Modifier.size(Sizes.control).tap(CircleShape, role = Role.RadioButton) { onSelect(code) }.semantics {
            contentDescription = name(code)
            selected = code == current
        }.padding(6.dp).background(Color(colour(code).toInt()), CircleShape)
            .border(if (code == current) 3.dp else 1.dp, if (code == current) look.accent else look.borderControl, CircleShape),
    )
}

private fun testPrint(shell: Shell) {
    val model = shell.model
    val media = Medias.byId(model, shell.settings.media) ?: Medias.usual(model)
    val height = heightOf(media, model)
    val label = at.linuxio.brotikett.label.Label(
        "test", media = media.id, heightMm = height, turned = false,
        elements = listOf(
            Element.Box(1, 1f, 0f, height, height, strokeMm = 0.5f),
            Element.Box(2, 1f, 0f, height / 3, height / 3, filled = true),
            Element.Text(3, height + 3f, height * 0.05f, height * 0.5f, "Brotikett ${media.name}", bold = true),
            Element.Text(4, height + 3f, height * 0.6f, height * 0.35f, "The black square is top left"),
        ),
    )
    printLabels(shell, label, media, listOf(emptyMap<String, String>() to 0), 1, shell.settings.options())
}

private fun shareRecord(shell: Shell) {
    val folder = java.io.File(shell.app.cacheDir, "shared").apply { mkdirs() }
    val file = java.io.File(folder, "brotikett-record.txt")
    val settings = shell.settings
    file.writeText(
        "Brotikett ${at.linuxio.brotikett.BuildConfig.VERSION_NAME}, Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MODEL}\n" +
            "printer: ${settings.printer?.name} over ${settings.printer?.way}, model ${settings.model}, media ${settings.media}\n\n" + shell.app.printer.trace.text() + "\n",
    )
    shareFile(shell, file, "text/plain")
}

@Composable
fun ModelSheet(open: Boolean, onClose: () -> Unit) {
    val shell = shell
    BottomSheet(Unit.takeIf { open }, { "Printer model" }, onClose) {
        for (model in Models.all) SheetRow(Icons.Printer, model.name, sourceWords(model.source), chosen = model.name == shell.model.name) {
            shell.app.store.change { it.copy(model = model.name, media = if (Medias.byId(model, it.media) != null) it.media else Medias.usual(model).id) }
            onClose()
        }
    }
}

@Composable
fun MediaSheet(open: Boolean, model: Model, current: String, onClose: () -> Unit, onSelect: (Media) -> Unit) =
    BottomSheet(Unit.takeIf { open }, { "Tape and labels" }, onClose) {
        for (media in Medias.of(model)) SheetRow(Icons.Tags, media.name, chosen = media.id == current) {
            onSelect(media)
            onClose()
        }
    }
