package com.sofapilot.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Runs the real TV code against a pretend LG TV on this computer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TvPowerTest {
    private val server = MockWebServer()
    private val received = CopyOnWriteArrayList<String>()
    @Volatile private var power = JSONObject().put("state", "Active")
    @Volatile private var powerSupported = true
    @Volatile private var foregroundApp = ""
    @Volatile private var socket: WebSocket? = null
    private lateinit var tv: LgTv

    private val fakeTv = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) { socket = webSocket }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val msg = JSONObject(text)
            val id = msg.getString("id")
            if (msg.getString("type") == "register") {
                webSocket.send("""{"type":"registered","id":"$id","payload":{"client-key":"k"}}""")
                return
            }
            val uri = msg.getString("uri")
            received += uri
            val payload = when {
                uri.endsWith("getPowerState") && powerSupported -> power
                uri.endsWith("getForegroundAppInfo") -> JSONObject().put("appId", foregroundApp)
                else -> null
            }
            webSocket.send(
                if (payload != null) JSONObject().put("type", "response").put("id", id).put("payload", payload).toString()
                else """{"type":"error","id":"$id","error":"404 no such service or method"}""",
            )
        }
    }

    @Before fun setUp() {
        repeat(3) { server.enqueue(MockResponse().withWebSocketUpgrade(fakeTv)) }
        server.start(3000)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = Prefs(app).apply { tvIp = "127.0.0.1"; lgClientKey = "k" }
        tv = LgTv(app, prefs, CoroutineScope(SupervisorJob() + Dispatchers.IO))
    }

    @After fun tearDown() {
        tv.disconnect()
        runCatching { server.shutdown() }
    }

    private suspend fun waitOn(expected: Boolean) = withTimeout(8000) { tv.on.first { it == expected } }

    private fun push(state: String, processing: String? = null) {
        power = JSONObject().put("state", state).apply { if (processing != null) put("processing", processing) }
        socket!!.send(JSONObject().put("type", "response").put("id", "power_state").put("payload", power).toString())
    }

    @Test fun standbyCountsAsOffAndBackOn(): Unit = runBlocking {
        tv.connect()
        waitOn(true)
        push("Active Standby")
        waitOn(false)
        assertEquals("still connected in standby", LgTv.State.Connected, tv.state.value)
        assertEquals(false, tv.queryOn())
        push("Active")
        waitOn(true)
    }

    @Test fun shuttingDownCountsAsOff(): Unit = runBlocking {
        tv.connect()
        waitOn(true)
        push("Active", "Request Power Off")
        waitOn(false)
    }

    @Test fun connectingToATvInStandbyShowsOffAndNeverSendsOff(): Unit = runBlocking {
        power = JSONObject().put("state", "Active Standby")
        assertEquals(false, tv.queryOn())
        assertFalse(tv.on.value)
        tv.powerOff()
        Thread.sleep(300)
        assertFalse(received.any { it.endsWith("turnOff") })
    }

    @Test fun tvClosingTheConnectionShowsOffWithoutAnError(): Unit = runBlocking {
        tv.connect()
        waitOn(true)
        socket!!.close(1001, "going away")
        waitOn(false)
        withTimeout(3000) { tv.state.first { it == LgTv.State.Disconnected } }
        assertEquals("", tv.message.value)
    }

    @Test fun olderTvsFallBackToWhatIsOnScreen(): Unit = runBlocking {
        powerSupported = false
        foregroundApp = "com.webos.app.hdmi1"
        assertEquals(true, tv.queryOn())
        foregroundApp = ""
        assertEquals(false, tv.queryOn())
        assertEquals("", tv.message.value)
    }

    @Test fun screenOffAndScreenSaverAreStillOn() {
        assertTrue(LgTv.isOn(JSONObject().put("state", "Screen Off"))!!)
        assertTrue(LgTv.isOn(JSONObject().put("state", "Active").put("processing", "Request Screen Saver"))!!)
        assertFalse(LgTv.isOn(JSONObject().put("state", "Suspend"))!!)
    }
}
