package dev.sagron.zerotrustcast.capture

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.os.Handler
import android.view.Surface
import dev.sagron.zerotrustcast.stream.AnnexB

/**
 * The phone's own video chip, compressing what is drawn on [inputSurface]
 * to H.264, tuned for the shortest delay: no pictures held back, none that
 * need a later one to be shown.
 *
 * Every callback comes on [handler]'s thread.
 */
class ScreenEncoder(
    val width: Int,
    val height: Int,
    private val bitrate: Int,
    private val fps: Int,
    private val handler: Handler,
    private val callback: Callback,
) {
    interface Callback {
        /** The stream's settings units, known before the first picture. */
        fun onStreamSettings(encoder: ScreenEncoder, sps: ByteArray, pps: ByteArray)

        /** One picture, as an MP4 sample, with the time it was drawn. */
        fun onPicture(encoder: ScreenEncoder, sample: ByteArray, timeUs: Long, keyframe: Boolean)

        fun onEncoderError(encoder: ScreenEncoder, error: Exception)
    }

    private var released = false

    private val codecCallback = object : MediaCodec.Callback() {
        override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
            // Pictures arrive on the surface, not in buffers.
        }

        override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            if (released) return
            try {
                val isSettings = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                if (!isSettings && info.size > 0) {
                    val buffer = codec.getOutputBuffer(index)
                    if (buffer != null) {
                        val bytes = ByteArray(info.size)
                        buffer.position(info.offset)
                        buffer.get(bytes)
                        val units = AnnexB.split(bytes)
                        val keyframe = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0 ||
                            AnnexB.hasKeyframe(units)
                        val sample = AnnexB.toSample(units)
                        if (sample.isNotEmpty()) {
                            callback.onPicture(this@ScreenEncoder, sample, info.presentationTimeUs, keyframe)
                        }
                    }
                }
                codec.releaseOutputBuffer(index, false)
            } catch (e: IllegalStateException) {
                if (!released) callback.onEncoderError(this@ScreenEncoder, e)
            }
        }

        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
            if (released) return
            val sps = format.getByteBuffer("csd-0")
            val pps = format.getByteBuffer("csd-1")
            if (sps == null || pps == null) {
                callback.onEncoderError(this@ScreenEncoder, IllegalStateException("encoder gave no stream settings"))
                return
            }
            val spsUnits = AnnexB.split(ByteArray(sps.remaining()).also { sps.duplicate().get(it) })
            val ppsUnits = AnnexB.split(ByteArray(pps.remaining()).also { pps.duplicate().get(it) })
            val spsUnit = spsUnits.firstOrNull { AnnexB.type(it) == AnnexB.NAL_SPS }
            val ppsUnit = (spsUnits + ppsUnits).firstOrNull { AnnexB.type(it) == AnnexB.NAL_PPS }
            if (spsUnit == null || ppsUnit == null) {
                callback.onEncoderError(this@ScreenEncoder, IllegalStateException("encoder gave unreadable stream settings"))
                return
            }
            callback.onStreamSettings(this@ScreenEncoder, spsUnit, ppsUnit)
        }

        override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
            if (!released) callback.onEncoderError(this@ScreenEncoder, e)
        }
    }

    private val codec: MediaCodec

    /** What the screen is drawn on. */
    val inputSurface: Surface

    init {
        // First with every setting that shortens the delay; if this phone's
        // chip refuses one of them, with the plain settings every chip takes.
        val opened = try {
            open(tuned = true)
        } catch (e: Exception) {
            open(tuned = false)
        }
        codec = opened.first
        inputSurface = opened.second
    }

    private fun open(tuned: Boolean): Pair<MediaCodec, Surface> {
        val codec = MediaCodec.createEncoderByType(MIME)
        try {
            val format = MediaFormat.createVideoFormat(MIME, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                // A full picture every two seconds, and whenever a TV joins.
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                // A still screen draws nothing new; send it again ten times a
                // second so the TV's player keeps a steady stream.
                setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
                if (tuned) {
                    // A 120 Hz screen draws more often than the TV needs.
                    setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, fps.toFloat())
                    setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                    setInteger(MediaFormat.KEY_PRIORITY, 0) // real time
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                        // Hand each picture out as soon as it is done.
                        setInteger(MediaFormat.KEY_LATENCY, 1)
                    }
                    val capabilities = codec.codecInfo.getCapabilitiesForType(MIME).encoderCapabilities
                    if (capabilities?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR) == true) {
                        // An even bit rate keeps the delay even on Wi-Fi.
                        setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                    }
                }
            }
            codec.setCallback(codecCallback, handler)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            return codec to codec.createInputSurface()
        } catch (e: Exception) {
            codec.release()
            throw e
        }
    }

    fun start() = codec.start()

    /** Makes the next picture a full one, which a TV that just joined needs. */
    fun requestKeyframe() {
        if (released) return
        try {
            codec.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
        } catch (_: IllegalStateException) {
        }
    }

    fun release() {
        if (released) return
        released = true
        try {
            codec.stop()
        } catch (_: IllegalStateException) {
        }
        codec.release()
        inputSurface.release()
    }

    private companion object {
        const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
    }
}
