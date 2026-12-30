package at.linuxio.brotikett.link

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** A way to a printer: bytes go there, and some come back. All calls block, and are made off the main thread. */
interface Link {
    /** Throws [IOException] if it cannot be sent. */
    fun write(data: ByteArray)

    /** What has arrived, waiting up to [millis] for the first of it; empty if nothing did. */
    fun read(millis: Long): ByteArray

    fun close()
}

/** Over a pair of streams: classic Bluetooth and the network. A thread of its own reads, as these streams cannot wait with a limit. */
class StreamLink(input: InputStream, private val output: OutputStream, private val closer: () -> Unit) : Link {
    private val arrived = LinkedBlockingQueue<ByteArray>()

    init {
        Thread({
            val buffer = ByteArray(1024)
            try {
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n > 0) arrived.put(buffer.copyOf(n))
                }
            } catch (_: IOException) {
                // it was closed
            }
        }, "printer-read").apply { isDaemon = true }.start()
    }

    override fun write(data: ByteArray) {
        // in pieces: some Bluetooth stacks lose the end of a large one
        for (from in data.indices step 4096) output.write(data, from, minOf(4096, data.size - from))
        output.flush()
    }

    override fun read(millis: Long): ByteArray = arrived.poll(millis, TimeUnit.MILLISECONDS) ?: ByteArray(0)

    override fun close() {
        runCatching { output.flush() }
        runCatching { closer() }
    }
}
