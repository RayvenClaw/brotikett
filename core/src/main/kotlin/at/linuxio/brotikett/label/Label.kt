package at.linuxio.brotikett.label

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// A label as it is designed and kept. All lengths are in millimetres, x along the tape and y across it. These classes are
// also the format of the saved files and of backups: a new field needs a default, and a default never changes.

enum class Align { START, CENTER, END }

enum class Face { SANS, SERIF, MONO, CONDENSED, ROUNDED, CURSIVE }

enum class CodeKind(val title: String, val twoDimensional: Boolean) {
    QR("QR code", true),
    DATA_MATRIX("Data Matrix", true),
    CODE_128("Code 128", false),
    CODE_39("Code 39", false),
    EAN_13("EAN-13", false),
    EAN_8("EAN-8", false),
    UPC_A("UPC-A", false),
    ITF("Interleaved 2 of 5", false),
    CODABAR("Codabar", false),
    PDF_417("PDF417", false),
}

@Serializable
sealed class Element {
    abstract val id: Int
    abstract val x: Float
    abstract val y: Float
    /** The height across the tape, before turning. */
    abstract val h: Float
    /** Quarter turns. */
    abstract val turns: Int
    /** Printed in red, on black and red paper. */
    abstract val red: Boolean

    abstract fun moved(x: Float, y: Float): Element
    abstract fun with(id: Int = this.id, turns: Int = this.turns, red: Boolean = this.red): Element

    @Serializable @SerialName("text")
    data class Text(
        override val id: Int, override val x: Float, override val y: Float, override val h: Float,
        val text: String,
        val face: Face = Face.SANS,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val align: Align = Align.START,
        /** White letters on black. */
        val inverted: Boolean = false,
        override val turns: Int = 0, override val red: Boolean = false,
    ) : Element() {
        override fun moved(x: Float, y: Float) = copy(x = x, y = y)
        override fun with(id: Int, turns: Int, red: Boolean) = copy(id = id, turns = turns, red = red)
    }

    @Serializable @SerialName("code")
    data class Code(
        override val id: Int, override val x: Float, override val y: Float, override val h: Float,
        val content: String,
        val kind: CodeKind = CodeKind.QR,
        /** The content in letters below a bar code. */
        val caption: Boolean = true,
        /** The width of the narrowest bar, for bar codes. */
        val moduleMm: Float = 0.33f,
        override val turns: Int = 0, override val red: Boolean = false,
    ) : Element() {
        override fun moved(x: Float, y: Float) = copy(x = x, y = y)
        override fun with(id: Int, turns: Int, red: Boolean) = copy(id = id, turns = turns, red = red)
    }

    @Serializable @SerialName("picture")
    data class Picture(
        override val id: Int, override val x: Float, override val y: Float, override val h: Float,
        /** The name of the file among the pictures of the app. */
        val file: String,
        val w: Float,
        /** How dark a dot has to be to be printed, 0 to 1. */
        val threshold: Float = 0.5f,
        val dither: Boolean = true,
        val inverted: Boolean = false,
        override val turns: Int = 0, override val red: Boolean = false,
    ) : Element() {
        override fun moved(x: Float, y: Float) = copy(x = x, y = y)
        override fun with(id: Int, turns: Int, red: Boolean) = copy(id = id, turns = turns, red = red)
    }

    @Serializable @SerialName("symbol")
    data class Symbol(
        override val id: Int, override val x: Float, override val y: Float, override val h: Float,
        val symbol: String,
        override val turns: Int = 0, override val red: Boolean = false,
    ) : Element() {
        override fun moved(x: Float, y: Float) = copy(x = x, y = y)
        override fun with(id: Int, turns: Int, red: Boolean) = copy(id = id, turns = turns, red = red)
    }

    /** A frame, a filled area or a line. */
    @Serializable @SerialName("box")
    data class Box(
        override val id: Int, override val x: Float, override val y: Float, override val h: Float,
        val w: Float,
        val strokeMm: Float = 0.4f,
        val filled: Boolean = false,
        val cornerMm: Float = 0f,
        override val turns: Int = 0, override val red: Boolean = false,
    ) : Element() {
        override fun moved(x: Float, y: Float) = copy(x = x, y = y)
        override fun with(id: Int, turns: Int, red: Boolean) = copy(id = id, turns = turns, red = red)
    }
}

/** Numbers that count up from one label to the next. */
@Serializable
data class Counter(val start: Int = 1, val step: Int = 1, val digits: Int = 1) {
    fun at(index: Int): String {
        val number = start + index.toLong() * step
        val text = Math.abs(number).toString().padStart(digits.coerceIn(1, 12), '0')
        return if (number < 0) "-$text" else text
    }
}

@Serializable
data class Label(
    val id: String,
    val name: String = "",
    /** The tape or paper it was designed for, one of the ids of `Medias`. */
    val media: String = "tze-12.0",
    /** The printable width of that tape, in which [elements] are placed. */
    val heightMm: Float = 9.9f,
    /** Null: as long as what is on it. */
    val lengthMm: Float? = null,
    /** Turned by a quarter: the lines run across the tape, as on a parcel label. */
    val turned: Boolean = false,
    /** Empty space at both ends inside of the label, when the length follows what is on it. */
    val paddingMm: Float = 1f,
    val elements: List<Element> = emptyList(),
    val counter: Counter = Counter(),
    val favorite: Boolean = false,
    /** Milliseconds since 1970. */
    val changed: Long = 0,
) {
    fun nextId(): Int = (elements.maxOfOrNull { it.id } ?: 0) + 1

    fun replaced(element: Element): Label = copy(elements = elements.map { if (it.id == element.id) element else it })

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
            classDiscriminator = "type"
        }
    }
}
