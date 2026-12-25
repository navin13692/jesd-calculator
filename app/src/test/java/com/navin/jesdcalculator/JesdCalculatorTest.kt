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
        // N = 6 so that N' = 6 (with S = 2) is still >= N and the configuration stays valid.
        val r = ok(JesdInputs("2", "8", "6", "2", "6", "650"))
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
        assertEquals(41.632, r.payloadPerLane, 1e-9)
    }

    private fun err(i: JesdInputs, m: JesdMode = JesdMode.JESD204C_64B66B): JesdResult.Error {
        val r = JesdCalculator.calculate(i, m)
        assertTrue("expected Error but was $r", r is JesdResult.Error)
        return r as JesdResult.Error
    }

    @Test fun defaults_areValid_andUseNPrimeInput() {
        val d = JesdInputs.DEFAULT
        // Defaults: L=2, M=8, F=8, S=1, N'=16 -> 8*2*8 = 128 = 8*1*16
        assertEquals("16", d.nPrime)
        assertEquals("8", d.f)
        assertTrue(d.nPrime in JesdCalculator.N_PRIME_OPTIONS)
        val r = ok(d)
        assertEquals(16.0, r.nPrime, 0.0)
        assertEquals("41.60000 Gbps", g(r.payloadPerLane))
        assertEquals("42.90000 Gbps", g(r.laneRate))
        assertEquals("85.80000 Gbps", g(r.aggregateLaneRate))
    }

    @Test fun nPrimeInput_validFraming_computesExactLaneRates() {
        // 8*2*6 = 96 = 8*1*12
        val r = ok(JesdInputs("2", "8", "6", "1", "12", "650"))
        assertEquals(12.0, r.nPrime, 0.0)
        assertEquals("31.20000 Gbps", g(r.payloadPerLane))
        assertEquals("32.17500 Gbps", g(r.laneRate))
        assertEquals("64.35000 Gbps", g(r.aggregateLaneRate))
        // Equivalent payload formula (M × N' × Fs) / (L × 1000)
        assertEquals((8.0 * 12.0 * 650.0) / (2.0 * 1000.0), r.payloadPerLane, 1e-12)
        // Tail-bit case of the old model: N' = 16 is now simply the input. 8*2*8 = 128 = 8*1*16
        val t16 = ok(JesdInputs("2", "8", "8", "1", "16", "650"), JesdMode.JESD204B_8B10B)
        assertEquals(16.0, t16.nPrime, 0.0)
        assertEquals("41.60000 Gbps", g(t16.payloadPerLane))
        assertEquals("52.00000 Gbps", g(t16.laneRate))
        assertEquals("104.00000 Gbps", g(t16.aggregateLaneRate))
        // S = 2: 8*1*3 = 24 = 2*2*6
        assertEquals(6.0, ok(JesdInputs("1", "2", "3", "2", "6", "100")).nPrime, 0.0)
    }

    @Test fun framingMismatch_integerNPrimeExists_isHardError_andSuggestsNPrime() {
        // Old N' < N case: 8*2*2 = 32, M*S = 8, so N' must be 4, not 12.
        val e = err(JesdInputs("2", "8", "2", "1", "12", "650"))
        assertEquals(JesdErrorKind.FRAMING_MISMATCH, e.kind)
        assertEquals("Invalid Configuration — Framing Mismatch", e.title)
        assertTrue(e.messages.toString(), e.messages.any { it.contains("8 × L × F = 32") && it.contains("M × S × N' = 96") })
        assertTrue(e.messages.toString(), e.messages.any { it.contains("N' must be 4") })
        // Old tail-bit case: N = 12 entered where N' = 16 is required.
        val e2 = err(JesdInputs("2", "8", "8", "1", "12", "650"))
        assertEquals(JesdErrorKind.FRAMING_MISMATCH, e2.kind)
        assertTrue(e2.messages.any { it.contains("N' must be 16") })
    }

    @Test fun framingMismatch_notDivisible_isHardError() {
        // 8*2*5 = 80, M*S = 24: 80/24 = 3.33, and N' = 3 gives 72.
        val e = err(JesdInputs("2", "8", "5", "3", "3", "650"))
        assertEquals(JesdErrorKind.FRAMING_MISMATCH, e.kind)
        assertEquals("Invalid Configuration — Framing Mismatch", e.title)
        assertTrue(e.messages.toString(), e.messages.any { it.contains("8 × L × F = 80") && it.contains("M × S × N' = 72") })
        assertTrue(e.messages.toString(), e.messages.any { it.contains("not divisible by M × S = 24") })
        assertFalse(e.messages.any { it.contains("must be") })
    }

    @Test fun framingMismatch_inEveryMode_isHardError() {
        for (m in JesdMode.entries) {
            val e = err(JesdInputs("1", "3", "1", "1", "2", "100"), m)
            assertEquals(JesdErrorKind.FRAMING_MISMATCH, e.kind)
        }
    }

    @Test fun fLimit_256_isValid_257_isHardError() {
        // L=1, M=1, S=1, F=256 -> N' = 8*256 = 2048
        val r = ok(JesdInputs("1", "1", "256", "1", "2048", "100"))
        assertEquals("204.80000 Gbps", g(r.payloadPerLane))
        assertEquals("211.20000 Gbps", g(r.laneRate))
        val e = err(JesdInputs("1", "1", "257", "1", "2056", "100"))
        assertEquals(JesdErrorKind.F_EXCEEDS_LIMIT, e.kind)
        assertEquals("Invalid Configuration — F exceeds 256", e.title)
        assertTrue(e.messages.toString(), e.messages.any { it.contains("JESD204 limits F (octets per frame) to 1–256") })
        // F limit is checked even if the framing also mismatches.
        assertEquals(JesdErrorKind.F_EXCEEDS_LIMIT, err(JesdInputs("2", "8", "300", "1", "12", "650")).kind)
        // Very large F (beyond Double integer precision) is still caught.
        assertEquals(JesdErrorKind.F_EXCEEDS_LIMIT, err(JesdInputs("1", "1", "9007199254740993", "1", "1", "100")).kind)
        // F < 1 is an invalid input.
        assertEquals(JesdErrorKind.INVALID_INPUT, err(JesdInputs(f = "0")).kind)
    }

    @Test fun largeWholeInputs_framingCheckIsExact() {
        // Values beyond 2^53 where Double arithmetic would lose integer precision.
        val big = "9007199254740993" // 2^53 + 1
        val e = err(JesdInputs(big, "7", "1", "1", "1", "100"))
        assertEquals(JesdErrorKind.FRAMING_MISMATCH, e.kind)
        // 8 * big * 1 = 72057594037927944 ; with M = 8, N' = big: 8 * big -> equal, valid.
        val r = ok(JesdInputs(big, "8", "1", "1", big, "100"))
        assertEquals(big.toDouble(), r.nPrime, 0.0)
    }

    @Test fun invalidInputs_areHardErrors_withTitle() {
        val e = err(JesdInputs(l = ""))
        assertEquals(JesdErrorKind.INVALID_INPUT, e.kind)
        assertEquals("Invalid Configuration", e.title)
        val z = err(JesdInputs(nPrime = "0"))
        assertEquals(JesdErrorKind.INVALID_INPUT, z.kind)
        assertTrue(z.messages.any { it.startsWith("N' ") })
        assertEquals(JesdErrorKind.INVALID_INPUT, err(JesdInputs(nPrime = "12.5")).kind)
        assertEquals(JesdErrorKind.INVALID_INPUT, err(JesdInputs(nPrime = "")).kind)
        assertEquals(JesdErrorKind.INVALID_INPUT, err(JesdInputs(f = "1.5")).kind)
        assertEquals(JesdErrorKind.INVALID_INPUT, err(JesdInputs(s = "-1")).kind)
    }

    @Test fun tooLargeRates_areHardError() {
        val e = err(JesdInputs("1", "1", "1", "1", "8", "1e308"))
        assertEquals(JesdErrorKind.TOO_LARGE, e.kind)
    }

    @Test fun errorResults_carryNoComputedValues() {
        // JesdResult.Error has no nPrime / lane rate / payload / aggregate fields at all.
        val fields = JesdResult.Error::class.java.declaredFields.map { it.name }
        for (name in listOf("nPrime", "laneRate", "payloadPerLane", "aggregateLaneRate")) {
            assertFalse("Error must not carry $name", fields.contains(name))
        }
        val r: JesdResult = JesdCalculator.calculate(JesdInputs("2", "8", "5", "3", "3", "650"), JesdMode.JESD204C_64B66B)
        assertFalse(r is JesdResult.Ok)
    }

    @Test fun nPrimeDropdownOptions_areExactly_8_12_16_24_32() {
        assertEquals(listOf("8", "12", "16", "24", "32"), JesdCalculator.N_PRIME_OPTIONS)
    }

    @Test fun importedNPrime_outsideDropdownOptions_isValidatedNormally() {
        // Legacy configs may carry N' values that are not in the dropdown (e.g. 14, 20, 10).
        // 8*7*4 = 224 = 4*4*14
        val r = ok(JesdInputs("7", "4", "4", "4", "14", "100"))
        assertEquals(14.0, r.nPrime, 0.0)
        assertFalse(JesdCalculator.formatNPrime(r.nPrime) in JesdCalculator.N_PRIME_OPTIONS)
        // 8*1*5 = 40 = 2*1*20
        assertEquals(20.0, ok(JesdInputs("1", "2", "5", "1", "20", "100")).nPrime, 0.0)
        // Invalid legacy value still yields the hard framing error.
        assertEquals(JesdErrorKind.FRAMING_MISMATCH, err(JesdInputs("2", "8", "6", "1", "10", "650")).kind)
    }

    @Test fun formatNPrime_trimsZeros() {
        assertEquals("16", JesdCalculator.formatNPrime(16.0))
        assertEquals("12.5", JesdCalculator.formatNPrime(12.5))
        assertFalse(JesdCalculator.formatNPrime(10.0 / 3).contains("e"))
    }
}
