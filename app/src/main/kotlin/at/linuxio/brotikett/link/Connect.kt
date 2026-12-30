@file:Suppress("MissingPermission")

package at.linuxio.brotikett.link

import android.bluetooth.BluetoothManager
import android.content.Context
import at.linuxio.brotikett.data.Chosen
import at.linuxio.brotikett.data.Way
import java.io.IOException
import java.util.UUID

/** The serial port service every Bluetooth printer of this kind offers. */
private val SERIAL: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

/** Opens the way to a printer. Blocks; call it off the main thread. */
suspend fun connect(context: Context, printer: Chosen): Link = try {
    when (printer.way) {
        Way.BLUETOOTH -> {
            val adapter = adapter(context)
            val device = adapter.getRemoteDevice(printer.address)
            // a search that runs slows the connection down or lets it fail
            runCatching { adapter.cancelDiscovery() }
            var socket = device.createRfcommSocketToServiceRecord(SERIAL)
            try {
                socket.connect()
            } catch (e: IOException) {
                runCatching { socket.close() }
                // some older models only answer without pairing keys
                socket = device.createInsecureRfcommSocketToServiceRecord(SERIAL)
                try {
                    socket.connect()
                } catch (again: IOException) {
                    runCatching { socket.close() }
                    throw again
                }
            }
            StreamLink(socket.inputStream, socket.outputStream) { socket.close() }
        }
        Way.BLE -> BleLink.open(context, adapter(context).getRemoteDevice(printer.address))
        Way.USB -> UsbLink.open(context, printer.address)
        // see Network: there is no connection that stays
        Way.WIFI -> throw IOException("A network printer is not connected to")
    }
} catch (e: IOException) {
    // what sockets say is no help to anybody; it stays in the cause
    throw if (printer.way == Way.BLUETOOTH && e !is Off) IOException("The printer does not answer. Is it switched on, close by and not in use by another device?", e) else e
} catch (e: SecurityException) {
    throw IOException("The app is not allowed to use Bluetooth. Allow “Nearby devices” in the phone's settings.", e)
} catch (e: IllegalArgumentException) {
    throw IOException("“${printer.address}” is not an address of a printer", e)
}

private fun adapter(context: Context) = context.getSystemService(BluetoothManager::class.java)?.adapter
    ?.takeIf { it.isEnabled } ?: throw Off()

private class Off : IOException("Bluetooth is switched off")
