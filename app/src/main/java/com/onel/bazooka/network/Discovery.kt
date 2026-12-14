package com.onel.bazooka.network

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Finds computers / NAS boxes sharing files on the same Wi-Fi, with no typing.
 * It knocks on the SMB port (445) of every address on the phone's own subnet
 * and emits each IP that answers. Takes about 3 seconds.
 */
fun scanForShares(context: Context): Flow<String> = channelFlow {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val link = cm.activeNetwork?.let { cm.getLinkProperties(it) } ?: return@channelFlow
    val own = link.linkAddresses.map { it.address }
        .firstOrNull { it is Inet4Address && !it.isLoopbackAddress } ?: return@channelFlow

    val b = own.address
    val prefix = "${b[0].toInt() and 255}.${b[1].toInt() and 255}.${b[2].toInt() and 255}"
    val ownLast = b[3].toInt() and 255
    val gate = Semaphore(40)

    coroutineScope {
        for (last in 1..254) {
            if (last == ownLast) continue
            launch(Dispatchers.IO) {
                gate.withPermit {
                    val host = "$prefix.$last"
                    if (isSmbOpen(host)) send(host)
                }
            }
        }
    }
}.flowOn(Dispatchers.IO)

private fun isSmbOpen(host: String): Boolean = try {
    Socket().use { it.connect(InetSocketAddress(host, 445), 400); true }
} catch (_: Exception) {
    false
}
