package com.example.data

import com.example.agent.DeviceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GemmaModelCatalogTest {
    @Test
    fun recommendsE2BForMidRangeDevices() {
        val model = GemmaModelCatalog.recommended(
            DeviceTier.TIER_B_6GB,
            totalRamMb = 6_144,
            availableRamMb = 3_200,
            thermalStatus = 0,
        )
        assertEquals(GemmaModelCatalog.E2B, model)
    }

    @Test
    fun selectsE4BOnlyWithMemoryAndThermalHeadroom() {
        assertEquals(
            GemmaModelCatalog.E4B,
            GemmaModelCatalog.recommended(DeviceTier.TIER_A_8GB_PLUS, 12_288, 6_000, 1),
        )
        assertEquals(
            GemmaModelCatalog.E2B,
            GemmaModelCatalog.recommended(DeviceTier.TIER_A_8GB_PLUS, 12_288, 5_000, 1),
        )
        assertEquals(
            GemmaModelCatalog.E2B,
            GemmaModelCatalog.recommended(DeviceTier.TIER_A_8GB_PLUS, 12_288, 6_000, 2),
        )
    }

    @Test
    fun keepsAiOptionalBelowSupportedRamTier() {
        assertNull(GemmaModelCatalog.recommended(DeviceTier.TIER_C_SUB_6GB, 5_000, 3_000, 0))
    }

    @Test
    fun catalogArtifactsArePinnedAndHaveIntegrityMetadata() {
        listOf(GemmaModelCatalog.E2B, GemmaModelCatalog.E4B).forEach { model ->
            assertTrue(model.downloadUrl.contains("/resolve/"))
            assertTrue(model.downloadUrl.startsWith("https://"))
            assertEquals(64, model.sha256.length)
            assertTrue(model.expectedBytes > 2_000_000_000L)
            assertNotNull(GemmaModelCatalog.byId(model.id))
        }
    }
}
