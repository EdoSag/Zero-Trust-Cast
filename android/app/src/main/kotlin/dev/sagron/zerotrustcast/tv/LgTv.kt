package dev.sagron.zerotrustcast.tv

import dev.sagron.zerotrustcast.stream.WebSocketFrames
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/** An LG TV found on the home network. [id] stays the same when its address changes. */
data class FoundTv(val id: String, val name: String, val host: String)

/**
 * Finds LG TVs (webOS) on the home network: they answer an SSDP search for
 * their "second screen" service, which is how LG's own phone app finds them.
 * Nothing leaves the home network.
 */
object LgDiscovery {
    const val SERVICE = "urn:lge-com:service:webos-second-screen:1"
    private val SSDP = InetSocketAddress("239.255.255.250", 1900)

    /** Searches for [timeoutMs]; [socket] is bound to the phone's Wi-Fi. */
    fun search(socket: DatagramSocket, timeoutMs: Int = 3000): List<FoundTv> {
        val request = ("M-SEARCH * HTTP/1.1\r\n" +
            "HOST: 239.255.255.250:1900\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: 2\r\n" +
            "ST: $SERVICE\r\n\r\n").toByteArray(Charsets.US_ASCII)
        val found = LinkedHashMap<String, FoundTv>()
        val end = System.currentTimeMillis() + timeoutMs
        var nextSend = 0L
        var sent = 0
        val buffer = ByteArray(2048)
        while (true) {
            val now = System.currentTimeMillis()
            if (now >= end) break
            if (sent < 3 && now >= nextSend) {
                socket.send(DatagramPacket(request, request.size, SSDP))
                sent++
                nextSend = now + 700
            }
            socket.soTimeout = (minOf(end, if (sent < 3) nextSend else end) - now).toInt().coerceAtLeast(1)
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                socket.receive(packet)
            } catch (_: SocketTimeoutException) {
                continue
            }
            val text = String(packet.data, 0, packet.length, Charsets.ISO_8859_1)
            parse(text, packet.address)?.let { found.putIfAbsent(it.id, it) }
        }
        return found.values.toList()
    }

    /** One SSDP answer, if it is from an LG TV's second-screen service. */
    fun parse(response: String, from: InetAddress): FoundTv? {
        val lines = response.split("\r\n", "\n")
        if (lines.isEmpty() || !lines[0].startsWith("HTTP/1.1 200")) return null
        val headers = HashMap<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        if (headers["st"] != SERVICE) return null
        val usn = headers["usn"] ?: return null
        val id = usn.removePrefix("uuid:").substringBefore("::").take(80)
        if (id.isEmpty()) return null
        val host = from.hostAddress ?: return null
        val name = headers["dlnadevicename.lge.com"]
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?.filter { !it.isISOControl() }
            ?.take(60)
            ?.takeIf { it.isNotBlank() }
            ?: "LG TV"
        return FoundTv(id, name, host)
    }
}

/** The TV turned the request down, or answered with an error. */
class TvRefusedException(message: String) : IOException(message)

/** The TV at this address is not the one paired before. */
class TvChangedException : IOException("the TV's certificate changed")

/**
 * Talks to an LG TV the way LG's own phone app does (its "SSAP" WebSocket),
 * to open ZT Cast's page in the TV's browser. The first time, the TV asks
 * on screen whether to allow the phone, and hands back a key for next time.
 * The app asks only to launch: it cannot read or change anything else.
 *
 * Newer TVs talk over TLS on port 3001 with a certificate of their own;
 * the first pairing remembers it ([Pairing.certificate]) and a later TV
 * with another certificate is refused. Older TVs only offer port 3000,
 * without TLS.
 *
 * [connect] opens a plain socket to a host and port (on Android, bound to
 * the Wi-Fi, so the connection never goes through a VPN).
 */
class LgTvLink(
    private val host: String,
    private val connect: (host: String, port: Int) -> Socket,
) {
    /** What to keep after pairing: the TV's key and how to reach it. */
    data class Pairing(val clientKey: String, val certificate: String)

    private var socket: Socket? = null
    private lateinit var input: InputStream
    private lateinit var output: OutputStream
    private var nextId = 1
    private val random = SecureRandom()

    /** The certificate the TV showed, as "sha256:…", or [PLAIN] on port 3000. */
    var certificate: String = PLAIN
        private set

    /**
     * Connects and registers. With [known], the TV takes the saved key at
     * once; without, it asks on screen ([onPrompt] is called when it does)
     * and this waits up to [promptTimeoutMs] for an answer.
     */
    @Throws(IOException::class)
    fun register(known: Pairing?, promptTimeoutMs: Int = 60_000, onPrompt: () -> Unit = {}): Pairing {
        open(known?.certificate)
        val message = JSONObject(REGISTER)
        message.put("id", "register_0")
        known?.let { message.getJSONObject("payload").put("client-key", it.clientKey) }
        send(message)
        val deadline = System.currentTimeMillis() + promptTimeoutMs
        while (true) {
            val reply = receive(deadline)
            if (reply.optString("id") != "register_0") continue
            when (reply.optString("type")) {
                "response" -> if (reply.optJSONObject("payload")?.optString("pairingType") == "PROMPT") onPrompt()
                "registered" -> {
                    val key = reply.optJSONObject("payload")?.optString("client-key").orEmpty()
                    if (key.isEmpty() || key.length > 200) throw IOException("the TV sent no key")
                    return Pairing(key, certificate)
                }
                "error" -> throw TvRefusedException(reply.optString("error").take(200))
            }
        }
    }

    /** Opens [url] in the TV's web browser. Call after [register]. */
    @Throws(IOException::class)
    fun openBrowser(url: String) {
        val id = "open_${nextId++}"
        send(
            JSONObject()
                .put("id", id)
                .put("type", "request")
                .put("uri", "ssap://system.launcher/open")
                .put("payload", JSONObject().put("target", url)),
        )
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            val reply = receive(deadline)
            if (reply.optString("id") != id) continue
            if (reply.optString("type") == "error") throw TvRefusedException(reply.optString("error").take(200))
            val payload = reply.optJSONObject("payload")
            if (payload != null && payload.has("returnValue") && !payload.optBoolean("returnValue")) {
                throw TvRefusedException(payload.optString("errorText").take(200))
            }
            return
        }
    }

    fun close() {
        try {
            socket?.close()
        } catch (_: IOException) {
        }
        socket = null
    }

    private fun open(pinned: String?) {
        seen = null
        // A TV paired over TLS is only ever reached over TLS again, with the
        // same certificate: never quietly over plain text.
        val raw = try {
            connect(host, 3001)
        } catch (e: IOException) {
            if (pinned != null && pinned != PLAIN) throw e
            null
        }
        val opened: Socket
        if (raw != null) {
            opened = tls(raw, pinned)
            certificate = seen ?: throw IOException("the TV showed no certificate")
        } else {
            opened = connect(host, 3000)
            certificate = PLAIN
        }
        opened.soTimeout = 15_000
        socket = opened
        input = BufferedInputStream(opened.getInputStream())
        output = opened.getOutputStream()
        handshake(if (raw != null) 3001 else 3000)
    }

    private var seen: String? = null

    private fun tls(raw: Socket, pinned: String?): Socket {
        // The TV's certificate is its own, signed by nobody a phone knows. It
        // is accepted the first time and must match from then on.
        val trust = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
                throw java.security.cert.CertificateException("not a server")

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull() ?: throw java.security.cert.CertificateException("no certificate")
                val print = fingerprint(leaf.encoded)
                if (pinned != null && pinned != print) throw java.security.cert.CertificateException("changed")
                seen = print
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val context = SSLContext.getInstance("TLS")
        context.init(null, arrayOf(trust), random)
        val ssl = context.socketFactory.createSocket(raw, host, 3001, true) as SSLSocket
        try {
            ssl.soTimeout = 10_000
            ssl.startHandshake()
        } catch (e: IOException) {
            ssl.close()
            if (pinned != null && seen == null && e.cause is java.security.cert.CertificateException) {
                throw TvChangedException()
            }
            throw e
        }
        return ssl
    }

    private fun handshake(port: Int) {
        val keyBytes = ByteArray(16).also { random.nextBytes(it) }
        val key = Base64.getEncoder().encodeToString(keyBytes)
        output.write(
            ("GET / HTTP/1.1\r\n" +
                "Host: $host:$port\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $key\r\n" +
                "Sec-WebSocket-Version: 13\r\n\r\n").toByteArray(Charsets.US_ASCII),
        )
        output.flush()
        val status = readLine() ?: throw IOException("the TV closed the connection")
        if (!status.startsWith("HTTP/1.1 101")) throw IOException("the TV answered ${status.take(40)}")
        var accept: String? = null
        while (true) {
            val line = readLine() ?: throw IOException("the TV closed the connection")
            if (line.isEmpty()) break
            if (line.lowercase().startsWith("sec-websocket-accept:")) accept = line.substringAfter(':').trim()
        }
        if (accept != WebSocketFrames.acceptKey(key)) throw IOException("not a WebSocket answer")
    }

    private fun send(message: JSONObject) {
        val mask = ByteArray(4).also { random.nextBytes(it) }
        output.write(WebSocketFrames.clientFrame(WebSocketFrames.TEXT, message.toString().toByteArray(Charsets.UTF_8), mask))
        output.flush()
    }

    private fun receive(deadline: Long): JSONObject {
        val s = socket ?: throw IOException("not connected")
        while (true) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) throw SocketTimeoutException("the TV did not answer")
            s.soTimeout = left.toInt().coerceAtLeast(1)
            val frame = WebSocketFrames.read(input, MAX_MESSAGE) ?: throw IOException("the TV closed the connection")
            when (frame.opcode) {
                WebSocketFrames.TEXT -> {
                    val text = String(frame.payload, Charsets.UTF_8)
                    return try {
                        JSONObject(text)
                    } catch (_: Exception) {
                        continue
                    }
                }
                WebSocketFrames.PING -> {
                    val mask = ByteArray(4).also { random.nextBytes(it) }
                    output.write(WebSocketFrames.clientFrame(WebSocketFrames.PONG, frame.payload, mask))
                    output.flush()
                }
                WebSocketFrames.CLOSE -> throw IOException("the TV closed the connection")
            }
        }
    }

    private fun readLine(): String? {
        val line = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b < 0) return null
            if (b == '\n'.code) break
            if (b != '\r'.code) line.write(b)
            if (line.size() > 4096) return null
        }
        return line.toString("ISO-8859-1")
    }

    companion object {
        const val PLAIN = "plain"
        private const val MAX_MESSAGE = 1024 * 1024

        fun fingerprint(der: ByteArray): String =
            "sha256:" + MessageDigest.getInstance("SHA-256").digest(der).joinToString("") { "%02x".format(it) }

        /**
         * LG's register message. The "signed" part and its signature are the
         * ones LG's own test app carries, which every open-source LG remote
         * uses; only "permissions" says what this app asks for: launching.
         */
        val REGISTER: String = JSONObject()
            .put("type", "register")
            .put(
                "payload",
                JSONObject()
                    .put("forcePairing", false)
                    .put("pairingType", "PROMPT")
                    .put(
                        "manifest",
                        JSONObject()
                            .put("manifestVersion", 1)
                            .put("appVersion", "1.1")
                            .put("permissions", JSONArray().put("LAUNCH"))
                            .put(
                                "signed",
                                JSONObject()
                                    .put("created", "20140509")
                                    .put("appId", "com.lge.test")
                                    .put("vendorId", "com.lge")
                                    .put(
                                        "localizedAppNames",
                                        JSONObject()
                                            .put("", "LG Remote App")
                                            .put("ko-KR", "리모컨 앱")
                                            .put("zxx-XX", "ЛГ Rэмotэ AПП"),
                                    )
                                    .put("localizedVendorNames", JSONObject().put("", "LG Electronics"))
                                    .put(
                                        "permissions",
                                        JSONArray(
                                            listOf(
                                                "TEST_SECURE", "CONTROL_INPUT_TEXT", "CONTROL_MOUSE_AND_KEYBOARD",
                                                "READ_INSTALLED_APPS", "READ_LGE_SDX", "READ_NOTIFICATIONS", "SEARCH",
                                                "WRITE_SETTINGS", "WRITE_NOTIFICATION_ALERT", "CONTROL_POWER",
                                                "READ_CURRENT_CHANNEL", "READ_RUNNING_APPS", "READ_UPDATE_INFO",
                                                "UPDATE_FROM_REMOTE_APP", "READ_LGE_TV_INPUT_EVENTS", "READ_TV_CURRENT_TIME",
                                            ),
                                        ),
                                    )
                                    .put("serial", "2f930e2d2cfe083771f68e4fe7bb07"),
                            )
                            .put(
                                "signatures",
                                JSONArray().put(
                                    JSONObject()
                                        .put("signatureVersion", 1)
                                        .put("signature", SIGNATURE),
                                ),
                            ),
                    ),
            )
            .toString()

        private const val SIGNATURE =
            "eyJhbGdvcml0aG0iOiJSU0EtU0hBMjU2Iiwia2V5SWQiOiJ0ZXN0LXNpZ25pbmctY2VydCIsInNpZ25hdHVyZVZlcnNpb24iOjF9." +
                "hrVRgjCwXVvE2OOSpDZ58hR+59aFNwYDyjQgKk3auukd7pcegmE2CzPCa0bJ0ZsRAcKkCTJrWo5iDzNhMBWRyaMOv5zWSrthlf7G1" +
                "28qvIlpMT0YNY+n/FaOHE73uLrS/g7swl3/qH/BGFG2Hu4RlL48eb3lLKqTt2xKHdCs6Cd4RMfJPYnzgvI4BNrFUKsjkcu+WD4OO2" +
                "A27Pq1n50cMchmcaXadJhGrOqH5YmHdOCj5NSHzJYrsW0HPlpuAx/ECMeIZYDh6RMqaFM2DXzdKX9NmmyqzJ3o/0lkk/N97gfVRL" +
                "W5hA29yeAwaCViZNCP8iC9aO0q9fQojoa7NQnAtw=="
    }
}
