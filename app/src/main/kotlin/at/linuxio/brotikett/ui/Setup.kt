package at.linuxio.brotikett.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.linuxio.brotikett.BuildConfig
import at.linuxio.brotikett.data.Theme
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Under(title: String, content: @Composable ColumnScope.() -> Unit) {
    val shell = shell
    Column(Modifier.fillMaxSize()) {
        TopBar(title, { shell.nav.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = Sizes.edge, end = Sizes.edge, bottom = 24.dp), Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun SetupPage() = Under("Settings") {
    val shell = shell
    val settings by shell.app.store.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) scope.launch {
            val done = withContext(Dispatchers.IO) { runCatching { shell.app.contentResolver.openOutputStream(uri, "wt")!!.use(shell.app.library::export) } }
            shell.say(if (done.isSuccess) "Backup written" else "The backup could not be written")
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val count = withContext(Dispatchers.IO) { runCatching { shell.app.contentResolver.openInputStream(uri)!!.use(shell.app.library::restoreAll) } }
            shell.say(count.fold({ if (it == 0) "Nothing newer in this backup" else "$it labels restored" }, { "This file cannot be read as a backup" }))
        }
    }
    Card(title = "Look") {
        Segments(listOf("System", "Light", "Dark"), settings.theme.ordinal) { i -> shell.app.store.change { it.copy(theme = Theme.entries[i]) } }
        Muted("Colour")
        Chips {
            Look.HUES.forEachIndexed { i, name ->
                val colour = Look(look.dark, i).accent
                Box(
                    Modifier.size(Sizes.control).tap(CircleShape, role = Role.RadioButton) { shell.app.store.change { it.copy(hue = i) } }.semantics {
                        contentDescription = name
                        selected = settings.hue == i
                    }.padding(7.dp).background(colour, CircleShape).border(if (settings.hue == i) 3.dp else 0.dp, if (settings.hue == i) look.text else colour, CircleShape),
                )
            }
        }
    }
    Card(title = "Backup", spacing = 4.dp) {
        NavRow("Write a backup", "All labels and their pictures, in one file", Icons.Download) { export.launch("brotikett-${LocalDate.now()}.zip") }
        NavRow("Restore a backup", "Adds what is in it; the newer of two stays", Icons.Upload) { restore.launch(arrayOf("application/zip", "application/octet-stream")) }
    }
    Card { NavRow("About", "Version ${BuildConfig.VERSION_NAME}, licences", Icons.Info) { shell.go(Page.About) } }
}

/** Where the source of the app is: the GPL wants whoever has the app to be able to get it. */
private const val SOURCE = "https://github.com/RayvenClaw/brotikett"

private class Licence(val name: String, val of: String, val file: String)

private val licences = listOf(
    Licence("GNU General Public License 3.0", "Brotikett", "gpl-3.0.txt"),
    Licence("Apache License 2.0", "Jetpack Compose, AndroidX, Kotlin, kotlinx, ZXing", "apache-2.0.txt"),
    Licence("ISC License", "Lucide icons", "lucide.txt"),
    Licence("Kotlin notices", "Kotlin standard library", "kotlin.txt"),
    Licence("BSD 3-Clause License", "ThreeTenBp, in Kotlin's dates and times", "threetenbp.txt"),
    Licence("Boost Software License 1.0", "Boost, in Kotlin's mathematics", "boost.txt"),
    Licence("ZXing notices", "ZXing, for barcodes", "zxing-notice.txt"),
)

@Composable
fun AboutPage() = Under("About") {
    val shell = shell
    Card {
        Text("Brotikett ${BuildConfig.VERSION_NAME}", style = Type.title)
        Label("Labels for Brother P-touch and QL printers, without an account and without tracking.")
        Muted("© 2026 RayvenClaw")
        Muted("Free software under the GNU General Public License, version 3 only. You may share and change it under its terms. It comes without any warranty.")
        Muted("This app is not made or endorsed by Brother Industries. Brother and P-touch are their trademarks, and are named here only to say which printers it works with.")
        Muted("The way of talking to the printers follows Brother's published command references and the free drivers ptouch-print and brother_ql.")
    }
    val context = LocalContext.current
    Card {
        NavRow("Source code", SOURCE.removePrefix("https://"), Icons.Share) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE))) }.onFailure { shell.say("No app can open the link") }
        }
    }
    Card(title = "Licences", spacing = 4.dp) {
        licences.forEachIndexed { i, licence -> NavRow(licence.name, licence.of, Icons.Doc) { shell.go(Page.Licence(i)) } }
    }
}

@Composable
fun LicencePage(at: Int) {
    val shell = shell
    val context = LocalContext.current
    val licence = licences[at]
    val parts = remember(at) { context.assets.open(licence.file).bufferedReader().use { it.readText() }.split(Regex("\n\\s*\n")) }
    Column(Modifier.fillMaxSize()) {
        TopBar(licence.of.substringBefore(','), { shell.nav.back() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = Sizes.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(parts) { Text(it.trimEnd(), Modifier.fillMaxWidth(), style = Type.small) }
        }
    }
}
