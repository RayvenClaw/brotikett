package at.linuxio.brotikett.print

import java.io.ByteArrayOutputStream

/** One label. [red] is what comes out red on black and red paper. */
class Page(val black: Mono, val red: Mono? = null)

data class Options(
    val cut: Boolean = true,
    /** Cut after every so many labels. */
    val cutEvery: Int = 1,
    val halfCut: Boolean = false,
    /** The last label stays in the printer, which saves tape for the next one. */
    val chain: Boolean = false,
    val mirror: Boolean = false,
    /** Twice the dots along the tape. */
    val highRes: Boolean = false,
    /** Empty tape or paper before and after what is printed, on tapes and rolls. */
    val marginMm: Double = 2.0,
    /** Black and red paper is in the printer. */
    val twoColorMedia: Boolean = false,
)

/** What is sent: [start] once, then the pages one after the other. */
class Job(val start: ByteArray, val pages: List<ByteArray>) {
    fun bytes(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(start)
        pages.forEach(out::write)
        return out.toByteArray()
    }
}

/** Turns pictures into the raster commands of a printer. */
object Encoder {
    private const val ESC = 0x1b

    /** The request for a status, which may be sent at any time between jobs. */
    fun statusRequest(): ByteArray = byteArrayOf(ESC.toByte(), 'i'.code.toByte(), 'S'.code.toByte())

    /** Brings a printer back that was left in the middle of something. */
    fun reset(model: Model): ByteArray = ByteArray(model.invalidate) + byteArrayOf(ESC.toByte(), '@'.code.toByte())

    /** The fewest dots a label of any length may have. */
    fun shortest(model: Model): Int = when (model.head) {
        Head.PT128 -> 31
        Head.PT560 -> 57
        else -> 150
    }

    /** The longest the printers take: a metre of tape, three of paper. */
    fun longest(model: Model): Int = when (model.head) {
        Head.PT128 -> 7086
        Head.PT560 -> 14173
        Head.QL720 -> 11811
        Head.QL1296 -> 35433
    }

    fun marginDots(model: Model, media: Media, options: Options): Int {
        if (!media.continuous) return 0
        val dots = Math.round(options.marginMm / 25.4 * model.head.dpi).toInt()
        val (least, most) = when (model.head) {
            Head.PT128 -> 14 to 900
            Head.PT560 -> 14 to 1800
            else -> 35 to 1500
        }
        return dots.coerceIn(least, most)
    }

    fun encode(model: Model, media: Media, pages: List<Page>, options: Options): Job {
        require(pages.isNotEmpty()) { "Nothing to print" }
        val twoColor = model.twoColor && options.twoColorMedia
        val encoded = pages.mapIndexed { i, page -> page(model, media, page, options, twoColor, first = i == 0, last = i == pages.lastIndex) }
        return Job(reset(model), encoded)
    }

    private fun page(model: Model, media: Media, page: Page, options: Options, twoColor: Boolean, first: Boolean, last: Boolean): ByteArray {
        val highRes = options.highRes && model.highRes
        val black = fit(model, media, page.black, options.mirror, highRes)
        val red = if (twoColor) fit(model, media, page.red ?: Mono(page.black.length, page.black.across), options.mirror, highRes) else null

        val out = ByteArrayOutputStream()
        fun esc(vararg bytes: Int) {
            out.write(ESC)
            bytes.forEach(out::write)
        }

        if (model.dialect == Dialect.OLD) esc('i'.code, 'R'.code, 1)
        else if (model.modeSwitch) esc('i'.code, 'a'.code, 1)

        printInformation(model, media, black.length, twoColor, highRes, first, ::esc)

        val cuts = model.autoCut && options.cut
        if (model.autoCut) {
            // on P-touch mirror printing is a bit here too, but the picture is mirrored already
            esc('i'.code, 'M'.code, if (cuts) 0x40 else 0)
            if (cuts && model.cutEvery) esc('i'.code, 'A'.code, options.cutEvery.coerceIn(1, 99))
        }
        advanced(model, options, twoColor, highRes)?.let { esc('i'.code, 'K'.code, it) }

        var margin = marginDots(model, media, options)
        if (highRes) margin *= 2
        esc('i'.code, 'd'.code, margin and 0xff, margin shr 8)

        if (model.compression) {
            out.write('M'.code)
            out.write(2)
        } else if (model.dialect == Dialect.D460) {
            out.write('M'.code)
            out.write(0)
        }

        for (x in 0 until black.length) {
            if (red != null) {
                line(out, model, media, black, x, 1)
                line(out, model, media, red, x, 2)
            } else {
                line(out, model, media, black, x, 0)
            }
        }
        // those of the D460 kind chain with ESC i K instead, and end every page the same way
        out.write(if (last || model.dialect == Dialect.D460) 0x1a else 0x0c)
        return out.toByteArray()
    }

    private fun printInformation(model: Model, media: Media, lines: Int, twoColor: Boolean, highRes: Boolean, first: Boolean, esc: (IntArray) -> Unit) {
        // the old ones do not ask for it
        if (model.dialect == Dialect.OLD) return
        val valid: Int
        val type: Int
        when {
            model.dialect == Dialect.D460 -> {
                valid = 0
                type = 0
            }
            model.head.ql -> {
                type = if (media.continuous) 0x0a else 0x0b
                // width, kind and length are checked by the printer; "quality first" is not for two colours
                valid = 0x80 or 0x02 or 0x04 or 0x08 or (if (twoColor) 0 else 0x40)
            }
            else -> {
                val tube = media.kind == MediaKind.TUBE
                type = if (highRes && model.head == Head.PT560) 0x09 else if (tube) (if (media.widthMm in listOf(5.2, 9.0, 11.2, 21.0, 31.0)) 0x17 else 0x11) else 0
                valid = 0x80 or 0x04 or (if (tube) 0x02 else 0)
            }
        }
        val width = media.statusWidth
        val length = if (model.head.ql) media.lengthMm else 0
        val page = if (model.dialect == Dialect.D460) 2 else if (first) 0 else 1
        esc(
            intArrayOf(
                'i'.code, 'z'.code, valid, type, width, length,
                lines and 0xff, (lines shr 8) and 0xff, (lines shr 16) and 0xff, (lines shr 24) and 0xff, page, 0,
            ),
        )
    }

    private fun advanced(model: Model, options: Options, twoColor: Boolean, highRes: Boolean): Int? {
        if (!model.expandedMode) return null
        var bits = 0
        if (model.head.ql) {
            if (options.cut && !options.chain) bits = bits or 0x08
            if (highRes) bits = bits or 0x40
            if (twoColor) bits = bits or 0x01
            return bits
        }
        if (options.halfCut && model.halfCut) bits = bits or 0x04
        if (highRes) bits = bits or 0x40
        if (model.dialect == Dialect.D460) return if (options.chain) bits else null
        if (!options.chain) bits = bits or 0x08
        return bits
    }

    private fun fit(model: Model, media: Media, picture: Mono, mirror: Boolean, highRes: Boolean): Mono {
        require(picture.across == media.across) { "The picture is ${picture.across} dots high, ${media.name} takes ${media.across}" }
        var out = if (media.continuous) picture.atLeast(shortest(model)) else picture
        require(media.continuous || out.length == media.along) { "A label of ${media.name} is ${media.along} dots long, not ${out.length}" }
        require(out.length <= longest(model)) { "The label is too long for ${model.name}" }
        if (mirror) out = out.mirrored()
        if (highRes) out = out.stretched()
        return out
    }

    private fun line(out: ByteArrayOutputStream, model: Model, media: Media, picture: Mono, x: Int, color: Int) {
        val line = ByteArray(model.head.bytes)
        var empty = true
        for (y in 0 until picture.across) if (picture[x, y]) {
            val pin = media.lead + y
            line[pin / 8] = (line[pin / 8].toInt() or (0x80 shr (pin % 8))).toByte()
            empty = false
        }
        // "Z" stands for an empty line, but only in compressed data of one colour
        if (empty && color == 0 && model.compression) {
            out.write('Z'.code)
            return
        }
        val data = if (model.compression) PackBits.pack(line) else line
        when {
            color != 0 -> {
                out.write('w'.code)
                out.write(color)
                out.write(data.size)
            }
            model.head.ql -> {
                out.write('g'.code)
                out.write(0)
                out.write(data.size)
            }
            else -> {
                out.write('G'.code)
                out.write(data.size and 0xff)
                out.write(data.size shr 8)
            }
        }
        out.write(data)
    }
}
