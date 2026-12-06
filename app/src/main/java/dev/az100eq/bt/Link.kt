package dev.az100eq.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import dev.az100eq.core.Race
import dev.az100eq.core.hex
import java.io.Closeable
import java.io.IOException
import java.util.UUID
import kotlin.concurrent.thread

class RaceTimeout(msg: String) : IOException(msg)

/** RFCOMM (SPP) link to the earbuds' Airoha RACE control channel. Blocking: call from a background thread. */
@SuppressLint("MissingPermission")
class Link private constructor(private val socket: BluetoothSocket, private val log: (String) -> Unit) : Closeable {
    private val parser = Race.Parser()
    private val inbox = ArrayList<Race.Msg>()
    private val lock = Object()
    @Volatile var closed = false
        private set
    /** Called on the reader thread for every indication (0x5D) the earbuds send, e.g. after a touch-control change. */
    @Volatile var onIndication: ((Race.Msg) -> Unit)? = null
    /** Called on the reader thread when the channel closes without [close] being called (e.g. another app took it). */
    @Volatile var onLost: (() -> Unit)? = null
    @Volatile private var closing = false

    private val reader = thread(name = "race-rx", isDaemon = true) {
        val buf = ByteArray(2048)
        try {
            val input = socket.inputStream
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                val msgs = parser.feed(buf.copyOf(n))
                for (m in msgs) log("rx ${shorten(m.toString())}")
                synchronized(lock) {
                    inbox += msgs
                    while (inbox.size > 64) inbox.removeAt(0)
                    lock.notifyAll()
                }
                onIndication?.let { cb -> for (m in msgs) if (m.type == Race.IND) runCatching { cb(m) } }
            }
        } catch (_: IOException) {
        } finally {
            closed = true
            synchronized(lock) { lock.notifyAll() }
            if (!closing) runCatching { onLost?.invoke() }
        }
    }

    fun send(frame: ByteArray) {
        if (closed) throw IOException("control channel closed")
        log("tx ${shorten(frame.hex())} (${frame.size} bytes)")
        socket.outputStream.write(frame)
        socket.outputStream.flush()
    }

    fun waitFor(type: Int, id: Int, timeoutMs: Long, predicate: (ByteArray) -> Boolean = { true }): ByteArray {
        val end = System.currentTimeMillis() + timeoutMs
        synchronized(lock) {
            while (true) {
                val i = inbox.indexOfFirst { it.type == type && it.id == id && predicate(it.payload) }
                if (i >= 0) return inbox.removeAt(i).payload
                if (closed) throw IOException("control channel closed by the earbuds")
                val left = end - System.currentTimeMillis()
                if (left <= 0) throw RaceTimeout("no %02x %04x reply within %d ms".format(type, id, timeoutMs))
                lock.wait(left)
            }
        }
    }

    /** Send a command and return the payload of its response (0x5B with the same id). */
    fun request(frame: ByteArray, timeoutMs: Long = 3000): ByteArray {
        val id = Race.parseOne(frame).id
        synchronized(lock) { inbox.removeAll { it.type == Race.RESP && it.id == id } } // drop stale replies
        send(frame)
        return waitFor(Race.RESP, id, timeoutMs)
    }

    /** Send [inner] to the partner earbud via relay; returns the partner's response payload. */
    fun relayRequest(dst: ByteArray, inner: ByteArray, timeoutMs: Long = 4000): ByteArray {
        val innerId = Race.parseOne(inner).id
        val ack = request(Race.relay(dst, inner), timeoutMs)
        if (ack.isEmpty() || ack[0] != 0.toByte()) throw IOException("relay refused: ${ack.hex()}")
        val ind = waitFor(Race.IND, Race.RELAY, timeoutMs) { p ->
            p.size >= 8 && p[0] == dst[0] && p[1] == dst[1] && runCatching { Race.parseOne(p.copyOfRange(2, p.size)).id == innerId }.getOrDefault(false)
        }
        return Race.parseOne(ind.copyOfRange(2, ind.size)).payload
    }

    override fun close() {
        closing = true
        closed = true
        runCatching { socket.close() }
    }

    private fun shorten(s: String) = if (s.length > 80) s.take(80) + "…" else s

    companion object {
        val AIROHA_SPP: UUID = UUID.fromString("00000000-0000-0000-0099-AABBCCDDEEFF")

        /** Same call as the Technics app's Airoha library: SDP lookup of the Airoha SPP UUID, then RFCOMM. */
        fun open(device: BluetoothDevice, log: (String) -> Unit): Link {
            log("opening RFCOMM to ${device.name} (${device.address}), UUID $AIROHA_SPP")
            val socket = device.createRfcommSocketToServiceRecord(AIROHA_SPP)
            try {
                socket.connect()
            } catch (e: IOException) {
                runCatching { socket.close() }
                throw e
            }
            log("connected; max TX packet ${socket.maxTransmitPacketSize}, max RX packet ${socket.maxReceivePacketSize}")
            return Link(socket, log)
        }
    }
}
