package com.orbiteq.app.dsp

import com.orbiteq.app.model.CustomHeadphoneProfile
import com.orbiteq.app.model.HeadphoneProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoEqCatalogTest {

    @Test
    fun catalogListsMeasuredHeadphones() {
        val entries = AutoEqCatalog.entries
        assertEquals(34, entries.size)
        assertTrue(entries.all { it.measurements >= 1 })

        val ids = entries.map { it.catalogId }
        val names = entries.map { it.name }
        assertTrue(ids.all { it.isNotBlank() })
        assertTrue(names.all { it.isNotBlank() })
        assertTrue(entries.all { it.brand.isNotBlank() })
        assertEquals(entries.size, ids.toSet().size)
        assertEquals(entries.size, names.toSet().size)

        // Preserve v2 legacy catalog IDs for backup compatibility
        val expectedLegacyIds = listOf(
            "catalog_soundcore_q30",
            "catalog_soundcore_q45",
            "catalog_sony_xm4",
            "catalog_sony_xm5",
            "catalog_airpods_pro_2",
            "catalog_galaxy_buds2_pro",
            "catalog_sennheiser_hd600",
        )
        expectedLegacyIds.forEach { legacyId ->
            assertTrue("Legacy ID $legacyId must be preserved", ids.contains(legacyId))
        }

        // The Q30 first, once per measured noise cancelling state
        val q30Entries = entries.filter { it.category == CatalogCategory.Q30 }
        assertEquals(q30Entries, entries.take(2))
        assertEquals(
            listOf(
                "Soundcore Life Q30 (ANC on)",
                "Soundcore Life Q30 (ANC off)",
            ),
            q30Entries.map { it.name },
        )

        // All 5 categories represented
        CatalogCategory.entries.forEach { category ->
            assertTrue(
                "Category $category should contain entries",
                entries.any { it.category == category },
            )
        }

        entries.forEach { entry ->
            assertEquals(31, entry.gains31Db.size)
            assertTrue(
                "${entry.name} gains must be finite and within [-15, +8]",
                entry.gains31Db.all { it.isFinite() && it in -15f..8f },
            )
            // Centred on the midrange, so the preamp is spent on the shape only.
            val midrange = entry.gains31Db.subList(10, 23).average()
            assertEquals(entry.name, 0.0, midrange, 0.6)

            val customProfile = AutoEqCatalog.toCustomProfile(entry)
            assertEquals(entry.catalogId, customProfile.id)
            assertEquals(entry.name, customProfile.name)
            assertEquals(entry.gains31Db, customProfile.gains31Db)
            assertTrue(customProfile.sourceLabel.isNotBlank())
        }
    }

    @Test
    fun filterSupportsCaseInsensitiveQueryAndCategoryFiltering() {
        assertEquals(AutoEqCatalog.entries, AutoEqCatalog.filter(""))
        assertEquals(AutoEqCatalog.entries, AutoEqCatalog.filter("   "))

        val q30Matches = AutoEqCatalog.filter("q30")
        assertEquals(2, q30Matches.size)
        assertTrue(q30Matches.all { it.category == CatalogCategory.Q30 })
        assertEquals(q30Matches, AutoEqCatalog.filter("  Q30 "))

        val sonyTws = AutoEqCatalog.filter("sony", CatalogCategory.TWS)
        assertEquals(2, sonyTws.size)
        assertEquals(
            setOf("catalog_sony_wf_xm4", "catalog_sony_wf_xm5"),
            sonyTws.map { it.catalogId }.toSet(),
        )

        val iems = AutoEqCatalog.filter("", CatalogCategory.IEM)
        assertEquals(4, iems.size)
        assertTrue(iems.all { it.category == CatalogCategory.IEM })

        val moondrop = AutoEqCatalog.filter("moondrop")
        assertEquals(2, moondrop.size)
        assertTrue(moondrop.all { it.brand == "Moondrop" })

        assertTrue(AutoEqCatalog.filter("nonexistent-model").isEmpty())
    }

    @Test
    fun builtInQ30ProfileIsTheMeasuredOne() {
        val measured = AutoEqCatalog.entries.first { it.catalogId == "catalog_soundcore_q30" }
        assertEquals(measured.gains31Db, PleasureProfiles.compensationCurve31For(HeadphoneProfile.Q30_CLEAN_BASE).toList())
    }

    @Test
    fun profilesPickedFromAnOlderListGetTheMeasuredCurve() {
        val guessed = List(31) { 1f }
        fun stored(id: String, label: String) = CustomHeadphoneProfile(id, "old", guessed, sourceLabel = label)
        val profiles = listOf(
            stored("catalog_sony_xm4", "AutoEQ Catalog"),
            stored("catalog_soundcore_q30_warm_vocal", "AutoEQ Catalog"),
            stored("catalog_sony_xm4", "AutoEQ"),
            stored("custom_1", "AutoEQ Catalog"),
        )
        val fresh = AutoEqCatalog.refresh(profiles)
        fun curve(id: String) = AutoEqCatalog.entries.first { it.catalogId == id }.gains31Db

        assertEquals(profiles.map { it.id }, fresh.map { it.id })
        assertEquals(curve("catalog_sony_xm4"), fresh[0].gains31Db)
        assertEquals(curve("catalog_soundcore_q30"), fresh[1].gains31Db)
        assertEquals("pasted by the user", profiles[2], fresh[2])
        assertEquals("unknown id", profiles[3], fresh[3])
        assertEquals(fresh, AutoEqCatalog.refresh(fresh))
    }
}
