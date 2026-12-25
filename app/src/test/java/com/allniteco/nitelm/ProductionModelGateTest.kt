package com.allniteco.nitelm

import com.allniteco.nitelm.core.requireAdmittedModel
import com.allniteco.nitelm.distribution.ModelCatalog
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProductionModelGateTest {
    @Test fun productionAdmitsOnlyEnabledPinnedBytes() {
        val enabled = ModelCatalog.reference
        requireAdmittedModel(enabled.sha256, enabled.bytes, production = true)
        assertThrows(IOException::class.java) {
            requireAdmittedModel(enabled.sha256, enabled.bytes - 1, production = true)
        }
        assertThrows(IOException::class.java) {
            requireAdmittedModel("0".repeat(64), enabled.bytes, production = true)
        }
        assertEquals(listOf("0.8B", "2B", "4B"), ModelCatalog.artifacts.filter { it.enabled }.map { it.parameters })
        ModelCatalog.artifacts.filter { it.enabled }.forEach { requireAdmittedModel(it.sha256, it.bytes, production = true) }
        ModelCatalog.artifacts.filterNot { it.enabled }.forEach {
            assertThrows(IOException::class.java) { requireAdmittedModel(it.sha256, it.bytes, production = true) }
        }
    }

    @Test fun developmentStillUsesTheExistingImportValidationPath() {
        requireAdmittedModel("0".repeat(64), 1024, production = false)
    }
}
