package com.example

import com.example.engine.AdaptiveFluxEngine
import com.example.engine.CopyAction
import com.example.engine.DeterministicT0Scanner
import com.example.engine.FileCategory
import com.example.engine.FluxProfile
import com.example.engine.FluxThresholdConfig
import com.example.engine.PlanStage
import com.example.engine.RestructurePlanRow
import com.example.engine.ScannedFileNode
import com.example.engine.StorageTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluxEngineUnitTest {

    @Test
    fun adaptiveFluxCutoff_scalesUpWith1TbHeadroomAndDifferentiatesCategories() {
        val tightDevice = StorageTelemetry(
            totalBytes = 128L * 1024 * 1024 * 1024,
            freeBytes = 16L * 1024 * 1024 * 1024
        )
        val pixel1Tb = StorageTelemetry(
            totalBytes = 1000L * 1024 * 1024 * 1024,
            freeBytes = 500L * 1024 * 1024 * 1024
        )
        val cfg = FluxThresholdConfig(profile = FluxProfile.BALANCED)

        val tightCode = AdaptiveFluxEngine.computeFluxThresholdBytes(tightDevice, FileCategory.CODE_DOC, cfg)
        val roomyCode = AdaptiveFluxEngine.computeFluxThresholdBytes(pixel1Tb, FileCategory.CODE_DOC, cfg)
        val roomyMedia = AdaptiveFluxEngine.computeFluxThresholdBytes(pixel1Tb, FileCategory.MEDIA_HEAVY, cfg)

        assertTrue("1TB 500GB free should yield higher cutoff than tight 128GB", roomyCode > tightCode)
        assertTrue("Code/Docs should have higher cutoff than heavy media/video", roomyCode > roomyMedia)
    }

    @Test
    fun fuseFilenameSanitizer_removesAndroidIllegalCharacters() {
        val raw = "[0.44]: Timeline for Young's Hearing / Rough*Draft? "
        val clean = AdaptiveFluxEngine.sanitizeFuseSegment(raw)
        assertFalse(clean.contains(":"))
        assertFalse(clean.contains("/"))
        assertFalse(clean.contains("*"))
        assertFalse(clean.contains("?"))
        assertFalse(clean.endsWith(" "))
    }

    @Test
    fun deterministicT0Scanner_detectsAtomicReposAndExtractsLegalSignals() {
        val markers = DeterministicT0Scanner.detectAtomicRepoMarkers(
            listOf("README.md", ".git", "pyproject.toml", "src")
        )
        assertEquals(listOf(".git", "pyproject.toml"), markers)

        val (cases, statutes, badges) = DeterministicT0Scanner.extractSignals(
            "Rosingana_Motion_26-CR-00251.txt",
            "Pursuant to NRS 176.165 and the Sixth Amendment, Badge #0166 log attached."
        )
        assertTrue("26-CR-00251" in cases)
        assertTrue(statutes.any { it.contains("NRS 176.165") })
        assertTrue(badges.any { it.contains("0166") })
    }

    @Test
    fun rediscoveryScout_collapsesDuplicatesBySha256AndIgnoresBackupNoise() {
        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L
        val files = listOf(
            ScannedFileNode(
                id = "recent1", name = "pixel_mesh_gateway.py", relativePath = "pixel/pixel_mesh_gateway.py",
                parentRelativePath = "pixel", sourceUriOrPath = "/a", isSafUri = false, sizeBytes = 4096,
                lastModifiedMs = now - 5 * dayMs, mimeType = "text/plain", extension = "py",
                sha256 = "hash_recent", category = FileCategory.CODE_DOC
            ),
            ScannedFileNode(
                id = "old1", name = "pixel_mesh_prototype.py", relativePath = "X_SDCard_Backup/copy1/pixel_mesh_prototype.py",
                parentRelativePath = "X_SDCard_Backup/copy1", sourceUriOrPath = "/b", isSafUri = false, sizeBytes = 2048,
                lastModifiedMs = now - 120 * dayMs, mimeType = "text/plain", extension = "py",
                sha256 = "same_sha_123", category = FileCategory.CODE_DOC
            ),
            ScannedFileNode(
                id = "old2", name = "pixel_mesh_prototype.py", relativePath = "X_SDCard_Backup/copy2/pixel_mesh_prototype.py",
                parentRelativePath = "X_SDCard_Backup/copy2", sourceUriOrPath = "/c", isSafUri = false, sizeBytes = 2048,
                lastModifiedMs = now - 115 * dayMs, mimeType = "text/plain", extension = "py",
                sha256 = "same_sha_123", category = FileCategory.CODE_DOC
            )
        )

        val (themes, gems) = DeterministicT0Scanner.discoverRediscoveryGems(files, now)
        assertFalse("backup should be filtered out of modern themes", "backup" in themes)
        assertEquals("Identical SHA-256 copies should collapse into 1 gem", 1, gems.size)
        assertEquals(1, gems.first().duplicateHiddenCount)
    }

    @Test
    fun stagingGate_detectsCaseInsensitiveFuseCollisions() {
        val row1 = RestructurePlanRow(
            id = "r1", sourceId = "s1", sourceName = "Doc.md", sourceRelativePath = "a/Doc.md",
            sourceUriOrPath = "/a", isSafUri = false, destinationRelativePath = "Out/Doc.md",
            targetBucket = "Out", action = CopyAction.FULL_COPY, sizeBytes = 100, estimatedWrittenBytes = 100,
            fluxCutoffBytes = 10_000, sha256 = "h1", lastModifiedMs = 1L, mimeType = "text/plain", approved = true
        )
        val row2 = row1.copy(id = "r2", sourceId = "s2", destinationRelativePath = "out/doc.md", sha256 = "h2")

        val summary = DeterministicT0Scanner.evaluateStagingSummary(
            rows = listOf(row1, row2),
            currentStage = PlanStage.STAGED,
            telemetry = StorageTelemetry(1000L * 1024 * 1024 * 1024, 500L * 1024 * 1024 * 1024),
            config = FluxThresholdConfig()
        )
        assertEquals(2, summary.collisionCount)
        assertTrue(summary.blockingReasons.isNotEmpty())
    }
}
