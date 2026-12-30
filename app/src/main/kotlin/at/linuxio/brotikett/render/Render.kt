package at.linuxio.brotikett.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import at.linuxio.brotikett.label.Align
import at.linuxio.brotikett.label.CodeKind
import at.linuxio.brotikett.label.Codes
import at.linuxio.brotikett.label.Element
import at.linuxio.brotikett.label.Face
import at.linuxio.brotikett.label.Fill
import at.linuxio.brotikett.label.Label
import at.linuxio.brotikett.print.Media
import at.linuxio.brotikett.print.Model
import at.linuxio.brotikett.print.Mono
import java.io.File
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Where an element lies on the label, in dots as it is read. */
data class Place(val id: Int, val box: RectF)

/**
 * A label as it will be printed, dot for dot. [width] × [height] is the label as it is read; [black] and [red] are turned
 * the way the printer takes them. [perMm] is how many dots of this picture make a millimetre of the design.
 */
class Rendered(
    val width: Int,
    val height: Int,
    val black: Mono,
    val red: Mono?,
    val places: List<Place>,
    /** What could not be drawn, for the person who designs it. */
    val problems: Map<Int, String>,
    val perMm: Float,
    private val turned: Boolean,
) {
    /** The dot at a point of the label as it is read. */
    fun dot(layer: Mono, x: Int, y: Int): Boolean = if (turned) layer[y, width - 1 - x] else layer[x, y]

    fun bitmap(paper: Int, ink: Int, redInk: Int = Color.rgb(0xC8, 0x26, 0x1E)): Bitmap {
        val pixels = IntArray(width * height) { paper }
        for (y in 0 until height) for (x in 0 until width) {
            if (red != null && dot(red, x, y)) pixels[y * width + x] = redInk
            if (dot(black, x, y)) pixels[y * width + x] = ink
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}

/** Draws labels. One for all screens and for printing, so that both show the same. */
class Renderer(private val pictures: File) {

    /** [twoColor]: red elements go into a layer of their own; otherwise they are printed black. */
    fun render(label: Label, model: Model, media: Media, fill: Fill, twoColor: Boolean = false): Rendered {
        val dpi = model.head.dpi
        val across = media.across
        // the design is made for the height of one tape; on another one all of it grows or shrinks with it
        val perMm = across / label.heightMm.coerceAtLeast(1f)
        val problems = HashMap<Int, String>()
        val drawn = label.elements.map { element -> draw(element, fill, perMm, problems) }
        val places = label.elements.zip(drawn).map { (element, what) ->
            val x = element.x * perMm
            val y = element.y * perMm
            val odd = element.turns % 2 != 0
            Place(element.id, RectF(x, y, x + if (odd) what.height else what.width, y + if (odd) what.width else what.height))
        }

        val padding = label.paddingMm * perMm
        val turned = label.turned
        // along the tape: fixed by the label of paper, by the person, or by what is on it
        val along = when {
            !media.continuous -> media.along
            label.lengthMm != null -> (label.lengthMm!! / 25.4f * dpi).roundToInt()
            else -> ceil((places.maxOfOrNull { if (turned) it.box.bottom else it.box.right } ?: (perMm * 10f)) + padding).toInt()
        }.coerceIn(1, MOST_ALONG)
        val width = if (turned) across else along
        val height = if (turned) along else across

        fun layer(red: Boolean?): Mono {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            label.elements.forEachIndexed { i, element ->
                if (red != null && element.red != red) return@forEachIndexed
                val what = drawn[i]
                val box = places[i].box
                canvas.save()
                canvas.translate(box.left.roundToInt().toFloat(), box.top.roundToInt().toFloat())
                when (Math.floorMod(element.turns, 4)) {
                    1 -> {
                        canvas.translate(what.height, 0f)
                        canvas.rotate(90f)
                    }
                    2 -> {
                        canvas.translate(what.width, what.height)
                        canvas.rotate(180f)
                    }
                    3 -> {
                        canvas.translate(0f, what.width)
                        canvas.rotate(270f)
                    }
                }
                what.on(canvas)
                canvas.restore()
            }
            val mono = if (turned) Mono(height, width) else Mono(width, height)
            val row = IntArray(width)
            for (y in 0 until height) {
                bitmap.getPixels(row, 0, width, 0, y, width, 1)
                for (x in 0 until width) if (Color.green(row[x]) < 128) {
                    if (turned) mono[y, width - 1 - x] = true else mono[x, y] = true
                }
            }
            bitmap.recycle()
            return mono
        }

        val black = layer(if (twoColor) false else null)
        val red = if (twoColor) layer(true) else null
        return Rendered(width, height, black, red, places, problems, perMm, turned)
    }

    private class Drawn(val width: Float, val height: Float, val on: (Canvas) -> Unit)

    private fun draw(element: Element, fill: Fill, perMm: Float, problems: MutableMap<Int, String>): Drawn {
        val height = max(1f, (element.h * perMm).roundToInt().toFloat())
        return when (element) {
            is Element.Text -> text(element, fill.apply(element.text), height)
            is Element.Code -> code(element, fill.apply(element.content), height, perMm, problems)
            is Element.Picture -> picture(element, height, perMm, problems)
            is Element.Symbol -> symbol(element, height)
            is Element.Box -> box(element, height, perMm)
        }
    }

    private fun typeface(face: Face, bold: Boolean, italic: Boolean): Typeface {
        val family = when (face) {
            Face.SANS -> "sans-serif"
            Face.SERIF -> "serif"
            Face.MONO -> "monospace"
            Face.CONDENSED -> "sans-serif-condensed"
            Face.ROUNDED -> "casual"
            Face.CURSIVE -> "cursive"
        }
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(family, style)
    }

    private fun text(element: Element.Text, text: String, height: Float): Drawn {
        val lines = text.split('\n')
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.typeface = typeface(element.face, element.bold, element.italic)
        paint.isUnderlineText = element.underline
        paint.textSize = 100f
        val metrics = paint.fontMetrics
        paint.textSize = 100f * (height / lines.size) / (metrics.descent - metrics.ascent)
        val own = paint.fontMetrics
        val widest = lines.maxOf { paint.measureText(it) }
        val side = if (element.inverted) height / lines.size * 0.2f else if (element.italic) height / lines.size * 0.08f else 0f
        val width = max(1f, ceil(widest + 2 * side))
        return Drawn(width, height) { canvas ->
            paint.color = Color.BLACK
            if (element.inverted) {
                canvas.drawRect(0f, 0f, width, height, paint)
                paint.color = Color.WHITE
            }
            lines.forEachIndexed { i, line ->
                val space = width - 2 * side - paint.measureText(line)
                val x = side + when (element.align) {
                    Align.START -> 0f
                    Align.CENTER -> space / 2
                    Align.END -> space
                }
                canvas.drawText(line, x, i * height / lines.size - own.ascent, paint)
            }
        }
    }

    private fun code(element: Element.Code, content: String, height: Float, perMm: Float, problems: MutableMap<Int, String>): Drawn {
        val modules = Codes.modules(element.kind, content).getOrElse {
            problems[element.id] = "This cannot be written as ${element.kind.title}"
            return missing(height)
        }
        val paint = Paint()
        paint.color = Color.BLACK
        if (element.kind.twoDimensional) {
            // every module is a whole number of dots, or scanners see it blurred
            val size = floor(height / modules.height)
            if (size < 1f) {
                problems[element.id] = "Too much for this height"
                return missing(height)
            }
            return Drawn(modules.width * size, modules.height * size) { canvas ->
                for (y in 0 until modules.height) for (x in 0 until modules.width) if (modules[x, y]) {
                    canvas.drawRect(x * size, y * size, (x + 1) * size, (y + 1) * size, paint)
                }
            }
        }
        val size = max(1f, (element.moduleMm * perMm).roundToInt().toFloat())
        val width = modules.width * size
        val caption = if (element.caption) min(height * 0.28f, 3.2f * perMm) else 0f
        val bars = height - caption
        val rows = if (modules.height > 1) max(1f, floor(bars / modules.height)) else bars
        val words = Paint(Paint.ANTI_ALIAS_FLAG)
        words.typeface = Typeface.MONOSPACE
        words.textSize = max(1f, caption * 0.95f)
        if (words.measureText(content) > width) words.textSize *= width / words.measureText(content)
        words.textAlign = Paint.Align.CENTER
        return Drawn(width, height) { canvas ->
            for (y in 0 until modules.height) for (x in 0 until modules.width) if (modules[x, y]) {
                canvas.drawRect(x * size, y * rows, (x + 1) * size, (y + 1) * rows, paint)
            }
            if (element.caption) canvas.drawText(content, width / 2, height - words.fontMetrics.descent * 0.6f, words)
        }
    }

    /** A crossed box, where something cannot be shown. */
    private fun missing(height: Float) = Drawn(height, height) { canvas ->
        val paint = Paint()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        canvas.drawRect(1f, 1f, height - 1, height - 1, paint)
        canvas.drawLine(0f, 0f, height, height, paint)
        canvas.drawLine(0f, height, height, 0f, paint)
    }

    private fun picture(element: Element.Picture, height: Float, perMm: Float, problems: MutableMap<Int, String>): Drawn {
        val width = max(1f, (element.w * perMm).roundToInt().toFloat())
        val source = File(pictures, element.file).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) }
        if (source == null) {
            problems[element.id] = "The picture is gone"
            return missing(height)
        }
        val w = width.toInt()
        val h = height.toInt()
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        val gray = IntArray(w * h)
        scaled.getPixels(gray, 0, w, 0, 0, w, h)
        for (i in gray.indices) {
            val c = gray[i]
            // what is transparent is paper
            val alpha = Color.alpha(c) / 255f
            val light = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) * alpha + 255 * (1 - alpha)
            gray[i] = if (element.inverted) 255 - light.toInt() else light.toInt()
        }
        val pixels = dither(gray, w, h, (element.threshold.coerceIn(0.02f, 0.98f) * 255).toInt(), element.dither)
        val result = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        return Drawn(width, height) { canvas -> canvas.drawBitmap(result, 0f, 0f, null) }
    }

    private fun symbol(element: Element.Symbol, height: Float): Drawn {
        val paths = Symbols.paths(element.symbol)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        return Drawn(height, height) { canvas ->
            canvas.save()
            canvas.scale(height / 24f, height / 24f)
            paths.forEach { canvas.drawPath(it, paint) }
            canvas.restore()
        }
    }

    private fun box(element: Element.Box, height: Float, perMm: Float): Drawn {
        val width = max(1f, (element.w * perMm).roundToInt().toFloat())
        val stroke = max(1f, (element.strokeMm * perMm).roundToInt().toFloat())
        val corner = element.cornerMm * perMm
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.BLACK
        return Drawn(width, height) { canvas ->
            if (element.filled || stroke * 2 >= min(width, height)) {
                canvas.drawRoundRect(0f, 0f, width, height, corner, corner, paint)
            } else {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = stroke
                canvas.drawRoundRect(stroke / 2, stroke / 2, width - stroke / 2, height - stroke / 2, corner, corner, paint)
            }
        }
    }

    companion object {
        /** Longer than this nothing is drawn: a metre at 300 dpi. */
        private const val MOST_ALONG = 11811

        /** Black and white dots out of shades of grey: at once, or with the error of each dot spread to its neighbours. */
        fun dither(gray: IntArray, w: Int, h: Int, threshold: Int, spread: Boolean): IntArray {
            val value = IntArray(gray.size) { gray[it] }
            val out = IntArray(gray.size)
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                val black = value[i] < threshold
                out[i] = if (black) Color.BLACK else Color.WHITE
                if (!spread) continue
                val error = value[i] - if (black) 0 else 255
                if (x + 1 < w) value[i + 1] += error * 7 / 16
                if (y + 1 < h) {
                    if (x > 0) value[i + w - 1] += error * 3 / 16
                    value[i + w] += error * 5 / 16
                    if (x + 1 < w) value[i + w + 1] += error / 16
                }
            }
            return out
        }
    }
}
