package dev.sagron.zerotrustcast.capture

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.util.Log
import dev.sagron.zerotrustcast.stream.AacFmp4Writer
import kotlin.concurrent.thread

/**
 * The sound the phone plays (videos, games, music), taken from the same
 * screen-sharing session and compressed to AAC on the phone. Never the
 * microphone: Android hands an app only what other apps play, and only
 * from apps that allow it (some, like banking or protected video apps, do
 * not, and stay silent).
 *
 * Callbacks come on this capture's own thread.
 */
class SoundCapture(private val projection: MediaProjection, private val callback: Callback) {
    interface Callback {
        /** One AAC frame ([AacFmp4Writer.FRAME_SAMPLES] samples), stamped with the phone's running clock. */
        fun onSound(frame: ByteArray, timeUs: Long)

        fun onSoundError(error: Exception)
    }

    @Volatile private var running = false
    private var worker: Thread? = null

    @SuppressLint("MissingPermission") // Asked for before the cast starts.
    fun start() {
        val capture = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minimum, FRAME_BYTES * 4))
            .setAudioPlaybackCaptureConfig(capture)
            .build()
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("sound capture did not start")
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            val aac = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, CHANNELS).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAME_BYTES * 2)
            }
            codec.configure(aac, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
        } catch (e: Exception) {
            codec.release()
            record.release()
            throw e
        }
        running = true
        record.startRecording()
        worker = thread(name = "zt-cast-sound", isDaemon = true) { run(record, codec) }
    }

    fun stop() {
        running = false
        worker?.join(500)
        worker = null
    }

    private fun run(record: AudioRecord, codec: MediaCodec) {
        val pcm = ByteArray(FRAME_BYTES)
        val info = MediaCodec.BufferInfo()
        val stamp = AudioTimestamp()
        var framesRead = 0L
        try {
            while (running) {
                var got = 0
                while (got < pcm.size && running) {
                    val n = record.read(pcm, got, pcm.size - got)
                    if (n < 0) throw IllegalStateException("sound capture stopped ($n)")
                    got += n
                }
                if (!running) break
                // When the first sample of this piece was played, by the same
                // running clock the screen's pictures carry.
                val timeUs = if (record.getTimestamp(stamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                    (stamp.nanoTime + (framesRead - stamp.framePosition) * 1_000_000_000L / SAMPLE_RATE) / 1000
                } else {
                    System.nanoTime() / 1000 - FRAME_US
                }
                framesRead += AacFmp4Writer.FRAME_SAMPLES
                val index = codec.dequeueInputBuffer(20_000)
                if (index >= 0) {
                    val buffer = codec.getInputBuffer(index)!!
                    buffer.clear()
                    buffer.put(pcm)
                    codec.queueInputBuffer(index, 0, pcm.size, timeUs, 0)
                }
                drain(codec, info)
            }
        } catch (e: Exception) {
            if (running) {
                Log.w(TAG, "sound stopped", e)
                callback.onSoundError(e)
            }
        } finally {
            running = false
            try {
                record.stop()
            } catch (_: Exception) {
            }
            record.release()
            try {
                codec.stop()
            } catch (_: Exception) {
            }
            codec.release()
        }
    }

    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo) {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, 0)
            if (index < 0) return
            val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
            if (!isConfig && info.size > 0) {
                val buffer = codec.getOutputBuffer(index)
                if (buffer != null) {
                    val frame = ByteArray(info.size)
                    buffer.position(info.offset)
                    buffer.get(frame)
                    callback.onSound(frame, info.presentationTimeUs)
                }
            }
            codec.releaseOutputBuffer(index, false)
        }
    }

    companion object {
        const val SAMPLE_RATE = 48_000
        const val CHANNELS = 2
        private const val BITRATE = 128_000
        private const val FRAME_BYTES = AacFmp4Writer.FRAME_SAMPLES * CHANNELS * 2
        private const val FRAME_US = AacFmp4Writer.FRAME_SAMPLES * 1_000_000L / SAMPLE_RATE
        private const val TAG = "ZtCast"

        /** The AAC settings this capture writes, known before it starts. */
        val audioConfig: ByteArray get() = AacFmp4Writer.lcConfig(SAMPLE_RATE, CHANNELS)
    }
}
