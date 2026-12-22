package dev.sagron.zerotrustcast.stream

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * The small web server on the phone that the TV's browser talks to. It
 * listens on one address of the phone only (its Wi-Fi address), hands out
 * the viewer page, and sends the video down a WebSocket to each viewer.
 *
 * Nothing here leaves the local network: the server never connects out.
 *
 * Every binary message starts with one byte that says what follows:
 * [VIDEO_INIT], [VIDEO_PIECE], [SOUND_INIT] or [SOUND_PIECE].
 */
class StreamServer(
    private val bindAddress: InetAddress,
    private val ports: IntRange,
    private val page: () -> ByteArray,
    private val listener: Listener,
) {
    interface Listener {
        /** The number of viewers changed. */
        fun onViewers(count: Int)

        /** A viewer can only start at a full picture: ask the encoder for one. */
        fun onKeyframeNeeded()

        /** What a viewer's page reports about itself (JSON text). */
        fun onViewerReport(json: String)
    }

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val viewers = CopyOnWriteArrayList<Viewer>()

    private val configLock = Any()
    private var configJson: String? = null
    private var initSegments: List<ByteArray> = emptyList()

    /** The port in use once [start] has returned. */
    var port: Int = 0
        private set

    val viewerCount: Int get() = viewers.size

    @Throws(IOException::class)
    fun start() {
        var last: IOException? = null
        for (p in ports) {
            try {
                val socket = ServerSocket()
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(bindAddress, p), 8)
                serverSocket = socket
                port = p
                break
            } catch (e: IOException) {
                last = e
            }
        }
        val socket = serverSocket ?: throw last ?: IOException("no free port")
        running.set(true)
        thread(name = "zt-cast-accept", isDaemon = true) {
            while (running.get()) {
                val client = try {
                    socket.accept()
                } catch (e: IOException) {
                    break
                }
                thread(name = "zt-cast-client", isDaemon = true) { serve(client) }
            }
        }
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: IOException) {
        }
        serverSocket = null
        for (v in viewers) v.close()
        viewers.clear()
    }

    /**
     * A new stream starts (at the beginning, and when the picture's size
     * changes): its description and its headers (the picture's, and the
     * sound's when there is sound) go to every viewer, and each waits for
     * the next full picture.
     */
    fun setConfig(json: String, videoInit: ByteArray, soundInit: ByteArray? = null) {
        synchronized(configLock) {
            configJson = json
            initSegments = listOfNotNull(
                WebSocketFrames.binary(VIDEO_INIT, videoInit),
                soundInit?.let { WebSocketFrames.binary(SOUND_INIT, it) },
            )
            for (v in viewers) v.restart(json, initSegments)
        }
    }

    /** One picture, to every viewer that can take it. */
    fun sendFrame(fragment: ByteArray, keyframe: Boolean) {
        val message = WebSocketFrames.binary(VIDEO_PIECE, fragment)
        var needKeyframe = false
        for (v in viewers) {
            if (!v.offer(message, keyframe)) needKeyframe = true
        }
        if (needKeyframe) listener.onKeyframeNeeded()
    }

    /**
     * One piece of sound. A viewer that waits for a full picture skips it:
     * its sound starts with the picture.
     */
    fun sendSound(fragment: ByteArray) {
        val message = WebSocketFrames.binary(SOUND_PIECE, fragment)
        var needKeyframe = false
        for (v in viewers) {
            if (!v.offerSound(message)) needKeyframe = true
        }
        if (needKeyframe) listener.onKeyframeNeeded()
    }

    private fun serve(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 15_000
            val input = BufferedInputStream(socket.getInputStream())
            val request = readRequest(input) ?: return socket.close()
            val output = socket.getOutputStream()
            val path = request.path.substringBefore('?')
            // Only a browser that was pointed at this phone's own address is
            // served. A web page from somewhere else that tries to reach the
            // stream from a browser on the same Wi-Fi names another site in
            // these two lines, and is turned away.
            val self = "${bindAddress.hostAddress}:$port"
            when {
                request.method != "GET" ->
                    respond(output, 405, "text/plain", "Method not allowed".toByteArray())

                request.header("host") != self ->
                    respond(output, 403, "text/plain", "Forbidden".toByteArray())

                path == "/stream" && request.header("upgrade").equals("websocket", ignoreCase = true) -> {
                    val key = request.header("sec-websocket-key")
                    if (key == null || request.header("origin") != "http://$self") {
                        respond(output, 400, "text/plain", "Bad request".toByteArray())
                    } else {
                        output.write(
                            ("HTTP/1.1 101 Switching Protocols\r\n" +
                                "Upgrade: websocket\r\n" +
                                "Connection: Upgrade\r\n" +
                                "Sec-WebSocket-Accept: ${WebSocketFrames.acceptKey(key)}\r\n\r\n")
                                .toByteArray(Charsets.US_ASCII),
                        )
                        output.flush()
                        socket.soTimeout = 0
                        runViewer(socket, input, output)
                        return
                    }
                }

                path == "/" || path == "/index.html" ->
                    respond(output, 200, "text/html; charset=utf-8", page())

                else -> respond(output, 404, "text/plain", "Not found".toByteArray())
            }
            socket.close()
        } catch (_: IOException) {
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    private fun runViewer(socket: Socket, input: InputStream, output: OutputStream) {
        val viewer = Viewer(socket, output)
        synchronized(configLock) {
            viewers.add(viewer)
            val json = configJson
            if (json != null) viewer.restart(json, initSegments)
        }
        listener.onViewers(viewers.size)
        listener.onKeyframeNeeded()
        viewer.startWriter()
        try {
            while (running.get()) {
                val frame = WebSocketFrames.read(input) ?: break
                when (frame.opcode) {
                    WebSocketFrames.TEXT -> {
                        val text = String(frame.payload, Charsets.UTF_8)
                        if (text.startsWith("{\"ping\":")) {
                            // The page measures the gap between its clock and
                            // the phone's, to work out the delay it shows.
                            val sent = text.substring(8).trimEnd('}')
                            if (sent.all { it.isDigit() || it == '.' } && sent.length <= 24) {
                                viewer.sendControl(
                                    WebSocketFrames.text("{\"pong\":$sent,\"now\":${System.currentTimeMillis()}}"),
                                )
                            }
                        } else {
                            listener.onViewerReport(text)
                        }
                    }
                    WebSocketFrames.PING -> viewer.sendControl(WebSocketFrames.frame(WebSocketFrames.PONG, frame.payload))
                    WebSocketFrames.CLOSE -> break
                }
            }
        } catch (_: IOException) {
        } finally {
            viewer.close()
            viewers.remove(viewer)
            listener.onViewers(viewers.size)
        }
    }

    private fun respond(output: OutputStream, status: Int, type: String, body: ByteArray) {
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            else -> "Method Not Allowed"
        }
        output.write(
            ("HTTP/1.1 $status $reason\r\n" +
                "Content-Type: $type\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "X-Content-Type-Options: nosniff\r\n" +
                "Referrer-Policy: no-referrer\r\n" +
                "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII),
        )
        output.write(body)
        output.flush()
    }

    private class Request(val method: String, val path: String, private val headers: Map<String, String>) {
        fun header(name: String): String? = headers[name]
    }

    private fun readRequest(input: InputStream): Request? {
        val first = readLine(input) ?: return null
        val parts = first.split(' ')
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: return null
            if (line.isEmpty()) break
            if (headers.size > 64) return null
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        return Request(parts[0], parts[1], headers)
    }

    private fun readLine(input: InputStream): String? {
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

    /**
     * One TV. Pictures wait in a short line for its connection; when the
     * line grows too long (a slow Wi-Fi moment) it is dropped and the viewer
     * starts again at the next full picture, so it never falls behind.
     */
    private class Viewer(private val socket: Socket, private val output: OutputStream) {
        private val lock = Object()
        private val queue = ArrayDeque<ByteArray>()
        private var queuedBytes = 0
        private var waitingForKeyframe = true
        private var closed = false

        fun startWriter() {
            thread(name = "zt-cast-send", isDaemon = true) {
                try {
                    while (true) {
                        val next: ByteArray
                        synchronized(lock) {
                            while (queue.isEmpty() && !closed) lock.wait()
                            if (closed) return@thread
                            next = queue.poll()!!
                            queuedBytes -= next.size
                        }
                        output.write(next)
                        output.flush()
                    }
                } catch (_: IOException) {
                } catch (_: InterruptedException) {
                } finally {
                    close()
                }
            }
        }

        fun restart(json: String, inits: List<ByteArray>) {
            synchronized(lock) {
                queue.clear()
                queuedBytes = 0
                waitingForKeyframe = true
                add(WebSocketFrames.text(json))
                for (init in inits) add(init)
            }
        }

        /** False when this viewer needs a full picture to go on. */
        fun offer(message: ByteArray, keyframe: Boolean): Boolean {
            synchronized(lock) {
                if (closed) return true
                if (waitingForKeyframe && !keyframe) return false
                if (tooFarBehind()) {
                    skipAhead()
                    if (!keyframe) {
                        waitingForKeyframe = true
                        return false
                    }
                }
                waitingForKeyframe = false
                add(message)
                return true
            }
        }

        /** Sound follows the picture: none until a full picture has gone. */
        fun offerSound(message: ByteArray): Boolean {
            synchronized(lock) {
                if (closed || waitingForKeyframe) return true
                if (tooFarBehind()) {
                    skipAhead()
                    waitingForKeyframe = true
                    return false
                }
                add(message)
                return true
            }
        }

        private fun tooFarBehind() = queuedBytes > MAX_QUEUED_BYTES || queue.size > MAX_QUEUED_MESSAGES

        /** Drops the pictures and sound waiting, keeping any stream header. */
        private fun skipAhead() {
            val kept = queue.filter { isHeader(it) }
            queue.clear()
            queuedBytes = 0
            for (k in kept) add(k)
        }

        /** A text message (the stream's description) or a header. */
        private fun isHeader(frame: ByteArray): Boolean {
            val opcode = frame[0].toInt() and 0x0F
            if (opcode == WebSocketFrames.TEXT) return true
            if (opcode != WebSocketFrames.BINARY) return false
            val kind = frame[WebSocketFrames.headerSize(frame)].toInt()
            return kind == VIDEO_INIT || kind == SOUND_INIT
        }

        fun sendControl(frame: ByteArray) {
            synchronized(lock) { if (!closed) add(frame) }
        }

        private fun add(frame: ByteArray) {
            queue.add(frame)
            queuedBytes += frame.size
            lock.notifyAll()
        }

        fun close() {
            synchronized(lock) {
                closed = true
                queue.clear()
                lock.notifyAll()
            }
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }

        private companion object {
            const val MAX_QUEUED_BYTES = 3 * 1024 * 1024

            // About a second and a half of pictures and sound.
            const val MAX_QUEUED_MESSAGES = 120
        }
    }

    companion object {
        const val VIDEO_INIT = 0x00
        const val VIDEO_PIECE = 0x01
        const val SOUND_INIT = 0x10
        const val SOUND_PIECE = 0x11
    }
}

/** The WebSocket wire format (RFC 6455), as much of it as the stream needs. */
object WebSocketFrames {
    const val TEXT = 1
    const val BINARY = 2
    const val CLOSE = 8
    const val PING = 9
    const val PONG = 10

    private const val MAX_INCOMING = 64 * 1024

    class Frame(val opcode: Int, val payload: ByteArray)

    fun acceptKey(key: String): String {
        val sha1 = MessageDigest.getInstance("SHA-1")
        val digest = sha1.digest((key.trim() + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII))
        return Base64.getEncoder().encodeToString(digest)
    }

    fun text(text: String): ByteArray = frame(TEXT, text.toByteArray(Charsets.UTF_8))
    fun binary(payload: ByteArray): ByteArray = frame(BINARY, payload)

    /** A binary message: one [kind] byte, then [payload], copied once. */
    fun binary(kind: Int, payload: ByteArray): ByteArray {
        val n = payload.size + 1
        val header = header(BINARY, n, masked = false)
        val out = ByteArray(header.size + n)
        System.arraycopy(header, 0, out, 0, header.size)
        out[header.size] = kind.toByte()
        System.arraycopy(payload, 0, out, header.size + 1, payload.size)
        return out
    }

    /** How long the header of a message made by [frame] is. */
    fun headerSize(frame: ByteArray): Int = when (frame[1].toInt() and 0x7F) {
        126 -> 4
        127 -> 10
        else -> 2
    }

    private fun header(opcode: Int, n: Int, masked: Boolean): ByteArray {
        val m = if (masked) 0x80 else 0
        return when {
            n < 126 -> byteArrayOf((0x80 or opcode).toByte(), (m or n).toByte())
            n < 65536 -> byteArrayOf((0x80 or opcode).toByte(), (m or 126).toByte(), (n ushr 8).toByte(), n.toByte())
            else -> byteArrayOf(
                (0x80 or opcode).toByte(), (m or 127).toByte(), 0, 0, 0, 0,
                (n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte(),
            )
        }
    }

    /**
     * One whole message from a client (this app, talking to the TV):
     * clients mask what they send, with [mask] (four random bytes).
     */
    fun clientFrame(opcode: Int, payload: ByteArray, mask: ByteArray): ByteArray {
        require(mask.size == 4)
        val header = header(opcode, payload.size, masked = true)
        val out = ByteArray(header.size + 4 + payload.size)
        System.arraycopy(header, 0, out, 0, header.size)
        System.arraycopy(mask, 0, out, header.size, 4)
        val at = header.size + 4
        for (i in payload.indices) out[at + i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
        return out
    }

    /** One whole message from the server (never masked). */
    fun frame(opcode: Int, payload: ByteArray): ByteArray {
        val n = payload.size
        val header = header(opcode, n, masked = false)
        val out = ByteArray(header.size + n)
        System.arraycopy(header, 0, out, 0, header.size)
        System.arraycopy(payload, 0, out, header.size, n)
        return out
    }

    /** The next message from a browser, or null when the connection ended. */
    @Throws(IOException::class)
    fun read(input: InputStream, maxLength: Int = MAX_INCOMING): Frame? {
        val b0 = input.read()
        val b1 = input.read()
        if (b0 < 0 || b1 < 0) return null
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var length = (b1 and 0x7F).toLong()
        if (length == 126L) {
            length = readNumber(input, 2) ?: return null
        } else if (length == 127L) {
            length = readNumber(input, 8) ?: return null
        }
        // A browser's messages here are a few hundred bytes. Anything large
        // is not from the viewer page.
        if (length < 0 || length > maxLength) throw IOException("message too large")
        val mask = if (masked) readFully(input, 4) ?: return null else null
        val payload = readFully(input, length.toInt()) ?: return null
        if (mask != null) {
            for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
        }
        return Frame(opcode, payload)
    }

    private fun readNumber(input: InputStream, bytes: Int): Long? {
        val raw = readFully(input, bytes) ?: return null
        var v = 0L
        for (b in raw) v = (v shl 8) or (b.toLong() and 0xFF)
        return v
    }

    private fun readFully(input: InputStream, n: Int): ByteArray? {
        val out = ByteArray(n)
        var at = 0
        while (at < n) {
            val got = input.read(out, at, n - at)
            if (got < 0) return null
            at += got
        }
        return out
    }
}
