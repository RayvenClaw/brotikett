@file:Suppress("MissingPermission", "DEPRECATION")

package at.linuxio.brotikett.link

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import java.io.IOException
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * A printer over Bluetooth Low Energy. The service and its characteristics are those Brother's printers offer: what is
 * written to [WRITE] is printer data, and what the printer says comes as notifications of [READ].
 */
class BleLink private constructor() : Link {
    private lateinit var gatt: BluetoothGatt
    private lateinit var writing: BluetoothGattCharacteristic
    private var reading: BluetoothGattCharacteristic? = null

    /** The answers to the steps that wait for one: 0 is success. */
    private val steps = LinkedBlockingQueue<Int>()
    private val arrived = LinkedBlockingQueue<ByteArray>()
    @Volatile private var mtu = 23
    @Volatile private var lost = false

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) steps.put(status)
            if (state == BluetoothProfile.STATE_DISCONNECTED) {
                lost = true
                steps.put(-1)
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, size: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = size
            steps.put(0)
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = steps.put(status)

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) = steps.put(status)

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) = steps.put(status)

        @Deprecated("Called up to Android 12, and later if the newer one is not overridden")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            characteristic.value?.let { arrived.put(it.copyOf()) }
        }
    }

    private fun step(what: String, millis: Long = 10_000) {
        val status = steps.poll(millis, TimeUnit.MILLISECONDS) ?: throw IOException("No answer while $what")
        if (status != 0 || lost) throw IOException("The connection broke while $what")
    }

    private fun start(context: Context, device: BluetoothDevice) {
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) ?: throw IOException("Bluetooth is off")
        step("connecting", 20_000)
        // a larger size is wished for, not needed
        if (gatt.requestMtu(517)) step("asking for the packet size")
        if (!gatt.discoverServices()) throw IOException("The printer does not say what it offers")
        step("asking what the printer offers", 20_000)
        val service = gatt.getService(SERVICE) ?: throw IOException("This device has no printing service over Bluetooth LE. Try classic Bluetooth.")
        writing = service.getCharacteristic(WRITE) ?: throw IOException("The printer takes no data over Bluetooth LE")
        reading = service.getCharacteristic(READ)
        reading?.let { characteristic ->
            val notify = characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0
            val indicate = characteristic.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
            val descriptor = characteristic.getDescriptor(CONFIGURATION)
            if ((notify || indicate) && descriptor != null) {
                gatt.setCharacteristicNotification(characteristic, true)
                descriptor.value = if (notify) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                if (gatt.writeDescriptor(descriptor)) step("listening to the printer")
            }
        }
    }

    override fun write(data: ByteArray) {
        val piece = (mtu - 3).coerceIn(20, 512)
        for (from in data.indices step piece) {
            if (lost) throw IOException("The connection to the printer is gone")
            writing.value = data.copyOfRange(from, minOf(data.size, from + piece))
            if (!gatt.writeCharacteristic(writing)) throw IOException("The printer does not take data")
            step("sending")
        }
    }

    override fun read(millis: Long): ByteArray = arrived.poll(millis, TimeUnit.MILLISECONDS) ?: ByteArray(0)

    override fun close() {
        runCatching { gatt.disconnect() }
        runCatching { gatt.close() }
    }

    companion object {
        val SERVICE: UUID = UUID.fromString("a76eb9e0-f3ac-4990-84cf-3a94d2426b2b")
        private val READ = UUID.fromString("a76eb9e1-f3ac-4990-84cf-3a94d2426b2b")
        private val WRITE = UUID.fromString("a76eb9e2-f3ac-4990-84cf-3a94d2426b2b")
        private val CONFIGURATION = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        fun open(context: Context, device: BluetoothDevice): BleLink {
            val link = BleLink()
            try {
                link.start(context, device)
            } catch (e: IOException) {
                link.close()
                throw e
            }
            return link
        }
    }
}
