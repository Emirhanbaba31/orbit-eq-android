package com.orbiteq.app.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AutoEqOnlineIndexTest {

    @Test
    fun parsesAutoEqIndexMarkdownHandlesSpecialCharsNestedParensAndDeduplicates() {
        val markdown = """
            # Index
            Here is a [regular external link](https://example.com) that must be ignored.

            - [Sennheiser HD 650](./oratory1990/over-ear/Sennheiser%20HD%20650) by oratory1990
            - [Sennheiser HD 650 Duplicate](./oratory1990/over-ear/Sennheiser HD 650) by oratory1990
            - [Sony WH-1000XM4 (ANC On)](./oratory1990/over-ear/Sony%20WH-1000XM4%20(ANC%20On)) by oratory1990 on GRAS 45BC-10
            - [Anker Soundcore Life Q30](./rtings/over-ear/Anker%20Soundcore%20Life%20Q30)
            * [Moondrop Blessing 2:Dusk](./crinacle/711%20in-ear/Moondrop%20Blessing%202%3ADusk) by crinacle
            - [Bad traversal](../etc/passwd) by evil
            - [External](https://github.com/jaakkopasanen/AutoEq) by github
            - malformed line without link
            - []()
        """.trimIndent()

        val entries = AutoEqOnlineIndex.parseIndexMarkdown(markdown)
        assertEquals(4, entries.size)

        val hd650 = entries[0]
        assertEquals("Sennheiser HD 650", hd650.name)
        assertEquals("oratory1990", hd650.source)
        assertEquals("oratory1990/over-ear/Sennheiser%20HD%20650", hd650.relativePath)
        assertTrue(hd650.id.startsWith("online_"))
        assertEquals(23, hd650.id.length) // "online_" (7) + 16 hex chars

        // Deterministic stable IDs across repeated parses
        val reparsed = AutoEqOnlineIndex.parseIndexMarkdown(markdown)
        assertEquals(entries, reparsed)
        assertNotEquals(entries[0].id, entries[1].id)

        val xm4 = entries[1]
        assertEquals("Sony WH-1000XM4 (ANC On)", xm4.name)
        assertEquals("oratory1990 on GRAS 45BC-10", xm4.source)
        assertEquals("oratory1990/over-ear/Sony%20WH-1000XM4%20(ANC%20On)", xm4.relativePath)

        // Missing "by ..." falls back to first path segment
        val q30 = entries[2]
        assertEquals("Anker Soundcore Life Q30", q30.name)
        assertEquals("rtings", q30.source)
        assertEquals("rtings/over-ear/Anker%20Soundcore%20Life%20Q30", q30.relativePath)

        val dusk = entries[3]
        assertEquals("Moondrop Blessing 2:Dusk", dusk.name)
        assertEquals("crinacle", dusk.source)
    }

    @Test
    fun buildsGraphicEqUrlWithoutDoubleEncodingAndHandlesRawSpecialChars() {
        val alreadyEncoded = OnlineAutoEqEntry(
            id = "online_0000000000000001",
            name = "Sennheiser HD 650",
            source = "oratory1990",
            relativePath = "./oratory1990/over-ear/Sennheiser%20HD%20650/",
        )
        assertEquals(
            "${AutoEqOnlineIndex.RAW_RESULTS_BASE_URL}oratory1990/over-ear/Sennheiser%20HD%20650/Sennheiser%20HD%20650%20GraphicEQ.txt",
            AutoEqOnlineIndex.buildGraphicEqUrl(alreadyEncoded),
        )

        val rawUnencoded = OnlineAutoEqEntry(
            id = "online_0000000000000002",
            name = "Sennheiser HD 650",
            source = "oratory1990",
            relativePath = "oratory1990/over-ear/Sennheiser HD 650",
        )
        assertEquals(
            AutoEqOnlineIndex.buildGraphicEqUrl(alreadyEncoded),
            AutoEqOnlineIndex.buildGraphicEqUrl(rawUnencoded),
        )

        val specialChars = OnlineAutoEqEntry(
            id = "online_0000000000000003",
            name = "A&K T5p+ Gen",
            source = "crinacle",
            relativePath = "crinacle/711 in-ear/A&K T5p+ Gen",
        )
        assertEquals(
            "${AutoEqOnlineIndex.RAW_RESULTS_BASE_URL}crinacle/711%20in-ear/A%26K%20T5p%2B%20Gen/A%26K%20T5p%2B%20Gen%20GraphicEQ.txt",
            AutoEqOnlineIndex.buildGraphicEqUrl(specialChars),
        )
    }

    @Test
    fun tsvCacheRoundTripsAndIgnoresMalformedLines() {
        val entries = listOf(
            OnlineAutoEqEntry("online_1", "Sennheiser HD 650", "oratory1990", "oratory1990/over-ear/Sennheiser%20HD%20650"),
            OnlineAutoEqEntry("online_2", "Apple AirPods Pro 2", "crinacle", "crinacle/711%20in-ear/Apple%20AirPods%20Pro%202"),
        )
        val encoded = AutoEqOnlineIndex.encodeTsvCache(entries)
        val decoded = AutoEqOnlineIndex.decodeTsvCache(encoded)
        assertEquals(entries, decoded)

        val corrupted = "$encoded\nbad\tline\n\tmissingId\tsrc\tpath\n\n"
        assertEquals(entries, AutoEqOnlineIndex.decodeTsvCache(corrupted))
    }

    @Test
    fun searchRanksPrefixNameSourceAndPrefersOratoryAndCrinacleOnTies() {
        val entries = listOf(
            OnlineAutoEqEntry("id_rtings", "Sennheiser HD 650", "rtings", "rtings/over-ear/Sennheiser%20HD%20650"),
            OnlineAutoEqEntry("id_crin", "Sennheiser HD 650", "crinacle", "crinacle/over-ear/Sennheiser%20HD%20650"),
            OnlineAutoEqEntry("id_oratory", "Sennheiser HD 650", "oratory1990", "oratory1990/over-ear/Sennheiser%20HD%20650"),
            OnlineAutoEqEntry("id_prefix", "HD 650 Reference", "innerfidelity", "innerfidelity/over-ear/HD%20650%20Reference"),
            OnlineAutoEqEntry("id_source_match", "Anker Soundcore Q30", "oratory1990", "oratory1990/over-ear/Anker%20Soundcore%20Q30"),
        )

        // Exact prefix match ("HD 650 Reference") ranks ahead of non-prefix name match ("Sennheiser HD 650")
        val prefixQuery = AutoEqOnlineIndex.search(entries, "hd 650")
        assertEquals(4, prefixQuery.size)
        assertEquals("id_prefix", prefixQuery[0].id)
        // Among tied "Sennheiser HD 650" entries, oratory1990 > crinacle > rtings
        assertEquals("id_oratory", prefixQuery[1].id)
        assertEquals("id_crin", prefixQuery[2].id)
        assertEquals("id_rtings", prefixQuery[3].id)

        // Multi-token across name + source
        val multiToken = AutoEqOnlineIndex.search(entries, "q30 oratory1990")
        assertEquals(1, multiToken.size)
        assertEquals("id_source_match", multiToken[0].id)

        // Limit enforcement
        val limited = AutoEqOnlineIndex.search(entries, "hd 650", limit = 2)
        assertEquals(2, limited.size)

        // Blank query sorts preferred sources first
        val blankQuery = AutoEqOnlineIndex.search(entries, "   ", limit = 2)
        assertEquals(2, blankQuery.size)
        assertTrue(blankQuery.all { it.source == "oratory1990" })
    }

    @Test
    fun fileCacheSaveAndLoadRoundTripsAndHandlesMissingFile() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "autoeq_index_test_${System.nanoTime()}")
        val cacheFile = File(tempDir, "nested/autoeq_index.tsv")
        try {
            assertTrue(AutoEqOnlineIndex.loadCachedEntries(cacheFile).isEmpty())

            val firstBatch = listOf(
                OnlineAutoEqEntry("online_a", "Sony WH-1000XM4", "oratory1990", "oratory1990/over-ear/Sony%20WH-1000XM4"),
                OnlineAutoEqEntry("online_b", "Soundcore Life Q30", "rtings", "rtings/over-ear/Soundcore%20Life%20Q30"),
            )
            AutoEqOnlineIndex.saveCachedEntries(cacheFile, firstBatch)
            assertTrue(cacheFile.exists())
            assertEquals(firstBatch, AutoEqOnlineIndex.loadCachedEntries(cacheFile))

            // Overwrite atomically with second batch
            val secondBatch = listOf(
                OnlineAutoEqEntry("online_c", "Sennheiser HD 600", "oratory1990", "oratory1990/over-ear/Sennheiser%20HD%20600"),
            )
            AutoEqOnlineIndex.saveCachedEntries(cacheFile, secondBatch)
            assertEquals(secondBatch, AutoEqOnlineIndex.loadCachedEntries(cacheFile))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun decodeTsvCacheRejectsInvalidAndTraversingPaths() {
        val valid = "online_ok\tHD 650\toratory1990\toratory1990/over-ear/Sennheiser%20HD%20650"
        val badLines = listOf(
            "online_1\tBad1\tsrc\t../etc/passwd",
            "online_2\tBad2\tsrc\toratory1990/%2e%2e/secret",
            "online_3\tBad3\tsrc\toratory1990/over-ear%2F..%2Fsecret",
            "online_4\tBad4\tsrc\toratory1990\\..\\secret",
            "online_5\tBad5\tsrc\thttps://evil.com/profile",
            "online_6\tBad6\tsrc\t/absolute/path",
            "online_7\tBad7\tsrc\t//evil.com/path",
            "online_8\tBad8\tsrc\t.",
            "online_9\tBad9\tsrc\t..",
            "online_10\tBad10\tsrc\t   ",
        )
        val decoded = AutoEqOnlineIndex.decodeTsvCache((listOf(valid) + badLines).joinToString("\n"))
        assertEquals(1, decoded.size)
        assertEquals("online_ok", decoded[0].id)
    }

    @Test
    fun buildGraphicEqUrlRejectsInvalidAndTraversingPaths() {
        val invalidPaths = listOf(
            "../etc/passwd",
            "oratory1990/%2e%2e/secret",
            "oratory1990\\..\\secret",
            "https://evil.com/a/b",
            "/etc/passwd",
            "//evil.com/x",
            "   ",
            ".",
        )
        for (badPath in invalidPaths) {
            var threw = false
            try {
                AutoEqOnlineIndex.buildGraphicEqUrl(
                    OnlineAutoEqEntry("online_bad", "Fake Name", "src", badPath),
                )
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected IllegalArgumentException for path: $badPath", threw)
        }
    }

    @Test
    fun validateDownloadUrlAllowsOnlyHttpsRawGithubUserContent() {
        val valid = AutoEqOnlineIndex.validateDownloadUrl(AutoEqOnlineIndex.DEFAULT_INDEX_URL)
        assertEquals("https", valid.protocol)
        assertEquals("raw.githubusercontent.com", valid.host)

        val rejected = listOf(
            "http://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/INDEX.md",
            "https://github.com/jaakkopasanen/AutoEq/raw/master/results/INDEX.md",
            "https://evil.example/INDEX.md",
            "https://raw.githubusercontent.com.evil.example/INDEX.md",
            "https://raw.githubusercontent.com@evil.example/INDEX.md",
            "https://raw.githubusercontent.com:8443/jaakkopasanen/AutoEq/master/results/INDEX.md",
            "file:///etc/passwd",
        )
        for (badUrl in rejected) {
            var threw = false
            try {
                AutoEqOnlineIndex.validateDownloadUrl(badUrl)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected IllegalArgumentException for url: $badUrl", threw)
        }
    }
}
