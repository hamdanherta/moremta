package com.moremta.app.util

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {
    /**
     * Mengambil alamat IPv4 lokal jaringan Wi-Fi/LAN HP (memprioritaskan interface wlan/wifi).
     */
    fun getLocalIpv4Addresses(): List<String> {
        val preferred = mutableListOf<String>()
        val fallback = mutableListOf<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val name = iface.name.lowercase()
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("en")) {
                            preferred.add(ip)
                        } else {
                            fallback.add(ip)
                        }
                    }
                }
            }
        }
        return (preferred + fallback).distinct()
    }

    fun getPrimaryLocalIpv4(): String {
        return getLocalIpv4Addresses().firstOrNull() ?: "Tidak terhubung Wi-Fi"
    }

    /**
     * Mendeteksi alamat IPv4 Tailscale (rentang CGNAT 100.64.0.0/10, misal 100.x.y.z)
     * agar perangkat bisa diakses dari mana saja lewat internet (4G/5G/beda Wi-Fi).
     */
    fun getTailscaleIpv4(): String? {
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val b = addr.address
                        if (b.size == 4) {
                            val first = b[0].toInt() and 0xFF
                            val second = b[1].toInt() and 0xFF
                            if (first == 100 && second in 64..127) {
                                return addr.hostAddress
                            }
                        }
                    }
                }
            }
        }
        return null
    }
}
