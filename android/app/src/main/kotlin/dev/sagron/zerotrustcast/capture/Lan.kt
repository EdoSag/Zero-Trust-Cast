package dev.sagron.zerotrustcast.capture

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** The phone's place on the home network. */
class Lan(
    /** The Wi-Fi (or cable) network, or null for the phone's own hotspot. */
    val network: Network?,
    /** The phone's own address on it. */
    val address: InetAddress,
) {
    companion object {
        private const val TAG = "ZtCast"

        /**
         * The phone's address on the home network (Wi-Fi, or a cable), never
         * the mobile network's or a VPN's.
         */
        fun find(context: Context): Lan? {
            try {
                val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                @Suppress("DEPRECATION")
                for (network in connectivity.allNetworks) {
                    val capabilities = connectivity.getNetworkCapabilities(network) ?: continue
                    if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                    if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                        !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    ) {
                        continue
                    }
                    val link = connectivity.getLinkProperties(network) ?: continue
                    for (linkAddress in link.linkAddresses) {
                        val a = linkAddress.address
                        if (a is Inet4Address && a.isSiteLocalAddress) return Lan(network, a)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "could not read the networks", e)
            }
            // The phone's own hotspot is not on that list.
            try {
                for (nic in NetworkInterface.getNetworkInterfaces()) {
                    if (!nic.isUp || nic.isLoopback) continue
                    val name = nic.name
                    if (!(name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("eth"))) continue
                    for (a in nic.inetAddresses) {
                        if (a is Inet4Address && a.isSiteLocalAddress) return Lan(null, a)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "could not read the interfaces", e)
            }
            return null
        }
    }
}
