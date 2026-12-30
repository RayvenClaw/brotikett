package at.linuxio.brotikett.label

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.datamatrix.encoder.SymbolShapeHint
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** The black and white squares of a code, one per module: the smallest thing it is made of. */
class Modules(val width: Int, val height: Int, private val black: BooleanArray) {
    operator fun get(x: Int, y: Int) = black[y * width + x]
}

object Codes {
    /** The modules of a code without its quiet zone, or null with a reason if [content] cannot be written in it. */
    fun modules(kind: CodeKind, content: String): Result<Modules> = runCatching {
        require(content.isNotEmpty()) { "Nothing to encode" }
        val hints = HashMap<EncodeHintType, Any>()
        hints[EncodeHintType.MARGIN] = 0
        val format = when (kind) {
            CodeKind.QR -> BarcodeFormat.QR_CODE.also {
                hints[EncodeHintType.ERROR_CORRECTION] = ErrorCorrectionLevel.M
                if (content.any { it.code > 127 }) hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
            }
            CodeKind.DATA_MATRIX -> BarcodeFormat.DATA_MATRIX.also { hints[EncodeHintType.DATA_MATRIX_SHAPE] = SymbolShapeHint.FORCE_SQUARE }
            CodeKind.CODE_128 -> BarcodeFormat.CODE_128
            CodeKind.CODE_39 -> BarcodeFormat.CODE_39
            CodeKind.EAN_13 -> BarcodeFormat.EAN_13
            CodeKind.EAN_8 -> BarcodeFormat.EAN_8
            CodeKind.UPC_A -> BarcodeFormat.UPC_A
            CodeKind.ITF -> BarcodeFormat.ITF
            CodeKind.CODABAR -> BarcodeFormat.CODABAR
            CodeKind.PDF_417 -> BarcodeFormat.PDF_417
        }
        // asked for no size at all, the writers answer with one dot per module
        val matrix = MultiFormatWriter().encode(content, format, 1, 1, hints)
        val height = if (kind.twoDimensional || kind == CodeKind.PDF_417) matrix.height else 1
        val width = matrix.width
        Modules(width, height, BooleanArray(width * height) { matrix.get(it % width, it / width) })
    }
}
