@file:Suppress("MissingPermission")

package at.linuxio.brotikett.link

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import at.linuxio.brotikett.data.Chosen
import at.linuxio.brotikett.data.Way
import at.linuxio.brotikett.print.Models
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Finds printers: those that are paired or plugged in at once, those around or in the network by looking for them. */
object Finder {
    /** What has to be allowed before Bluetooth can be used and searched. */
    val bluetoothPermissions: Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun allowed(context: Context) = bluetoothPermissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun adapter(context: Context) = context.getSystemService(BluetoothManager::class.java)?.adapter

    fun bluetoothOn(context: Context) = adapter(context)?.isEnabled == true

    /** Printers paired in the phone's settings. */
    fun paired(context: Context): List<Chosen> = runCatching {
        adapter(context)?.bondedDevices.orEmpty().mapNotNull { device ->
            val name = device.name ?: return@mapNotNull null
            if (Models.inName(name) == null && !name.startsWith("PT-") && !name.startsWith("QL-")) return@mapNotNull null
            Chosen(Way.BLUETOOTH, device.address, name)
        }
    }.getOrDefault(emptyList())

    fun plugged(context: Context): List<Chosen> = UsbLink.devices(context).map { device ->
        Chosen(Way.USB, UsbLink.key(device), runCatching { device.productName }.getOrNull() ?: "Brother USB printer")
    }

    /** Printers that announce themselves over Bluetooth LE. */
    fun nearby(context: Context): Flow<Chosen> = callbackFlow {
        val scanner = adapter(context)?.takeIf { it.isEnabled }?.bluetoothLeScanner
        val callback = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull() ?: return
                val service = result.scanRecord?.serviceUuids?.any { it.uuid == BleLink.SERVICE } == true
                if (service || Models.inName(name) != null) trySend(Chosen(Way.BLE, result.device.address, name))
            }
        }
        runCatching { scanner?.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback) }
        awaitClose { runCatching { scanner?.stopScan(callback) } }
    }

    /** Label printers the app knows among those in the network that announce a raw printing port. */
    fun network(context: Context): Flow<Chosen> = callbackFlow {
        val nsd = context.getSystemService(NsdManager::class.java)
        val waiting = ArrayDeque<NsdServiceInfo>()
        var busy = false
        // the system resolves only one at a time
        fun next() {
            if (busy) return
            val service = waiting.removeFirstOrNull() ?: return
            busy = true
            @Suppress("DEPRECATION")
            nsd?.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                    busy = false
                    next()
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    info.host?.hostAddress?.let { trySend(Chosen(Way.WIFI, it, info.serviceName)) }
                    busy = false
                    next()
                }
            })
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                // label printers only: a laser printer of the same make would print what it is sent as letters
                if (Models.inName(info.serviceName) != null) {
                    waiting.add(info)
                    next()
                }
            }
        }
        val started = runCatching { nsd?.discoverServices("_pdl-datastream._tcp", NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess
        awaitClose { if (started) runCatching { nsd?.stopServiceDiscovery(listener) } }
    }
}
