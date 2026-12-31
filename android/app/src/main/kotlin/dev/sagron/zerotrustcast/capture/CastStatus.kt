package dev.sagron.zerotrustcast.capture

import android.os.Handler
import android.os.Looper

/**
 * What the app's screen shows about the cast: whether it runs, the address
 * to open on the TV, and how the stream is doing. The service writes it,
 * the screen reads it. Always read and told on the main thread.
 */
object CastStatus {
    const val IDLE = "idle"
    const val STARTING = "starting"
    const val CASTING = "casting"

    private val main = Handler(Looper.getMainLooper())
    private var current: Map<String, Any?> = mapOf("state" to IDLE)
    private var listener: ((Map<String, Any?>) -> Unit)? = null

    /** From any thread. */
    fun publish(status: Map<String, Any?>) {
        main.post {
            current = status
            listener?.invoke(status)
        }
    }

    /** Main thread only. */
    fun current(): Map<String, Any?> = current

    /** Main thread only. The listener hears every change from now on. */
    fun listen(onStatus: ((Map<String, Any?>) -> Unit)?) {
        listener = onStatus
    }
}
