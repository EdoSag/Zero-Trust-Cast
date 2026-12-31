package dev.sagron.zerotrustcast.stream

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnexBTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun `splits on three and four byte start codes and drops padding`() {
        val data = bytes(
            0, 0, 0, 1, 0x09, 0xF0,
            0, 0, 1, 0x67, 1, 2, 3, 0, 0,
            0, 0, 0, 1, 0x65, 9, 9,
        )
        val units = AnnexB.split(data)
        assertEquals(3, units.size)
        assertArrayEquals(bytes(0x09, 0xF0), units[0])
        assertArrayEquals(bytes(0x67, 1, 2, 3), units[1])
        assertArrayEquals(bytes(0x65, 9, 9), units[2])
        assertEquals(AnnexB.NAL_AUD, AnnexB.type(units[0]))
        assertEquals(AnnexB.NAL_SPS, AnnexB.type(units[1]))
        assertTrue(AnnexB.hasKeyframe(units))
    }

    @Test
    fun `a sample keeps the picture and leaves the settings out`() {
        val units = listOf(bytes(0x09, 0xF0), bytes(0x67, 1), bytes(0x68, 2), bytes(0x65, 7, 8, 9), bytes(0x06, 5))
        val sample = AnnexB.toSample(units)
        assertArrayEquals(bytes(0, 0, 0, 4, 0x65, 7, 8, 9, 0, 0, 0, 2, 0x06, 5), sample)
        assertFalse(AnnexB.hasKeyframe(listOf(bytes(0x41, 1))))
    }

    @Test
    fun `the test clip has a picture per marker and a full picture every six`() {
        val pictures = TestClip.pictures
        assertEquals(12, pictures.size)
        val keyframes = pictures.mapIndexedNotNull { i, p -> if (AnnexB.hasKeyframe(p)) i else null }
        assertEquals(listOf(0, 6), keyframes)
    }
}
