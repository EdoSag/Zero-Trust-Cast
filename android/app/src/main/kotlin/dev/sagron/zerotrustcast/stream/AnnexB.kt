package dev.sagron.zerotrustcast.stream

/**
 * H.264 as Android's encoder writes it ("Annex B": each unit after a
 * 00 00 01 or 00 00 00 01 start code), and as an MP4 file wants it (each
 * unit after its length, four bytes).
 */
object AnnexB {
    const val NAL_SLICE_IDR = 5
    const val NAL_SPS = 7
    const val NAL_PPS = 8
    const val NAL_AUD = 9

    /** The units in [data], without their start codes. */
    fun split(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): List<ByteArray> {
        val end = offset + length
        val units = ArrayList<ByteArray>(4)
        var start = -1 // first byte of the unit being read, or -1 before the first start code
        var i = offset
        while (i + 2 < end) {
            if (data[i].toInt() == 0 && data[i + 1].toInt() == 0 && data[i + 2].toInt() == 1) {
                if (start >= 0) addUnit(units, data, start, i)
                start = i + 3
                i += 3
            } else {
                i++
            }
        }
        if (start >= 0) addUnit(units, data, start, end)
        return units
    }

    /** One unit from [from] up to [to], without the zero bytes that pad it. */
    private fun addUnit(units: MutableList<ByteArray>, data: ByteArray, from: Int, to: Int) {
        var last = to
        while (last > from && data[last - 1].toInt() == 0) last--
        if (last > from) units.add(data.copyOfRange(from, last))
    }

    fun type(unit: ByteArray): Int = unit[0].toInt() and 0x1F

    /**
     * The picture in [units] as one MP4 sample. The settings units (they
     * live in the file's header) and the frame markers are left out.
     */
    fun toSample(units: List<ByteArray>): ByteArray {
        var size = 0
        for (u in units) if (keep(u)) size += 4 + u.size
        val out = ByteArray(size)
        var at = 0
        for (u in units) {
            if (!keep(u)) continue
            out[at] = (u.size ushr 24).toByte()
            out[at + 1] = (u.size ushr 16).toByte()
            out[at + 2] = (u.size ushr 8).toByte()
            out[at + 3] = u.size.toByte()
            System.arraycopy(u, 0, out, at + 4, u.size)
            at += 4 + u.size
        }
        return out
    }

    private fun keep(unit: ByteArray): Boolean = when (type(unit)) {
        NAL_SPS, NAL_PPS, NAL_AUD -> false
        else -> true
    }

    fun hasKeyframe(units: List<ByteArray>): Boolean = units.any { type(it) == NAL_SLICE_IDR }
}
