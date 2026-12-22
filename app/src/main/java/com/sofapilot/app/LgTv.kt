package com.sofapilot.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.resume
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * LG webOS TV control over its local websocket API ("SSAP").
 * Newer TVs listen on wss://IP:3001 (self-signed certificate), older ones on ws://IP:3000.
 * The first connection shows a pairing prompt on the TV; the key it returns is saved on the phone.
 */
class LgTv(
    private val context: Context,
    private val prefs: Prefs,
    private val scope: CoroutineScope,
) {
    enum class State { Disconnected, Connecting, WaitingForPairing, Connected, Error }

    data class Item(val id: String, val label: String)

    /** The network connection. Not the same as [on]: the TV can stay connected in standby. */
    val state = MutableStateFlow(State.Disconnected)

    /** Is the TV really on (not off, in standby, or shutting down)? */
    val on = MutableStateFlow(false)
    val message = MutableStateFlow("")
    val inputs = MutableStateFlow<List<Item>>(emptyList())
    val apps = MutableStateFlow<List<Item>>(emptyList())

    // Set from OkHttp's threads and read from the UI.
    @Volatile private var ws: WebSocket? = null
    @Volatile private var pointer: WebSocket? = null
    private val nextId = AtomicInteger(1)
    private val callbacks = ConcurrentHashMap<String, (JSONObject) -> Unit>()

    // The TV uses a self-signed certificate on your local network, so we accept it for this
    // client only. This client never talks to anything except the TV's IP address.
    private val client: OkHttpClient by lazy {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustAll), SecureRandom()) }
        OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(4, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    fun connect() {
        val ip = prefs.tvIp
        if (ip.isBlank()) {
            state.value = State.Error
            message.value = "Add the TV's IP address in Settings"
            return
        }
        if (state.value == State.Connected || state.value == State.Connecting ||
            state.value == State.WaitingForPairing) return
        closeSockets()
        state.value = State.Connecting
        message.value = ""
        open("wss://$ip:3001", fallback = "ws://$ip:3000")
    }

    fun reconnect() {
        closeSockets()
        state.value = State.Disconnected
        connect()
    }

    fun disconnect() {
        closeSockets()
        state.value = State.Disconnected
    }

    // ---- Commands -------------------------------------------------------------------------

    /** Only sent when the TV is really on: in standby, some TVs treat it as a toggle and wake up. */
    fun powerOff() {
        if (on.value) request("ssap://system/turnOff")
    }

    fun powerOn() {
        scope.launch(Dispatchers.IO) { wake() }
    }

    /** Turns the TV on if needed and waits until it's really on. False if it never came on. */
    suspend fun ensureOn(timeoutMs: Long = 40_000): Boolean = coroutineScope {
        if (on.value) return@coroutineScope true
        val waking = launch(Dispatchers.IO) { wake() }
        val ok = withTimeoutOrNull(timeoutMs) { on.first { it } } != null
        waking.cancel()
        if (ok) delay(2000) // let webOS finish starting before switching inputs
        else message.value = "TV didn't come on in time"
        ok
    }

    /** Connects (without waking the TV) and waits. False if the TV didn't answer in time. */
    suspend fun connectAndWait(timeoutMs: Long = 6000): Boolean {
        if (state.value == State.Connected) return true
        connect()
        return withTimeoutOrNull(timeoutMs) { state.first { it == State.Connected } } != null
    }

    /**
     * Is the TV on? Null if it can't be told (no IP set). Being connected isn't enough: with
     * Quick Start+ the TV keeps its network on in standby, so this asks webOS.
     */
    suspend fun queryOn(): Boolean? {
        val ip = prefs.tvIp
        if (ip.isBlank()) return null
        if (state.value != State.Connected) {
            // Check the control port first so a TV that's fully off answers quickly.
            val open = withContext(Dispatchers.IO) { portOpen(ip, 3000) || portOpen(ip, 3001) }
            if (!open) return false
            if (!connectAndWait(5000)) return true // answering but not paired: assume on
        }
        val result = askPower()
        on.value = result && state.value == State.Connected
        return result
    }

    private suspend fun askPower(): Boolean {
        val power = ask(POWER_STATE) ?: return false // connected but silent: it's gone to sleep
        isOn(power)?.let { return it }
        // Older webOS without a power state: something is on screen only when the TV is on.
        return !ask(FOREGROUND_APP)?.optString("appId").isNullOrEmpty()
    }

    private suspend fun ask(uri: String): JSONObject? = withTimeoutOrNull(2500) {
        suspendCancellableCoroutine { cont -> request(uri) { if (cont.isActive) cont.resume(it) } }
    }

    /**
     * Called every few seconds while the remote is on screen, so the status is right even when
     * the TV is switched on or off with its own remote.
     */
    suspend fun refresh() {
        when (state.value) {
            State.Connected -> queryOn()
            State.Disconnected -> if (prefs.tvIp.isNotBlank()) connect()
            else -> Unit
        }
    }

    private fun portOpen(ip: String, port: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(ip, port), 800) }
        true
    } catch (_: Exception) {
        false
    }

    private suspend fun wake() {
        val macs = prefs.tvMacs.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        connect() // it may be on, or in standby and still listening
        if (macs.isEmpty()) {
            message.value = "No TV MAC address yet. Connect once while the TV is on, or type it in Settings."
        }
        // Keep nudging it: a TV that has only just gone into standby can miss the first one.
        repeat(6) {
            for (mac in macs) runCatching { WakeOnLan.send(mac) }
                .onFailure { message.value = "Wake-on-LAN failed: ${it.message}" }
            delay(4000)
            if (on.value) return
            if (state.value == State.Connected) {
                if (queryOn() == true) return
            } else {
                connect() // leaves an in-progress connection or pairing prompt alone
            }
        }
    }

    fun volumeUp() = request("ssap://audio/volumeUp")
    fun volumeDown() = request("ssap://audio/volumeDown")
    fun play() = request("ssap://media.controls/play")
    fun pause() = request("ssap://media.controls/pause")
    fun switchInput(id: String) = request("ssap://tv/switchInput", JSONObject().put("inputId", id))
    fun launchApp(id: String) = request("ssap://system.launcher/launch", JSONObject().put("id", id))

    fun pad(key: PadKey) = button(PAD_BUTTONS.getValue(key))

    /** Remote-control buttons: UP, DOWN, LEFT, RIGHT, ENTER, BACK, HOME, MENU, EXIT, INFO ... */
    fun button(name: String) {
        val p = pointer
        if (p == null) {
            message.value = "TV buttons aren't ready yet"
            if (state.value == State.Connected) openPointerSocket()
            return
        }
        p.send("type:button\nname:$name\n\n")
    }

    // ---- Plumbing -------------------------------------------------------------------------

    private fun open(url: String, fallback: String?) {
        val socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (webSocket === ws) register(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (webSocket === ws) handle(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (webSocket !== ws) return
                if (fallback != null && state.value == State.Connecting) {
                    open(fallback, null)
                } else if (state.value == State.Connected) {
                    lost() // it was fine and then dropped: the TV has switched off
                } else {
                    ws = null
                    pointer = null
                    if (t is java.net.ConnectException || t is java.net.SocketTimeoutException ||
                        t is java.net.NoRouteToHostException
                    ) {
                        // Nothing answering just means the TV is off. Not an error.
                        state.value = State.Disconnected
                    } else {
                        state.value = State.Error
                        message.value = "TV: couldn't connect (${t.message ?: "no response"})"
                    }
                }
            }

            // The TV says goodbye as it switches off. (onClosed only follows once we close too.)
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                if (webSocket === ws) lost()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (webSocket === ws) lost()
            }
        })
        ws = socket
    }

    private fun lost() {
        ws = null
        pointer = null
        callbacks.clear()
        on.value = false
        state.value = State.Disconnected
    }

    private fun register(socket: WebSocket) {
        val payload = JSONObject(context.assets.open("lg_pairing.json").bufferedReader().use { it.readText() })
        val key = prefs.lgClientKey
        if (key.isNotEmpty()) payload.put("client-key", key)
        val msg = JSONObject()
            .put("type", "register")
            .put("id", "register_0")
            .put("payload", payload)
        socket.send(msg.toString())
    }

    private fun handle(text: String) {
        val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
        val type = msg.optString("type")
        val id = msg.optString("id")
        val payload = msg.optJSONObject("payload") ?: JSONObject()

        when {
            type == "registered" -> {
                payload.optString("client-key").takeIf { it.isNotEmpty() }?.let { prefs.lgClientKey = it }
                state.value = State.Connected
                message.value = ""
                afterConnected()
            }
            id == "register_0" && type == "response" && payload.optString("pairingType") == "PROMPT" -> {
                state.value = State.WaitingForPairing
                message.value = "Accept the connection prompt on the TV"
            }
            type == "error" && id == "register_0" -> {
                if (prefs.lgClientKey.isNotEmpty()) {
                    // Saved key no longer accepted (TV reset or pairing removed): pair again.
                    prefs.lgClientKey = ""
                    reconnect()
                } else {
                    state.value = State.Error
                    message.value = "TV refused pairing: ${msg.optString("error")}"
                }
            }
            type == "error" -> {
                // Background queries handle their own failures; only report errors from button presses.
                val callback = callbacks.remove(id)
                if (callback != null) callback(JSONObject().put("error", msg.optString("error")))
                else message.value = "TV: ${msg.optString("error")}"
            }
            id == POWER_SUBSCRIPTION -> isOn(payload)?.let { on.value = it }
            else -> callbacks.remove(id)?.invoke(payload)
        }
    }

    private fun afterConnected() {
        // Get told the moment the TV goes on, off or into standby, and ask where it is now.
        callbacks[POWER_SUBSCRIPTION] = {} // swallows the error from TVs that don't support this
        ws?.send(
            JSONObject().put("type", "subscribe").put("id", POWER_SUBSCRIPTION).put("uri", POWER_STATE).toString(),
        )
        scope.launch { queryOn() }

        openPointerSocket()

        request("ssap://tv/getExternalInputList") { p ->
            val arr = p.optJSONArray("devices") ?: return@request
            inputs.value = (0 until arr.length()).map {
                val d = arr.getJSONObject(it)
                Item(d.optString("id"), d.optString("label").ifBlank { d.optString("id") })
            }
        }

        request("ssap://com.webos.applicationManager/listLaunchPoints") { p ->
            val arr = p.optJSONArray("launchPoints") ?: return@request
            apps.value = (0 until arr.length()).map {
                val a = arr.getJSONObject(it)
                Item(a.optString("id"), a.optString("title"))
            }.filter { it.id.isNotEmpty() && it.label.isNotEmpty() }.sortedBy { it.label.lowercase() }
        }

        // Remember the TV's MAC addresses so "Power on" (Wake-on-LAN) works next time.
        request("ssap://com.webos.service.connectionmanager/getinfo") { p ->
            val macs = listOfNotNull(
                p.optJSONObject("wifiInfo")?.optString("macAddress"),
                p.optJSONObject("wiredInfo")?.optString("macAddress"),
            ).filter { it.count { c -> c == ':' } == 5 }
            if (macs.isNotEmpty()) prefs.tvMacs = macs.joinToString(",")
        }
    }

    private fun openPointerSocket() {
        request("ssap://com.webos.service.networkinput/getPointerInputSocket") { p ->
            val path = p.optString("socketPath")
            if (path.isEmpty()) return@request
            pointer = client.newWebSocket(Request.Builder().url(path).build(), object : WebSocketListener() {
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (webSocket === pointer) pointer = null
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (webSocket === pointer) pointer = null
                }
            })
        }
    }

    private fun request(uri: String, payload: JSONObject? = null, onResult: ((JSONObject) -> Unit)? = null) {
        val socket = ws
        if (socket == null || state.value != State.Connected) {
            message.value = "The TV is off. Tap Turn TV on first."
            connect()
            return
        }
        val id = "req_${nextId.getAndIncrement()}"
        if (onResult != null) callbacks[id] = onResult
        val msg = JSONObject().put("type", "request").put("id", id).put("uri", uri)
        if (payload != null) msg.put("payload", payload)
        socket.send(msg.toString())
    }

    private fun closeSockets() {
        pointer?.close(1000, null)
        ws?.close(1000, null)
        pointer = null
        ws = null
        callbacks.clear()
        on.value = false
    }

    companion object {
        private const val POWER_STATE = "ssap://com.webos.service.tvpower/power/getPowerState"
        private const val FOREGROUND_APP = "ssap://com.webos.applicationManager/getForegroundAppInfo"
        private const val POWER_SUBSCRIPTION = "power_state"

        private val OFF_STATES = setOf("Power Off", "Suspend", "Active Standby")
        private val GOING_OFF = listOf("power off", "active standby", "suspend")

        /** Reads webOS's power state reply. Null if this TV doesn't report one. */
        fun isOn(power: JSONObject): Boolean? {
            val state = power.optString("state")
            if (state.isEmpty() || state == "Unknown") return null
            if (state in OFF_STATES) return false
            // While shutting down it still says "Active", plus e.g. "Request Power Off".
            val processing = power.optString("processing").lowercase()
            return GOING_OFF.none { it in processing }
        }

        val PAD_BUTTONS = mapOf(
            PadKey.Up to "UP", PadKey.Down to "DOWN", PadKey.Left to "LEFT", PadKey.Right to "RIGHT",
            PadKey.Ok to "ENTER", PadKey.TopLeft to "HOME", PadKey.TopRight to "MENU",
            PadKey.BottomLeft to "BACK", PadKey.BottomRight to "EXIT",
        )
        val PAD_LABELS = mapOf(
            PadKey.TopLeft to "HOME", PadKey.TopRight to "MENU",
            PadKey.BottomLeft to "BACK", PadKey.BottomRight to "EXIT",
        )
    }
}
