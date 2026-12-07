package com.example.engine

enum class FluxProfile(val label: String, val multiplier: Double, val subtitle: String) {
    CONSERVATIVE("Tight", 0.60, "Prefers Pointer Stubs earlier to maximize free flash"),
    BALANCED("Balanced", 1.00, "Dynamic flux curve tuned for 512GB-1TB Pixel headroom"),
    EXPANSIVE("Generous", 1.55, "Copies larger documents & archives fully while free space allows")
}

enum class FileCategory(val label: String, val fluxWeight: Double) {
    LEGAL_EVIDENCE("Legal / Evidence", 2.0),
    CODE_DOC("Code / Docs", 1.75),
    DATA_CONFIG("Data / JSON", 1.45),
    GENERAL("General", 1.0),
    ARCHIVE_BINARY("Archive / APK", 0.45),
    MEDIA_HEAVY("Video / Media", 0.35)
}

enum class TriageTier(val label: String) {
    ATOMIC_REPO("ATOMIC REPO"),
    HIGH_SIGNAL("HIGH SIGNAL"),
    NORMAL("NORMAL"),
    DEFER_ARCHIVE("DEFER ARCHIVE"),
    SKIP_NOISE("SKIP NOISE")
}

enum class PlanStage(val stepIndex: Int, val label: String) {
    PROPOSED(0, "PROPOSED"),
    STAGED(1, "STAGED"),
    APPROVED(2, "APPROVED"),
    EXECUTED(3, "EXECUTED")
}

enum class CopyAction(val label: String) {
    FULL_COPY("FULL COPY"),
    POINTER_STUB("POINTER STUB"),
    ATOMIC_REPO_CAPSULE("REPO CAPSULE"),
    DEDUP_COLLAPSED("DEDUP SKIP"),
    SKIP_NOISE("SKIP NOISE")
}

data class StorageTelemetry(
    val totalBytes: Long,
    val freeBytes: Long,
    val mountLabel: String = "/mnt/shared (Device Storage)",
    val isSimulatedOverride: Boolean = false
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val freeRatio: Double get() = if (totalBytes > 0L) (freeBytes.toDouble() / totalBytes.toDouble()).coerceIn(0.0, 1.0) else 0.0
    val usedPercent: Int get() = ((1.0 - freeRatio) * 100.0).toInt().coerceIn(0, 100)
    val isHighCapacityClass: Boolean get() = totalBytes >= 450L * 1024L * 1024L * 1024L // 512GB / 1TB tier
}

data class FluxThresholdConfig(
    val profile: FluxProfile = FluxProfile.BALANCED,
    val baseAnchorMb: Double = 38.0,
    val minFloorMb: Double = 8.0,
    val maxCeilingMb: Double = 180.0,
    val storageCeilingPercent: Int = 85,
    val deduplicateByHash: Boolean = true,
    val encapsulateAtomicRepos: Boolean = true
)

data class FluxDecision(
    val action: CopyAction,
    val effectiveCutoffBytes: Long,
    val categoryWeight: Double,
    val reason: String
)

data class FluxCurvePoint(
    val freeRatio: Float,
    val codeDocMb: Float,
    val mediaArchiveMb: Float
)

data class ScannedFileNode(
    val id: String,
    val name: String,
    val relativePath: String,
    val parentRelativePath: String,
    val sourceUriOrPath: String,
    val isSafUri: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mimeType: String,
    val extension: String,
    val sha256: String,
    val textPreview: String = "",
    val category: FileCategory = FileCategory.GENERAL,
    val detectedCases: List<String> = emptyList(),
    val detectedStatutes: List<String> = emptyList(),
    val detectedBadges: List<String> = emptyList(),
    val synopsis: String = "",
    val isInsideAtomicRepo: Boolean = false,
    val atomicRepoRootPath: String? = null
)

data class DirectoryTriageItem(
    val id: String,
    val name: String,
    val relativePath: String,
    val sourceUriOrPath: String,
    val depth: Int,
    val directFileCount: Int,
    val totalFileCount: Int,
    val totalBytes: Long,
    val newestModifiedMs: Long,
    val oldestModifiedMs: Long,
    val priorityScore: Int,
    val tier: TriageTier,
    val isAtomicRepo: Boolean,
    val repoMarkers: List<String>,
    val recommendedBucket: String,
    val scrubSelected: Boolean,
    val detectedCases: List<String>,
    val detectedStatutes: List<String>,
    val entrypoints: List<String> = emptyList()
)

data class RediscoveryGem(
    val fileId: String,
    val fileName: String,
    val relativePath: String,
    val sourceUriOrPath: String,
    val isSafUri: Boolean,
    val sizeBytes: Long,
    val ageDays: Int,
    val score: Int,
    val matchedModernThemes: List<String>,
    val nostalgiaCues: List<String>,
    val targetProjectBucket: String,
    val duplicateHiddenCount: Int,
    val sha256: String,
    val synopsis: String,
    val selectedForBundle: Boolean = true
)

data class RestructurePlanRow(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val sourceRelativePath: String,
    val sourceUriOrPath: String,
    val isSafUri: Boolean,
    val destinationRelativePath: String,
    val targetBucket: String,
    val action: CopyAction,
    val sizeBytes: Long,
    val estimatedWrittenBytes: Long,
    val fluxCutoffBytes: Long,
    val sha256: String,
    val lastModifiedMs: Long,
    val mimeType: String,
    val isAtomicRepo: Boolean = false,
    val repoMarkers: List<String> = emptyList(),
    val repoFileCount: Int = 0,
    val repoEntrypoints: List<String> = emptyList(),
    val collisionDetected: Boolean = false,
    val approved: Boolean = true,
    val reason: String = "",
    val isFromRediscoveryBundle: Boolean = false
)

data class StagingValidationSummary(
    val stage: PlanStage,
    val totalRows: Int,
    val approvedRows: Int,
    val fullCopyCount: Int,
    val pointerStubCount: Int,
    val repoCapsuleCount: Int,
    val dedupSkippedCount: Int,
    val collisionCount: Int,
    val totalSourceBytes: Long,
    val estimatedOutputBytes: Long,
    val bytesSaved: Long,
    val projectedUsedPercent: Int,
    val exceedsStorageCeiling: Boolean,
    val blockingReasons: List<String>
)

data class ProvenanceEntry(
    val id: String,
    val runId: String,
    val sourceName: String,
    val sourceRelativePath: String,
    val sourceUriOrPath: String,
    val isSafSource: Boolean,
    val destRelativePath: String,
    val destUriOrPath: String,
    val isSafDest: Boolean,
    val action: CopyAction,
    val expectedSha256: String,
    val verifiedSha256: String,
    val verifiedOk: Boolean,
    val originalSizeBytes: Long,
    val writtenSizeBytes: Long,
    val isUnfolded: Boolean = false,
    val timestampMs: Long
)

data class MaterializeReport(
    val runId: String,
    val timestampMs: Long,
    val destinationRootLabel: String,
    val isDryRun: Boolean,
    val totalCopied: Int,
    val totalStubsCreated: Int,
    val totalCapsulesCreated: Int,
    val totalDedupSkipped: Int,
    val totalVerifiedOk: Int,
    val sourceMutationsCount: Int = 0, // Structurally guaranteed 0
    val bytesWritten: Long,
    val bytesSaved: Long,
    val entries: List<ProvenanceEntry>
)

fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    val tb = gb * 1024.0
    return when {
        bytes >= tb -> String.format("%.2f TB", bytes / tb)
        bytes >= gb -> String.format("%.2f GB", bytes / gb)
        bytes >= mb -> String.format("%.1f MB", bytes / mb)
        bytes >= kb -> String.format("%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}
