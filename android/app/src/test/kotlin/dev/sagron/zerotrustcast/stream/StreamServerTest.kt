package dev.sagron.zerotrustcast.stream

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class StreamServerTest {
    private val loopback = InetAddress.getByName("127.0.0.1")
    private val keyframeRequests = AtomicInteger()
    private val reports = ArrayList<String>()
    private val joined = CountDownLatch(1)
    private val server = StreamServer(
        loopback,
        18080..18089,
        { "<html>viewer</html>".toByteArray() },
        object : StreamServer.Listener {
            override fun onViewers(count: Int) {
                if (count > 0) joined.countDown()
            }

            override fun onKeyframeNeeded() {
                keyframeRequests.incrementAndGet()
            }

            override fun onViewerReport(json: String) {
                synchronized(reports) { reports.add(json) }
            }
        },
    ).also { it.start() }

    private val self get() = "127.0.0.1:${server.port}"

    @After
    fun stop() = server.stop()

    private fun request(lines: String): Pair<Socket, DataInputStream> {
        val socket = Socket(loopback, server.port)
        socket.soTimeout = 5000
        socket.getOutputStream().write(lines.toByteArray())
        return socket to DataInputStream(socket.getInputStream())
    }

    private fun head(input: InputStream): String {
        val out = StringBuilder()
        while (!out.endsWith("\r\n\r\n")) out.append(input.read().toChar())
        return out.toString()
    }

    @Test
    fun `serves the viewer page to its own address only`() {
        val (ok, okIn) = request("GET / HTTP/1.1\r\nHost: $self\r\n\r\n")
        val page = String(okIn.readBytes())
        assertTrue(page, page.startsWith("HTTP/1.1 200"))
        assertTrue(page.endsWith("<html>viewer</html>"))
        ok.close()

        // A page from another site, reaching for the phone from a browser
        // on the same Wi-Fi, names its own host.
        val (other, otherIn) = request("GET / HTTP/1.1\r\nHost: evil.example\r\n\r\n")
        assertTrue(String(otherIn.readBytes()).startsWith("HTTP/1.1 403"))
        other.close()
    }

    @Test
    fun `turns away a stream request from another site`() {
        val (socket, input) = request(
            "GET /stream HTTP/1.1\r\nHost: $self\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Origin: http://evil.example\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n" +
                "Sec-WebSocket-Version: 13\r\n\r\n",
        )
        assertTrue(head(input).startsWith("HTTP/1.1 400"))
        socket.close()
    }

    @Test
    fun `a viewer gets the stream from its next full picture`() {
        val (socket, input) = request(
            "GET /stream HTTP/1.1\r\nHost: $self\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Origin: http://$self\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n" +
                "Sec-WebSocket-Version: 13\r\n\r\n",
        )
        val head = head(input)
        assertTrue(head, head.startsWith("HTTP/1.1 101"))
        assertTrue(head.contains("Sec-WebSocket-Accept: s3pPLMBiTxaQ9kYGzzhZRbK+xOo="))
        assertTrue(joined.await(5, TimeUnit.SECONDS))

        server.setConfig("{\"mime\":\"video/mp4\"}", byteArrayOf(1, 2, 3), byteArrayOf(7))
        // Sound before the first full picture is skipped: sound follows the picture.
        server.sendSound(byteArrayOf(8))
        // Not a full picture: the viewer skips it and asks for one.
        val before = keyframeRequests.get()
        server.sendFrame(byteArrayOf(9), keyframe = false)
        assertTrue(keyframeRequests.get() > before)
        server.sendFrame(byteArrayOf(4, 5), keyframe = true)
        server.sendSound(byteArrayOf(10))
        server.sendFrame(byteArrayOf(6), keyframe = false)

        val config = WebSocketFrames.read(input)!!
        assertEquals(WebSocketFrames.TEXT, config.opcode)
        assertEquals("{\"mime\":\"video/mp4\"}", String(config.payload))
        // Each binary message says what it carries in its first byte.
        assertArrayEquals(byteArrayOf(0x00, 1, 2, 3), WebSocketFrames.read(input)!!.payload)
        assertArrayEquals(byteArrayOf(0x10, 7), WebSocketFrames.read(input)!!.payload)
        assertArrayEquals(byteArrayOf(0x01, 4, 5), WebSocketFrames.read(input)!!.payload)
        assertArrayEquals(byteArrayOf(0x11, 10), WebSocketFrames.read(input)!!.payload)
        assertArrayEquals(byteArrayOf(0x01, 6), WebSocketFrames.read(input)!!.payload)

        // The page's clock check is answered; anything else is a report.
        val out = socket.getOutputStream()
        out.write(masked("{\"ping\":1234}"))
        out.write(masked("{\"delay\":120}"))
        val pong = String(WebSocketFrames.read(input)!!.payload)
        assertTrue(pong, pong.startsWith("{\"pong\":1234,\"now\":"))
        val deadline = System.currentTimeMillis() + 5000
        while (synchronized(reports) { reports.isEmpty() } && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(listOf("{\"delay\":120}"), synchronized(reports) { reports.toList() })
        socket.close()
    }

    /** A text message as a browser sends it: masked. */
    private fun masked(text: String): ByteArray {
        val payload = text.toByteArray()
        val mask = byteArrayOf(0x11, 0x22, 0x33, 0x44)
        val out = ByteArray(6 + payload.size)
        out[0] = 0x81.toByte()
        out[1] = (0x80 or payload.size).toByte()
        System.arraycopy(mask, 0, out, 2, 4)
        for (i in payload.indices) out[6 + i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
        return out
    }

    @Test
    fun `message headers grow with the message`() {
        assertEquals(2 + 125, WebSocketFrames.binary(ByteArray(125)).size)
        assertEquals(4 + 126, WebSocketFrames.binary(ByteArray(126)).size)
        assertEquals(10 + 70000, WebSocketFrames.binary(ByteArray(70000)).size)
        val small = WebSocketFrames.read(ByteArrayInputStream(WebSocketFrames.binary(ByteArray(126) { 7 })))!!
        assertArrayEquals(ByteArray(126) { 7 }, small.payload)
        // A browser's messages to the phone are small; a large one is refused.
        val large = runCatching { WebSocketFrames.read(ByteArrayInputStream(WebSocketFrames.binary(ByteArray(70000)))) }
        assertTrue(large.exceptionOrNull() is java.io.IOException)
        // A tagged message carries its tag before the payload.
        val tagged = WebSocketFrames.read(ByteArrayInputStream(WebSocketFrames.binary(0x11, ByteArray(200) { 3 })))!!
        assertEquals(201, tagged.payload.size)
        assertEquals(0x11, tagged.payload[0].toInt())
    }

    @Test
    fun `a client's messages are masked and read back whole`() {
        val payload = ByteArray(300) { it.toByte() }
        val frame = WebSocketFrames.clientFrame(WebSocketFrames.TEXT, payload, byteArrayOf(1, 2, 3, 4))
        assertEquals(0x80 or 126, frame[1].toInt() and 0xFF)
        val read = WebSocketFrames.read(ByteArrayInputStream(frame))!!
        assertArrayEquals(payload, read.payload)
    }
}
