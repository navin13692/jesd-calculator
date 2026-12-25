package com.navin.jesdcalculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JesdFrameMapperTest {
    private fun valid(l: Int, m: Int, f: Int, s: Int, n: Int): FrameMappingResult.ValidMapping {
        val r = JesdFrameMapper.map(l, m, f, s, n)
        assertTrue("expected valid mapping but was $r", r is FrameMappingResult.ValidMapping)
        return r as FrameMappingResult.ValidMapping
    }
    private fun labels(v: FrameMappingResult.ValidMapping, lane: Int, oct: Int) =
        v.lanes[lane].octets[oct].segments.map { it.label }

    @Test fun screenshot1_L2_M8_F6() {
        val v = valid(2, 8, 6, 1, 12)
        assertEquals(12, v.nPrime)
        assertEquals(0, v.hd)
        assertEquals(0, v.tailBits)
        assertEquals(2, v.lanes.size)
        v.lanes.forEach { assertEquals(6, it.octets.size) }
        assertEquals(listOf("M0 S0 [11:4]"), labels(v, 0, 0))
        assertEquals(listOf("M0 S0 [3:0]", "M1 S0 [11:8]"), labels(v, 0, 1))
        assertEquals(listOf("M1 S0 [7:0]"), labels(v, 0, 2))
        assertEquals(listOf("M2 S0 [11:4]"), labels(v, 0, 3))
        assertEquals(listOf("M2 S0 [3:0]", "M3 S0 [11:8]"), labels(v, 0, 4))
        assertEquals(listOf("M3 S0 [7:0]"), labels(v, 0, 5))
        assertEquals(listOf("M4 S0 [11:4]"), labels(v, 1, 0))
        assertEquals(listOf("M7 S0 [7:0]"), labels(v, 1, 5))
        // segment bit counts
        val split = v.lanes[0].octets[1].segments
        assertEquals(4, split[0].bitCount)
        assertEquals(4, split[1].bitCount)
    }

    @Test fun screenshot2_L4_M8_F3() {
        val v = valid(4, 8, 3, 1, 12)
        assertEquals(12, v.nPrime)
        assertEquals(0, v.hd)
        assertEquals(4, v.lanes.size)
        v.lanes.forEach { assertEquals(3, it.octets.size) }
        for (lane in 0 until 4) {
            val convs = v.lanes[lane].octets.flatMap { it.segments }.map { it.converterIndex }.toSet()
            assertEquals(setOf(2 * lane, 2 * lane + 1), convs)
        }
        assertEquals(listOf("M0 S0 [11:4]"), labels(v, 0, 0))
        assertEquals(listOf("M0 S0 [3:0]", "M1 S0 [11:8]"), labels(v, 0, 1))
        assertEquals(listOf("M1 S0 [7:0]"), labels(v, 0, 2))
        assertEquals(listOf("M6 S0 [11:4]"), labels(v, 3, 0))
        assertEquals(listOf("M7 S0 [7:0]"), labels(v, 3, 2))
    }

    @Test fun tailBits_L2_M2_F2_N12() {
        val v = valid(2, 2, 2, 1, 12)
        assertEquals(16, v.nPrime)
        assertEquals(4, v.tailBits)
        assertEquals(0, v.hd)
        assertEquals(listOf("M0 S0 [11:4]"), labels(v, 0, 0))
        assertEquals(listOf("M0 S0 [3:0]", "M0 S0 T[3:0]"), labels(v, 0, 1))
        assertTrue(v.lanes[0].octets[1].segments[1].isTail)
        assertEquals("T", v.lanes[0].octets[1].segments[1].chipTitle)
        assertEquals(listOf("M1 S0 [3:0]", "M1 S0 T[3:0]"), labels(v, 1, 1))
    }

    @Test fun multiSamplePerFrame_S2() {
        val v = valid(2, 2, 4, 2, 16)
        assertEquals(16, v.nPrime)
        assertEquals(0, v.hd)
        val lane0 = v.lanes[0].octets.flatMap { it.segments }.map { it.converterIndex to it.sampleIndex }.distinct()
        val lane1 = v.lanes[1].octets.flatMap { it.segments }.map { it.converterIndex to it.sampleIndex }.distinct()
        assertEquals(listOf(0 to 0, 0 to 1), lane0)
        assertEquals(listOf(1 to 0, 1 to 1), lane1)
        assertEquals(listOf("M0 S0 [15:8]"), labels(v, 0, 0))
        assertEquals(listOf("M0 S0 [7:0]"), labels(v, 0, 1))
        assertEquals(listOf("M0 S1 [15:8]"), labels(v, 0, 2))
        assertEquals(listOf("M0 S1 [7:0]"), labels(v, 0, 3))
    }

    @Test fun highDensity_L4_M2_F1_N16() {
        val v = valid(4, 2, 1, 1, 16)
        assertEquals(16, v.nPrime)
        assertEquals(1, v.hd)
        assertEquals(listOf("M0 S0 [15:8]"), labels(v, 0, 0))
        assertEquals(listOf("M0 S0 [7:0]"), labels(v, 1, 0))
        assertEquals(listOf("M1 S0 [15:8]"), labels(v, 2, 0))
        assertEquals(listOf("M1 S0 [7:0]"), labels(v, 3, 0))
    }

    @Test fun bitBreakdown_msbFirst() {
        val v = valid(2, 8, 6, 1, 12)
        val bits = v.lanes[0].octets[1].bits
        assertEquals(8, bits.size)
        assertEquals((7 downTo 0).toList(), bits.map { it.octetBit })
        assertEquals(listOf("M0 S0 [3]", "M0 S0 [2]", "M0 S0 [1]", "M0 S0 [0]",
            "M1 S0 [11]", "M1 S0 [10]", "M1 S0 [9]", "M1 S0 [8]"), bits.map { it.label })
    }

    @Test fun everyBitAccountedFor() {
        val v = valid(3, 4, 5, 1, 14) // N' = 8*3*5/4 = 30, tail 16
        assertEquals(30, v.nPrime)
        assertEquals(16, v.tailBits)
        val total = v.lanes.sumOf { l -> l.octets.sumOf { o -> o.segments.sumOf { it.bitCount } } }
        assertEquals(8 * 3 * 5, total)
    }

    @Test fun fractionalNPrime_invalid() {
        // 8*1*1/(3*1) = 2.67
        val r = JesdFrameMapper.map(1, 3, 1, 1, 2)
        assertTrue(r is FrameMappingResult.InvalidMapping)
        assertTrue((r as FrameMappingResult.InvalidMapping).reason.contains("not an integer"))
    }

    @Test fun nPrimeLessThanN_invalid() {
        // N' = 8*2*2/(8*1) = 4 < 12
        val r = JesdFrameMapper.map(2, 8, 2, 1, 12)
        assertTrue(r is FrameMappingResult.InvalidMapping)
        assertTrue((r as FrameMappingResult.InvalidMapping).reason.contains("less than N"))
    }

    @Test fun invalidInputs_and_sizeCap() {
        assertTrue(JesdFrameMapper.map(0, 8, 6, 1, 12) is FrameMappingResult.InvalidMapping)
        assertTrue(JesdFrameMapper.map(JesdInputs(l = "abc")) is FrameMappingResult.InvalidMapping)
        assertTrue(JesdFrameMapper.map(JesdInputs(f = "")) is FrameMappingResult.InvalidMapping)
        assertTrue(JesdFrameMapper.map(65, 8, 6, 1, 12) is FrameMappingResult.InvalidMapping)
        assertTrue(JesdFrameMapper.map(2, 8, 65, 1, 12) is FrameMappingResult.InvalidMapping)
        // string inputs from the UI
        val ok = JesdFrameMapper.map(JesdInputs("2", "8", "6", "1", "12", "650"))
        assertTrue(ok is FrameMappingResult.ValidMapping)
    }
}
