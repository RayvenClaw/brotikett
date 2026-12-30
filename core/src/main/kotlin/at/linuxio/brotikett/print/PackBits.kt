package at.linuxio.brotikett.print

import java.io.ByteArrayOutputStream

/** The compression of TIFF, which the printers understand one raster line at a time. */
object PackBits {
    fun pack(line: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < line.size) {
            var same = 1
            while (i + same < line.size && same < 128 && line[i + same] == line[i]) same++
            if (same >= 2) {
                out.write(257 - same)
                out.write(line[i].toInt())
                i += same
            } else {
                var end = i + 1
                // a run of three or more is worth ending the literal for
                while (end < line.size && end - i < 128 && !(end + 2 < line.size && line[end] == line[end + 1] && line[end] == line[end + 2])) end++
                out.write(end - i - 1)
                out.write(line, i, end - i)
                i = end
            }
        }
        // never longer than the line written out as it is: Brother asks for that
        if (out.size() <= line.size + 1) return out.toByteArray()
        return literal(line)
    }

    /** As it is, in runs of 128, which is the most one of them can say. */
    private fun literal(line: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (from in line.indices step 128) {
            val size = minOf(128, line.size - from)
            out.write(size - 1)
            out.write(line, from, size)
        }
        return out.toByteArray()
    }

    fun unpack(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < data.size) {
            val n = data[i++].toInt()
            if (n >= 0) {
                out.write(data, i, n + 1)
                i += n + 1
            } else if (n != -128) {
                repeat(1 - n) { out.write(data[i].toInt()) }
                i++
            }
        }
        return out.toByteArray()
    }
}
