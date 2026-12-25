package com.navin.jesdcalculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JesdConfigStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun store() = JesdConfigStore(File(tmp.root, JesdConfigStore.FILE_NAME))

    private fun entry(
        inputs: JesdInputs, mode: JesdMode = JesdMode.JESD204C_64B66B,
        name: String? = null, at: Long = 1_000L, id: String = java.util.UUID.randomUUID().toString(),
    ): SavedJesdConfig {
        val r = JesdCalculator.calculate(inputs, mode) as JesdResult.Ok
        return SavedJesdConfig.from(mode, inputs, r, name, at, id)
    }

    private val defaults = JesdInputs("2", "8", "6", "1", "12", "650")

    @Test fun suggestedName_matchesExample() {
        assertEquals("JESD204C · L2 M8 F6 S1 @ 650 MSPS",
            SavedJesdConfig.suggestedName(JesdMode.JESD204C_64B66B, defaults))
        assertEquals("JESD204B · L4 M8 F3 S1 @ 1300 MSPS",
            SavedJesdConfig.suggestedName(JesdMode.JESD204B_8B10B, JesdInputs("4", "8", "3", "1", "12", "1300")))
    }

    @Test fun loadAll_whenNoFile_isEmpty() {
        assertTrue(store().loadAll().isEmpty())
    }

    @Test fun saveAndLoad_roundTripThroughFile() {
        val a = entry(defaults, name = "Default", at = 100)
        val b = entry(JesdInputs("4", "8", "3", "1", "12", "1300"), JesdMode.JESD204B_8B10B, at = 200)
        val s1 = store()
        s1.save(a); s1.save(b)
        assertTrue(File(tmp.root, JesdConfigStore.FILE_NAME).exists())

        // New store instance = simulated app restart
        val loaded = store().loadAll()
        assertEquals(2, loaded.size)
        assertEquals(b, loaded[0]) // newest first
        assertEquals(a, loaded[1])
        assertEquals("32.17500 Gbps", JesdCalculator.formatGbps(loaded[1].laneRateGbps))
        assertEquals("64.35000 Gbps", JesdCalculator.formatGbps(loaded[1].aggregateLaneRateGbps))
        assertEquals("156.00000 Gbps", JesdCalculator.formatGbps(loaded[0].aggregateLaneRateGbps))
        assertEquals(JesdMode.JESD204B_8B10B, loaded[0].mode)
    }

    @Test fun save_sameId_replacesInsteadOfDuplicating() {
        val s = store()
        val a = entry(defaults, name = "v1", id = "same")
        s.save(a)
        s.save(a.copy(name = "v2"))
        val all = s.loadAll()
        assertEquals(1, all.size)
        assertEquals("v2", all[0].name)
    }

    @Test fun delete_removesOnlyThatEntry() {
        val s = store()
        val a = entry(defaults, at = 1, id = "a")
        val b = entry(defaults, at = 2, id = "b")
        s.save(a); s.save(b)
        val after = s.delete("a")
        assertEquals(listOf("b"), after.map { it.id })
        assertEquals(listOf("b"), store().loadAll().map { it.id })
        s.delete("missing")
        assertEquals(1, store().loadAll().size)
    }

    @Test fun exportImport_roundTrip_withSpecialCharactersInNames() {
        val weird = "Quote \" backslash \\ newline \n tab \t · 66/64 日本語 😀 {[]}:, "
        val a = entry(defaults, name = weird, at = 10, id = "x1")
        val b = entry(JesdInputs("2", "8", "6", "3", "4", "650.5"), JesdMode.JESD204C_8B10B, name = "B", at = 20, id = "x2")
        val json = store().exportToJson(listOf(a, b))

        val target = JesdConfigStore(File(tmp.newFolder(), "other.json"))
        val r = target.importFromJson(json) as JesdConfigStore.ImportResult.Ok
        assertEquals(2, r.added)
        assertEquals(0, r.updated)
        assertEquals(2, r.imported)
        val loaded = target.loadAll()
        assertEquals(setOf(a, b), loaded.toSet())
        assertEquals(weird, loaded.first { it.id == "x1" }.name)
    }

    @Test fun import_mergesById_withoutDuplicates() {
        val s = store()
        s.save(entry(defaults, name = "old", at = 1, id = "dup"))
        s.save(entry(defaults, name = "keep", at = 2, id = "keep"))
        val incoming = store().exportToJson(listOf(
            entry(defaults, name = "new", at = 3, id = "dup"),
            entry(defaults, name = "fresh", at = 4, id = "fresh"),
        ))
        val r = s.importFromJson(incoming) as JesdConfigStore.ImportResult.Ok
        assertEquals(1, r.added)
        assertEquals(1, r.updated)
        val all = s.loadAll()
        assertEquals(3, all.size)
        assertEquals("new", all.first { it.id == "dup" }.name)
    }

    @Test fun import_acceptsBareArray() {
        val a = entry(defaults, id = "bare")
        val full = store().exportToJson(listOf(a))
        val arr = full.substring(full.indexOf('['), full.lastIndexOf(']') + 1)
        val r = store().importFromJson(arr) as JesdConfigStore.ImportResult.Ok
        assertEquals(1, r.added)
        assertEquals(a, store().loadAll().single())
    }

    @Test fun import_skipsInvalidEntriesButKeepsValidOnes() {
        val a = entry(defaults, id = "ok")
        val json = """{"format":"jesd-calculator-configs","configs":[
            {"id":"bad","mode":"NOT_A_MODE","inputs":{"l":"2"}},
            {"id":"ok","mode":"JESD204C_64B66B","savedAtEpochMs":5,
             "inputs":{"l":2,"m":8,"f":6,"s":1,"n":12,"fs":650}}
        ]}"""
        val r = store().importFromJson(json) as JesdConfigStore.ImportResult.Ok
        assertEquals(1, r.added)
        assertEquals(1, r.skipped)
        val loaded = store().loadAll().single()
        assertEquals(a.id, loaded.id)
        // Results were missing in the file, so they were recomputed.
        assertEquals("32.17500 Gbps", JesdCalculator.formatGbps(loaded.laneRateGbps))
    }

    @Test fun malformedJson_returnsError_andDoesNotChangeStore() {
        val s = store()
        s.save(entry(defaults, id = "keep"))
        val bad = listOf("", "   ", "{not json", "{\"configs\": [", "[1, 2,", "42",
            "{\"configs\": \"nope\"}", "{\"format\":\"other-app\",\"configs\":[]}",
            "{\"configs\":[{\"id\":\"x\"}]}")
        for (b in bad) {
            val r = s.importFromJson(b)
            assertTrue("expected error for: $b but was $r", r is JesdConfigStore.ImportResult.Error)
            assertTrue((r as JesdConfigStore.ImportResult.Error).message.isNotBlank())
        }
        assertEquals(listOf("keep"), s.loadAll().map { it.id })
    }

    @Test fun corruptStorageFile_loadsAsEmptyWithoutCrashing() {
        File(tmp.root, JesdConfigStore.FILE_NAME).writeText("garbage {{{")
        assertTrue(store().loadAll().isEmpty())
        // Saving afterwards recovers the file.
        store().save(entry(defaults, id = "n"))
        assertEquals(1, store().loadAll().size)
    }

    @Test fun miniJson_parsesEscapesAndNumbers() {
        val v = MiniJson.parse("""{"a":"\u00b7 \"q\" \\ \n","b":[1,-2.5,1e3,true,false,null],"c":{}}""") as Map<*, *>
        assertEquals("· \"q\" \\ \n", v["a"])
        assertEquals(listOf(1.0, -2.5, 1000.0, true, false, null), v["b"])
        assertFalse((v["c"] as Map<*, *>).isNotEmpty())
    }

    @Test fun importedLegacyConfig_withInvalidNPrime_loadsButCalculatesAsHardError() {
        // A config exported by v1.0.0, when non-integer N' was only a warning and results were stored.
        // 8*2*5 = 80 is not divisible by M*S = 24, so no N' can make it valid.
        val json = """
            {"format":"jesd-calculator-configs","version":1,"configs":[
              {"id":"legacy-1","name":"Old non-integer","savedAtEpochMs":5,"mode":"JESD204C_64B66B",
               "inputs":{"l":"2","m":"8","f":"5","s":"3","n":"3","fs":"650"},
               "results":{"nPrime":3.3333,"payloadPerLaneGbps":8.6667,"laneRateGbps":8.9375,"aggregateLaneRateGbps":17.875}}
            ]}
        """.trimIndent()
        val st = store()
        val r = st.importFromJson(json) as JesdConfigStore.ImportResult.Ok
        assertEquals(1, r.imported)
        val c = st.loadAll().single()
        assertEquals("3", c.inputs.nPrime)
        val calc = JesdCalculator.calculate(c.inputs, c.mode)
        assertTrue("expected Error but was $calc", calc is JesdResult.Error)
        assertEquals(JesdErrorKind.FRAMING_MISMATCH, (calc as JesdResult.Error).kind)
    }

    @Test fun legacyJson_withN_equalToNPrime_importsAsNPrime() {
        val json = """{"format":"jesd-calculator-configs","version":1,"configs":[
            {"id":"l1","mode":"JESD204C_64B66B","savedAtEpochMs":5,
             "inputs":{"l":"2","m":"8","f":"6","s":"1","n":"12","fs":"650"},
             "results":{"nPrime":12.0,"payloadPerLaneGbps":31.2,"laneRateGbps":32.175,"aggregateLaneRateGbps":64.35}}]}"""
        val st = store()
        assertEquals(1, (st.importFromJson(json) as JesdConfigStore.ImportResult.Ok).imported)
        val c = st.loadAll().single()
        assertEquals("12", c.inputs.nPrime)
        assertEquals("32.17500 Gbps", JesdCalculator.formatGbps(c.laneRateGbps))
        assertTrue(JesdCalculator.calculate(c.inputs, c.mode) is JesdResult.Ok)
    }

    @Test fun legacyJson_withTailBits_usesStoredComputedNPrime() {
        // v1.0.1: N = 12, but N' = 16 (4 tail bits). 8*2*8 = 128 = 8*1*16, so N' = 16 keeps it valid.
        val json = """{"format":"jesd-calculator-configs","version":1,"configs":[
            {"id":"l2","mode":"JESD204B_8B10B","savedAtEpochMs":5,
             "inputs":{"l":"2","m":"8","f":"8","s":"1","n":"12","fs":"650"},
             "results":{"nPrime":16.0,"payloadPerLaneGbps":41.6,"laneRateGbps":52.0,"aggregateLaneRateGbps":104.0}}]}"""
        val st = store()
        st.importFromJson(json)
        val c = st.loadAll().single()
        assertEquals("16", c.inputs.nPrime)
        assertEquals(16.0, c.nPrime, 0.0)
        assertEquals("52.00000 Gbps", JesdCalculator.formatGbps(c.laneRateGbps))
    }

    @Test fun legacyJson_withTailBits_withoutResults_fallsBackToN_andIsRevalidated() {
        val json = """[{"id":"l3","mode":"JESD204B_8B10B","savedAtEpochMs":5,
             "inputs":{"l":"2","m":"8","f":"8","s":"1","n":"12","fs":"650"}}]"""
        val st = store()
        st.importFromJson(json)
        val c = st.loadAll().single()
        assertEquals("12", c.inputs.nPrime)
        assertTrue(JesdCalculator.calculate(c.inputs, c.mode) is JesdResult.Error)
    }

    @Test fun newJson_withNPrime_roundTrips_andExportWritesNPrime() {
        val a = entry(JesdInputs("2", "8", "8", "1", "16", "650"), name = "NP", id = "np")
        val json = store().exportToJson(listOf(a))
        assertTrue(json, json.contains("\"nPrime\": \"16\""))
        assertFalse(json, json.contains("\"n\":"))
        val target = JesdConfigStore(File(tmp.newFolder(), "np.json"))
        target.importFromJson(json)
        val c = target.loadAll().single()
        assertEquals(a, c)
        assertEquals("16", c.inputs.nPrime)
    }

    @Test fun newJson_nPrimeTakesPrecedenceOverLegacyN() {
        val json = """{"configs":[{"id":"p","mode":"JESD204C_64B66B","savedAtEpochMs":5,
             "inputs":{"l":"2","m":"8","f":"8","s":"1","nPrime":"16","n":"12","fs":"650"}}]}"""
        val st = store()
        st.importFromJson(json)
        assertEquals("16", st.loadAll().single().inputs.nPrime)
    }

    @Test fun importedConfig_withFAbove256_isRevalidatedAsHardError() {
        val json = """{"configs":[{"id":"f","mode":"JESD204C_64B66B","savedAtEpochMs":5,
             "inputs":{"l":"1","m":"1","f":"257","s":"1","nPrime":"2056","fs":"100"},
             "results":{"nPrime":2056,"payloadPerLaneGbps":1,"laneRateGbps":1,"aggregateLaneRateGbps":1}}]}"""
        val st = store()
        st.importFromJson(json)
        val c = st.loadAll().single()
        val calc = JesdCalculator.calculate(c.inputs, c.mode) as JesdResult.Error
        assertEquals(JesdErrorKind.F_EXCEEDS_LIMIT, calc.kind)
    }

    @Test fun storedResults_areRecomputedOnLoad_notTrusted() {
        // Stored lane rate is wrong; loading recomputes it from the inputs.
        val json = """{"configs":[{"id":"w","mode":"JESD204C_64B66B","savedAtEpochMs":5,
             "inputs":{"l":"2","m":"8","f":"6","s":"1","nPrime":"12","fs":"650"},
             "results":{"nPrime":12,"payloadPerLaneGbps":1,"laneRateGbps":999,"aggregateLaneRateGbps":1}}]}"""
        val st = store()
        st.importFromJson(json)
        assertEquals("32.17500 Gbps", JesdCalculator.formatGbps(st.loadAll().single().laneRateGbps))
    }
}
