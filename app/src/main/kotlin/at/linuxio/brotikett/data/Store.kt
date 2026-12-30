package at.linuxio.brotikett.data

import android.content.Context
import at.linuxio.brotikett.label.Label
import at.linuxio.brotikett.print.Options
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

enum class Theme(val title: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** How a printer is reached. */
enum class Way(val title: String) { BLUETOOTH("Bluetooth"), BLE("Bluetooth LE"), USB("USB"), WIFI("Network") }

/** The printer that was chosen: [address] is a Bluetooth address, a USB device or a host in the network. */
@Serializable
data class Chosen(val way: Way, val address: String, val name: String)

@Serializable
data class Settings(
    val theme: Theme = Theme.SYSTEM,
    val hue: Int = 0,
    val printer: Chosen? = null,
    /** The name of the model; the labels are made for it, also without a printer at hand. */
    val model: String = "PT-P710BT",
    /** What is in the printer, if it does not say so itself. */
    val media: String = "tze-12.0",
    /** The colours of the tape, as the printer's codes, for the look of the preview. */
    val tapeColor: Int = 0x01,
    val textColor: Int = 0x08,
    val cut: Boolean = true,
    val halfCut: Boolean = true,
    val chain: Boolean = false,
    val highRes: Boolean = false,
    val mirror: Boolean = false,
    val marginMm: Float = 2f,
    val twoColorMedia: Boolean = false,
) {
    fun options() = Options(cut = cut, halfCut = halfCut, chain = chain, mirror = mirror, highRes = highRes, marginMm = marginMm.toDouble(), twoColorMedia = twoColorMedia)
}

class Store(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val now = MutableStateFlow(read())
    val settings: StateFlow<Settings> get() = now

    private fun read() = preferences.getString("settings", null)
        ?.let { runCatching { Label.json.decodeFromString<Settings>(it) }.getOrNull() } ?: Settings()

    @Synchronized
    fun change(how: (Settings) -> Settings) {
        val next = how(now.value)
        if (next == now.value) return
        preferences.edit().putString("settings", Label.json.encodeToString(Settings.serializer(), next)).apply()
        now.value = next
    }
}
