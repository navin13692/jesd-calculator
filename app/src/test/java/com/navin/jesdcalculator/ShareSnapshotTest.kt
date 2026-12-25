package com.navin.jesdcalculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Calendar
import java.util.TimeZone

class ShareSnapshotTest {
    @get:Rule val tmp = TemporaryFolder()

    private val defaults = JesdInputs("2", "8", "6", "1", "12", "650")
    private val fixedMs: Long = Calendar.getInstance(TimeZone.getDefault()).apply {
        set(2026, Calendar.DECEMBER, 24, 23, 45, 7); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test fun currentSnapshot_matchesCalculation() {
        val s = ShareSnapshot.fromCurrent(defaults, JesdMode.JESD204C_64B66B, fixedMs)!!
        assertEquals("JESD Calculator", s.title)
        assertFalse(s.isSavedConfig)
        assertEquals("12", JesdCalculator.formatNPrime(s.nPrime))
        assertEquals("31.20000 Gbps", JesdCalculator.formatGbps(s.payloadPerLaneGbps))
        assertEquals("32.17500 Gbps", JesdCalculator.formatGbps(s.laneRateGbps))
        assertEquals("64.35000 Gbps", JesdCalculator.formatGbps(s.aggregateLaneRateGbps))
        assertTrue(s.warnings.isEmpty())
        assertEquals("JESD204C · L2 M8 F6 S1 @ 650 MSPS", s.subject)
    }

    @Test fun currentSnapshot_invalidInputs_isNull() {
        assertNull(ShareSnapshot.fromCurrent(JesdInputs(l = ""), JesdMode.JESD204C_64B66B))
        assertNull(ShareSnapshot.fromCurrent(JesdInputs(m = "0"), JesdMode.JESD204B_8B10B))
    }

    @Test fun currentSnapshot_invalidNPrime_isNull_andInputsAreTrimmed() {
        // Non-integer N' and N' < N are hard errors, so nothing can be shared.
        assertNull(ShareSnapshot.fromCurrent(JesdInputs(" 2 ", "8", "5", "3", "3", "650"), JesdMode.JESD204C_8B10B))
        assertNull(ShareSnapshot.fromCurrent(JesdInputs("2", "8", "2", "1", "12", "650"), JesdMode.JESD204B_8B10B))
        val s = ShareSnapshot.fromCurrent(JesdInputs(" 2 ", "8", "6", "1", "12", "650"), JesdMode.JESD204C_8B10B)!!
        assertEquals("2", s.inputs.l)
        assertTrue(s.warnings.isEmpty())
        assertEquals("39.00000 Gbps", JesdCalculator.formatGbps(
            ShareSnapshot.fromCurrent(defaults, JesdMode.JESD204B_8B10B)!!.laneRateGbps))
    }

    @Test fun savedSnapshot_usesStoredNameAndResults() {
        val inputs = JesdInputs("2", "8", "8", "1", "12", "650") // N' = 16, valid
        val r = JesdCalculator.calculate(inputs, JesdMode.JESD204B_8B10B) as JesdResult.Ok
        val c = SavedJesdConfig.from(JesdMode.JESD204B_8B10B, inputs, r,
            name = "My \"quoted\" config", now = 1234L, id = "saved-1")
        val s = ShareSnapshot.fromSaved(c, fixedMs)
        assertTrue(s.isSavedConfig)
        assertEquals("My \"quoted\" config", s.title)
        assertEquals(s.title, s.subject)
        assertEquals(c, s.config)
        assertEquals(c.laneRateGbps, s.laneRateGbps, 0.0)
        assertEquals("16", JesdCalculator.formatNPrime(s.nPrime))
        assertTrue(s.warnings.isEmpty())
    }

    @Test fun fileNames_includeTimestampAndExtension() {
        assertEquals("jesd-result-20261224-234507.jpg", ShareSnapshot.jpegFileName(fixedMs))
        assertEquals("jesd-config-20261224-234507.json", ShareSnapshot.jsonFileName(fixedMs))
    }

    @Test fun sharedJson_ofCurrentCalculation_importsBack() {
        val s = ShareSnapshot.fromCurrent(JesdInputs("4", "8", "3", "1", "12", "1300"), JesdMode.JESD204B_8B10B, fixedMs)!!
        val json = ShareSnapshot.jsonPayload(s)
        assertTrue(json.contains("\"format\": \"jesd-calculator-configs\""))
        val target = JesdConfigStore(File(tmp.root, "a.json"))
        val r = target.importFromJson(json) as JesdConfigStore.ImportResult.Ok
        assertEquals(1, r.imported)
        val loaded = target.loadAll().single()
        assertEquals(s.config, loaded)
        assertEquals("156.00000 Gbps", JesdCalculator.formatGbps(loaded.aggregateLaneRateGbps))
        assertEquals(JesdMode.JESD204B_8B10B, loaded.mode)
    }

    @Test fun sharedJson_ofSavedConfig_keepsIdAndName_andMergesWithoutDuplicate() {
        val r = JesdCalculator.calculate(defaults, JesdMode.JESD204C_8B10B) as JesdResult.Ok
        val c = SavedJesdConfig.from(JesdMode.JESD204C_8B10B, defaults, r, name = "Lab setup · 8b/10b", id = "id-42")
        val sender = JesdConfigStore(File(tmp.root, "sender.json"))
        sender.save(c)
        val json = ShareSnapshot.jsonPayload(ShareSnapshot.fromSaved(c))
        // Same document format as Export JSON of that single entry.
        assertEquals(sender.exportToJson(listOf(c)), json)

        val receiver = JesdConfigStore(File(tmp.root, "receiver.json"))
        receiver.importFromJson(json)
        val again = receiver.importFromJson(json) as JesdConfigStore.ImportResult.Ok
        assertEquals(1, again.updated)
        assertEquals(0, again.added)
        val loaded = receiver.loadAll().single()
        assertEquals("id-42", loaded.id)
        assertEquals("Lab setup · 8b/10b", loaded.name)
        assertEquals(c, loaded)
        assertNotNull(loaded)
    }
}
