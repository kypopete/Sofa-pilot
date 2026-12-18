package com.sofapilot.app

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/** Sends a Wake-on-LAN "magic packet". Call off the main thread. */
object WakeOnLan {
    fun send(mac: String) {
        val bytes = mac.split(':', '-').filter { it.isNotBlank() }.map { it.toInt(16).toByte() }
        require(bytes.size == 6) { "Bad MAC address: $mac" }

        val packet = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (rep in 0 until 16) for (i in 0 until 6) packet[6 + rep * 6 + i] = bytes[i]

        DatagramSocket().use { socket ->
            socket.broadcast = true
            val target = InetAddress.getByName("255.255.255.255")
            for (port in listOf(9, 7)) {
                socket.send(DatagramPacket(packet, packet.size, target, port))
            }
        }
    }
}
