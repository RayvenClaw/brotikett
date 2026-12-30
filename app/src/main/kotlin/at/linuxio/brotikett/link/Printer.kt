package at.linuxio.brotikett.link

import at.linuxio.brotikett.data.Chosen
import at.linuxio.brotikett.data.Way
import at.linuxio.brotikett.print.Encoder
import at.linuxio.brotikett.print.Job
import at.linuxio.brotikett.print.Media
import at.linuxio.brotikett.print.Medias
import at.linuxio.brotikett.print.Model
import at.linuxio.brotikett.print.Status
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface State {
    data object Off : State
    data object Connecting : State
    /** [status] is null if the printer does not answer, as is usual over a network. */
    data class Ready(val status: Status?) : State
    data class Printing(val page: Int, val of: Int) : State
    data class Failed(val why: String) : State
}

/** What was sent and received, for when something does not work: the last few hundred lines, in memory only. */
class Trace {
    private val lines = ArrayDeque<String>()

    @Synchronized fun say(text: String) {
        lines.addLast("${LocalTime.now().format(TIME)}  $text")
        while (lines.size > 400) lines.removeFirst()
    }

    fun bytes(direction: String, data: ByteArray) {
        val shown = data.take(48).joinToString(" ") { "%02x".format(it) }
        say("$direction ${data.size} bytes: $shown" + if (data.size > 48) " …" else "")
    }

    @Synchronized fun text(): String = lines.joinToString("\n")

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    }
}

/** The one printer the app talks to. Only one thing happens with it at a time. */
class Printer(
    private val open: suspend (Chosen) -> Link,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** How long a printer has to answer a request. */
    private val patience: Long = 2500,
    private val network: (String) -> Network = ::RawNetwork,
    /** How often a printer in the network is asked how far it is. */
    private val pause: Long = 800,
) {
    val trace = Trace()
    private val now = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> get() = now

    private val turn = Mutex()
    private var link: Link? = null
    private var to: Chosen? = null
    private var buffer = ByteArray(0)

    private fun drop() {
        link?.close()
        link = null
        to = null
        buffer = ByteArray(0)
    }

    suspend fun disconnect() = turn.withLock {
        withContext(io) { drop() }
        now.value = State.Off
    }

    /** What the device at a network address calls itself, or null if it does not tell. */
    suspend fun identify(address: String): String? = withContext(io) { network(address).description() }

    /** Connects if need be, and asks the printer how it is. */
    suspend fun refresh(printer: Chosen, model: Model) = turn.withLock {
        try {
            val status = withContext(io) {
                if (printer.way != Way.WIFI) retrying(printer) { ask(model) }
                else {
                    drop()
                    now.value = State.Connecting
                    trace.say("Asking ${printer.name} at ${printer.address}")
                    val there = network(printer.address)
                    there.told().also { if (it == null) there.reach() }
                }
            }
            now.value = State.Ready(status)
        } catch (e: IOException) {
            failed(e)
        }
    }

    private fun failed(e: Exception) {
        trace.say("Failed: ${e.message}" + e.cause?.let { " ($it)" }.orEmpty())
        drop()
        now.value = State.Failed(e.message ?: "The printer cannot be reached")
    }

    /** A connection that was fine a while ago may be gone; then it is made once more. */
    private suspend fun <T> retrying(printer: Chosen, what: suspend (Link) -> T): T {
        if (to == printer) link?.let { old ->
            try {
                return what(old)
            } catch (e: IOException) {
                trace.say("Connecting again after: ${e.message}")
            }
        }
        drop()
        now.value = State.Connecting
        trace.say("Connecting to ${printer.name} (${printer.way.title})")
        val fresh = open(printer)
        link = fresh
        to = printer
        return what(fresh)
    }

    private fun send(data: ByteArray) {
        trace.bytes("→", data)
        link!!.write(data)
    }

    /** The next status the printer sends within [millis], or null. */
    private fun hear(millis: Long): Status? {
        val end = System.nanoTime() + millis * 1_000_000
        while (true) {
            var from = 0
            while (buffer.size - from >= Status.SIZE) {
                val status = Status.parse(buffer, from)
                if (status != null) {
                    buffer = buffer.copyOfRange(from + Status.SIZE, buffer.size)
                    return status
                }
                from++
            }
            buffer = buffer.copyOfRange(from, buffer.size)
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) return null
            val more = link!!.read(left.coerceAtMost(500))
            if (more.isNotEmpty()) {
                trace.bytes("←", more)
                buffer += more
            }
        }
    }

    private fun ask(model: Model): Status? {
        // what is left over from before does not answer this question
        while (link!!.read(1).isNotEmpty()) Unit
        buffer = ByteArray(0)
        send(Encoder.reset(model))
        send(Encoder.statusRequest())
        return hear(patience)
    }

    /**
     * Prints a job. Asks first how the printer is: if it says what is in it and that is not [media], nothing is sent.
     * Gives whether the printer has said that it printed; throws [IOException] with words for a person.
     */
    suspend fun print(printer: Chosen, model: Model, media: Media, job: Job): Boolean = turn.withLock {
        try {
            withContext(io) {
                if (printer.way == Way.WIFI) return@withContext overNetwork(printer, model, media, job)
                val status = retrying(printer) { ask(model) }
                if (status != null) check(model, media, status)
                // from here on nothing is tried twice: a label must not come out two times
                job.pages.forEachIndexed { i, page ->
                    now.value = State.Printing(i + 1, job.pages.size)
                    send(page)
                    if (status != null) await(model, page.size)
                }
                // without answers there is no telling when it is done; closing too early cuts the end off
                if (status == null) Thread.sleep(if (printer.way == Way.USB) 500 else 1500)
                now.value = State.Ready(status)
                status != null
            }
        } catch (e: IOException) {
            failed(e)
            throw e
        }
    }

    /**
     * What a printer in the network tells about itself. The PT-P750W reports a "communication error" for a moment every
     * few seconds, also when nothing is wrong: only what is still there on asking again counts.
     */
    private fun Network.told(): Status? {
        var status: Status? = null
        for (tries in 1..3) {
            val data = status() ?: return status
            trace.bytes("SNMP ←", data)
            status = Status.parse(data) ?: return null
            if (status.errors == 0) break
            Thread.sleep(pause / 2)
        }
        // Over SNMP a PT-P750W can say "an error occurred", while printing, and name none; it goes on saying so while
        // nothing is printed. Refusing to print then would leave no way out, so only an error with a name counts.
        return status?.let { if (it.type == 0x02 && it.errors == 0) it.copy(type = 0, phase = 0) else it }
    }

    private fun overNetwork(printer: Chosen, model: Model, media: Media, job: Job): Boolean {
        drop()
        now.value = State.Connecting
        val there = network(printer.address)
        val before = there.told()
        if (before == null) trace.say("No status over SNMP: sending without knowing how the printer is")
        else check(model, media, before)
        now.value = State.Printing(1, job.pages.size)
        val data = job.bytes()
        trace.bytes("→", data)
        there.send(data)
        if (before == null) {
            now.value = State.Ready(null)
            return false
        }
        // it says over SNMP while it prints; a short label may be done before the first question
        val started = System.nanoTime()
        fun passed() = (System.nanoTime() - started) / 1_000_000
        var printing = false
        while (passed() < 30_000 + data.size / 3) {
            Thread.sleep(pause)
            val status = there.told() ?: continue
            if (status.failed) throw IOException(status.problems(model.head.ql).joinToString(". "))
            if (status.phase == 1) printing = true
            else if (printing || passed() > pause * 8) {
                now.value = State.Ready(status)
                return printing
            }
        }
        throw IOException("The printer did not finish the label")
    }

    private fun check(model: Model, media: Media, status: Status) {
        if (status.failed) throw IOException(status.problems(model.head.ql).joinToString(". "))
        val inside = Medias.of(model, status) ?: return
        if (inside.id != media.id) {
            throw IOException("The printer holds ${inside.name}, this label is for ${media.name}. Change the tape of the label in the editor.")
        }
    }

    private fun await(model: Model, size: Int) {
        // long labels take a while: a second for every few thousand bytes on top of half a minute
        val end = System.nanoTime() + (30_000L + size / 3) * 1_000_000
        while (System.nanoTime() < end) {
            val status = hear(1000) ?: continue
            if (status.failed) throw IOException(status.problems(model.head.ql).joinToString(". "))
            if (status.printingCompleted) {
                // it says that it is ready again a moment later; not all models do
                hear(700)
                return
            }
            if (status.turnedOff) throw IOException("The printer was turned off")
        }
        throw IOException("The printer did not say that it has printed the label")
    }
}
