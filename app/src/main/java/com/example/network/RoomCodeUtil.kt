package com.example.network

import com.example.model.GameConstants
import java.net.Inet4Address
import java.net.NetworkInterface

object RoomCodeUtil {

    fun getLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<Pair<Int, String>>()

            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                val name = intf.name.lowercase()
                // Skip cellular data and VPN tunnels that cannot serve local LAN rooms
                if (name.startsWith("rmnet") ||
                    name.startsWith("ccmni") ||
                    name.startsWith("pdp") ||
                    name.startsWith("tun") ||
                    name.startsWith("ppp") ||
                    name.startsWith("dummy")
                ) {
                    continue
                }

                for (addr in intf.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val host = addr.hostAddress ?: continue
                        val priority = when {
                            name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 0
                            name.startsWith("wlan") || name.startsWith("wifi") -> 1
                            name.startsWith("eth") || name.startsWith("en") || name.startsWith("rndis") || name.startsWith("usb") -> 2
                            addr.isSiteLocalAddress -> 3
                            else -> 4
                        }
                        candidates.add(priority to host)
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Parses an explicit manual IPv4 (or IPv4:port) fallback address.
     */
    fun parseHostAndPort(rawInput: String): Pair<String, Int>? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || !trimmed.contains('.')) return null

        val parts = trimmed.split(":")
        if (parts.size > 2) return null
        val host = parts[0].trim()
        val port = if (parts.size == 2) {
            parts[1].trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        } else {
            GameConstants.SERVER_PORT
        }
        val octets = host.split(".")
        if (octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 }) {
            return host to port
        }
        return null
    }
}
