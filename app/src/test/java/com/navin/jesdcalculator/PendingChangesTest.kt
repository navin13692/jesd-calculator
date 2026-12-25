package com.navin.jesdcalculator

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingChangesTest {
    private val base = JesdInputs("2", "8", "6", "1", "12", "650")
    private val c = JesdMode.JESD204C_64B66B

    @Test fun unchanged_isNotPending() {
        assertFalse(hasPendingChanges(base, c, base, c))
    }

    @Test fun editedField_isPending_andEditingBackClearsIt() {
        assertTrue(hasPendingChanges(base.copy(l = "4"), c, base, c))
        assertFalse(hasPendingChanges(base.copy(l = "4").copy(l = "2"), c, base, c))
    }

    @Test fun whitespaceOnlyDifference_isNotPending() {
        assertFalse(hasPendingChanges(base.copy(fs = " 650 "), c, base, c))
    }

    @Test fun modeChange_isPending() {
        assertTrue(hasPendingChanges(base, JesdMode.JESD204B_8B10B, base, c))
    }

    @Test fun afterInvalidRecompute_editingAgainIsPending() {
        val invalid = base.copy(m = "0")
        // Recompute stored the invalid inputs as applied.
        assertFalse(hasPendingChanges(invalid, c, invalid, c))
        assertTrue(hasPendingChanges(invalid.copy(m = "8"), c, invalid, c))
    }
}
