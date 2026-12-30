package at.linuxio.brotikett.link

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * A printer in the network. It is not talked with as the others are: the status is asked for over SNMP, and a job is
 * sent in one piece over a connection of its own, which is then closed.
 */
interface Network {
    /** The 32 status bytes, or null if the printer does not tell. */
    fun status(): ByteArray?

    /** The name the device gives itself, or null. */
    fun description(): String? = null

    /** Fails with words for a person if nothing takes print data there. */
    fun reach()

    fun send(job: ByteArray)
}

class RawNetwork(private val host: String, private val port: Int = 9100) : Network {
    override fun status(): ByteArray? = Snmp.get(host, Snmp.BROTHER_STATUS)

    override fun description(): String? = Snmp.get(host, Snmp.DEVICE)?.decodeToString()?.trim()?.ifEmpty { null }

    private fun <T> connected(what: (Socket) -> T): T = try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 6000)
            what(socket)
        }
    } catch (e: IOException) {
        // what sockets say is no help to anybody; it stays in the cause
        throw IOException("Nothing answers at $host. Is the printer on, and the phone in the same network?", e)
    }

    override fun reach() = connected { }

    override fun send(job: ByteArray) = connected { socket ->
        socket.getOutputStream().apply {
            write(job)
            flush()
        }
        // says that this was all, and gives the printer a moment to take it before the connection goes
        socket.shutdownOutput()
        socket.soTimeout = 3000
        try {
            val buffer = ByteArray(256)
            while (socket.getInputStream().read(buffer) >= 0) Unit
        } catch (_: SocketTimeoutException) {
        }
    }
}
