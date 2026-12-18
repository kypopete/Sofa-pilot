package com.sofapilot.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address

/** What the tiles show. */
enum class TileStatus {
    /** TV or Denon is on. */
    On,
    /** Both are off. */
    Off,
    /** Not on the home network (or neither box answered), so we can't tell. */
    Away,
    /** Never checked yet. */
    Unknown,
    /** A tap is being carried out. */
    Busy;

    companion object {
        fun parse(s: String) = entries.firstOrNull { it.name == s } ?: Unknown
    }
}

/**
 * True if the phone is on Wi-Fi (or Ethernet) in the same /24 as the TV or Denon, i.e. at home.
 * Keeps the background check from poking at other networks.
 */
fun onHomeNetwork(context: Context, prefs: Prefs): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    ) return false
    val phone = cm.getLinkProperties(network)?.linkAddresses
        ?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress ?: return false
    val myNet = phone.substringBeforeLast('.')
    return listOf(prefs.tvIp, prefs.denonIp).any { it.isNotBlank() && it.substringBeforeLast('.') == myNet }
}
