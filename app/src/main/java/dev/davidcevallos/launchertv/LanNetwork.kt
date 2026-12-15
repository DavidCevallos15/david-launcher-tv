package dev.davidcevallos.launchertv

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Utilidades de red local (LAN) para el servidor embebido y la guía ADB.
 * Valida estrictamente que las conexiones provengan de subredes privadas (RFC 1918 / link-local).
 */
object LanNetwork {

    /**
     * Devuelve la dirección IPv4 privada activa del TV (Wi-Fi o Ethernet), o null si no hay red local.
     */
    fun findLocalIpv4(): String? {
        val candidates = ArrayList<Pair<Int, String>>()
        val ifaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return null
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            if (!runCatching { iface.isUp && !iface.isLoopback && !iface.isVirtual }.getOrDefault(false)) continue
            val name = iface.name.lowercase()
            val priority = when {
                name.startsWith("wlan") -> 1
                name.startsWith("eth") -> 2
                name.startsWith("en") -> 3
                else -> 10
            }
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress && isPrivateIpv4(addr)) {
                    addr.hostAddress?.let { candidates += priority to it }
                }
            }
        }
        return candidates.minByOrNull { it.first }?.second
    }

    /** Comprueba si [address] pertenece a la red local privada (RFC 1918, link-local o loopback). */
    fun isPrivateLan(address: InetAddress?): Boolean {
        if (address == null) return false
        if (address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress) return true
        return address is Inet4Address && isPrivateIpv4(address)
    }

    /** Verifica rangos RFC 1918: 10.0.0.0/8, 172.16.0.0/12 y 192.168.0.0/16. */
    fun isPrivateIpv4(address: Inet4Address): Boolean {
        val b = address.address
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        return b0 == 10 ||
            (b0 == 172 && b1 in 16..31) ||
            (b0 == 192 && b1 == 168) ||
            (b0 == 169 && b1 == 254)
    }
}
