package com.example.storage

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * Seeds a tangible local sandbox SDCard directory inside app-private filesDir so the user can
 * run the full T0 pipeline (Stage 0 Scout -> Rediscovery -> Adaptive Flux -> Atomic Repo Capsule
 * -> SHA-256 Verified Copy-Only Execution -> Live 1-Tap Unfold) on real files immediately,
 * alongside mounting any real device/SDCard tree via Android SAF.
 */
object SandboxTreeSeeder {

    private const val DAY_MS = 86_400_000L

    fun getSandboxRoot(context: Context): File = File(context.filesDir, "pixxl_sandbox_sdcard")
    fun getSandboxOutputRoot(context: Context): File = File(context.filesDir, "pixxl_sandbox_output")

    fun ensureSeeded(context: Context): File {
        val root = getSandboxRoot(context)
        val marker = File(root, ".sandbox_v1_ready")
        if (marker.exists() && root.listFiles()?.isNotEmpty() == true) {
            return root
        }

        root.mkdirs()
        val now = System.currentTimeMillis()

        // 1. Atomic Git/Gradle Code Repo (pixel-xl-suite) — should become ATOMIC_REPO_CAPSULE
        val pixelRepo = File(root, "pixel-xl-suite").apply { mkdirs() }
        File(pixelRepo, ".git").mkdirs()
        writeText(File(pixelRepo, ".git/HEAD"), "ref: refs/heads/main\n", now - 3 * DAY_MS)
        writeText(
            File(pixelRepo, "edge_mcp_gateway.py"),
            """
            # DD-10 Pixel 9 Pro XL Edge MCP Gateway (:8088)
            # Exposes read-only sdcard_scout_triage and sdcard_stage_plan endpoints.
            PORT = 8088
            def start_gateway():
                return {"status": "ready", "mode": "copy-only"}
            """.trimIndent(),
            now - 2 * DAY_MS
        )
        writeText(
            File(pixelRepo, "portal_registry.json"),
            """{"suite": "pixel-xl-suite", "dd": "DD-15", "tools": ["sdcard_organizer", "mesh_bridge"]}""",
            now - 4 * DAY_MS
        )
        writeText(
            File(pixelRepo, "pyproject.toml"),
            """[project]\nname = "pixel-xl-suite"\nversion = "1.5.0"\n""",
            now - 5 * DAY_MS
        )

        // 2. Active Legal Evidentiary Directory (with FUSE-illegal ':' char in filename)
        val legalDir = File(root, "Lyon_County_Filings_2026").apply { mkdirs() }
        writeText(
            File(legalDir, "Rosingana_Motion_Substitution_IAC_NRS176-165_26-CR-00251.txt"),
            """
            THIRD JUDICIAL DISTRICT COURT OF NEVADA — LYON COUNTY
            Case No. 26-CR-00251 | Related: 26-CV-0160
            MOTION FOR SUBSTITUTION OF COUNSEL PURSUANT TO NRS 176.165 AND SIXTH AMENDMENT.
            Petitioner A.J. Rosingana submits this record citing NRS 176.165, NRS 199.280, NRCP 37(e),
            and the Fourteenth Amendment regarding Badge #0166 and Badge #0168 incident logs.
            """.trimIndent(),
            now - 6 * DAY_MS
        )
        writeText(
            File(legalDir, "0.44_Timeline_Youngs_Hearing_Spinuzzi.md"),
            """
            # Timeline Summary — Case 25 CR 00598 3H & 26-CR-00251
            Chronological evidence index covering NRS 239.010 public records requests and 42 U.S.C. § 12132 ADA compliance.
            Badge #0012 verification attached for Walker River Justice Court review.
            """.trimIndent(),
            now - 9 * DAY_MS
        )

        // 3. Central Design Docs (modern themes: manifest, triage, mesh, pixel, portal)
        val ddDir = File(root, "00_Central_Design_Docs").apply { mkdirs() }
        writeText(
            File(ddDir, "DD_14_COPY_ONLY_RESTRUCTURE_PLAN.md"),
            """
            # DD-14 Copy-Only Restructure & Staging Gate
            Defines PROPOSED -> STAGED -> APPROVED -> EXECUTE with zero source mutations (sourceMutations=0).
            Includes SHA-256 verification, FUSE filename sanitization, and README_PROVENANCE.md generation.
            """.trimIndent(),
            now - 7 * DAY_MS
        )
        writeText(
            File(ddDir, "DD_15_PIXXL_ADAPTIVE_FLUX_SDCARD.md"),
            """
            # DD-15 Pixel 9 Pro XL Adaptive Flux SDCard Organizer
            Pairs deterministic T0 filesystem scouting with dynamic flux Pointer Stubs and Atomic Repo Capsules.
            """.trimIndent(),
            now - 1 * DAY_MS
        )

        // 4. Dormant Rediscovery Gems (>= 90 days old) + Exact Duplicate Backup Copy
        val backupMesh1 = File(root, "X_SDCard_Backup/verified_mesh_documents").apply { mkdirs() }
        val meshBridgeContent = """
            # Pixel Mesh & Scrcpy Connectivity Sentinel Prototype (v1)
            # Bridges Pixel XL Debian Terminal /mnt/shared with ADB & Portal Hub :8088.
            class PixelMeshBridge:
                def sync_portal_manifest(self):
                    return "ok"
        """.trimIndent()
        writeText(File(backupMesh1, "colab_mesh_bridge_prototype.py"), meshBridgeContent, now - 108 * DAY_MS)
        writeText(
            File(backupMesh1, "scrcpy_connectivity_sentinel.py"),
            """
            # Original connectivity sentinel research script for Pixel XL USB/Wi-Fi mesh handoff.
            def check_portal_heartbeat(host="127.0.0.1", port=8088):
                return True
            """.trimIndent(),
            now - 114 * DAY_MS
        )

        // Exact duplicate copy inside another backup path (tests SHA-256 duplicate collapsing!)
        val backupMesh2 = File(root, "X_SDCard_Backup/verified_mesh_documents_copy2").apply { mkdirs() }
        writeText(File(backupMesh2, "colab_mesh_bridge_prototype.py"), meshBridgeContent, now - 102 * DAY_MS)

        // 5. Dormant Research & Nostalgia Gems (SilverRoses Dashboard + Isometric Auto-Battler)
        val researchDir = File(root, "SilverRoses_Research_Archive").apply { mkdirs() }
        writeText(
            File(researchDir, "badge_record_migration_0004.py"),
            """
            # Django dashboard migration adding BadgeRecord fingerprint & incident timeline model.
            # Reusable for Lyon County Badge #0166 and ADA compliance dashboard tracking.
            MIGRATION_ID = "0004_badge_fingerprint"
            """.trimIndent(),
            now - 126 * DAY_MS
        )
        writeText(
            File(researchDir, "Tri_Faction_Isometric_AutoBattler_Original_Blueprint.md"),
            """
            # Tri-Faction Isometric Auto-Battler — Original Genesis Prototype Blueprint
            Nostalgia research notes for tactical hex-grid pathfinding, unit synergy matrices, and shader fog.
            """.trimIndent(),
            now - 165 * DAY_MS
        )
        writeText(
            File(researchDir, "NAVIGATION_MANIFEST.json"),
            """{"project": "00_MindMesh_Core", "version": "1.0", "nodes": ["portal", "manifest", "sentinel"]}""",
            now - 134 * DAY_MS
        )

        // 6. Heavy Media & Archive Directory (triggers Adaptive Dynamic Flux POINTER_STUB!)
        val mediaDir = File(root, "ScreenRecordings_And_Tarballs").apply { mkdirs() }
        writeBinaryPayload(File(mediaDir, "PixelXL_Portal_Walkthrough_4K.mp4"), sizeBytes = 11 * 1024 * 1024, seedByte = 0x4D, modifiedMs = now - 18 * DAY_MS)
        writeBinaryPayload(File(mediaDir, "Legacy_SDCard_Snapshot_2025.tar.gz"), sizeBytes = 13 * 1024 * 1024, seedByte = 0x5A, modifiedMs = now - 190 * DAY_MS)

        // 7. System / Build Noise Directories (should auto-flag SKIP_NOISE)
        val thumbDir = File(root, ".thumbnails").apply { mkdirs() }
        writeText(File(thumbDir, "thumbdata4.idx"), "cache-noise", now - 20 * DAY_MS)
        val ipynbDir = File(root, ".ipynb_checkpoints").apply { mkdirs() }
        writeText(File(ipynbDir, "scratch-checkpoint.ipynb"), "{}", now - 35 * DAY_MS)

        writeText(marker, "ready", now)
        return root
    }

    private fun writeText(file: File, content: String, modifiedMs: Long) {
        file.parentFile?.mkdirs()
        file.writeText(content)
        file.setLastModified(modifiedMs)
    }

    private fun writeBinaryPayload(file: File, sizeBytes: Int, seedByte: Int, modifiedMs: Long) {
        file.parentFile?.mkdirs()
        val chunk = ByteArray(64 * 1024) { idx -> ((seedByte + idx) and 0xFF).toByte() }
        FileOutputStream(file).use { out ->
            var remaining = sizeBytes
            while (remaining > 0) {
                val toWrite = minOf(remaining, chunk.size)
                out.write(chunk, 0, toWrite)
                remaining -= toWrite
            }
        }
        file.setLastModified(modifiedMs)
    }
}
