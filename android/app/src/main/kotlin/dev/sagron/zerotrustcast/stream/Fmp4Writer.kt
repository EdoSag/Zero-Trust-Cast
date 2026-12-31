package dev.sagron.zerotrustcast.stream

import java.io.ByteArrayOutputStream

/**
 * Writes H.264 pictures as fragmented MP4, the form a browser's Media
 * Source Extensions play: one header ([initSegment]) and then one small
 * piece per picture ([fragment]), so a picture can be shown as soon as it
 * arrives.
 *
 * [sps] and [pps] are the encoder's two settings units, without start codes.
 */
class Fmp4Writer(
    private val width: Int,
    private val height: Int,
    private val sps: ByteArray,
    private val pps: ByteArray,
) {
    init {
        require(sps.size >= 4) { "SPS too short" }
        require(pps.isNotEmpty()) { "PPS empty" }
    }

    /** The codec as a browser names it, for example avc1.42C028. */
    val codec: String = "avc1.%02X%02X%02X".format(
        sps[1].toInt() and 0xFF,
        sps[2].toInt() and 0xFF,
        sps[3].toInt() and 0xFF,
    )

    val mimeType: String get() = "video/mp4; codecs=\"$codec\""

    fun initSegment(): ByteArray {
        val out = Boxes()
        out.box("ftyp") {
            fourcc("isom")
            u32(0x200)
            fourcc("isom"); fourcc("iso5"); fourcc("iso6"); fourcc("avc1"); fourcc("mp41")
        }
        out.box("moov") {
            fullBox("mvhd", 0, 0) {
                u32(0); u32(0)          // created, changed
                u32(TIMESCALE); u32(0)  // duration: not known, it is live
                u32(0x00010000)         // speed 1.0
                u16(0x0100); u16(0)     // volume, reserved
                u32(0); u32(0)
                matrix()
                repeat(6) { u32(0) }
                u32(2)                  // next track id
            }
            box("trak") {
                fullBox("tkhd", 0, 0x000003) {
                    u32(0); u32(0)
                    u32(TRACK_ID); u32(0)
                    u32(0)              // duration
                    u32(0); u32(0)
                    u16(0); u16(0)      // layer, group
                    u16(0); u16(0)      // volume (video: 0), reserved
                    matrix()
                    u32(width shl 16); u32(height shl 16)
                }
                box("mdia") {
                    fullBox("mdhd", 0, 0) {
                        u32(0); u32(0)
                        u32(TIMESCALE); u32(0)
                        u16(0x55C4); u16(0) // language: undetermined
                    }
                    fullBox("hdlr", 0, 0) {
                        u32(0); fourcc("vide")
                        u32(0); u32(0); u32(0)
                        bytes("VideoHandler".toByteArray(Charsets.US_ASCII)); u8(0)
                    }
                    box("minf") {
                        fullBox("vmhd", 0, 1) { u16(0); u16(0); u16(0); u16(0) }
                        box("dinf") {
                            fullBox("dref", 0, 0) {
                                u32(1)
                                fullBox("url ", 0, 1) {}
                            }
                        }
                        box("stbl") {
                            fullBox("stsd", 0, 0) {
                                u32(1)
                                box("avc1") {
                                    u32(0); u16(0)   // reserved
                                    u16(1)           // data reference
                                    u16(0); u16(0); u32(0); u32(0); u32(0)
                                    u16(width); u16(height)
                                    u32(0x00480000); u32(0x00480000) // 72 dpi
                                    u32(0)
                                    u16(1)           // one picture per sample
                                    repeat(32) { u8(0) } // encoder name: none
                                    u16(0x0018); u16(0xFFFF)
                                    box("avcC") { avcConfig() }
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
                    u32(1) // sample description
                    u32(0); u32(0); u32(0)
                }
            }
        }
        return out.toByteArray()
    }

    private fun Boxes.avcConfig() {
        val profile = sps[1].toInt() and 0xFF
        u8(1)
        u8(profile)
        u8(sps[2].toInt() and 0xFF)
        u8(sps[3].toInt() and 0xFF)
        u8(0xFF) // lengths are four bytes
        u8(0xE1) // one SPS
        u16(sps.size); bytes(sps)
        u8(1)    // one PPS
        u16(pps.size); bytes(pps)
        if (profile == 100 || profile == 110 || profile == 122 || profile == 144 || profile == 244) {
            // High profiles say the picture format too. A phone's screen
            // encoder writes 4:2:0 at 8 bits.
            u8(0xFC or 1)
            u8(0xF8)
            u8(0xF8)
            u8(0)
        }
    }

    /**
     * One picture. [sequence] counts the pieces from 1, [decodeTime] and
     * [duration] are in [TIMESCALE] ticks, and [sample] is the picture as
     * [AnnexB.toSample] gives it.
     */
    fun fragment(
        sequence: Int,
        decodeTime: Long,
        duration: Int,
        keyframe: Boolean,
        sample: ByteArray,
    ): ByteArray = mediaFragment(
        TRACK_ID,
        sequence,
        decodeTime,
        duration,
        if (keyframe) SYNC_SAMPLE else OTHER_SAMPLE,
        sample,
    )

    companion object {
        /** Ticks per second in every time this writer takes. */
        const val TIMESCALE = 90_000
        private const val TRACK_ID = 1
    }
}

// Sample flags: a sample others depend on (a full picture, or any piece of
// sound), and one that depends on others.
internal const val SYNC_SAMPLE = 0x02000000
internal const val OTHER_SAMPLE = 0x01010000

// moof(8) + mfhd(16) + traf(8) + tfhd(16) + tfdt(20) + trun(32)
internal const val MOOF_SIZE = 100

/**
 * One sample as one fragment: a fixed-size moof, then the sample. The TV's
 * page reads a picture's flags at byte 96, so the size never changes.
 */
internal fun mediaFragment(
    trackId: Int,
    sequence: Int,
    decodeTime: Long,
    duration: Int,
    flags: Int,
    sample: ByteArray,
): ByteArray {
    val out = Boxes(MOOF_SIZE + 8 + sample.size)
    out.box("moof") {
        fullBox("mfhd", 0, 0) { u32(sequence) }
        box("traf") {
            // 0x020000: positions count from the start of this moof.
            fullBox("tfhd", 0, 0x020000) { u32(trackId) }
            fullBox("tfdt", 1, 0) { u64(decodeTime) }
            // data offset, and per sample: duration, size, flags.
            fullBox("trun", 0, 0x000701) {
                u32(1)
                u32(MOOF_SIZE + 8)
                u32(duration)
                u32(sample.size)
                u32(flags)
            }
        }
    }
    check(out.size() == MOOF_SIZE) { "moof is ${out.size()} bytes, not $MOOF_SIZE" }
    out.box("mdat") { bytes(sample) }
    return out.toByteArray()
}

/** MP4 boxes: a four-byte size, a four-letter name, then what is inside. */
internal class Boxes(capacity: Int = 1024) {
    private val out = GrowingBytes(capacity)

    fun size(): Int = out.size()
    fun toByteArray(): ByteArray = out.toByteArray()

    fun box(name: String, content: Boxes.() -> Unit) {
        val start = out.size()
        u32(0)
        fourcc(name)
        content()
        out.putInt(start, out.size() - start)
    }

    fun fullBox(name: String, version: Int, flags: Int, content: Boxes.() -> Unit) = box(name) {
        u32((version shl 24) or (flags and 0xFFFFFF))
        content()
    }

    fun u8(v: Int) = out.write(v)
    fun u16(v: Int) { out.write(v ushr 8); out.write(v) }
    fun u32(v: Int) { out.write(v ushr 24); out.write(v ushr 16); out.write(v ushr 8); out.write(v) }
    fun u64(v: Long) { u32((v ushr 32).toInt()); u32(v.toInt()) }
    fun bytes(b: ByteArray) = out.write(b, 0, b.size)

    fun fourcc(name: String) {
        require(name.length == 4)
        for (c in name) out.write(c.code)
    }

    /** The "do nothing" picture transform every MP4 header carries. */
    fun matrix() {
        u32(0x00010000); u32(0); u32(0)
        u32(0); u32(0x00010000); u32(0)
        u32(0); u32(0); u32(0x40000000)
    }

    private class GrowingBytes(capacity: Int) : ByteArrayOutputStream(capacity) {
        fun putInt(at: Int, v: Int) {
            buf[at] = (v ushr 24).toByte()
            buf[at + 1] = (v ushr 16).toByte()
            buf[at + 2] = (v ushr 8).toByte()
            buf[at + 3] = v.toByte()
        }
    }
}
