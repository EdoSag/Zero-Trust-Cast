package dev.sagron.zerotrustcast.tv

import android.content.Context
import dev.sagron.zerotrustcast.capture.Lan
import java.io.IOException
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket

/** The paired TV, as saved on this phone. */
data class SavedTv(val id: String, val name: String, val host: String, val pairing: LgTvLink.Pairing)

/**
 * The TV this phone is paired with: kept in the app's private storage on
 * this phone only (left out of backups), and used only to open ZT Cast's
 * page in the TV's browser.
 */
class TvAccess(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("tv", Context.MODE_PRIVATE)

    fun saved(): SavedTv? {
        val id = prefs.getString("id", null) ?: return null
        val key = prefs.getString("key", null) ?: return null
        return SavedTv(
            id,
            prefs.getString("name", null) ?: "LG TV",
            prefs.getString("host", null) ?: return null,
            LgTvLink.Pairing(key, prefs.getString("certificate", null) ?: return null),
        )
    }

    fun forget() {
        prefs.edit().clear().apply()
    }

    private fun save(tv: SavedTv) {
        prefs.edit()
            .putString("id", tv.id)
            .putString("name", tv.name)
            .putString("host", tv.host)
            .putString("key", tv.pairing.clientKey)
            .putString("certificate", tv.pairing.certificate)
            .apply()
    }

    /** LG TVs on the home network. Blocks for a few seconds. */
    @Throws(IOException::class)
    fun find(): List<FoundTv> {
        val lan = Lan.find(app) ?: throw IOException("no Wi-Fi")
        DatagramSocket(null).use { socket ->
            lan.network?.bindSocket(socket)
            socket.bind(InetSocketAddress(lan.address, 0))
            return LgDiscovery.search(socket)
        }
    }

    /**
     * Pairs with [tv]: the TV asks on screen whether to allow this phone
     * ([onPrompt] is called then). Blocks until it is answered.
     */
    @Throws(IOException::class)
    fun pair(tv: FoundTv, onPrompt: () -> Unit): SavedTv {
        val link = LgTvLink(tv.host, connector())
        try {
            val pairing = link.register(null, onPrompt = onPrompt)
            val saved = SavedTv(tv.id, tv.name, tv.host, pairing)
            save(saved)
            return saved
        } finally {
            link.close()
        }
    }

    /**
     * Opens [url] in the paired TV's browser. When the TV is not at its old
     * address, looks for it on the network once (home routers hand out new
     * addresses now and then).
     */
    @Throws(IOException::class)
    fun open(url: String): SavedTv {
        val tv = saved() ?: throw IOException("no TV paired")
        try {
            openAt(tv, tv.host, url)
            return tv
        } catch (e: TvChangedException) {
            throw e
        } catch (e: TvRefusedException) {
            throw e
        } catch (e: IOException) {
            val moved = find().firstOrNull { it.id == tv.id } ?: throw e
            if (moved.host == tv.host) throw e
            openAt(tv, moved.host, url)
            val updated = tv.copy(host = moved.host)
            save(updated)
            return updated
        }
    }

    private fun openAt(tv: SavedTv, host: String, url: String) {
        val link = LgTvLink(host, connector())
        try {
            val pairing = link.register(tv.pairing, promptTimeoutMs = 15_000)
            if (pairing.clientKey != tv.pairing.clientKey) save(tv.copy(host = host, pairing = pairing))
            link.openBrowser(url)
        } finally {
            link.close()
        }
    }

    /** Sockets that go over the Wi-Fi, never through a VPN or the mobile network. */
    private fun connector(): (String, Int) -> Socket {
        val lan = Lan.find(app) ?: throw IOException("no Wi-Fi")
        return { host, port ->
            val socket = Socket()
            try {
                lan.network?.bindSocket(socket)
                socket.connect(InetSocketAddress(host, port), 4000)
            } catch (e: IOException) {
                socket.close()
                throw e
            }
            socket
        }
    }
}
