package com.sofapilot.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Denon / Marantz AVR control over the telnet port (23).
 * Commands are short ASCII strings ending in a carriage return, e.g. "PWON", "MVUP", "SIGAME".
 * The receiver also pushes status lines back, which keep [volume], [power] etc. up to date.
 */
class Denon(private val prefs: Prefs, private val scope: CoroutineScope) {

    val connected = MutableStateFlow(false)
    val power = MutableStateFlow<Boolean?>(null)
    val volume = MutableStateFlow<Double?>(null)
    val muted = MutableStateFlow(false)
    val source = MutableStateFlow("")
    val message = MutableStateFlow("")

    private val lock = Mutex()

    // Touched by the command coroutine and the reader thread.
    @Volatile private var socket: Socket? = null
    @Volatile private var out: OutputStream? = null

    fun connect() {
        scope.launch(Dispatchers.IO) { lock.withLock { openLocked() } }
    }

    /** Closes right away (safe from any thread); the reader thread notices and exits. */
    fun disconnect() = closeLocked()

    fun send(command: String) {
        scope.launch { sendNow(command) }
    }

    /** Sends and returns once the command has gone out. */
    suspend fun sendNow(command: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!openLocked()) return@withLock
            try {
                writeRaw(command)
            } catch (e: IOException) {
                // Connection went stale (receiver slept, Wi-Fi blip). Reconnect once and retry.
                closeLocked()
                if (openLocked()) runCatching { writeRaw(command) }
            }
        }
    }

    /**
     * Is the receiver on? Null if it can't be reached. Uses the open connection if there is one,
     * otherwise a quick throwaway one.
     */
    suspend fun queryPower(): Boolean? = withContext(Dispatchers.IO) {
        if (connected.value) {
            sendNow("PW?")
            delay(400)
            return@withContext power.value
        }
        val ip = prefs.denonIp
        if (ip.isBlank()) return@withContext null
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, 23), 1500)
                s.soTimeout = 1500
                s.getOutputStream().apply { write("PW?\r".toByteArray(Charsets.US_ASCII)); flush() }
                val input = s.getInputStream()
                val line = StringBuilder()
                while (true) {
                    val b = input.read()
                    if (b < 0) break
                    if (b == '\r'.code) {
                        val l = line.toString().trim()
                        line.setLength(0)
                        if (l.startsWith("PW")) return@withContext l == "PWON"
                    } else {
                        line.append(b.toChar())
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun powerOn() = send("PWON")
    fun powerOff() = send("PWSTANDBY")
    fun volumeUp() = send("MVUP")
    fun volumeDown() = send("MVDOWN")
    fun setVolume(level: Int) {
        val v = level.coerceIn(0, 98)
        volume.value = v.toDouble() // show it straight away; the receiver confirms
        send("MV%02d".format(v))
    }
    fun setMute(on: Boolean) = send(if (on) "MUON" else "MUOFF")
    fun selectSource(code: String) = send("SI$code")

    private fun openLocked(): Boolean {
        val s = socket
        if (s != null && s.isConnected && !s.isClosed) return true

        val ip = prefs.denonIp
        if (ip.isBlank()) {
            message.value = "Add the Denon's IP address in Settings"
            return false
        }
        return try {
            val sock = Socket()
            sock.connect(InetSocketAddress(ip, 23), 3000)
            sock.tcpNoDelay = true
            socket = sock
            out = sock.getOutputStream()
            connected.value = true
            message.value = ""
            startReader(sock)
            // Ask for the current state so the screen fills in straight away.
            for (q in listOf("PW?", "MV?", "MU?", "SI?")) writeRaw(q)
            true
        } catch (e: Exception) {
            connected.value = false
            message.value = "Denon: couldn't connect (${e.message}). Older models allow only one connection at a time."
            false
        }
    }

    private fun closeLocked() {
        runCatching { socket?.close() }
        socket = null
        out = null
        connected.value = false
    }

    private fun writeRaw(command: String) {
        val o = out ?: throw IOException("not connected")
        o.write("$command\r".toByteArray(Charsets.US_ASCII))
        o.flush()
        Thread.sleep(60) // Denons drop commands sent too close together
    }

    private fun startReader(sock: Socket) {
        thread(isDaemon = true, name = "denon-reader") {
            val input = try { sock.getInputStream() } catch (e: IOException) { return@thread }
            val line = StringBuilder()
            try {
                while (true) {
                    val b = input.read()
                    if (b < 0) break
                    if (b == '\r'.code) {
                        handleLine(line.toString().trim())
                        line.setLength(0)
                    } else {
                        line.append(b.toChar())
                    }
                }
            } catch (_: IOException) {
            }
            if (socket === sock) {
                connected.value = false
                socket = null
                out = null
            }
        }
    }

    private fun handleLine(line: String) {
        when {
            line.startsWith("PW") -> power.value = line == "PWON"
            line.startsWith("MVMAX") -> Unit
            line.startsWith("MV") -> {
                val digits = line.substring(2).trim()
                val n = digits.toIntOrNull() ?: return
                // "MV50" = 50, "MV505" = 50.5
                volume.value = if (digits.length == 3) n / 10.0 else n.toDouble()
            }
            line == "MUON" -> muted.value = true
            line == "MUOFF" -> muted.value = false
            line.startsWith("SI") -> source.value = line.substring(2)
        }
    }

    companion object {
        /** On-screen menu navigation (telnet "MN" commands), by pad position. */
        val MENU_KEYS = mapOf(
            PadKey.Up to "MNCUP", PadKey.Down to "MNCDN", PadKey.Left to "MNCLT", PadKey.Right to "MNCRT",
            PadKey.Ok to "MNENT",
            PadKey.TopLeft to "MNMEN ON", // open Setup
            PadKey.TopRight to "MNOPT", // Option
            PadKey.BottomLeft to "MNRTN", // Back
            PadKey.BottomRight to "MNMEN OFF", // close the menu
        )
        val MENU_LABELS = mapOf(
            PadKey.TopLeft to "SETUP", PadKey.TopRight to "OPTION",
            PadKey.BottomLeft to "BACK", PadKey.BottomRight to "EXIT",
        )

        /** Common Denon source codes. Labels are what shows on the buttons. */
        val SOURCES = listOf(
            "TV" to "TV",
            "Game" to "GAME",
            "Media Player" to "MPLAY",
            "Blu-ray" to "BD",
            "Cable/Sat" to "SAT/CBL",
            "Bluetooth" to "BT",
            "HEOS / Net" to "NET",
            "Tuner" to "TUNER",
            "AUX" to "AUX1",
        )
    }
}
