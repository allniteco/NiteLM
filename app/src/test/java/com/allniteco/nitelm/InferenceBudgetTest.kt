package com.allniteco.nitelm

import com.allniteco.nitelm.core.InferenceHardware
import com.allniteco.nitelm.core.InferenceRestricted
import com.allniteco.nitelm.core.RuntimeState
import org.junit.Assert.*
import org.junit.Test

class InferenceBudgetTest {
    private val gib = 1L shl 30
    private val phone = InferenceHardware(3 * gib, 7 * gib, 8, false, false, false, false)

    @Test fun keepsTypicalSettingsAndCapsRequestedThreads() {
        val budget = phone.budget(2048, 512, 8)
        assertEquals(2048, budget.context)
        assertEquals(512, budget.output)
        assertEquals(4, budget.threads)
        assertTrue(budget.keepContext)
        assertFalse(phone.budget(8192, 1024, 4).keepContext)
    }

    @Test fun contextIsKeptWhileAGigabyteIsFree() {
        assertTrue(phone.copy(availableBytes = gib + gib / 2).budget(2048, 512, 4).keepContext)
        assertFalse(phone.copy(availableBytes = gib - 1).budget(2048, 512, 4).keepContext)
    }

    @Test fun heatAndBatterySaverReduceComputeAndReleaseContext() {
        for (conditions in listOf(phone.copy(warm = true), phone.copy(powerSaver = true))) {
            val budget = conditions.budget(2048, 512, 4)
            assertEquals(512, budget.output)
            assertEquals(2, budget.threads)
            assertFalse(budget.keepContext)
        }
    }

    @Test fun lowMemoryAndOversizeModelsAreRejectedBeforeNativeLoad() {
        val tooBig = assertThrows(InferenceRestricted::class.java) {
            phone.budget(2048, 512, 4, loadingBytes = 3 * gib)
        }
        assertEquals(RuntimeState.ResourceLimited, tooBig.state)
        assertThrows(InferenceRestricted::class.java) { phone.copy(lowMemory = true).budget(2048, 512, 4) }
        val lowRam = phone.copy(lowRamDevice = true, availableBytes = 384L shl 20)
        val reduced = lowRam.budget(8192, 2048, 8)
        assertEquals(1024, reduced.context)
        assertEquals(512, reduced.output)
        assertEquals(2, reduced.threads)
        assertEquals(384, lowRam.copy(availableBytes = 320L shl 20).budget(8192, 2048, 8).output)
    }
}
