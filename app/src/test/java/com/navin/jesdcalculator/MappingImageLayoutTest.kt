package com.navin.jesdcalculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class MappingImageLayoutTest {
    private val fixedMs: Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 25, 16, 5, 9); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun mapping(l: Int, m: Int, f: Int, s: Int, n: Int) =
        JesdFrameMapper.map(l, m, f, s, n) as FrameMappingResult.ValidMapping

    @Test fun fileName_hasTimestampAndJpgExtension() {
        assertEquals("jesd-mapping-20261225-160509.jpg", MappingImageLayout.fileName(fixedMs))
    }

    @Test fun smallTable_hasPositiveDimensions_andWideColumns() {
        val lay = MappingImageLayout.compute(mapping(4, 2, 1, 1, 16))
        assertEquals(MappingImageLayout.MAX_OCTET_COL_W, lay.octetColW)
        assertEquals(2 * MappingImageLayout.PAD + MappingImageLayout.LANE_COL_W + 1 * MappingImageLayout.MAX_OCTET_COL_W, lay.width)
        assertTrue(lay.height > 0)
        assertEquals(1f, lay.scale)
        assertEquals(4, lay.rowHeights.size)
    }

    @Test fun screenshotCases_fitAllLanesAndOctets() {
        for ((l, m, f) in listOf(Triple(2, 8, 6), Triple(4, 8, 3))) {
            val mp = mapping(l, m, f, 1, 12)
            val lay = MappingImageLayout.compute(mp)
            assertEquals(l, lay.rowHeights.size)
            assertEquals(2 * MappingImageLayout.PAD + MappingImageLayout.LANE_COL_W + f * lay.octetColW, lay.width)
            assertTrue(lay.octetColW in MappingImageLayout.MIN_OCTET_COL_W..MappingImageLayout.MAX_OCTET_COL_W)
            val tableH = MappingImageLayout.TABLE_HEADER_H + lay.rowHeights.sum()
            assertTrue(lay.height > tableH + MappingImageLayout.HEADER_H + MappingImageLayout.SUMMARY_H)
        }
    }

    @Test fun octetColumns_areWideEnoughForSideBySideSplits() {
        assertTrue(MappingImageLayout.MIN_OCTET_COL_W >= 220)
        assertTrue(MappingImageLayout.MAX_OCTET_COL_W <= 240)
    }

    @Test fun dimensions_growWithLAndF() {
        val small = MappingImageLayout.compute(2, 3, 2, false)
        val moreF = MappingImageLayout.compute(2, 6, 2, false)
        val moreL = MappingImageLayout.compute(8, 3, 2, false)
        assertTrue(moreF.width > small.width)
        assertTrue(moreL.height > small.height)
        assertEquals(small.width, moreL.width)
    }

    @Test fun rowHeight_isUniformAndCompact_evenForSplitOctets() {
        // Screenshot 1 has split octets (e.g. M0 S0 [3:0] + M1 S0 [11:8]).
        val split = mapping(2, 8, 6, 1, 12)
        assertTrue(split.lanes[0].octets[1].segments.size == 2)
        val lay = MappingImageLayout.compute(split)
        assertTrue(lay.rowHeights.all { it == MappingImageLayout.ROW_H })
        // Many segments in one octet (N = 1) still keeps the same compact row height.
        val dense = MappingImageLayout.compute(mapping(1, 8, 1, 1, 1))
        assertEquals(listOf(MappingImageLayout.ROW_H), dense.rowHeights)
        // Split octet across two converters (N' = 16)
        val tail = MappingImageLayout.compute(mapping(2, 2, 2, 1, 16))
        assertTrue(tail.rowHeights.all { it == MappingImageLayout.ROW_H })
    }

    @Test fun segmentWidths_areProportionalToBitCount_andFillTheCell() {
        val mp = mapping(2, 8, 6, 1, 12)
        val split = mp.lanes[0].octets[1]
        assertEquals(listOf(4, 4), split.segments.map { it.bitCount })
        val inner = 200f
        val w = MappingImageLayout.segmentWidths(split.segments.map { it.bitCount }, inner)
        assertEquals(100f, w[0], 1e-4f)
        assertEquals(100f, w[1], 1e-4f)
        assertEquals(inner, w.sum(), 1e-3f)

        val uneven = MappingImageLayout.segmentWidths(listOf(6, 2), inner)
        assertEquals(150f, uneven[0], 1e-4f)
        assertEquals(50f, uneven[1], 1e-4f)

        val single = MappingImageLayout.segmentWidths(listOf(8), inner)
        assertEquals(listOf(inner), single)

        // Split octet: M0 S0 [7:0] fills the octet for N' = 16
        val t = mapping(2, 2, 2, 1, 16).lanes[0].octets[1]
        assertEquals(listOf(8), t.segments.map { it.bitCount })
        assertEquals(listOf("M0 S0 [7:0]"), t.segments.map { it.label })
    }

    @Test fun fEquals256_mappingImageLayout_isScaledWithinBitmapLimits() {
        val mp = mapping(1, 1, 256, 1, 2048)
        assertEquals(256, mp.f)
        val lay = MappingImageLayout.compute(mp)
        assertTrue(lay.pixelWidth in 1..MappingImageLayout.MAX_DIMENSION)
        assertTrue(lay.pixelHeight in 1..MappingImageLayout.MAX_DIMENSION)
        assertTrue(lay.pixelWidth.toLong() * lay.pixelHeight.toLong() <= MappingImageLayout.MAX_PIXELS)
    }

    @Test fun maxSizeTable_isScaledWithinBitmapLimits_andNeverZero() {
        val lay = MappingImageLayout.compute(64, 64, 64, true)
        assertTrue(lay.width > 0 && lay.height > 0)
        assertTrue(lay.scale <= 1f)
        assertTrue(lay.pixelWidth in 1..MappingImageLayout.MAX_DIMENSION)
        assertTrue(lay.pixelHeight in 1..MappingImageLayout.MAX_DIMENSION)
        assertTrue(lay.pixelWidth.toLong() * lay.pixelHeight.toLong() <= MappingImageLayout.MAX_PIXELS)
    }

    @Test fun degenerateInputs_stillProduceValidSize() {
        val lay = MappingImageLayout.compute(0, 0, 0, false)
        assertTrue(lay.width > 0 && lay.height > 0)
        assertTrue(lay.pixelWidth > 0 && lay.pixelHeight > 0)
        assertEquals(1, lay.rowHeights.size)
    }

    @Test fun legendRows_wrapForManyConverters() {
        val few = MappingImageLayout.compute(2, 6, 4, false)
        val many = MappingImageLayout.compute(2, 6, 60, true)
        assertEquals(1, few.legendRows)
        assertTrue(many.legendRows > 1)
        assertTrue(many.height > few.height)
    }
}
