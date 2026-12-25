package com.navin.jesdcalculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JesdCalculatorTest {
    private fun ok(i: JesdInputs, m: JesdMode = JesdMode.JESD204C_64B66B): JesdResult.Ok {
        val r = JesdCalculator.calculate(i, m)
        assertTrue("expected Ok but was $r", r is JesdResult.Ok)
        return r as JesdResult.Ok
    }
    private fun g(v: Double) = JesdCalculator.formatGbps(v)

    @Test fun screenshot1_defaults_64b66b() {
        val r = ok(JesdInputs("2", "8", "6", "1", "12", "650"))
        assertEquals("12", JesdCalculator.formatNPrime(r.nPrime))
        assertEquals("31.20000 Gbps", g(r.payloadPerLane))
        assertEquals("32.17500 Gbps", g(r.laneRate))
        assertEquals("64.35000 Gbps", g(r.aggregateLaneRate))
        assertTrue(r.warnings.isEmpty())
    }

    @Test fun screenshot2_4lanes_64b66b() {
        val r = ok(JesdInputs("4", "8", "3", "1", "12", "1300"))
        assertEquals("12", JesdCalculator.formatNPrime(r.nPrime))
        assertEquals("31.20000 Gbps", g(r.payloadPerLane))
        assertEquals("32.17500 Gbps", g(r.laneRate))
        assertEquals("128.70000 Gbps", g(r.aggregateLaneRate))
        assertTrue(r.warnings.isEmpty())
    }

    @Test fun sGreaterThanOne_halvesRates() {
        val base = ok(JesdInputs("2", "8", "6", "1", "12", "650"))
        val r = ok(JesdInputs("2", "8", "6", "2", "12", "650"))
        assertEquals("6", JesdCalculator.formatNPrime(r.nPrime))
        assertEquals("15.60000 Gbps", g(r.payloadPerLane))
        assertEquals("16.08750 Gbps", g(r.laneRate))
        assertEquals("32.17500 Gbps", g(r.aggregateLaneRate))
        assertEquals(base.payloadPerLane / 2, r.payloadPerLane, 1e-12)
        assertEquals(base.laneRate / 2, r.laneRate, 1e-12)
    }

    @Test fun jesd204c_8b10b() {
        val r = ok(JesdInputs("2", "8", "6", "1", "12", "650"), JesdMode.JESD204C_8B10B)
        assertEquals("12", JesdCalculator.formatNPrime(r.nPrime))
        assertEquals("31.20000 Gbps", g(r.payloadPerLane))
        assertEquals("39.00000 Gbps", g(r.laneRate))
        assertEquals("78.00000 Gbps", g(r.aggregateLaneRate))
        assertEquals("10 / 8", r.mode.factorText)
    }

    @Test fun jesd204b_8b10b() {
        val r = ok(JesdInputs("2", "8", "6", "1", "12", "650"), JesdMode.JESD204B_8B10B)
        assertEquals("12", JesdCalculator.formatNPrime(r.nPrime))
        assertEquals("31.20000 Gbps", g(r.payloadPerLane))
        assertEquals("39.00000 Gbps", g(r.laneRate))
        assertEquals("78.00000 Gbps", g(r.aggregateLaneRate))
    }

    @Test fun screenshot2_8b10b() {
        val r = ok(JesdInputs("4", "8", "3", "1", "12", "1300"), JesdMode.JESD204B_8B10B)
        assertEquals("31.20000 Gbps", g(r.payloadPerLane))
        assertEquals("39.00000 Gbps", g(r.laneRate))
        assertEquals("156.00000 Gbps", g(r.aggregateLaneRate))
    }

    @Test fun modesHaveCorrectFactors() {
        assertEquals(66.0 / 64.0, JesdMode.JESD204C_64B66B.encodingFactor, 1e-15)
        assertEquals(1.25, JesdMode.JESD204C_8B10B.encodingFactor, 1e-15)
        assertEquals(1.25, JesdMode.JESD204B_8B10B.encodingFactor, 1e-15)
        assertEquals(JesdMode.JESD204C_64B66B, JesdMode.entries.first())
    }

    @Test fun emptyInput_isError() {
        val r = JesdCalculator.calculate(JesdInputs(l = ""), JesdMode.JESD204C_64B66B)
        assertTrue(r is JesdResult.Error)
        assertTrue((r as JesdResult.Error).messages.any { it.startsWith("L ") })
    }

    @Test fun zeroAndNegative_areErrors() {
        val z = JesdCalculator.calculate(JesdInputs(m = "0"), JesdMode.JESD204C_64B66B) as JesdResult.Error
        assertTrue(z.messages.any { it.startsWith("M ") })
        val neg = JesdCalculator.calculate(JesdInputs(fs = "-5"), JesdMode.JESD204C_64B66B) as JesdResult.Error
        assertTrue(neg.messages.any { it.startsWith("Fs") })
    }

    @Test fun nonNumeric_isError() {
        val r = JesdCalculator.calculate(JesdInputs(f = "abc", s = "."), JesdMode.JESD204B_8B10B)
        assertTrue(r is JesdResult.Error)
        assertEquals(2, (r as JesdResult.Error).messages.size)
    }

    @Test fun fractionalLaneCount_isError() {
        val r = JesdCalculator.calculate(JesdInputs(l = "2.5"), JesdMode.JESD204C_64B66B)
        assertTrue(r is JesdResult.Error)
    }

    @Test fun fractionalFs_allowed() {
        val r = ok(JesdInputs(fs = "650.5"))
        assertEquals(31.224, r.payloadPerLane, 1e-9)
    }

    @Test fun nPrimeLessThanN_warns() {
        // N' = 8*2*2/(8*1) = 4 < 12
        val r = ok(JesdInputs("2", "8", "2", "1", "12", "650"))
        assertEquals("4", JesdCalculator.formatNPrime(r.nPrime))
        assertTrue(r.warnings.any { it.contains("less than N") })
    }

    @Test fun nPrimeNotInteger_warns() {
        // N' = 8*2*5/(8*3) = 3.3333...
        val r = ok(JesdInputs("2", "8", "5", "3", "3", "650"))
        assertEquals("3.3333", JesdCalculator.formatNPrime(r.nPrime))
        assertTrue(r.warnings.any { it.contains("not an integer") })
    }

    @Test fun formatNPrime_trimsZeros() {
        assertEquals("16", JesdCalculator.formatNPrime(16.0))
        assertEquals("12.5", JesdCalculator.formatNPrime(12.5))
        assertFalse(JesdCalculator.formatNPrime(10.0 / 3).contains("e"))
    }
}
