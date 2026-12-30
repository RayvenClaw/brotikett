package at.linuxio.brotikett.print

/** The 32 bytes a printer answers with. */
data class Status(
    val model: Int,
    val series: Int,
    val errors: Int,
    val mediaWidth: Int,
    val mediaType: Int,
    val mediaLength: Int,
    val type: Int,
    val phase: Int,
    val notification: Int,
    val tapeColor: Int,
    val textColor: Int,
) {
    val replyToRequest get() = type == 0x00
    val printingCompleted get() = type == 0x01
    val failed get() = type == 0x02 || errors != 0
    val turnedOff get() = type == 0x04
    /** It waits for the next page. */
    val readyAgain get() = type == 0x06 && phase == 0

    /** What is wrong, in words. */
    fun problems(ql: Boolean): List<String> {
        val first = listOf(
            "No tape or roll is in the printer", if (ql) "The labels have run out" else "The tape has run out", "The cutter is stuck",
            "The batteries are weak", "The printer is busy", "The printer was turned off", "Wrong power adapter", "The fan does not run",
        )
        val second = listOf(
            "Wrong tape or roll for this label", "The printer's memory is full", "Communication error", "The printer's memory is full",
            "The cover is open", if (ql) "Printing was cancelled" else "The printer is too hot",
            if (ql) "The tape cannot be fed" else "Black mark not found", "The printer has a system error",
        )
        val found = ArrayList<String>()
        for (bit in 0..7) if (errors and (1 shl bit) != 0) found += first[bit]
        for (bit in 0..7) if (errors and (1 shl (bit + 8)) != 0) found += second[bit]
        if (found.isEmpty() && type == 0x02) found += "The printer reports an error"
        return found
    }

    companion object {
        const val SIZE = 32

        /** Null if these are not the bytes of a status. */
        fun parse(data: ByteArray, from: Int = 0): Status? {
            if (data.size - from < SIZE) return null
            fun at(i: Int) = data[from + i].toInt() and 0xff
            if (at(0) != 0x80 || at(1) != 0x20 || at(2) != 0x42) return null
            return Status(
                model = at(4), series = at(3), errors = at(8) or (at(9) shl 8), mediaWidth = at(10), mediaType = at(11),
                mediaLength = at(17), type = at(18), phase = at(19), notification = at(22), tapeColor = at(24), textColor = at(25),
            )
        }
    }
}

/** The colours of a TZe tape and of what is printed on it, as far as the printer tells them. */
object TapeColors {
    private val tape = mapOf(
        0x01 to ("White" to 0xFFFFFFFF), 0x03 to ("Clear" to 0xFFE8EEF0), 0x04 to ("Red" to 0xFFD8322A), 0x05 to ("Blue" to 0xFF2364C8),
        0x06 to ("Yellow" to 0xFFFFD800), 0x07 to ("Green" to 0xFF2E9E55), 0x08 to ("Black" to 0xFF1A1A1A), 0x09 to ("Clear" to 0xFF9AA4A8),
        0x20 to ("Matte white" to 0xFFF6F6F2), 0x21 to ("Matte clear" to 0xFFE8EEF0), 0x22 to ("Matte silver" to 0xFFC4C7CA),
        0x23 to ("Satin gold" to 0xFFCBAE5E), 0x24 to ("Satin silver" to 0xFFC4C7CA), 0x30 to ("Blue" to 0xFF2364C8), 0x31 to ("Red" to 0xFFD8322A),
        0x40 to ("Fluorescent orange" to 0xFFFF7A1A), 0x41 to ("Fluorescent yellow" to 0xFFE9F53A), 0x50 to ("Berry pink" to 0xFFD96B94),
        0x51 to ("Light grey" to 0xFFC9CCCC), 0x52 to ("Lime green" to 0xFFB5D96B), 0x60 to ("Yellow" to 0xFFFFD800), 0x61 to ("Pink" to 0xFFF4A6C0),
        0x62 to ("Blue" to 0xFF2364C8), 0x70 to ("White tube" to 0xFFFFFFFF), 0x90 to ("White" to 0xFFFFFFFF), 0x91 to ("Yellow" to 0xFFFFD800),
    )
    private val text = mapOf(
        0x01 to ("white" to 0xFFFFFFFF), 0x04 to ("red" to 0xFFC8261E), 0x05 to ("blue" to 0xFF1D55B5), 0x08 to ("black" to 0xFF111111),
        0x0A to ("gold" to 0xFFB8922E), 0x62 to ("blue" to 0xFF1D55B5),
    )

    fun tapeName(code: Int): String? = tape[code]?.first
    fun textName(code: Int): String? = text[code]?.first
    fun tape(code: Int): Long = tape[code]?.second ?: 0xFFFFFFFF
    fun text(code: Int): Long = text[code]?.second ?: 0xFF111111
}
