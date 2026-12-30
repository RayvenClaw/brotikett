package at.linuxio.brotikett.print

/**
 * A black and white picture of a label: [length] dots in the direction the tape runs, [across] dots over the print head.
 * Row 0 is the upper edge of the label as it is seen in the editor.
 */
class Mono(val length: Int, val across: Int) {
    init {
        require(length >= 0 && across >= 0)
    }

    private val bits = java.util.BitSet(length * across)

    operator fun get(x: Int, y: Int): Boolean = bits[x * across + y]

    operator fun set(x: Int, y: Int, on: Boolean) {
        require(x in 0 until length && y in 0 until across) { "($x, $y) is outside of $length x $across" }
        bits[x * across + y] = on
    }

    /** The same picture, seen in a mirror: for tape that is read through. */
    fun mirrored(): Mono = Mono(length, across).also { out ->
        for (x in 0 until length) for (y in 0 until across) if (this[x, y]) out[length - 1 - x, y] = true
    }

    /** Longer, with empty dots at both ends, so that it has at least [dots]. */
    fun atLeast(dots: Int): Mono {
        if (length >= dots) return this
        val before = (dots - length) / 2
        return Mono(dots, across).also { out ->
            for (x in 0 until length) for (y in 0 until across) if (this[x, y]) out[x + before, y] = true
        }
    }

    /** Every dot twice along the tape, for printing with twice the resolution there. */
    fun stretched(): Mono = Mono(length * 2, across).also { out ->
        for (x in 0 until length) for (y in 0 until across) if (this[x, y]) {
            out[x * 2, y] = true
            out[x * 2 + 1, y] = true
        }
    }
}
