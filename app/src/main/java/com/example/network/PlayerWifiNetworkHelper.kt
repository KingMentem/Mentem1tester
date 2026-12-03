package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.DatagramSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Handle representing an acquired network lease for a player LAN socket or discovery session.
 * Implementations are idempotent on [release] and safe to fall back to default routing.
 */
interface LanSocketNetworkHandle {
    val isWifiBound: Boolean
    fun createTcpSocket(): Socket
    fun bindUdpSocket(socket: DatagramSocket)
    fun release()
}

/**
 * Abstraction over Android Wi-Fi network binding and MulticastLock acquisition for **player**
 * LAN operations only (discovery + LAN TCP join/play). Never used by the referee/host server.
 */
interface LanTransportPlatform {
    suspend fun acquireWifiNetwork(timeoutMs: Long = DEFAULT_WIFI_REQUEST_TIMEOUT_MS): LanSocketNetworkHandle
    fun acquireMulticastLock(tag: String = "mentem_lan_discovery"): AutoCloseable

    companion object {
        const val DEFAULT_WIFI_REQUEST_TIMEOUT_MS = 900L
    }
}

object DefaultLanSocketNetworkHandle : LanSocketNetworkHandle {
    override val isWifiBound: Boolean = false
    override fun createTcpSocket(): Socket = Socket()
    override fun bindUdpSocket(socket: DatagramSocket) = Unit
    override fun release() = Unit
}

object DefaultLanTransportPlatform : LanTransportPlatform {
    override suspend fun acquireWifiNetwork(timeoutMs: Long): LanSocketNetworkHandle =
        DefaultLanSocketNetworkHandle

    override fun acquireMulticastLock(tag: String): AutoCloseable = AutoCloseable { }
}

private class BoundWifiNetworkHandle(
    private val connectivityManager: ConnectivityManager,
    private val network: Network,
    private val callback: ConnectivityManager.NetworkCallback
) : LanSocketNetworkHandle {
    private val released = AtomicBoolean(false)

    override val isWifiBound: Boolean = true

    override fun createTcpSocket(): Socket {
        return runCatching { network.socketFactory.createSocket() }.getOrElse { Socket() }
    }

    override fun bindUdpSocket(socket: DatagramSocket) {
        runCatching { network.bindSocket(socket) }
    }

    override fun release() {
        if (released.compareAndSet(false, true)) {
            runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        }
    }
}

/**
 * Production Android implementation using [ConnectivityManager.requestNetwork] with
 * [NetworkCapabilities.TRANSPORT_WIFI] and [WifiManager.MulticastLock] for LAN players.
 * Falls back cleanly to the default network whenever Wi-Fi is unavailable or times out.
 */
class AndroidLanTransportPlatform(context: Context) : LanTransportPlatform {
    private val appContext = context.applicationContext

    override suspend fun acquireWifiNetwork(timeoutMs: Long): LanSocketNetworkHandle {
        val cm = runCatching {
            appContext.getSystemService(ConnectivityManager::class.java)
        }.getOrNull() ?: return DefaultLanSocketNetworkHandle

        val request = runCatching {
            NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
        }.getOrNull() ?: return DefaultLanSocketNetworkHandle

        var registeredCallback: ConnectivityManager.NetworkCallback? = null
        val acquiredHandle = withTimeoutOrNull(timeoutMs.coerceAtLeast(100L)) {
            suspendCancellableCoroutine<LanSocketNetworkHandle?> { cont ->
                val settled = AtomicBoolean(false)
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        if (settled.compareAndSet(false, true)) {
                            val handle = BoundWifiNetworkHandle(cm, network, this)
                            if (cont.isActive) {
                                cont.resume(handle)
                            } else {
                                handle.release()
                            }
                        }
                    }

                    override fun onLost(network: Network) {
                        if (settled.compareAndSet(false, true)) {
                            runCatching { cm.unregisterNetworkCallback(this) }
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
                registeredCallback = callback
                cont.invokeOnCancellation {
                    if (settled.compareAndSet(false, true)) {
                        runCatching { cm.unregisterNetworkCallback(callback) }
                    }
                }
                try {
                    cm.requestNetwork(request, callback)
                } catch (_: Throwable) {
                    if (settled.compareAndSet(false, true)) {
                        runCatching { cm.unregisterNetworkCallback(callback) }
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }

        if (acquiredHandle != null) {
            return acquiredHandle
        }

        registeredCallback?.let { cb ->
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        return DefaultLanSocketNetworkHandle
    }

    override fun acquireMulticastLock(tag: String): AutoCloseable {
        val wifiManager = runCatching {
            appContext.getSystemService(WifiManager::class.java)
        }.getOrNull() ?: return AutoCloseable { }

        val lock = runCatching {
            wifiManager.createMulticastLock(tag).apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        val released = AtomicBoolean(false)
        return AutoCloseable {
            if (released.compareAndSet(false, true)) {
                runCatching {
                    if (lock?.isHeld == true) {
                        lock.release()
                    }
                }
            }
        }
    }
}
