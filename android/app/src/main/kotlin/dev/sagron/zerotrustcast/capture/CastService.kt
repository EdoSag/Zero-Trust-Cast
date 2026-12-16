package dev.sagron.zerotrustcast.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import dev.sagron.zerotrustcast.MainActivity
import dev.sagron.zerotrustcast.R
import dev.sagron.zerotrustcast.stream.Fmp4Writer
import dev.sagron.zerotrustcast.stream.StreamServer
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Runs the cast while the app is out of sight: records the screen (after
 * Android's own consent screen), compresses it, and serves it to the TV's
 * browser from the phone's Wi-Fi address. Android shows its "sharing your
 * screen" sign for as long as this runs, and the notification stops it.
 */
class CastService : Service(), ScreenEncoder.Callback, StreamServer.Listener {

    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var encoder: ScreenEncoder? = null
    private var writer: Fmp4Writer? = null
    private var server: StreamServer? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var page: ByteArray? = null

    private var started = false
    private var address = ""
    private var longSide = 1920
    private var fps = 30
    private var bitrate = 8_000_000

    /** The size of what is recorded when one app is shared, else null. */
    private var sharedSize: Pair<Int, Int>? = null

    // The stream's clock, all on the encoder thread.
    private var sequence = 0
    private var decodeTime = 0L
    private var lastTimeUs = -1L
    private var lastKeyframeRequest = 0L

    // Measured over the last second.
    private var pictures = 0
    private var bytes = 0L
    private var shownFps = 0
    private var shownKbps = 0
    private var tvReport: Map<String, Any?>? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("zt-cast-encoder").also { it.start() }
        handler = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // Android wants the notification up before the recording starts.
                startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val side = intent.getIntExtra(EXTRA_LONG_SIDE, 1920)
                val rate = intent.getIntExtra(EXTRA_FPS, 30)
                val bits = intent.getIntExtra(EXTRA_BITRATE, 8_000_000)
                handler.post {
                    if (started) return@post
                    if (data == null) {
                        fail("consent")
                    } else {
                        begin(resultCode, data, side, rate, bits)
                    }
                }
            }
            // Stop, or Android brought the service back without an order:
            // a recording never starts again without the consent screen.
            else -> handler.post { end(null) }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.post { end(null) }
        thread.quitSafely()
        super.onDestroy()
    }

    // ---- Starting and stopping (encoder thread) ----

    private fun begin(resultCode: Int, data: Intent, side: Int, rate: Int, bits: Int) {
        started = true
        longSide = side.coerceIn(640, 3840)
        fps = rate.coerceIn(10, 60)
        bitrate = bits.coerceIn(500_000, 40_000_000)
        publish(CastStatus.STARTING)

        val lan = findLanAddress()
        if (lan == null) {
            fail("no_wifi")
            return
        }
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val granted = manager.getMediaProjection(resultCode, data)
            if (granted == null) {
                fail("consent")
                return
            }
            projection = granted
            granted.registerCallback(projectionCallback, handler)

            val web = StreamServer(lan, PORTS, { viewerPage() }, this)
            web.start()
            server = web
            address = "http://${lan.hostAddress}:${web.port}"

            val (sourceWidth, sourceHeight, density) = screen()
            val (width, height) = fit(sourceWidth, sourceHeight)
            val made = ScreenEncoder(width, height, bitrate, fps, handler, this)
            encoder = made
            resetClock()
            display = granted.createVirtualDisplay(
                "ZT Cast",
                width,
                height,
                scaledDensity(density, sourceWidth, width),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                made.inputSurface,
                null,
                handler,
            )
            made.start()
        } catch (e: IOException) {
            Log.w(TAG, "could not open the port", e)
            fail("port")
            return
        } catch (e: Exception) {
            Log.w(TAG, "could not start", e)
            fail("encoder")
            return
        }

        (getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).registerDisplayListener(displayListener, handler)
        acquireWifiLock()
        publish(CastStatus.CASTING)
        handler.postDelayed(everySecond, 1000)
    }

    private fun fail(error: String) = end(error)

    /** Stops everything. With [error], the app's screen says why. */
    private fun end(error: String?) {
        if (!started && error == null) {
            stopNow()
            return
        }
        started = false
        handler.removeCallbacks(everySecond)
        try {
            (getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).unregisterDisplayListener(displayListener)
        } catch (_: Exception) {
        }
        display?.release()
        display = null
        encoder?.release()
        encoder = null
        writer = null
        projection?.let {
            try {
                it.unregisterCallback(projectionCallback)
                it.stop()
            } catch (_: Exception) {
            }
        }
        projection = null
        server?.stop()
        server = null
        wifiLock?.let { if (it.isHeld) it.release() }
        wifiLock = null
        sharedSize = null
        tvReport = null
        address = ""
        CastStatus.publish(
            if (error == null) mapOf("state" to CastStatus.IDLE) else mapOf("state" to CastStatus.IDLE, "error" to error),
        )
        stopNow()
    }

    private fun stopNow() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            // Stopped from Android's own sign, by locking the phone, or by
            // another app that began to record.
            end(null)
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            // One app is shared, and its window changed size or turned.
            sharedSize = width to height
            resize()
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) resize()
        }
    }

    /**
     * The phone turned: the picture changes shape, so the stream starts
     * again with the new size (the TV's page follows).
     */
    private fun resize() {
        val current = encoder ?: return
        val shown = display ?: return
        val (screenWidth, screenHeight, density) = screen()
        val (sourceWidth, sourceHeight) = sharedSize ?: (screenWidth to screenHeight)
        val (width, height) = fit(sourceWidth, sourceHeight)
        if (width == current.width && height == current.height) return
        try {
            val made = ScreenEncoder(width, height, bitrate, fps, handler, this)
            shown.resize(width, height, scaledDensity(density, sourceWidth, width))
            shown.surface = made.inputSurface
            made.start()
            encoder = made
            writer = null
            resetClock()
            current.release()
        } catch (e: Exception) {
            Log.w(TAG, "could not follow the new size", e)
            fail("encoder")
        }
    }

    // ---- The pictures (encoder thread) ----

    override fun onStreamSettings(encoder: ScreenEncoder, sps: ByteArray, pps: ByteArray) {
        if (encoder !== this.encoder) return
        writer = Fmp4Writer(encoder.width, encoder.height, sps, pps)
        resetClock()
    }

    override fun onPicture(encoder: ScreenEncoder, sample: ByteArray, timeUs: Long, keyframe: Boolean) {
        if (encoder !== this.encoder) return
        val mp4 = writer ?: return
        val web = server ?: return
        val duration: Int
        if (lastTimeUs < 0) {
            if (!keyframe) return // A stream starts at a full picture.
            // The first picture of a stream: tell the viewers what follows.
            // "epoch" is this phone's clock at the stream's time zero, which
            // lets the TV's page work out the delay it shows.
            val config = JSONObject()
                .put("mime", mp4.mimeType)
                .put("width", encoder.width)
                .put("height", encoder.height)
                .put("fps", fps)
                .put("epoch", clockAt(timeUs))
            web.setConfig(config.toString(), mp4.initSegment())
            duration = Fmp4Writer.TIMESCALE / fps
        } else {
            // A picture lasts as long as the gap before it. The true length
            // is only known when the next one comes, and waiting for that
            // would add a picture's worth of delay.
            val gapUs = (timeUs - lastTimeUs).coerceIn(1_000L, 500_000L)
            duration = (gapUs * Fmp4Writer.TIMESCALE / 1_000_000L).toInt()
        }
        lastTimeUs = timeUs
        val fragment = mp4.fragment(++sequence, decodeTime, duration, keyframe, sample)
        decodeTime += duration
        web.sendFrame(fragment, keyframe)
        pictures++
        bytes += fragment.size
    }

    override fun onEncoderError(encoder: ScreenEncoder, error: Exception) {
        if (encoder !== this.encoder) return
        Log.w(TAG, "encoder stopped", error)
        fail("encoder")
    }

    private fun resetClock() {
        decodeTime = 0L
        lastTimeUs = -1L
    }

    /** The wall clock, in milliseconds, when the picture stamped [timeUs] was drawn. */
    private fun clockAt(timeUs: Long): Long {
        val now = System.currentTimeMillis()
        val ageUs = System.nanoTime() / 1000 - timeUs
        // Pictures are stamped with the phone's running clock. If this
        // phone stamps them some other way, take "now".
        return if (ageUs in 0..2_000_000L) now - ageUs / 1000 else now
    }

    // ---- The viewers (server threads) ----

    override fun onViewers(count: Int) {
        handler.post {
            if (count == 0) tvReport = null
            if (started) publish(CastStatus.CASTING)
        }
    }

    override fun onKeyframeNeeded() {
        handler.post {
            val now = SystemClock.elapsedRealtime()
            if (now - lastKeyframeRequest < 400) return@post
            lastKeyframeRequest = now
            encoder?.requestKeyframe()
        }
    }

    override fun onViewerReport(json: String) {
        // Numbers and a browser name from the viewer page. Only the known
        // fields are kept, as numbers or short text.
        val report = try {
            val o = JSONObject(json)
            val out = HashMap<String, Any?>()
            for (key in REPORT_NUMBERS) if (o.has(key)) out[key] = o.optDouble(key).takeIf { it.isFinite() }
            if (o.has("ua")) out["ua"] = o.optString("ua").take(300)
            out
        } catch (_: JSONException) {
            return
        }
        handler.post { tvReport = report }
    }

    private val everySecond = object : Runnable {
        override fun run() {
            if (!started) return
            shownFps = pictures
            shownKbps = (bytes * 8 / 1000).toInt()
            pictures = 0
            bytes = 0
            publish(CastStatus.CASTING)
            handler.postDelayed(this, 1000)
        }
    }

    private fun publish(state: String) {
        val status = HashMap<String, Any?>()
        status["state"] = state
        status["address"] = address
        status["viewers"] = server?.viewerCount ?: 0
        encoder?.let {
            status["width"] = it.width
            status["height"] = it.height
        }
        status["fps"] = shownFps
        status["kbps"] = shownKbps
        tvReport?.let { status["tv"] = it }
        CastStatus.publish(status)
    }

    // ---- The phone ----

    /** The screen's size as it is turned now, and its density. */
    private fun screen(): Triple<Int, Int, Int> {
        val metrics = DisplayMetrics()
        val default = (getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
        @Suppress("DEPRECATION")
        default.getRealMetrics(metrics)
        return Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
    }

    /**
     * The picture's size: the screen's shape, scaled down to fit a TV's
     * frame ([longSide] wide, 16:9), never up. Even numbers, as encoders want.
     */
    private fun fit(sourceWidth: Int, sourceHeight: Int): Pair<Int, Int> {
        val boxWidth = longSide.toDouble()
        val boxHeight = longSide * 9.0 / 16.0
        val scale = minOf(boxWidth / sourceWidth, boxHeight / sourceHeight, 1.0)
        val width = ((sourceWidth * scale).toInt() / 2 * 2).coerceAtLeast(16)
        val height = ((sourceHeight * scale).toInt() / 2 * 2).coerceAtLeast(16)
        return width to height
    }

    private fun scaledDensity(density: Int, sourceWidth: Int, width: Int): Int =
        (density.toLong() * width / sourceWidth.coerceAtLeast(1)).toInt().coerceAtLeast(72)

    /**
     * The phone's address on the home network (Wi-Fi, or a cable), never
     * the mobile network's or a VPN's. The server listens on this address
     * only.
     */
    private fun findLanAddress(): InetAddress? {
        try {
            val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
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
                    if (a is Inet4Address && a.isSiteLocalAddress) return a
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
                    if (a is Inet4Address && a.isSiteLocalAddress) return a
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "could not read the interfaces", e)
        }
        return null
    }

    /** Keeps the Wi-Fi radio from dozing between pictures, which adds delay. */
    private fun acquireWifiLock() {
        try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "ztcast:stream").also {
                it.setReferenceCounted(false)
                it.acquire()
            }
        } catch (e: Exception) {
            Log.w(TAG, "no Wi-Fi lock", e)
        }
    }

    private fun viewerPage(): ByteArray {
        page?.let { return it }
        val read = assets.open("tv/index.html").use { it.readBytes() }
        page = read
        return read
    }

    private fun notification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.cast_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, CastService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_cast)
            .setContentTitle(getString(R.string.cast_notification_title))
            .setContentText(getString(R.string.cast_notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(
                Notification.Action.Builder(null, getString(R.string.cast_notification_stop), stop).build(),
            )
            .build()
    }

    companion object {
        const val ACTION_START = "dev.sagron.zerotrustcast.START"
        const val ACTION_STOP = "dev.sagron.zerotrustcast.STOP"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        const val EXTRA_LONG_SIDE = "longSide"
        const val EXTRA_FPS = "fps"
        const val EXTRA_BITRATE = "bitrate"

        private const val TAG = "ZtCast"
        private const val CHANNEL_ID = "cast"
        private const val NOTIFICATION_ID = 1
        private val PORTS = 8080..8089
        private val REPORT_NUMBERS = listOf("delay", "buffer", "dropped", "stalls", "width", "height")
    }
}
