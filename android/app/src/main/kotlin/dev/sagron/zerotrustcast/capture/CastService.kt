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
import dev.sagron.zerotrustcast.stream.AacFmp4Writer
import dev.sagron.zerotrustcast.stream.Fmp4Writer
import dev.sagron.zerotrustcast.stream.StreamServer
import dev.sagron.zerotrustcast.tv.TvAccess
import dev.sagron.zerotrustcast.tv.TvChangedException
import dev.sagron.zerotrustcast.tv.TvRefusedException
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/**
 * Runs the cast while the app is out of sight: records the screen (after
 * Android's own consent screen), compresses it, and serves it to the TV's
 * browser from the phone's Wi-Fi address. Android shows its "sharing your
 * screen" sign for as long as this runs, and the notification stops it.
 */
class CastService : Service(), ScreenEncoder.Callback, SoundCapture.Callback, StreamServer.Listener {

    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var encoder: ScreenEncoder? = null
    private var writer: Fmp4Writer? = null
    private var sound: SoundCapture? = null
    private var soundWriter: AacFmp4Writer? = null

    /** "on", "off" (not asked for), or "unavailable" (asked, but Android said no). */
    private var soundState = "off"

    /** Opening the page on the paired TV: "opening", "open", "failed", "changed", "refused", or null. */
    @Volatile private var tvLink: String? = null
    @Volatile private var tvName: String? = null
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

    // The stream's clock, all on the encoder thread. Pictures and sound
    // are both stamped with the phone's running clock; [baseUs] is that
    // clock at the stream's first picture, its time zero.
    private var sequence = 0
    private var decodeTime = 0L
    private var lastTimeUs = -1L
    private var baseUs = -1L
    private var nextSoundTime = -1L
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
                // Android wants the notification up before the recording
                // starts. Taking the sound other apps play counts as using
                // the microphone to Android, though the microphone stays off.
                val withSound = intent.getBooleanExtra(EXTRA_SOUND, false)
                val types = if (withSound) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                }
                val withSoundGranted = try {
                    startForeground(NOTIFICATION_ID, notification(), types)
                    withSound
                } catch (e: SecurityException) {
                    startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                    false
                }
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
                        begin(resultCode, data, side, rate, bits, withSound, withSoundGranted)
                    }
                }
            }
            ACTION_OPEN_TV -> handler.post { if (started) openOnTv() }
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

    private fun begin(resultCode: Int, data: Intent, side: Int, rate: Int, bits: Int, soundAsked: Boolean, soundAllowed: Boolean) {
        started = true
        longSide = side.coerceIn(640, 3840)
        fps = rate.coerceIn(10, 60)
        bitrate = bits.coerceIn(500_000, 40_000_000)
        publish(CastStatus.STARTING)

        val lan = Lan.find(this)?.address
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
            soundState = if (soundAsked) "unavailable" else "off"
            if (soundAllowed) startSound(granted)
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
        openOnTv()
    }

    private fun startSound(projection: MediaProjection) {
        try {
            val capture = SoundCapture(projection, this)
            capture.start()
            sound = capture
            soundWriter = AacFmp4Writer(SoundCapture.SAMPLE_RATE, SoundCapture.CHANNELS, SoundCapture.audioConfig)
            soundState = "on"
        } catch (e: Exception) {
            // No sound (the phone refused it): the picture goes on alone.
            Log.w(TAG, "no sound", e)
            sound = null
            soundWriter = null
        }
    }

    /** Opens the stream's page on the paired TV, if there is one. */
    private fun openOnTv() {
        val access = TvAccess(this)
        val tv = access.saved() ?: return
        val url = "$address/"
        tvName = tv.name
        tvLink = "opening"
        publish(CastStatus.CASTING)
        kotlin.concurrent.thread(name = "zt-cast-tv", isDaemon = true) {
            val result = try {
                access.open(url)
                "open"
            } catch (e: TvChangedException) {
                "changed"
            } catch (e: TvRefusedException) {
                Log.w(TAG, "the TV said no", e)
                "refused"
            } catch (e: Exception) {
                Log.w(TAG, "could not reach the TV", e)
                "failed"
            }
            handler.post {
                if (!started || address.isEmpty()) return@post
                tvLink = result
                publish(CastStatus.CASTING)
            }
        }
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
        sound?.stop()
        sound = null
        soundWriter = null
        soundState = "off"
        tvLink = null
        tvName = null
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
        if (lastTimeUs < 0) {
            if (!keyframe) return // A stream starts at a full picture.
            // The first picture of a stream: tell the viewers what follows.
            // "epoch" is this phone's clock at the stream's time zero, which
            // lets the TV's page work out the delay it shows.
            baseUs = timeUs
            nextSoundTime = -1L
            val config = JSONObject()
                .put("mime", mp4.mimeType)
                .put("width", encoder.width)
                .put("height", encoder.height)
                .put("fps", fps)
                .put("epoch", clockAt(timeUs))
            val soundMp4 = soundWriter
            soundMp4?.let { config.put("audio", it.mimeType) }
            web.setConfig(config.toString(), mp4.initSegment(), soundMp4?.initSegment())
        }
        // Each picture is placed at the moment it was drawn, so the sound,
        // placed the same way, lines up with it. It lasts until the next
        // one; that is only known when the next one comes, and waiting for
        // it would add a picture's worth of delay, so the gap before it
        // stands in.
        val at = ((timeUs - baseUs) * Fmp4Writer.TIMESCALE / 1_000_000L).coerceAtLeast(decodeTime)
        val duration = if (lastTimeUs < 0) {
            Fmp4Writer.TIMESCALE / fps
        } else {
            val gapUs = (timeUs - lastTimeUs).coerceIn(1_000L, 500_000L)
            (gapUs * Fmp4Writer.TIMESCALE / 1_000_000L).toInt()
        }
        lastTimeUs = timeUs
        val fragment = mp4.fragment(++sequence, at, duration, keyframe, sample)
        decodeTime = at + 1
        web.sendFrame(fragment, keyframe)
        pictures++
        bytes += fragment.size
    }

    // ---- The sound (from the sound thread, handled on the encoder thread) ----

    override fun onSound(frame: ByteArray, timeUs: Long) {
        handler.post { sendSound(frame, timeUs) }
    }

    override fun onSoundError(error: Exception) {
        handler.post {
            if (!started) return@post
            sound = null
            soundWriter = null
            soundState = "unavailable"
            publish(CastStatus.CASTING)
        }
    }

    private fun sendSound(frame: ByteArray, timeUs: Long) {
        val mp4 = soundWriter ?: return
        val web = server ?: return
        if (baseUs < 0 || lastTimeUs < 0) return // No picture yet to line up with.
        val rate = mp4.sampleRate.toLong()
        val at = (timeUs - baseUs) * rate / 1_000_000L
        // Pieces follow each other without gaps; only when the clock and
        // the count part by more than a few milliseconds does the count
        // follow the clock.
        if (nextSoundTime < 0 || kotlin.math.abs(at - nextSoundTime) > rate / 40) nextSoundTime = at
        if (nextSoundTime < 0) return // Played before the stream began.
        val fragment = mp4.fragment(++sequence, nextSoundTime, frame)
        nextSoundTime += AacFmp4Writer.FRAME_SAMPLES
        web.sendSound(fragment)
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
        baseUs = -1L
        nextSoundTime = -1L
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
            if (o.has("sound")) out["sound"] = o.optString("sound").take(20)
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
        status["sound"] = soundState
        tvReport?.let { status["tv"] = it }
        tvLink?.let { status["tvLink"] = it }
        tvName?.let { status["tvName"] = it }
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
        const val ACTION_OPEN_TV = "dev.sagron.zerotrustcast.OPEN_TV"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        const val EXTRA_LONG_SIDE = "longSide"
        const val EXTRA_FPS = "fps"
        const val EXTRA_BITRATE = "bitrate"
        const val EXTRA_SOUND = "sound"

        private const val TAG = "ZtCast"
        private const val CHANNEL_ID = "cast"
        private const val NOTIFICATION_ID = 1
        private val PORTS = 8080..8089
        private val REPORT_NUMBERS = listOf("delay", "buffer", "target", "dropped", "stalls", "width", "height")
    }
}
