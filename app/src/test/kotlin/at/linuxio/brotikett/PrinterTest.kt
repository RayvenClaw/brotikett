package at.linuxio.brotikett

import at.linuxio.brotikett.data.Chosen
import at.linuxio.brotikett.data.Way
import at.linuxio.brotikett.link.Link
import at.linuxio.brotikett.link.Network
import at.linuxio.brotikett.link.Snmp
import at.linuxio.brotikett.link.Printer
import at.linuxio.brotikett.link.State
import at.linuxio.brotikett.print.Encoder
import at.linuxio.brotikett.print.Medias
import at.linuxio.brotikett.print.Models
import at.linuxio.brotikett.print.Mono
import at.linuxio.brotikett.print.Options
import at.linuxio.brotikett.print.Page
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The conversation with a printer, with one that is made up. */
class PrinterTest {
    private fun status(type: Int, width: Int = 12, errors: Int = 0, phase: Int = 0) = ByteArray(32).also {
        it[0] = 0x80.toByte()
        it[1] = 0x20
        it[2] = 0x42
        it[8] = errors.toByte()
        it[10] = width.toByte()
        it[11] = 1
        it[18] = type.toByte()
        it[19] = phase.toByte()
    }

    /** Answers a request with [first] and each page with what says that it is printed. */
    private class Fake(val first: ByteArray?, val after: List<ByteArray> = emptyList(), var broken: Boolean = false) : Link {
        val sent = ArrayList<ByteArray>()
        private val waiting = ArrayDeque<ByteArray>()
        var closed = false
        override fun write(data: ByteArray) {
            if (broken) throw IOException("gone")
            sent += data
            if (data.contentEquals(Encoder.statusRequest())) first?.let(waiting::add)
            else if (data.last() == 0x1a.toByte() || data.last() == 0x0c.toByte()) waiting.addAll(after)
        }
        override fun read(millis: Long): ByteArray = waiting.removeFirstOrNull() ?: ByteArray(0).also { Thread.sleep(millis.coerceAtMost(5)) }
        override fun close() {
            closed = true
        }
        val pages get() = sent.filter { it.last() == 0x1a.toByte() || it.last() == 0x0c.toByte() }
    }

    private val model = Models.byName("PT-P710BT")!!
    private val media = Medias.byId(model, "tze-12.0")!!
    private val job = Encoder.encode(model, media, List(2) { Page(Mono(100, media.across)) }, Options())
    private val chosen = Chosen(Way.BLUETOOTH, "00:11:22:33:44:55", "PT-P710BT1234")

    @Test fun printsEveryPageOnce() = runBlocking {
        // the answer may come in pieces
        val done = status(1)
        val link = Fake(status(0), listOf(done.copyOfRange(0, 7), done.copyOfRange(7, 32), status(6)))
        val printer = Printer({ link }, Dispatchers.Unconfined, patience = 200)
        printer.print(chosen, model, media, job)
        assertEquals(2, link.pages.size)
        assertTrue(printer.state.value is State.Ready)
    }

    @Test fun anotherTapeIsNotPrintedOn() = runBlocking {
        val link = Fake(status(0, width = 24))
        val printer = Printer({ link }, Dispatchers.Unconfined, patience = 200)
        val said = runCatching { printer.print(chosen, model, media, job) }.exceptionOrNull()
        assertTrue(said is IOException)
        assertTrue(said!!.message!!.contains("12"))
        assertEquals(0, link.pages.size)
        assertTrue(link.closed)
    }

    @Test fun anErrorStopsAfterTheFirstPage() = runBlocking {
        val link = Fake(status(0), listOf(status(2, errors = 4)))
        val printer = Printer({ link }, Dispatchers.Unconfined, patience = 200)
        val said = runCatching { printer.print(chosen, model, media, job) }.exceptionOrNull()
        assertEquals("The cutter is stuck", said?.message)
        assertEquals(1, link.pages.size)
        assertEquals(State.Failed("The cutter is stuck"), printer.state.value)
    }

    @Test fun aLostConnectionIsMadeAgainBeforePrinting() = runBlocking {
        val links = ArrayDeque(listOf(Fake(status(0)), Fake(status(0), listOf(status(1)))))
        val first = links[0]
        val second = links[1]
        val printer = Printer({ links.removeFirst() }, Dispatchers.Unconfined, patience = 200)
        printer.refresh(chosen, model)
        first.broken = true
        printer.print(chosen, model, media, job)
        assertTrue(first.closed)
        assertEquals(2, second.pages.size)
    }

    /** Tells one status after the other over SNMP, and keeps what is sent. */
    private class Net(vararg told: ByteArray?) : Network {
        private val told = told.toMutableList()
        val sent = ArrayList<ByteArray>()
        override fun status() = if (told.size > 1) told.removeAt(0) else told.first()
        override fun reach() = Unit
        override fun send(job: ByteArray) {
            sent += job
        }
    }

    private val wifi = Chosen(Way.WIFI, "192.0.2.1", "PT-P750W")

    private fun networkPrinter(net: Net) = Printer({ error("no connection") }, Dispatchers.Unconfined, network = { net }, pause = 5)

    @Test fun overTheNetworkTheJobGoesInOnePieceWithoutARequestInIt() = runBlocking {
        val net = Net(status(0), status(0, phase = 1), status(0))
        assertTrue(networkPrinter(net).print(wifi, model, media, job))
        assertEquals(1, net.sent.size)
        assertTrue(net.sent[0].contentEquals(job.bytes()))
    }

    @Test fun overTheNetworkAWrongTapeIsNoticed() = runBlocking {
        val net = Net(status(0, width = 18))
        val said = runCatching { networkPrinter(net).print(wifi, model, media, job) }.exceptionOrNull()
        assertTrue(said!!.message!!.startsWith("The printer holds 18 mm"))
        assertTrue(net.sent.isEmpty())
    }

    @Test fun anErrorThatIsGoneOnAskingAgainDoesNotCount() = runBlocking {
        val flicker = status(0).also { it[9] = 4 }
        val net = Net(flicker, status(0), status(0, phase = 1), status(0))
        assertTrue(networkPrinter(net).print(wifi, model, media, job))
    }

    @Test fun aPrinterThatTellsNothingIsSentToAllTheSame() = runBlocking {
        val net = Net(null)
        assertEquals(false, networkPrinter(net).print(wifi, model, media, job))
        assertEquals(1, net.sent.size)
    }

    @Test fun snmpRequestAndAnswer() {
        val request = Snmp.request(Snmp.BROTHER_STATUS, 0x1234)
        val name = "2b06010401930303030901060100"
        assertTrue(request.joinToString("") { "%02x".format(it) }.contains("060e$name"))
        // the answer is the request with another kind of message and the value filled in
        val value = status(0)
        fun tlv(tag: Int, body: ByteArray) = byteArrayOf(tag.toByte(), body.size.toByte()) + body
        fun hex(text: String) = ByteArray(text.length / 2) { text.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
        val varbind = tlv(0x30, tlv(0x06, hex(name)) + tlv(0x04, value))
        val pdu = tlv(0xa2, hex("02021234020100020100") + tlv(0x30, varbind))
        val answer = tlv(0x30, hex("020100") + tlv(0x04, "public".toByteArray()) + pdu)
        assertTrue(value.contentEquals(Snmp.value(answer)))
        assertEquals(null, Snmp.value(answer.copyOf(20)))
    }

    /** As a real PT-P750W has told it: status "error occurred" and phase "printing", but no error. */
    @Test fun anErrorWithoutANameDoesNotStopPrinting() = runBlocking {
        val told = "8020423068300400000000120100004000000201000000000108000000000000".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val net = Net(told)
        val tape = Medias.byId(model, "tze-18.0")!!
        val label = Encoder.encode(model, tape, listOf(Page(Mono(100, tape.across))), Options())
        val printer = networkPrinter(net)
        printer.refresh(wifi, model)
        assertTrue((printer.state.value as State.Ready).status!!.problems(false).isEmpty())
        // nothing says that it has printed, so that is not claimed
        assertEquals(false, printer.print(wifi, model, tape, label))
        assertEquals(1, net.sent.size)
    }

    /** Every model with a network takes the same way; so does, here, every model there is. */
    @Test fun everyModelPrintsOverTheNetworkWithWhatItReports() = runBlocking {
        for (each in Models.all) {
            val inside = Medias.usual(each)
            val told = status(2, width = inside.statusWidth, phase = 1).also {
                it[11] = if (each.head.ql) 0x0A else 1
                it[17] = if (each.head.ql) inside.lengthMm.toByte() else 0
            }
            val net = Net(told)
            val label = Encoder.encode(each, inside, listOf(Page(Mono(200, inside.across))), Options())
            networkPrinter(net).print(wifi, each, inside, label)
            assertTrue(each.name, net.sent.single().contentEquals(label.bytes()))
        }
    }
}
