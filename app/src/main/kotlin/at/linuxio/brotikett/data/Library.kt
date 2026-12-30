package at.linuxio.brotikett.data

import at.linuxio.brotikett.label.Element
import at.linuxio.brotikett.label.Label
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The saved labels, one file each, and the pictures on them. Everything is plain files in [root]: `labels/<id>.json`,
 * `pictures/<name>` and `trash/<id>.json` for what was deleted in the last 30 days.
 */
class Library(private val root: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val labels = File(root, "labels")
    private val trash = File(root, "trash")
    val pictures = File(root, "pictures")

    private val all = MutableStateFlow<List<Label>>(emptyList())
    /** The newest first. */
    val list: StateFlow<List<Label>> get() = all

    init {
        labels.mkdirs()
        trash.mkdirs()
        pictures.mkdirs()
        val old = clock() - 30L * 24 * 3600 * 1000
        trash.listFiles()?.filter { it.lastModified() < old }?.forEach { it.delete() }
        load()
        sweep()
    }

    private fun read(file: File): Label? = runCatching { Label.json.decodeFromString<Label>(file.readText()) }.getOrNull()

    private fun load() {
        all.value = labels.listFiles().orEmpty().mapNotNull(::read).sortedByDescending { it.changed }
    }

    fun get(id: String): Label? = all.value.firstOrNull { it.id == id }

    fun newId(): String = UUID.randomUUID().toString()

    /** Written beside and then renamed: a crash in between leaves the old one. */
    private fun write(file: File, text: String) {
        val beside = File(file.parentFile, file.name + ".new")
        beside.writeText(text)
        check(beside.renameTo(file)) { "cannot write ${file.name}" }
    }

    @Synchronized
    fun save(label: Label): Label {
        require(SAFE.matches(label.id))
        val saved = label.copy(changed = clock())
        write(File(labels, "${saved.id}.json"), Label.json.encodeToString(Label.serializer(), saved))
        all.value = listOf(saved) + all.value.filter { it.id != saved.id }
        return saved
    }

    @Synchronized
    fun delete(id: String) {
        val file = File(labels, "$id.json")
        val gone = File(trash, "$id.json")
        if (file.renameTo(gone)) gone.setLastModified(clock())
        all.value = all.value.filter { it.id != id }
    }

    @Synchronized
    fun restore(id: String) {
        File(trash, "$id.json").renameTo(File(labels, "$id.json"))
        load()
    }

    /** Pictures that no label uses any more, also none in the trash, and that are older than a day. */
    private fun sweep() {
        val used = listOf(labels, trash).flatMap { it.listFiles().orEmpty().asList() }.mapNotNull(::read)
            .flatMap { label -> label.elements.filterIsInstance<Element.Picture>().map { it.file } }.toSet()
        val old = clock() - 24 * 3600 * 1000
        pictures.listFiles()?.filter { it.name !in used && it.lastModified() < old }?.forEach { it.delete() }
    }

    /** All labels and their pictures in one zip file. */
    @Synchronized
    fun export(out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            fun add(name: String, file: File) {
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            labels.listFiles().orEmpty().filter { it.name.endsWith(".json") }.forEach { add("labels/${it.name}", it) }
            pictures.listFiles().orEmpty().forEach { add("pictures/${it.name}", it) }
        }
    }

    /**
     * Takes the labels of a backup in. One that is here already stays if it is newer. Gives how many came in; throws if
     * the file is no backup. Nothing outside of the two folders is written, whatever the names in the file say.
     */
    @Synchronized
    fun restoreAll(input: InputStream): Int {
        var found = 0
        var taken = 0
        var total = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val folder = entry.name.substringBefore('/')
                val name = entry.name.substringAfter('/')
                if (entry.isDirectory || !SAFE.matches(name) || folder != "labels" && folder != "pictures") continue
                val bytes = zip.readAtMost(MOST_PER_FILE)
                total += bytes.size
                require(total <= MOST_ALL) { "The backup is too large" }
                if (folder == "pictures") {
                    File(pictures, name).takeIf { !it.exists() }?.writeBytes(bytes)
                    continue
                }
                val label = runCatching { Label.json.decodeFromString<Label>(bytes.decodeToString()) }.getOrNull() ?: continue
                if (!SAFE.matches(label.id)) continue
                found++
                val here = get(label.id)
                if (here == null || here.changed < label.changed) {
                    write(File(labels, "${label.id}.json"), bytes.decodeToString())
                    taken++
                }
            }
        }
        require(found > 0) { "This file holds no labels" }
        load()
        return taken
    }

    private fun InputStream.readAtMost(most: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = read(buffer)
            if (n < 0) return out.toByteArray()
            require(out.size() + n <= most) { "A file in the backup is too large" }
            out.write(buffer, 0, n)
        }
    }

    private companion object {
        val SAFE = Regex("""[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}""")
        const val MOST_PER_FILE = 20 * 1024 * 1024
        const val MOST_ALL = 500L * 1024 * 1024
    }
}
