package dev.sagron.zerotrustcast.tv

import dev.sagron.zerotrustcast.stream.WebSocketFrames
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedInputStream
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

class LgTvTest {
    private val tvAddress = InetAddress.getByName("192.168.1.30")

    @Test
    fun `an LG TV's answer to the search names it`() {
        val answer = "HTTP/1.1 200 OK\r\n" +
            "CACHE-CONTROL: max-age=1800\r\n" +
            "ST: urn:lge-com:service:webos-second-screen:1\r\n" +
            "USN: uuid:4d8c2e5a-1b2c-4d3e-8f90-123456789abc::urn:lge-com:service:webos-second-screen:1\r\n" +
            "SERVER: WebOS/4.1.0 UPnP/1.0\r\n" +
            "DLNADeviceName.lge.com: %5BLG%5D%20webOS%20TV%20OLED55C1\r\n\r\n"
        val tv = LgDiscovery.parse(answer, tvAddress)!!
        assertEquals("4d8c2e5a-1b2c-4d3e-8f90-123456789abc", tv.id)
        assertEquals("[LG] webOS TV OLED55C1", tv.name)
        assertEquals("192.168.1.30", tv.host)
    }

    @Test
    fun `other answers on the network are not TVs`() {
        val router = "HTTP/1.1 200 OK\r\nST: upnp:rootdevice\r\nUSN: uuid:abc::upnp:rootdevice\r\n\r\n"
        assertNull(LgDiscovery.parse(router, tvAddress))
        assertNull(LgDiscovery.parse("NOTIFY * HTTP/1.1\r\n\r\n", tvAddress))
    }

    @Test
    fun `the app asks the TV only to launch`() {
        val manifest = JSONObject(LgTvLink.REGISTER).getJSONObject("payload").getJSONObject("manifest")
        assertEquals("[\"LAUNCH\"]", manifest.getJSONArray("permissions").toString())
        assertEquals("PROMPT", JSONObject(LgTvLink.REGISTER).getJSONObject("payload").getString("pairingType"))
    }

    // A TV that only offers port 3000 (no TLS), as older TVs do.
    private val fakeTv = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
    private val seen = ArrayList<JSONObject>()

    @After
    fun close() = fakeTv.close()

    private fun runTv(script: (JSONObject, (String) -> Unit) -> Unit) {
        thread(isDaemon = true) {
            try {
                fakeTv.accept().use { socket ->
                    val input = BufferedInputStream(socket.getInputStream())
                    val out = socket.getOutputStream()
                    var key = ""
                    while (true) {
                        val line = readLine(input)
                        if (line.isEmpty()) break
                        if (line.lowercase().startsWith("sec-websocket-key:")) key = line.substringAfter(':').trim()
                    }
                    out.write(
                        ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                            "Sec-WebSocket-Accept: ${WebSocketFrames.acceptKey(key)}\r\n\r\n").toByteArray(),
                    )
                    val reply = { text: String -> out.write(WebSocketFrames.text(text)); out.flush() }
                    while (true) {
                        val frame = WebSocketFrames.read(input) ?: break
                        val message = JSONObject(String(frame.payload))
                        synchronized(seen) { seen.add(message) }
                        script(message, reply)
                    }
                }
            } catch (_: IOException) {
            }
        }
    }

    private fun readLine(input: BufferedInputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private val connect: (String, Int) -> Socket = { _, port ->
        if (port == 3001) throw ConnectException("refused")
        Socket("127.0.0.1", fakeTv.localPort)
    }

    @Test
    fun `pairs once on the TV's prompt, then opens the page`() {
        runTv { message, reply ->
            when (message.getString("type")) {
                "register" -> {
                    reply("""{"type":"response","id":"register_0","payload":{"pairingType":"PROMPT","returnValue":true}}""")
                    reply("""{"type":"registered","id":"register_0","payload":{"client-key":"key-123"}}""")
                }
                "request" -> reply("""{"type":"response","id":"${message.getString("id")}","payload":{"returnValue":true}}""")
            }
        }
        val link = LgTvLink("192.168.1.30", connect)
        var prompted = false
        val pairing = link.register(null) { prompted = true }
        assertTrue(prompted)
        assertEquals(LgTvLink.Pairing("key-123", LgTvLink.PLAIN), pairing)
        link.openBrowser("http://192.168.1.20:8080/")
        link.close()
        val open = synchronized(seen) { seen.last() }
        assertEquals("ssap://system.launcher/open", open.getString("uri"))
        assertEquals("http://192.168.1.20:8080/", open.getJSONObject("payload").getString("target"))
    }

    @Test
    fun `a TV that says no is a refusal`() {
        runTv { _, reply -> reply("""{"type":"error","id":"register_0","error":"403 User denied access"}""") }
        val link = LgTvLink("192.168.1.30", connect)
        try {
            link.register(LgTvLink.Pairing("old", LgTvLink.PLAIN))
            fail("the TV said no")
        } catch (e: TvRefusedException) {
            assertTrue(e.message!!.contains("denied"))
        }
        // The saved key went along.
        assertEquals("old", synchronized(seen) { seen.first() }.getJSONObject("payload").getString("client-key"))
    }

    @Test
    fun `a TV paired over TLS is never reached without it`() {
        val link = LgTvLink("192.168.1.30", connect)
        try {
            link.register(LgTvLink.Pairing("key", "sha256:abcd"))
            fail("fell back to plain text")
        } catch (e: ConnectException) {
        }
    }
}
