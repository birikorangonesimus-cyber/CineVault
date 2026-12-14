package com.onel.bazooka.session

import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * This phone's address on the network others would join through. Looks at the
 * interfaces directly (not just "the active network") so it also works when this
 * phone IS the hotspot (ap0 / swlan0) or a Wi-Fi Direct group owner (p2p-*).
 */
fun localIpv4(): String? {
    val candidates = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
        .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
        .flatMap { nif ->
            nif.inetAddresses.toList()
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .map { nif.name to it.hostAddress!! }
        }

    fun rank(name: String) = when {
        name.startsWith("wlan") -> 0
        name.startsWith("ap") || name.startsWith("swlan") -> 1
        name.startsWith("p2p") -> 2
        else -> 3
    }
    return candidates.minByOrNull { rank(it.first) }?.second
}

/** The address this phone has on its own hotspot (ap0 / swlan0 / wlan1), which hosts the room for a direct link. */
fun hotspotIpv4(): String? {
    val all = runCatching { java.net.NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
        .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
        .flatMap { nif ->
            nif.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }
                .map { nif.name to it.hostAddress!! }
        }
    return all.firstOrNull { it.first.startsWith("ap") || it.first.startsWith("swlan") || it.first.startsWith("softap") }?.second
        ?: all.firstOrNull { it.second.endsWith(".1") }?.second   // a phone hosting a network is almost always x.x.x.1
}
