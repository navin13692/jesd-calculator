package com.navin.jesdcalculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

class IncomingJsonImportTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun store(name: String = "saved.json") = JesdConfigStore(File(tmp.root, name))

    private fun entry(inputs: JesdInputs, mode: JesdMode, name: String, at: Long, id: String): SavedJesdConfig {
        val r = JesdCalculator.calculate(inputs, mode) as JesdResult.Ok
        return SavedJesdConfig.from(mode, inputs, r, name, at, id)
    }

    private val defaults = JesdInputs("2", "8", "6", "1", "12", "650")

    @Test fun singleSharedConfig_isImportedAndReturnedForAutoLoad() {
        val shared = ShareSnapshot.fromCurrent(JesdInputs("4", "8", "3", "1", "12", "1300"), JesdMode.JESD204B_8B10B)!!
        val json = ShareSnapshot.jsonPayload(shared)
        val s = store()
        val out = IncomingJsonImport.import(s, json) as IncomingImportOutcome.Loaded
        assertEquals(1, out.importedCount)
        assertEquals(shared.config, out.config)
        assertEquals(JesdMode.JESD204B_8B10B, out.config.mode)
        assertEquals("4", out.config.inputs.l)
        assertEquals("Imported & loaded \"" + shared.config.name + "\"", out.message)
        assertEquals(listOf(shared.config), s.loadAll())
    }

    @Test fun multipleConfigs_importsAll_andLoadsNewest() {
        val a = entry(defaults, JesdMode.JESD204C_64B66B, "older", 100, "a")
        val b = entry(defaults, JesdMode.JESD204C_8B10B, "newest", 300, "b")
        val c = entry(defaults, JesdMode.JESD204B_8B10B, "middle", 200, "c")
        val s = store()
        s.save(entry(defaults, JesdMode.JESD204C_64B66B, "existing", 50, "existing"))
        val out = IncomingJsonImport.import(s, s.exportToJson(listOf(a, b, c))) as IncomingImportOutcome.Loaded
        assertEquals(3, out.importedCount)
        assertEquals("b", out.config.id)
        assertEquals("Imported 3 config(s) & loaded \"newest\"", out.message)
        assertEquals(4, s.loadAll().size)
        assertEquals(4, out.allConfigs.size)
    }

    @Test fun unrelatedValidJson_isRejected_andSavedDataUnchanged() {
        val s = store()
        val keep = entry(defaults, JesdMode.JESD204C_64B66B, "keep", 1, "keep")
        s.save(keep)
        val before = File(tmp.root, "saved.json").readText()
        for (json in listOf("{\"hello\":\"world\"}", "[1,2,3]", "[]", "{\"configs\":[]}", "\"just a string\"", "17",
            "[{\"foo\":1}]", "{\"format\":\"other\",\"configs\":[]}")) {
            val out = IncomingJsonImport.import(s, json)
            assertTrue("expected failure for $json but was $out", out is IncomingImportOutcome.Failed)
            assertEquals(IncomingJsonImport.INVALID_MESSAGE, (out as IncomingImportOutcome.Failed).message)
        }
        assertEquals(listOf(keep), s.loadAll())
        assertEquals(before, File(tmp.root, "saved.json").readText())
    }

    @Test fun malformedJson_isRejected() {
        val out = IncomingJsonImport.import(store(), "{not json")
        assertTrue(out is IncomingImportOutcome.Failed)
    }

    @Test fun readCapped_readsSmallFiles_andRejectsHugeOnes() {
        val text = "{\"configs\":[]}  · ünïcode"
        assertEquals(text, IncomingJsonImport.readCapped(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8))))
        val big = ByteArray(IncomingJsonImport.MAX_BYTES + 1) { ' '.code.toByte() }
        var threw = false
        try { IncomingJsonImport.readCapped(ByteArrayInputStream(big)) } catch (e: IllegalArgumentException) { threw = true }
        assertTrue(threw)
        // Exactly at the cap is allowed.
        val exact = ByteArray(IncomingJsonImport.MAX_BYTES) { ' '.code.toByte() }
        assertEquals(IncomingJsonImport.MAX_BYTES, IncomingJsonImport.readCapped(ByteArrayInputStream(exact)).length)
    }
}
