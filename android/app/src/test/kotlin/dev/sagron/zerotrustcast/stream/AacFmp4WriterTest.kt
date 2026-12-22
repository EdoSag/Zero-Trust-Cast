package dev.sagron.zerotrustcast.stream

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AacFmp4WriterTest {
    private val config = AacFmp4Writer.lcConfig(48_000, 2)
    private val writer = AacFmp4Writer(48_000, 2, config)

    @Test
    fun `the AAC settings for 48 kHz stereo`() {
        // Object type 2 (LC), rate index 3 (48 kHz), 2 channels.
        assertArrayEquals(byteArrayOf(0x11, 0x90.toByte()), config)
        assertEquals("audio/mp4; codecs=\"mp4a.40.2\"", writer.mimeType)
    }

    @Test
    fun `the header is a sound track that says AAC`() {
        val init = writer.initSegment()
        val top = boxes(init)
        assertEquals(listOf("ftyp", "moov"), top.map { it.first })
        assertEquals(init.size, top.sumOf { it.second })
        val text = String(init, Charsets.ISO_8859_1)
        for (name in listOf("soun", "smhd", "mp4a", "esds", "mvex", "trex")) assertTrue(name, text.contains(name))
        // The AudioSpecificConfig sits in the esds, after its 0x05 tag.
        val at = text.indexOf("esds")
        val tail = init.copyOfRange(at, init.size)
        val tag = (0 until tail.size - 3).first { tail[it] == 0x05.toByte() && tail[it + 1] == 2.toByte() }
        assertArrayEquals(config, tail.copyOfRange(tag + 2, tag + 4))
        // The es descriptor's length covers what follows it in the esds.
        val esdsSize = u32(init, at - 4)
        val esStart = at + 8 // after the name, version and flags
        assertEquals(0x03, init[esStart].toInt())
        assertEquals(esdsSize - 12 - 2, init[esStart + 1].toInt())
    }

    @Test
    fun `a piece of sound is one sample at its time`() {
        val frame = ByteArray(371) { 5 }
        val piece = writer.fragment(7, 96_000L, frame)
        assertEquals(listOf("moof", "mdat"), boxes(piece).map { it.first })
        assertEquals(100 + 8 + frame.size, piece.size)
        // Every piece of sound stands on its own.
        assertEquals(0x02, piece[96].toInt())
        assertArrayEquals(frame, piece.copyOfRange(108, piece.size))
    }

    private fun u32(b: ByteArray, at: Int) =
        ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
            ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

    private fun boxes(b: ByteArray): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        var at = 0
        while (at < b.size) {
            val size = u32(b, at)
            out.add(String(b, at + 4, 4, Charsets.ISO_8859_1) to size)
            at += size
        }
        return out
    }
}
