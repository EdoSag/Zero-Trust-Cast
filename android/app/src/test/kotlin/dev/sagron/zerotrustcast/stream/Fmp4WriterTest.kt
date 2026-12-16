package dev.sagron.zerotrustcast.stream

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class Fmp4WriterTest {
    private val writer = Fmp4Writer(96, 64, TestClip.sps, TestClip.pps)

    @Test
    fun `names the codec as a browser does`() {
        // Baseline profile (0x42), constraint flags and level from the SPS.
        val sps = TestClip.sps
        assertEquals(0x42, sps[1].toInt() and 0xFF)
        assertEquals("avc1.42%02X%02X".format(sps[2].toInt() and 0xFF, sps[3].toInt() and 0xFF), writer.codec)
        assertEquals("video/mp4; codecs=\"${writer.codec}\"", writer.mimeType)
    }

    @Test
    fun `the header is ftyp then moov with the stream settings inside`() {
        val init = writer.initSegment()
        val top = boxes(init, 0, init.size)
        assertEquals(listOf("ftyp", "moov"), top.map { it.first })
        val (_, moovAt, moovSize) = top[1]
        val inMoov = boxes(init, moovAt + 8, moovAt + moovSize).map { it.first }
        assertEquals(listOf("mvhd", "trak", "mvex"), inMoov)
        // The SPS and PPS are in the avcC box, each after its length.
        val text = String(init, Charsets.ISO_8859_1)
        val avcc = text.indexOf("avcC") + 4
        assertEquals(1, init[avcc].toInt())
        val spsLength = ((init[avcc + 6].toInt() and 0xFF) shl 8) or (init[avcc + 7].toInt() and 0xFF)
        assertArrayEquals(TestClip.sps, init.copyOfRange(avcc + 8, avcc + 8 + spsLength))
    }

    @Test
    fun `a piece is a moof of fixed size, then the picture`() {
        val sample = AnnexB.toSample(TestClip.pictures[0])
        val piece = writer.fragment(7, 9000L, 3000, true, sample)
        val top = boxes(piece, 0, piece.size)
        assertEquals(listOf("moof", "mdat"), top.map { it.first })
        assertEquals(100, top[0].third)
        assertEquals(7, u32(piece, 20)) // mfhd sequence
        // trun: data offset points at the picture, and the TV page reads
        // the full-picture flag at byte 96.
        assertEquals("trun", name(piece, 72))
        assertEquals(108, u32(piece, 84))
        assertEquals(3000, u32(piece, 88))
        assertEquals(sample.size, u32(piece, 92))
        assertEquals(0x02, piece[96].toInt())
        assertArrayEquals(sample, piece.copyOfRange(108, piece.size))
        val other = writer.fragment(8, 12000L, 3000, false, sample)
        assertEquals(0x01, other[96].toInt())
    }
}
