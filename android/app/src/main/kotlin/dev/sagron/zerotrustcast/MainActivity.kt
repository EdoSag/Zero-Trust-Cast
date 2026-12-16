package dev.sagron.zerotrustcast

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import dev.sagron.zerotrustcast.capture.CastService
import dev.sagron.zerotrustcast.capture.CastStatus
import io.flutter.embedding.android.FlutterFragmentActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel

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
        askConsent()
    }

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
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        askConsent()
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
