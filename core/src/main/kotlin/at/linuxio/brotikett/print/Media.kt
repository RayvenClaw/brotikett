package at.linuxio.brotikett.print

enum class MediaKind {
    /** A laminated or other TZe tape. */
    TAPE,
    /** A heat shrink tube. */
    TUBE,
    /** A roll of paper without cuts. */
    ROLL,
    /** Labels of a fixed size. */
    DIE_CUT,
    ROUND,
}

/**
 * What can be in a printer, and where on its head it lies.
 *
 * [across] dots can be printed over the head; [lead] pins stay empty before them in a raster line. [widthMm] and [lengthMm]
 * are what the printer reports; a length of 0 is a tape or roll of any length. [along] is the printable length of a label of
 * fixed size in dots.
 */
data class Media(
    val id: String,
    val kind: MediaKind,
    val widthMm: Double,
    val lengthMm: Int,
    val across: Int,
    val lead: Int,
    val along: Int = 0,
) {
    val continuous get() = kind == MediaKind.TAPE || kind == MediaKind.TUBE || kind == MediaKind.ROLL

    /** The width as the printer says it: whole millimetres, 3.5 as 4. */
    val statusWidth get() = if (widthMm == 3.5) 4 else if (widthMm == 103.0) 104 else widthMm.toInt()

    val name: String
        get() {
            val width = if (widthMm % 1.0 == 0.0) widthMm.toInt().toString() else widthMm.toString()
            return when (kind) {
                MediaKind.TAPE -> "$width mm tape"
                MediaKind.TUBE -> "$width mm shrink tube"
                MediaKind.ROLL -> "$width mm roll"
                // from the id: the older printers call the 152 mm of one label 153
                MediaKind.DIE_CUT -> id.removePrefix("dk-").replace("x", " × ") + " mm"
                MediaKind.ROUND -> "⌀ $width mm"
            }
        }
}

object Medias {
    private fun tape(mm: Double, across: Int, lead: Int) = Media("tze-$mm", MediaKind.TAPE, mm, 0, across, lead)
    private fun tube(id: String, mm: Double, across: Int, lead: Int) = Media(id, MediaKind.TUBE, mm, 0, across, lead)
    private fun roll(mm: Int, across: Int, lead: Int) = Media("dk-$mm", MediaKind.ROLL, mm.toDouble(), 0, across, lead)
    private fun label(w: Int, l: Int, across: Int, along: Int, lead: Int) = Media("dk-${w}x$l", MediaKind.DIE_CUT, w.toDouble(), l, across, lead, along)
    private fun round(d: Int, dots: Int, lead: Int) = Media("dk-d$d", MediaKind.ROUND, d.toDouble(), d, dots, lead, dots)

    private val pt128 = listOf(
        tape(3.5, 24, 52), tape(6.0, 32, 48), tape(9.0, 50, 39), tape(12.0, 70, 29), tape(18.0, 112, 8), tape(24.0, 128, 0),
        // 2:1 shrink tube
        tube("hs-5.8", 5.8, 28, 50), tube("hs-8.8", 8.8, 48, 40), tube("hs-11.7", 11.7, 66, 31), tube("hs-17.7", 17.7, 106, 11), tube("hs-23.6", 23.6, 128, 0),
        // 3:1 shrink tube
        tube("hs-5.2", 5.2, 20, 54), tube("hs-9.0", 9.0, 44, 42), tube("hs-11.2", 11.2, 50, 39), tube("hs-21", 21.0, 120, 4),
    )

    private val pt560 = listOf(
        tape(3.5, 48, 264), tape(6.0, 64, 256), tape(9.0, 106, 235), tape(12.0, 150, 213), tape(18.0, 234, 171), tape(24.0, 320, 128), tape(36.0, 454, 61),
        tube("hs-5.8", 5.8, 56, 260), tube("hs-8.8", 8.8, 96, 240), tube("hs-11.7", 11.7, 132, 222), tube("hs-17.7", 17.7, 212, 182), tube("hs-23.6", 23.6, 256, 160),
        tube("hs-5.2", 5.2, 40, 268), tube("hs-9.0", 9.0, 88, 244), tube("hs-11.2", 11.2, 100, 238), tube("hs-21", 21.0, 240, 168), tube("hs-31", 31.0, 360, 108),
    )

    private val ql720 = listOf(
        roll(62, 696, 12), roll(54, 590, 0), roll(50, 554, 12), roll(38, 413, 12), roll(29, 306, 6), roll(12, 106, 29),
        label(17, 54, 165, 566, 0), label(17, 87, 165, 956, 0), label(23, 23, 236, 202, 42), label(29, 42, 306, 425, 6), label(29, 90, 306, 991, 6),
        label(38, 90, 413, 991, 12), label(39, 48, 425, 495, 6), label(52, 29, 578, 271, 0), label(54, 29, 602, 271, 59), label(60, 86, 672, 954, 24),
        label(62, 29, 696, 271, 12), label(62, 60, 696, 645, 12), label(62, 75, 696, 820, 12), label(62, 100, 696, 1109, 12),
        round(12, 94, 113), round(24, 236, 42), round(58, 618, 51),
    )

    private val ql1296 = listOf(
        roll(103, 1200, 38), roll(102, 1164, 56), roll(62, 696, 56), roll(54, 590, 44), roll(50, 554, 56), roll(38, 413, 56), roll(29, 306, 50), roll(12, 106, 74),
        label(17, 54, 165, 566, 44), label(17, 87, 165, 956, 44), label(23, 23, 236, 202, 85), label(29, 42, 306, 425, 50), label(29, 90, 306, 991, 50),
        label(38, 90, 413, 991, 56), label(39, 48, 425, 495, 50), label(52, 29, 578, 271, 44), label(60, 86, 672, 954, 68).copy(lengthMm = 87), label(62, 29, 696, 271, 56),
        label(62, 100, 696, 1109, 56), label(102, 51, 1164, 526, 56), label(102, 152, 1164, 1660, 56), label(103, 164, 1200, 1822, 38),
        round(12, 94, 156), round(24, 236, 85), round(58, 618, 94),
    )

    private fun table(head: Head) = when (head) {
        Head.PT128 -> pt128
        Head.PT560 -> pt560
        Head.QL720 -> ql720
        Head.QL1296 -> ql1296
    }

    /** All that fits into this printer. */
    fun of(model: Model): List<Media> = table(model.head)
        .map { if (it.id == "dk-102x152" && model.name in setOf("QL-1050", "QL-1060N")) it.copy(lengthMm = 153) else it }
        .filter { it.widthMm <= model.maxTapeMm + 0.01 || (it.kind == MediaKind.TUBE && it.widthMm <= model.maxTapeMm + 0.5) }
        .map { if (it.across <= model.maxAcross) it else it.copy(across = model.maxAcross, lead = (model.head.pins - model.maxAcross) / 2) }

    fun byId(model: Model, id: String): Media? = of(model).firstOrNull { it.id == id }

    /** What a printer starts with if nothing else is known. */
    fun usual(model: Model): Media = of(model).let { all ->
        val id = when {
            model.head.ql -> "dk-62"
            model.maxTapeMm <= 12 -> "tze-12.0"
            else -> "tze-12.0"
        }
        all.firstOrNull { it.id == id } ?: all.first()
    }

    /** What the printer says is in it. */
    fun of(model: Model, status: Status): Media? {
        if (status.mediaWidth == 0) return null
        val wanted: (MediaKind) -> Boolean = when (status.mediaType) {
            0x11, 0x17 -> { kind -> kind == MediaKind.TUBE }
            0x4A, 0x0A -> { kind -> kind == MediaKind.ROLL }
            0x4B, 0x0B -> { kind -> kind == MediaKind.DIE_CUT || kind == MediaKind.ROUND }
            else -> { kind -> if (model.head.ql) (kind == MediaKind.ROLL) == (status.mediaLength == 0) else kind == MediaKind.TAPE }
        }
        val found = of(model).filter { wanted(it.kind) && it.statusWidth == status.mediaWidth && (!model.head.ql || it.lengthMm == status.mediaLength) }
        // two tubes share a whole millimetre; the status type says which ratio
        return if (status.mediaType == 0x17) found.lastOrNull() else found.firstOrNull()
    }
}
