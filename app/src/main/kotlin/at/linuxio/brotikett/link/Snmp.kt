package at.linuxio.brotikett.link

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * As much of SNMP as it takes to read one value. Brother's printers in a network give their 32 status bytes this way;
 * the port that takes the print data answers nothing.
 */
object Snmp {
    /** The status of a printer, named in Brother's command references. */
    const val BROTHER_STATUS = "1.3.6.1.4.1.2435.3.3.9.1.6.1.0"

    /** What a device calls itself, e.g. "Brother QL-820NWB"; a standard value that printers have. */
    const val DEVICE = "1.3.6.1.2.1.25.3.2.1.3.1"

    private fun tlv(tag: Int, value: ByteArray): ByteArray {
        require(value.size < 128)
        return byteArrayOf(tag.toByte(), value.size.toByte()) + value
    }

    private fun oid(text: String): ByteArray {
        val parts = text.split('.').map(String::toInt)
        val out = ByteArrayOutputStream()
        out.write(parts[0] * 40 + parts[1])
        for (part in parts.drop(2)) {
            var shift = 28
            while (shift > 0 && part shr shift == 0) shift -= 7
            while (shift >= 0) {
                out.write((part shr shift and 0x7f) or if (shift > 0) 0x80 else 0)
                shift -= 7
            }
        }
        return tlv(0x06, out.toByteArray())
    }

    /** A GetRequest of version 1 for one value, as the community "public". */
    fun request(name: String, id: Int): ByteArray {
        val one = tlv(0x30, oid(name) + tlv(0x05, ByteArray(0)))
        val number = byteArrayOf((id shr 8 and 0x7f).toByte(), id.toByte())
        val zero = tlv(0x02, byteArrayOf(0))
        val body = tlv(0xa0, tlv(0x02, number) + zero + zero + tlv(0x30, one))
        return tlv(0x30, zero + tlv(0x04, "public".toByteArray()) + body)
    }

    private class Part(val tag: Int, val from: Int, val to: Int)

    private fun part(data: ByteArray, at: Int, end: Int): Part? {
        if (at + 2 > end) return null
        var length = data[at + 1].toInt() and 0xff
        var from = at + 2
        if (length >= 128) {
            val bytes = length - 128
            if (bytes !in 1..2 || from + bytes > end) return null
            length = 0
            repeat(bytes) { length = length shl 8 or (data[from++].toInt() and 0xff) }
        }
        return if (from + length <= end) Part(data[at].toInt() and 0xff, from, from + length) else null
    }

    private fun inside(data: ByteArray, of: Part): List<Part> {
        val found = ArrayList<Part>()
        var at = of.from
        while (at < of.to) {
            val next = part(data, at, of.to) ?: break
            found += next
            at = next.to
        }
        return found
    }

    /** The bytes of the answer, or null if this is no answer with bytes in it. */
    fun value(data: ByteArray, size: Int = data.size): ByteArray? {
        val message = part(data, 0, size) ?: return null
        val pdu = inside(data, message).getOrNull(2)?.takeIf { it.tag == 0xa2 } ?: return null
        val fields = inside(data, pdu)
        val error = fields.getOrNull(1) ?: return null
        if ((error.from until error.to).any { data[it].toInt() != 0 }) return null
        val first = inside(data, fields.getOrNull(3) ?: return null).firstOrNull() ?: return null
        val value = inside(data, first).getOrNull(1)?.takeIf { it.tag == 0x04 } ?: return null
        return data.copyOfRange(value.from, value.to)
    }

    /** Asks [host] a few times; null if it says nothing that helps. */
    fun get(host: String, name: String, tries: Int = 3, millis: Int = 1200, port: Int = 161): ByteArray? = try {
        DatagramSocket().use { socket ->
            socket.connect(InetAddress.getByName(host), port)
            socket.soTimeout = millis
            val ask = request(name, (System.nanoTime() / 1000).toInt())
            val answer = DatagramPacket(ByteArray(2048), 2048)
            var found: ByteArray? = null
            var left = tries
            while (found == null && left-- > 0) {
                socket.send(DatagramPacket(ask, ask.size))
                try {
                    socket.receive(answer)
                    found = value(answer.data, answer.length)
                } catch (_: SocketTimeoutException) {
                }
            }
            found
        }
    } catch (_: IOException) {
        null
    }
}
