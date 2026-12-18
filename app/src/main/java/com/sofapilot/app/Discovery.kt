package com.sofapilot.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * Finds the TV and the receiver on the home network, so nobody has to type IP addresses.
 *
 * 1. SSDP (the UPnP "who's out there?" broadcast). LG TVs and Denon receivers both answer,
 *    and their description files say who made them.
 * 2. If that misses something, a quick scan of the phone's own subnet for the TV's control
 *    port (3000/3001) and the Denon's control port (23).
 *
 * Nothing is stored here; results only go into the Settings boxes when you pick them.
 */
class Discovery(private val context: Context) {

    enum class Kind { Tv, Denon }

    data class Found(val ip: String, val name: String, val kind: Kind)

    private val http = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    suspend fun scan(): List<Found> = withContext(Dispatchers.IO) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("sofapilot-discovery").apply {
            setReferenceCounted(false)
            acquire()
        }
        try {
            val found = ssdp().toMutableList()
            val haveTv = found.any { it.kind == Kind.Tv }
            val haveDenon = found.any { it.kind == Kind.Denon }
            if (!haveTv || !haveDenon) {
                val known = found.map { it.ip }.toSet()
                found += portScan(scanTv = !haveTv, scanDenon = !haveDenon).filter { it.ip !in known }
            }
            found.sortedWith(compareBy({ it.kind }, { it.ip }))
        } finally {
            lock.release()
        }
    }

    // ---- SSDP -------------------------------------------------------------------------------

    private fun ssdp(): List<Found> {
        val targets = listOf(
            "urn:lge-com:service:webos-second-screen:1",
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "urn:schemas-denon-com:device:ACT-Denon:1",
            "ssdp:all",
        )
        // ip -> (LOCATION urls, SERVER/ST text)
        val seen = mutableMapOf<String, Pair<MutableSet<String>, StringBuilder>>()

        DatagramSocket().use { socket ->
            socket.soTimeout = 400
            val group = InetAddress.getByName("239.255.255.250")
            repeat(2) {
                for (st in targets) {
                    val msg = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                        "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n"
                    val bytes = msg.toByteArray()
                    runCatching { socket.send(DatagramPacket(bytes, bytes.size, group, 1900)) }
                }
            }
            val deadline = System.currentTimeMillis() + 3500
            val buf = ByteArray(4096)
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                val ip = packet.address.hostAddress ?: continue
                val text = String(packet.data, 0, packet.length)
                val headers = text.lines().mapNotNull { line ->
                    val i = line.indexOf(':')
                    if (i > 0) line.substring(0, i).trim().uppercase() to line.substring(i + 1).trim() else null
                }.toMap()
                val entry = seen.getOrPut(ip) { mutableSetOf<String>() to StringBuilder() }
                headers["LOCATION"]?.let { entry.first += it }
                entry.second.append(headers["SERVER"] ?: "").append(' ').append(headers["ST"] ?: "").append(' ')
            }
        }

        return seen.mapNotNull { (ip, entry) -> describe(ip, entry.first, entry.second.toString()) }
    }

    private fun describe(ip: String, locations: Set<String>, hints: String): Found? {
        var name = ""
        var maker = ""
        for (loc in locations.take(4)) {
            val xml = runCatching {
                http.newCall(Request.Builder().url(loc).build()).execute().use { it.body?.string() }
            }.getOrNull() ?: continue
            val fn = tag(xml, "friendlyName")
            val mf = tag(xml, "manufacturer")
            val model = tag(xml, "modelName")
            if (fn.isNotEmpty() && name.isEmpty()) name = fn
            if (mf.isNotEmpty()) maker += " $mf $model"
            if (name.isNotEmpty() && maker.isNotBlank()) break
        }
        val all = "$name $maker $hints".lowercase()
        val kind = when {
            "lge-com" in all || "webos" in all || ("lg electronics" in all && "tv" in all) -> Kind.Tv
            "denon" in all || "marantz" in all -> Kind.Denon
            else -> return null
        }
        val label = name.ifBlank { if (kind == Kind.Tv) "LG TV" else "Denon receiver" }
        return Found(ip, label, kind)
    }

    private fun tag(xml: String, name: String): String =
        Regex("<$name>([^<]*)</$name>", RegexOption.IGNORE_CASE).find(xml)?.groupValues?.get(1)?.trim() ?: ""

    // ---- Fallback: scan the phone's subnet --------------------------------------------------

    private suspend fun portScan(scanTv: Boolean, scanDenon: Boolean): List<Found> = coroutineScope {
        val hosts = subnetHosts()
        if (hosts.isEmpty()) return@coroutineScope emptyList()
        val limit = Semaphore(48)
        hosts.map { ip ->
            async(Dispatchers.IO) {
                limit.withPermit {
                    when {
                        scanTv && (open(ip, 3000) || open(ip, 3001)) -> Found(ip, "Probably the LG TV", Kind.Tv)
                        scanDenon && open(ip, 23) -> Found(ip, "Possibly the Denon", Kind.Denon)
                        else -> null
                    }
                }
            }
        }.awaitAll().filterNotNull()
    }

    private fun open(ip: String, port: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(ip, port), 350) }
        true
    } catch (_: Exception) {
        false
    }

    /** All addresses in the phone's /24 (or smaller) Wi-Fi subnet, except the phone itself. */
    private fun subnetHosts(): List<String> {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val link = cm.getLinkProperties(cm.activeNetwork) ?: return emptyList()
        val addr = link.linkAddresses.firstOrNull { it.address is Inet4Address } ?: return emptyList()
        val me = addr.address.address
        val prefix = addr.prefixLength.coerceAtLeast(24) // never scan more than 254 hosts
        val base = ((me[0].toInt() and 0xFF) shl 24) or ((me[1].toInt() and 0xFF) shl 16) or
            ((me[2].toInt() and 0xFF) shl 8) or (me[3].toInt() and 0xFF)
        val mask = if (prefix == 32) -1 else (-1 shl (32 - prefix))
        val network = base and mask
        val count = (1 shl (32 - prefix)) - 2
        return (1..count).map { network + it }.filter { it != base }.map { ip ->
            "${(ip ushr 24) and 0xFF}.${(ip ushr 16) and 0xFF}.${(ip ushr 8) and 0xFF}.${ip and 0xFF}"
        }
    }
}
