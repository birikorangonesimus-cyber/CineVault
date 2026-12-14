package com.onel.bazooka.session

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Xender-style connection: the host phone makes its own hotspot (a "local-only" one, with no
 * internet and nothing to set up by hand) and the others join it using the name and password
 * from the QR code. This is how Xender does it, and it works on phones where Wi-Fi Direct doesn't.
 *
 * Needs Android 10+ (joining uses WifiNetworkSpecifier), and the phone's Location switch on.
 */
class DirectLink(private val context: Context) {

    data class Credentials(val ssid: String, val pass: String, val ip: String)

    private val appContext = context.applicationContext
    private val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    val supported: Boolean
        get() = Build.VERSION.SDK_INT >= 29 && wifi != null && connectivity != null &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)

    /** Starts the hotspot. [onResult] runs on the main thread. */
    @SuppressLint("MissingPermission", "NewApi")
    @Suppress("DEPRECATION")
    fun host(onResult: (Result<Credentials>) -> Unit) {
        val w = wifi
        if (!supported || w == null) {
            onResult(Result.failure(IllegalStateException("this phone can't make a direct link")))
            return
        }
        try {
            w.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                    reservation = res
                    val ssid: String?
                    val pass: String?
                    if (Build.VERSION.SDK_INT >= 30) {
                        val c = res.softApConfiguration
                        ssid = c.ssid; pass = c.passphrase
                    } else {
                        val c = res.wifiConfiguration
                        ssid = c?.SSID?.trim('"'); pass = c?.preSharedKey?.trim('"')
                    }
                    if (ssid.isNullOrBlank() || pass.isNullOrBlank()) {
                        res.close(); reservation = null
                        onResult(Result.failure(IllegalStateException("the hotspot started without a password")))
                        return
                    }
                    // the hotspot's address appears a moment after it starts
                    scope.launch {
                        var ip: String? = null
                        repeat(12) { if (ip == null) { ip = hotspotIpv4(); if (ip == null) delay(500) } }
                        onResult(Result.success(Credentials(ssid, pass, ip ?: "192.168.43.1")))
                    }
                }

                override fun onStopped() {}

                override fun onFailed(reason: Int) {
                    val why = when (reason) {
                        ERROR_NO_CHANNEL -> "no Wi-Fi channel is free"
                        ERROR_TETHERING_DISALLOWED -> "hotspots are blocked on this phone"
                        ERROR_INCOMPATIBLE_MODE -> "turn off your phone's own hotspot first"
                        else -> "unknown problem"
                    }
                    onResult(Result.failure(IllegalStateException(why)))
                }
            }, Handler(Looper.getMainLooper()))
        } catch (e: SecurityException) {
            onResult(Result.failure(IllegalStateException("turn on Location in your phone's quick settings, and allow nearby devices")))
        } catch (e: Exception) {
            onResult(Result.failure(IllegalStateException(e.message ?: "couldn't start the hotspot")))
        }
    }

    /** Joins the host's hotspot. Android shows its own "connect?" prompt. [onResult]: true if connected. */
    @SuppressLint("NewApi")
    fun join(ssid: String, pass: String, onResult: (Boolean) -> Unit) {
        val cm = connectivity
        if (!supported || cm == null) { onResult(false); return }
        val spec = WifiNetworkSpecifier.Builder().setSsid(ssid).setWpa2Passphrase(pass).build()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)   // it has none, and that's fine
            .setNetworkSpecifier(spec)
            .build()
        var answered = false
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // send this app's traffic (the room, the movie) over the hotspot
                cm.bindProcessToNetwork(network)
                if (!answered) { answered = true; scope.launch { onResult(true) } }
            }
            override fun onUnavailable() {
                if (!answered) { answered = true; scope.launch { onResult(false) } }
            }
            override fun onLost(network: Network) {
                runCatching { cm.bindProcessToNetwork(null) }
            }
        }
        networkCallback = callback
        runCatching { cm.requestNetwork(request, callback, Handler(Looper.getMainLooper()), 40_000) }
            .onFailure { onResult(false) }
    }

    /** Turns the hotspot off or leaves it. Safe to call any time. */
    fun stop() {
        runCatching { reservation?.close() }
        reservation = null
        networkCallback?.let { cb ->
            runCatching { connectivity?.bindProcessToNetwork(null) }
            runCatching { connectivity?.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
    }
}
