package dev.sagron.zerotrustcast

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Handler
import android.os.Looper
import dev.sagron.zerotrustcast.capture.CastService
import dev.sagron.zerotrustcast.capture.CastStatus
import dev.sagron.zerotrustcast.tv.FoundTv
import dev.sagron.zerotrustcast.tv.TvAccess
import dev.sagron.zerotrustcast.tv.TvRefusedException
import io.flutter.embedding.android.FlutterFragmentActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

/**
 * The app's one screen (drawn by Flutter) and the bridge to the cast:
 * "start" shows Android's own consent screen and starts [CastService],
 * "stop" ends it, and the status channel tells the screen what happens.
 *
 * FlutterFragmentActivity, as in the other Zero-Trust apps: the shared
 * core's plugins expect it.
 */
class MainActivity : FlutterFragmentActivity() {

    private var pendingResult: MethodChannel.Result? = null
    private var pendingOptions: Intent? = null

    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val reply = pendingResult
        val options = pendingOptions
        pendingResult = null
        pendingOptions = null
        val data = result.data
        if (result.resultCode != Activity.RESULT_OK || data == null || options == null) {
            reply?.success(false)
            return@registerForActivityResult
        }
        val start = Intent(this, CastService::class.java)
            .setAction(CastService.ACTION_START)
            .putExtras(options)
            .putExtra(CastService.EXTRA_RESULT_CODE, result.resultCode)
            .putExtra(CastService.EXTRA_RESULT_DATA, data)
        startForegroundService(start)
        reply?.success(true)
    }

    // The notification that holds the Stop button. Without it the cast
    // still runs, and Android's own screen-sharing sign stops it.
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        askSound()
    }

    // Android files taking the sound other apps play under "record audio",
    // though the microphone stays off. Without it the cast has no sound.
    private val recordSound = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingOptions?.putExtra(CastService.EXTRA_SOUND, granted)
        askConsent()
    }

    private val main = Handler(Looper.getMainLooper())
    private var tvEvents: EventChannel.EventSink? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val messenger = flutterEngine.dartExecutor.binaryMessenger
        MethodChannel(messenger, "dev.sagron.zerotrustcast/cast").setMethodCallHandler { call, result ->
            when (call.method) {
                "start" -> {
                    if (pendingResult != null) {
                        result.error("busy", "Already asking", null)
                        return@setMethodCallHandler
                    }
                    pendingResult = result
                    pendingOptions = Intent()
                        .putExtra(CastService.EXTRA_LONG_SIDE, call.argument<Int>("longSide") ?: 1920)
                        .putExtra(CastService.EXTRA_FPS, call.argument<Int>("fps") ?: 30)
                        .putExtra(CastService.EXTRA_BITRATE, call.argument<Int>("bitrate") ?: 8_000_000)
                        .putExtra(CastService.EXTRA_SOUND, call.argument<Boolean>("sound") ?: false)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        askSound()
                    }
                }
                "openOnTv" -> {
                    startService(Intent(this, CastService::class.java).setAction(CastService.ACTION_OPEN_TV))
                    result.success(null)
                }
                "pairedTv" -> result.success(TvAccess(this).saved()?.let { mapOf("id" to it.id, "name" to it.name) })
                "forgetTv" -> {
                    TvAccess(this).forget()
                    result.success(null)
                }
                "findTvs" -> background(result) {
                    TvAccess(this).find().map { mapOf("id" to it.id, "name" to it.name, "host" to it.host) }
                }
                "pairTv" -> {
                    val host = call.argument<String>("host")
                    if (host == null || !isLanHost(host)) {
                        result.error("address", "Not a home network address", null)
                        return@setMethodCallHandler
                    }
                    val tv = FoundTv(
                        call.argument<String>("id") ?: "address:$host",
                        call.argument<String>("name") ?: "LG TV",
                        host,
                    )
                    background(result) {
                        try {
                            val saved = TvAccess(this).pair(tv) {
                                main.post { tvEvents?.success("prompt") }
                            }
                            mapOf("id" to saved.id, "name" to saved.name)
                        } catch (e: TvRefusedException) {
                            throw PairingError("refused")
                        } catch (e: SocketTimeoutException) {
                            throw PairingError("timeout")
                        }
                    }
                }
                "stop" -> {
                    startService(Intent(this, CastService::class.java).setAction(CastService.ACTION_STOP))
                    result.success(null)
                }
                "status" -> result.success(CastStatus.current())
                else -> result.notImplemented()
            }
        }
        EventChannel(messenger, "dev.sagron.zerotrustcast/tv").setStreamHandler(
            object : EventChannel.StreamHandler {
                override fun onListen(arguments: Any?, events: EventChannel.EventSink) {
                    tvEvents = events
                }

                override fun onCancel(arguments: Any?) {
                    tvEvents = null
                }
            },
        )
        EventChannel(messenger, "dev.sagron.zerotrustcast/status").setStreamHandler(
            object : EventChannel.StreamHandler {
                override fun onListen(arguments: Any?, events: EventChannel.EventSink) {
                    events.success(CastStatus.current())
                    CastStatus.listen { events.success(it) }
                }

                override fun onCancel(arguments: Any?) {
                    CastStatus.listen(null)
                }
            },
        )
    }

    override fun onDestroy() {
        CastStatus.listen(null)
        super.onDestroy()
    }

    private class PairingError(val code: String) : Exception(code)

    /** Runs [work] off the screen's thread and answers with its result. */
    private fun background(result: MethodChannel.Result, work: () -> Any?) {
        thread(name = "zt-cast-tv", isDaemon = true) {
            val outcome = try {
                Result.success(work())
            } catch (e: Exception) {
                Result.failure(e)
            }
            main.post {
                outcome.fold(
                    { result.success(it) },
                    { e -> result.error(if (e is PairingError) e.code else "network", e.message, null) },
                )
            }
        }
    }

    /** Only an address on a home network (10.x, 172.16-31.x, 192.168.x). */
    private fun isLanHost(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val n = parts.map { it.toIntOrNull() ?: return false }
        if (n.any { it !in 0..255 }) return false
        return n[0] == 10 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168)
    }

    private fun askSound() {
        val options = pendingOptions
        if (options != null && options.getBooleanExtra(CastService.EXTRA_SOUND, false) &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            recordSound.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            askConsent()
        }
    }

    private fun askConsent() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try {
            consent.launch(manager.createScreenCaptureIntent())
        } catch (e: Exception) {
            pendingResult?.error("consent", e.message, null)
            pendingResult = null
            pendingOptions = null
        }
    }
}
