package at.linuxio.brotikett

import at.linuxio.brotikett.print.PackBits

/** Reads a job back, the way a printer would, so that tests can look at what really arrives. */
class Decoded(data: ByteArray) {
    class Page(val commands: List<String>, val black: List<ByteArray>, val red: List<ByteArray>, val end: Int)

    var invalidate = 0
        private set
    val pages = ArrayList<Page>()

    init {
        var i = 0
        while (i < data.size && data[i] == 0.toByte()) i++
        invalidate = i
        var compressed = false
        var commands = ArrayList<String>()
        var black = ArrayList<ByteArray>()
        var red = ArrayList<ByteArray>()
        fun at(n: Int) = data[n].toInt() and 0xff
        fun take(from: Int, size: Int) = data.copyOfRange(from, from + size).let { if (compressed) PackBits.unpack(it) else it }
        while (i < data.size) {
            when (val c = at(i)) {
                0x1b -> if (at(i + 1) == '@'.code) {
                    i += 2
                } else {
                    check(at(i + 1) == 'i'.code) { "unknown escape at $i" }
                    val name = at(i + 2).toChar()
                    val length = when (name) {
                        'S' -> 0
                        'a', '!', 'M', 'A', 'K', 'R' -> 1
                        'd' -> 2
                        'z' -> 10
                        else -> error("unknown command ESC i $name")
                    }
                    commands += "i$name" + (0 until length).joinToString("") { " %02x".format(at(i + 3 + it)) }
                    i += 3 + length
                }
                0x00 -> i++
                'M'.code -> {
                    compressed = at(i + 1) == 2
                    commands += "M %02x".format(at(i + 1))
                    i += 2
                }
                'Z'.code -> {
                    check(compressed) { "Z without compression" }
                    black += ByteArray(0)
                    i++
                }
                'G'.code -> {
                    val size = at(i + 1) + at(i + 2) * 256
                    black += take(i + 3, size)
                    i += 3 + size
                }
                'g'.code -> {
                    black += take(i + 3, at(i + 2))
                    i += 3 + at(i + 2)
                }
                'w'.code -> {
                    (if (at(i + 1) == 1) black else red) += take(i + 3, at(i + 2))
                    i += 3 + at(i + 2)
                }
                0x0c, 0x1a -> {
                    pages += Page(commands, black, red, c)
                    commands = ArrayList()
                    black = ArrayList()
                    red = ArrayList()
                    compressed = false
                    i++
                }
                else -> error("unknown byte %02x at %d".format(c, i))
            }
        }
        check(commands.isEmpty() && black.isEmpty()) { "a page without an end" }
    }
}

/** The pins that are set in a raster line, counted from its first bit. */
fun ByteArray.pins(): List<Int> = indices.flatMap { byte -> (0..7).filter { this[byte].toInt() and (0x80 shr it) != 0 }.map { byte * 8 + it } }
