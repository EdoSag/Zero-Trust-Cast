package dev.sagron.zerotrustcast.stream

/**
 * Writes AAC sound as fragmented MP4 for a browser's Media Source
 * Extensions, as a track of its own beside the picture: one header
 * ([initSegment]) and one small piece per AAC frame ([fragment]).
 *
 * [audioConfig] is the encoder's AudioSpecificConfig (its "csd-0").
 */
class AacFmp4Writer(
    val sampleRate: Int,
    private val channels: Int,
    private val audioConfig: ByteArray,
) {
    init {
        require(audioConfig.size in 2..64) { "AudioSpecificConfig of ${audioConfig.size} bytes" }
        require(sampleRate in 8_000..96_000) { "sample rate $sampleRate" }
        require(channels in 1..2) { "$channels channels" }
    }

    /** The codec as a browser names it: AAC with the profile it says. */
    val codec: String = "mp4a.40.${(audioConfig[0].toInt() and 0xFF) ushr 3}"

    val mimeType: String get() = "audio/mp4; codecs=\"$codec\""

    fun initSegment(): ByteArray {
        val out = Boxes()
        out.box("ftyp") {
            fourcc("isom")
            u32(0x200)
            fourcc("isom"); fourcc("iso5"); fourcc("iso6"); fourcc("mp41")
        }
        out.box("moov") {
            fullBox("mvhd", 0, 0) {
                u32(0); u32(0)
                u32(sampleRate); u32(0) // duration: not known, it is live
                u32(0x00010000)
                u16(0x0100); u16(0)
                u32(0); u32(0)
                matrix()
                repeat(6) { u32(0) }
                u32(2)
            }
            box("trak") {
                fullBox("tkhd", 0, 0x000003) {
                    u32(0); u32(0)
                    u32(TRACK_ID); u32(0)
                    u32(0)
                    u32(0); u32(0)
                    u16(0); u16(1)      // layer, group (sound)
                    u16(0x0100); u16(0) // full volume
                    matrix()
                    u32(0); u32(0)      // no picture
                }
                box("mdia") {
                    fullBox("mdhd", 0, 0) {
                        u32(0); u32(0)
                        u32(sampleRate); u32(0)
                        u16(0x55C4); u16(0)
                    }
                    fullBox("hdlr", 0, 0) {
                        u32(0); fourcc("soun")
                        u32(0); u32(0); u32(0)
                        bytes("SoundHandler".toByteArray(Charsets.US_ASCII)); u8(0)
                    }
                    box("minf") {
                        fullBox("smhd", 0, 0) { u16(0); u16(0) }
                        box("dinf") {
                            fullBox("dref", 0, 0) {
                                u32(1)
                                fullBox("url ", 0, 1) {}
                            }
                        }
                        box("stbl") {
                            fullBox("stsd", 0, 0) {
                                u32(1)
                                box("mp4a") {
                                    u32(0); u16(0)  // reserved
                                    u16(1)          // data reference
                                    u32(0); u32(0)  // reserved
                                    u16(channels)
                                    u16(16)         // bits per sample
                                    u16(0); u16(0)
                                    u32(sampleRate shl 16)
                                    fullBox("esds", 0, 0) { esDescriptor() }
                                }
                            }
                            fullBox("stts", 0, 0) { u32(0) }
                            fullBox("stsc", 0, 0) { u32(0) }
                            fullBox("stsz", 0, 0) { u32(0); u32(0) }
                            fullBox("stco", 0, 0) { u32(0) }
                        }
                    }
                }
            }
            box("mvex") {
                fullBox("trex", 0, 0) {
                    u32(TRACK_ID)
                    u32(1)
                    u32(0); u32(0); u32(0)
                }
            }
        }
        return out.toByteArray()
    }

    /** The MPEG-4 descriptors that say "AAC, with this config". */
    private fun Boxes.esDescriptor() {
        val decoderSpecific = 2 + audioConfig.size
        val decoderConfig = 13 + decoderSpecific
        val slConfig = 3
        u8(0x03); u8(3 + 2 + decoderConfig + slConfig) // ES_Descriptor
        u16(TRACK_ID); u8(0)
        u8(0x04); u8(13 + decoderSpecific)             // DecoderConfigDescriptor
        u8(0x40)                                       // MPEG-4 audio
        u8(0x15)                                       // audio stream
        u8(0); u16(0)                                  // buffer size
        u32(0); u32(0)                                 // bit rates: not stated
        u8(0x05); u8(audioConfig.size); bytes(audioConfig)
        u8(0x06); u8(1); u8(0x02)                      // SLConfigDescriptor
    }

    /**
     * One AAC frame. [decodeTime] and [duration] are in samples (ticks of
     * [sampleRate]); an AAC frame is [FRAME_SAMPLES] long.
     */
    fun fragment(sequence: Int, decodeTime: Long, frame: ByteArray, duration: Int = FRAME_SAMPLES): ByteArray =
        mediaFragment(TRACK_ID, sequence, decodeTime, duration, SYNC_SAMPLE, frame)

    companion object {
        const val FRAME_SAMPLES = 1024
        private const val TRACK_ID = 1

        /** The AudioSpecificConfig for plain AAC (LC) at [sampleRate] with [channels]. */
        fun lcConfig(sampleRate: Int, channels: Int): ByteArray {
            val index = RATES.indexOf(sampleRate)
            require(index >= 0) { "no AAC rate index for $sampleRate" }
            val v = (2 shl 11) or (index shl 7) or (channels shl 3)
            return byteArrayOf((v ushr 8).toByte(), v.toByte())
        }

        private val RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)
    }
}
