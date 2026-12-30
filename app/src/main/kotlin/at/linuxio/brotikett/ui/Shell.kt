package at.linuxio.brotikett.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import at.linuxio.brotikett.App
import at.linuxio.brotikett.data.Chosen
import at.linuxio.brotikett.data.Settings
import at.linuxio.brotikett.label.Element
import at.linuxio.brotikett.label.Label
import at.linuxio.brotikett.print.Media
import at.linuxio.brotikett.print.Medias
import at.linuxio.brotikett.print.Model
import at.linuxio.brotikett.print.Models
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Page {
    sealed interface Tab : Page
    data object Labels : Tab
    data object Printers : Tab
    data class Edit(val id: String) : Page
    data object Setup : Page
    data object About : Page
    data class Licence(val at: Int) : Page
}

class Spot(val key: String, val page: Page, val depth: Int)

class Nav {
    private var count = 0
    private fun spot(page: Page, depth: Int) = Spot("${count++}", page, depth)

    private val tabs = mapOf<Page.Tab, Spot>(Page.Labels to Spot("labels", Page.Labels, 0), Page.Printers to Spot("printers", Page.Printers, 0))
    val spots = mutableStateListOf(tabs.getValue(Page.Labels))
    val top get() = spots.last()
    val depth get() = spots.size

    fun go(page: Page) {
        if (page is Page.Tab) return choose(page)
        if (top.page != page) spots.add(spot(page, spots.size))
    }

    fun choose(tab: Page.Tab) {
        spots.clear()
        spots.add(tabs.getValue(tab))
    }

    fun back() {
        if (spots.size > 1) spots.removeAt(spots.lastIndex)
        else if (top.page != Page.Labels) choose(Page.Labels)
    }

    /** Closes this one page, if it is still the one on top. */
    fun leave(spot: Spot) {
        if (top === spot) back()
    }
}

class Toast(val text: String, val action: String? = null, val onAction: () -> Unit = {})

class Question(
    val title: String, val text: String = "", val yes: String = "OK", val no: String = "Cancel", val danger: Boolean = false,
    val field: String? = null, val typed: Typed = Typed.TEXT, val start: String = "", val onYes: (String) -> Unit,
)

/** What the whole app shares while it is on the screen. */
class Shell(val app: App) {
    val nav = Nav()
    var toast by mutableStateOf<Toast?>(null)
    var question by mutableStateOf<Question?>(null)
    var adding by mutableStateOf(false)
    /** The label that is being edited, with all that can be undone. */
    var editing: Editing? = null
        private set

    val settings: Settings get() = app.store.settings.value
    val model: Model get() = Models.byName(settings.model) ?: Models.byName("PT-P710BT")!!

    /** The tape or paper of a label on the printer at hand; if it does not take it, what it usually holds. */
    fun mediaFor(label: Label, model: Model = this.model): Media = Medias.byId(model, label.media) ?: Medias.usual(model)

    fun go(page: Page) = nav.go(page)
    fun say(text: String, action: String? = null, onAction: () -> Unit = {}) {
        toast = Toast(text, action, onAction)
    }

    fun edit(label: Label): Editing = editing?.takeIf { it.id == label.id } ?: Editing(this, label).also { editing = it }

    fun open(id: String) = go(Page.Edit(id))

    /** Writes down what is being edited. */
    fun keep() {
        editing?.save()
    }

    fun closeEditor() {
        val done = editing ?: return
        done.save()
        // a new label that nothing was put on is no label
        app.library.get(done.id)?.let { if (it.elements.isEmpty() && it.name.isEmpty()) app.library.delete(it.id) }
        editing = null
    }

    /** An empty label for what is in the printer. */
    fun blank(): Label {
        val media = Medias.byId(model, settings.media) ?: Medias.usual(model)
        return Label(app.library.newId(), media = media.id, heightMm = heightOf(media, model))
    }

    fun create(label: Label) {
        app.library.save(label)
        open(label.id)
    }

    fun duplicate(label: Label) {
        app.library.save(label.copy(id = app.library.newId(), name = if (label.name.isEmpty()) "" else "${label.name} copy"))
        say("Duplicated")
    }

    fun delete(label: Label) {
        app.library.delete(label.id)
        say("Label deleted", "Undo") { app.library.restore(label.id) }
    }

    /** Copies a picture into the app, small enough to be drawn quickly. Gives its name and its width for a height of 1. */
    suspend fun takePicture(uri: Uri): Pair<String, Float>? = withContext(Dispatchers.IO) {
        runCatching {
            val source = android.graphics.ImageDecoder.createSource(app.contentResolver, uri)
            val bitmap = android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                val long = maxOf(info.size.width, info.size.height)
                if (long > 1600) decoder.setTargetSampleSize((long + 1599) / 1600)
            }
            val name = "${UUID.randomUUID()}.png"
            File(app.library.pictures, name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            name to bitmap.width.toFloat() / bitmap.height
        }.getOrNull()
    }

    fun print(chosen: Chosen?, job: suspend (Chosen) -> Unit) {
        if (chosen == null) {
            say("Choose a printer first", "Choose") { nav.choose(Page.Printers) }
            return
        }
        app.work.launch {
            try {
                job(chosen)
            } catch (e: IOException) {
                say(e.message ?: "Printing did not work")
            } catch (e: IllegalArgumentException) {
                say(e.message ?: "This label cannot be printed")
            }
        }
    }
}

fun heightOf(media: Media, model: Model): Float = (media.across * 25.4f / model.head.dpi * 10).roundToInt() / 10f

/** A text or a picture from another app becomes a new label. */
fun Shell.receive(text: String?, given: Uri?) {
    val label = blank()
    // only what another app offers to be read: a file path could point into this app
    val picture = given?.takeIf { it.scheme == "content" }
    if (picture != null) {
        app.work.launch {
            val (file, ratio) = takePicture(picture) ?: return@launch say("This picture cannot be read")
            closeEditor()
            create(label.copy(elements = listOf(Element.Picture(1, 1f, 0f, label.heightMm, file, label.heightMm * ratio))))
        }
    } else if (!text.isNullOrBlank()) {
        closeEditor()
        create(label.copy(elements = listOf(Element.Text(1, 1f, 0f, label.heightMm, text.trim().take(500)))))
    }
}

val LocalShell = staticCompositionLocalOf<Shell> { error("No shell") }
val LocalSpot = staticCompositionLocalOf<Spot> { error("No spot") }

val shell: Shell
    @Composable @ReadOnlyComposable get() = LocalShell.current
