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
                val priority = when {
                    name.startsWith("ap") || name.startsWith("swlan") -> 0 // Hotspot
                    name.startsWith("wlan") -> 1 // Wi-Fi
                    else -> 2
                }
                for (addr in intf.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        candidates.add(priority to host)
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Throwable) {
            null
        }
    }

    fun ipToRoomCode(ip: String): String {
        val parts = ip.split(".")
        if (parts.size != 4) return ip
        var packed = 0L
        for (p in parts) {
            val octet = p.toIntOrNull() ?: return ip
            if (octet !in 0..255) return ip
            packed = (packed shl 8) or octet.toLong()
        }
        return packed.toString(36).uppercase()
    }

    fun parseHostAndPort(rawInput: String): Pair<String, Int>? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        // Direct IPv4 or IPv4:port
        if (trimmed.contains('.')) {
            val parts = trimmed.split(":")
            val host = parts[0].trim()
            val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: GameConstants.SERVER_PORT
            val octets = host.split(".")
            if (octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 }) {
                return host to port
            }
            return null
        }

        // Base36 Room Code -> IPv4
        val cleanCode = trimmed.uppercase().replace(" ", "")
        val packed = cleanCode.toLongOrNull(36) ?: return null
        if (packed <= 0L || packed > 0xFFFFFFFFL) return null
        val b1 = (packed shr 24) and 0xFF
        val b2 = (packed shr 16) and 0xFF
        val b3 = (packed shr 8) and 0xFF
        val b4 = packed and 0xFF
        return "$b1.$b2.$b3.$b4" to GameConstants.SERVER_PORT
    }
}
