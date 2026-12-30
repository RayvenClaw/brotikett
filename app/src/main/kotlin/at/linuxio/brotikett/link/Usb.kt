package at.linuxio.brotikett.link

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** A printer on a cable, spoken to as the USB printer class. */
class UsbLink private constructor(
    private val connection: UsbDeviceConnection,
    private val face: UsbInterface,
    private val out: UsbEndpoint,
    private val back: UsbEndpoint?,
) : Link {
    override fun write(data: ByteArray) {
        var from = 0
        while (from < data.size) {
            val sent = connection.bulkTransfer(out, data, from, minOf(16 * 1024, data.size - from), 10_000)
            if (sent <= 0) throw IOException("The printer does not take data")
            from += sent
        }
    }

    override fun read(millis: Long): ByteArray {
        val end = System.nanoTime() + millis * 1_000_000
        val buffer = ByteArray(512)
        do {
            val n = back?.let { connection.bulkTransfer(it, buffer, buffer.size, 100) } ?: -1
            if (n > 0) return buffer.copyOf(n)
            Thread.sleep(20)
        } while (System.nanoTime() < end)
        return ByteArray(0)
    }

    override fun close() {
        connection.releaseInterface(face)
        connection.close()
    }

    companion object {
        const val BROTHER = 0x04f9
        private const val PERMISSION = "at.linuxio.brotikett.USB"

        fun devices(context: Context): List<UsbDevice> =
            context.getSystemService(UsbManager::class.java)?.deviceList?.values?.filter { it.vendorId == BROTHER }.orEmpty()

        /** The name under which a device is kept: its place on the bus changes with every plug. */
        fun key(device: UsbDevice) = "%04x:%04x".format(device.vendorId, device.productId)

        private suspend fun allowed(context: Context, manager: UsbManager, device: UsbDevice): Boolean {
            if (manager.hasPermission(device)) return true
            return suspendCancellableCoroutine { done ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(c: Context, intent: Intent) {
                        context.unregisterReceiver(this)
                        if (done.isActive) done.resume(intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
                    }
                }
                ContextCompat.registerReceiver(context, receiver, IntentFilter(PERMISSION), ContextCompat.RECEIVER_NOT_EXPORTED)
                done.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }
                val answer = PendingIntent.getBroadcast(context, 0, Intent(PERMISSION).setPackage(context.packageName), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                manager.requestPermission(device, answer)
            }
        }

        suspend fun open(context: Context, key: String): UsbLink {
            val manager = context.getSystemService(UsbManager::class.java) ?: throw IOException("This phone has no USB")
            val device = devices(context).firstOrNull { key(it) == key } ?: throw IOException("The printer is not plugged in")
            if (!allowed(context, manager, device)) throw IOException("The phone was not allowed to use the printer")
            val face = (0 until device.interfaceCount).map { device.getInterface(it) }
                .firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_PRINTER }
                ?: throw IOException("This device is not a printer. On P-touch models switch “Editor Lite” off.")
            val endpoints = (0 until face.endpointCount).map { face.getEndpoint(it) }.filter { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK }
            val out = endpoints.firstOrNull { it.direction == UsbConstants.USB_DIR_OUT } ?: throw IOException("This printer takes no data over USB")
            val back = endpoints.firstOrNull { it.direction == UsbConstants.USB_DIR_IN }
            val connection = manager.openDevice(device) ?: throw IOException("The printer cannot be opened")
            if (!connection.claimInterface(face, true)) {
                connection.close()
                throw IOException("Another app is using the printer")
            }
            return UsbLink(connection, face, out, back)
        }
    }
}
