package at.linuxio.brotikett.print

/** Which print head a printer has, and with it which tapes and labels it takes. */
enum class Head(val pins: Int, val dpi: Int) {
    /** P-touch with 180 dpi, TZe tape up to 24 mm. */
    PT128(128, 180),
    /** PT-P900 series with 360 dpi, TZe tape up to 36 mm. */
    PT560(560, 360),
    /** QL with 62 mm paper. */
    QL720(720, 300),
    /** QL with 102 mm paper. */
    QL1296(1296, 300);

    val ql get() = this == QL720 || this == QL1296
    val bytes get() = pins / 8
}

/** Where what is known about a printer comes from. */
enum class Source {
    /** Brother's own raster command reference. */
    BROTHER,
    /** A free driver that others use with this printer. */
    DRIVER,
    /** Only reports of users, or a guess from a similar model. */
    REPORT,
}

/** The order of the commands a printer wants. */
enum class Dialect {
    /** As in Brother's references. */
    STANDARD,
    /** Old P-touch: raster mode is chosen with ESC i R. */
    OLD,
    /** PT-D410, D460BT, D610BT, E310BT, E560BT: uncompressed, with a margin of their own. */
    D460,
}

data class Model(
    val name: String,
    val head: Head,
    val maxTapeMm: Int,
    val source: Source,
    val dialect: Dialect = Dialect.STANDARD,
    /** It can cut by itself. */
    val autoCut: Boolean = true,
    /** It can cut the tape but not its backing. */
    val halfCut: Boolean = false,
    /** It knows "cut after every n labels". */
    val cutEvery: Boolean = true,
    /** It takes compressed raster lines. */
    val compression: Boolean = true,
    /** It knows the command that switches to raster mode. */
    val modeSwitch: Boolean = true,
    val expandedMode: Boolean = true,
    val twoColor: Boolean = false,
    val highRes: Boolean = false,
    /** The most dots it prints across, if that is fewer than the tape would take. */
    val maxAcross: Int = Int.MAX_VALUE,
    /** Zero bytes that wake it from whatever it was doing. */
    val invalidate: Int = 100,
)

object Models {
    private fun pt(
        name: String, maxTape: Int, source: Source, dialect: Dialect = Dialect.STANDARD, autoCut: Boolean = true, halfCut: Boolean = false,
        cutEvery: Boolean = true, compression: Boolean = true, highRes: Boolean = false, maxAcross: Int = Int.MAX_VALUE,
    ) = Model(name, Head.PT128, maxTape, source, dialect, autoCut, halfCut, cutEvery, compression, highRes = highRes, maxAcross = maxAcross)

    private fun p900(name: String, halfCut: Boolean = true, highRes: Boolean = true) =
        Model(name, Head.PT560, 36, Source.BROTHER, halfCut = halfCut, highRes = highRes)

    private fun ql(
        name: String, source: Source = Source.BROTHER, head: Head = Head.QL720, autoCut: Boolean = true, compression: Boolean = true,
        modeSwitch: Boolean = true, expandedMode: Boolean = true, twoColor: Boolean = false, invalidate: Int = 200,
    ) = Model(
        name, head, if (head == Head.QL1296) 103 else 62, source, autoCut = autoCut, compression = compression, modeSwitch = modeSwitch,
        expandedMode = expandedMode, twoColor = twoColor, highRes = expandedMode, invalidate = invalidate,
    )

    val all: List<Model> = listOf(
        pt("PT-P300BT", 12, Source.REPORT, autoCut = false, cutEvery = false, maxAcross = 64),
        pt("PT-P320BT", 12, Source.REPORT, autoCut = false, cutEvery = false, maxAcross = 64),
        pt("PT-P710BT", 24, Source.BROTHER, cutEvery = false, highRes = true),
        pt("PT-E550W", 24, Source.BROTHER, halfCut = true, highRes = true),
        pt("PT-P750W", 24, Source.BROTHER, highRes = true),
        pt("PT-P700", 24, Source.DRIVER),
        pt("PT-H500", 24, Source.DRIVER, Dialect.OLD),
        pt("PT-E500", 24, Source.DRIVER, Dialect.OLD),
        pt("PT-D410", 18, Source.DRIVER, Dialect.D460, cutEvery = false, compression = false),
        pt("PT-D450", 18, Source.DRIVER, Dialect.OLD, compression = false),
        pt("PT-D460BT", 18, Source.DRIVER, Dialect.D460, cutEvery = false, compression = false),
        pt("PT-D600", 24, Source.DRIVER, Dialect.OLD),
        pt("PT-D610BT", 24, Source.DRIVER, Dialect.D460, cutEvery = false, compression = false),
        pt("PT-E310BT", 18, Source.DRIVER, Dialect.D460, autoCut = false, cutEvery = false, compression = false),
        pt("PT-E560BT", 24, Source.DRIVER, Dialect.D460, autoCut = false, cutEvery = false, compression = false),
        pt("PT-2430PC", 24, Source.DRIVER, Dialect.OLD, compression = false),
        pt("PT-2730", 24, Source.DRIVER, Dialect.OLD, compression = false),
        p900("PT-P900"),
        p900("PT-P900W"),
        p900("PT-P950NW"),
        p900("PT-P910BT", highRes = false),
        ql("QL-500", autoCut = false, compression = false, modeSwitch = false, expandedMode = false),
        ql("QL-550", compression = false, modeSwitch = false),
        ql("QL-560", compression = false, modeSwitch = false),
        ql("QL-570", compression = false, modeSwitch = false),
        ql("QL-580N"),
        ql("QL-600", Source.REPORT, compression = false),
        ql("QL-650TD"),
        ql("QL-700", compression = false, modeSwitch = false),
        ql("QL-710W"),
        ql("QL-720NW"),
        ql("QL-800", compression = false, twoColor = true, invalidate = 400),
        ql("QL-810W", twoColor = true, invalidate = 400),
        ql("QL-820NWB", twoColor = true, invalidate = 400),
        ql("QL-1050", head = Head.QL1296),
        ql("QL-1060N", head = Head.QL1296),
        ql("QL-1100", head = Head.QL1296),
        ql("QL-1110NWB", head = Head.QL1296),
        ql("QL-1115NWB", head = Head.QL1296),
    )

    fun byName(name: String): Model? = all.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /**
     * The model in the name a printer gives itself, over Bluetooth "PT-P300BT1234", over USB "QL-820NWB", in the network
     * "Brother QL-820NWB". The longest name that fits wins: "QL-1100" is not a "QL-110".
     */
    fun inName(name: String): Model? {
        val plain = name.uppercase().replace(" ", "").replace("_", "-")
        return all.filter { plain.contains(it.name.uppercase()) }.maxByOrNull { it.name.length }
    }
}
