package dev.sagron.zerotrustcast.stream

/** The test clip in src/test/resources, cut into pictures. */
object TestClip {
    val bytes: ByteArray by lazy {
        TestClip::class.java.getResourceAsStream("/frames.h264")!!.use { it.readBytes() }
    }

    val units: List<ByteArray> by lazy { AnnexB.split(bytes) }

    val sps: ByteArray get() = units.first { AnnexB.type(it) == AnnexB.NAL_SPS }
    val pps: ByteArray get() = units.first { AnnexB.type(it) == AnnexB.NAL_PPS }

    /** The units of each picture: everything from one frame marker to the next. */
    val pictures: List<List<ByteArray>> by lazy {
        val out = ArrayList<MutableList<ByteArray>>()
        for (u in units) {
            if (AnnexB.type(u) == AnnexB.NAL_AUD || out.isEmpty()) out.add(ArrayList())
            out.last().add(u)
        }
        out
    }
}

internal fun u32(b: ByteArray, at: Int): Int =
    ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
        ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

internal fun name(b: ByteArray, at: Int): String = String(b, at, 4, Charsets.US_ASCII)

/** The boxes directly inside [from] until [to]: name to (start, size). */
internal fun boxes(b: ByteArray, from: Int, to: Int): List<Triple<String, Int, Int>> {
    val out = ArrayList<Triple<String, Int, Int>>()
    var at = from
    while (at < to) {
        val size = u32(b, at)
        require(size >= 8 && at + size <= to) { "bad box at $at: $size" }
        out.add(Triple(name(b, at + 4), at, size))
        at += size
    }
    return out
}
