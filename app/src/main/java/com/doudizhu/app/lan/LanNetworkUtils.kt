package com.doudizhu.app.lan

import android.content.Context
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

object LanNetworkUtils {

    /**
     * Returns candidate local IPv4 addresses sorted with hotspot AP and Wi-Fi interfaces first.
     */
    fun getLocalIpv4Addresses(): List<String> {
        val candidates = ArrayList<Pair<Int, String>>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val ifaceName = iface.name.lowercase()
                for (addr in iface.inetAddresses) {
                    if (addr !is Inet4Address || addr.isLoopbackAddress) continue
                    val ip = addr.hostAddress ?: continue
                    if (ip.startsWith("169.254.")) continue
                    val score = scoreInterface(ifaceName, ip)
                    candidates.add(score to ip)
                }
            }
        }
        val sorted = candidates.sortedByDescending { it.first }
        val nonCellular = sorted.filter { it.first > 0 }.map { it.second }.distinct()
        return if (nonCellular.isNotEmpty()) nonCellular else sorted.map { it.second }.distinct()
    }

    private fun scoreInterface(name: String, ip: String): Int {
        val isPrivate = ip.startsWith("192.168.") || ip.startsWith("10.") || is172Private(ip)
        val ifaceScore = when {
            name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 100
            name.startsWith("wlan") -> 80
            name.startsWith("eth") || name.startsWith("en") -> 60
            name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp") -> -20
            else -> 10
        }
        return if (isPrivate) ifaceScore + 15 else ifaceScore - 5
    }

    private fun is172Private(ip: String): Boolean {
        if (!ip.startsWith("172.")) return false
        val second = ip.split('.').getOrNull(1)?.toIntOrNull() ?: return false
        return second in 16..31
    }

    /**
     * Returns active interface broadcast addresses plus global 255.255.255.255 fallback.
     */
    fun getBroadcastAddresses(): List<InetAddress> {
        val result = LinkedHashSet<InetAddress>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            if (interfaces != null) {
                for (iface in interfaces) {
                    if (!iface.isUp || iface.isLoopback) continue
                    for (ifaceAddr in iface.interfaceAddresses) {
                        val bcast = ifaceAddr.broadcast
                        if (bcast is Inet4Address) {
                            result.add(bcast)
                        }
                    }
                }
            }
        }
        runCatching {
            result.add(InetAddress.getByName("255.255.255.255"))
        }
        return result.toList()
    }

    fun acquireMulticastLock(context: Context): WifiManager.MulticastLock? = runCatching {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return@runCatching null
        wifi.createMulticastLock("doudizhu_lan_discovery").apply {
            setReferenceCounted(false)
            acquire()
        }
    }.getOrNull()
}
