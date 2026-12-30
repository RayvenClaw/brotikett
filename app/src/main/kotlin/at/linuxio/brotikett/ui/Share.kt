package at.linuxio.brotikett.ui

import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import at.linuxio.brotikett.label.Fill
import at.linuxio.brotikett.label.Label
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hands a file in the app's cache to another app. */
fun shareFile(shell: Shell, file: File, type: String) {
    val uri = FileProvider.getUriForFile(shell.app, "${shell.app.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = android.content.ClipData.newRawUri(null, uri)
    shell.app.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun shareImage(shell: Shell, label: Label) {
    shell.app.work.launch {
        val file = withContext(Dispatchers.IO) {
            val model = shell.model
            val rendered = shell.app.renderer.render(label, model, shell.mediaFor(label, model), Fill(LocalDateTime.now(), label.counter))
            val folder = File(shell.app.cacheDir, "shared").apply { mkdirs() }
            File(folder, "label.png").also { file ->
                file.outputStream().use { rendered.bitmap(android.graphics.Color.WHITE, android.graphics.Color.BLACK).compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        shareFile(shell, file, "image/png")
    }
}
