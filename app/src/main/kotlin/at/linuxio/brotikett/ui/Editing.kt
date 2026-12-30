package at.linuxio.brotikett.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import at.linuxio.brotikett.label.Element
import at.linuxio.brotikett.label.Label
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A label while it is worked on: every change can be taken back, and is saved by itself. */
class Editing(private val shell: Shell, first: Label) {
    val id = first.id
    var label by mutableStateOf(first)
        private set
    var selected by mutableStateOf<Int?>(null)
    private var before by mutableStateOf(listOf<Label>())
    private var after by mutableStateOf(listOf<Label>())
    private var saving: Job? = null
    private var dirty = false
    private var lastKind: String? = null
    private var lastAt = 0L

    val element: Element? get() = label.elements.firstOrNull { it.id == selected }
    val canUndo get() = before.isNotEmpty()
    val canRedo get() = after.isNotEmpty()

    /** Changes of the same [kind] that follow closely, such as letters typed, are taken back as one. */
    fun change(kind: String? = null, how: (Label) -> Label) {
        val next = how(label)
        if (next == label) return
        val now = System.currentTimeMillis()
        if (kind == null || kind != lastKind || now - lastAt > 1500) before = (before + label).takeLast(100)
        lastKind = kind
        lastAt = now
        after = emptyList()
        label = next
        later()
    }

    fun set(element: Element, kind: String? = null) = change(kind?.let { "${element.id} $it" }) { it.replaced(element) }

    fun add(make: (id: Int) -> Element) {
        val new = make(label.nextId())
        change { it.copy(elements = it.elements + new) }
        selected = new.id
    }

    fun remove(element: Element) {
        change { it.copy(elements = it.elements - element) }
        selected = null
    }

    fun undo() {
        val last = before.lastOrNull() ?: return
        before = before.dropLast(1)
        after = after + label
        label = last
        lastKind = null
        later()
    }

    fun redo() {
        val next = after.lastOrNull() ?: return
        after = after.dropLast(1)
        before = before + label
        label = next
        lastKind = null
        later()
    }

    private fun later() {
        dirty = true
        saving?.cancel()
        saving = shell.app.work.launch {
            delay(600)
            save()
        }
    }

    fun save() {
        saving?.cancel()
        if (!dirty) return
        dirty = false
        shell.app.library.save(label)
    }
}
