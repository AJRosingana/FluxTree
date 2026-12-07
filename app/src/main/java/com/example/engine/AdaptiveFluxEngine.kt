package com.example.engine

import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Adaptive Dynamic Flux Cutoff Engine + Android FUSE/exFAT Filename Sanitizer (DD-15).
 *
 * Instead of a static 25MB or 50MB cutoff, computes an intelligent dynamic threshold based on:
 * 1. Device free storage ratio (smooth nonlinear pressure curve)
 * 2. Absolute free headroom (e.g., 1TB Pixel 9 Pro XL with ~500GB free gets higher doc headroom)
 * 3. File category weight (code/legal docs copy fully much longer; heavy video/APK/archives stub earlier)
 * 4. Batch footprint dampener (tightens automatically as batch approaches 85% storage ceiling)
 */
object AdaptiveFluxEngine {

    private const val MB = 1024L * 1024L
    private const val GB = 1024L * MB

    private val heavyMediaExts = setOf(
        "mp4", "mkv", "mov", "avi", "webm", "m4v", "wav", "flac", "raw", "dng", "hevc"
    )
    private val heavyArchiveExts = setOf(
        "apk", "aab", "iso", "img", "tar", "gz", "tgz", "bz2", "xz", "7z", "rar", "zip", "bin", "dmg"
    )
    private val codeDocExts = setOf(
        "kt", "kts", "java", "py", "js", "mjs", "ts", "tsx", "gs", "sh", "md", "txt",
        "html", "css", "xml", "gradle", "toml", "yaml", "yml", "rs", "go", "c", "cpp", "h", "sql"
    )
    private val legalEvidenceExts = setOf("pdf", "docx", "doc", "rtf", "odt")
    private val dataConfigExts = setOf("json", "jsonl", "csv", "tsv", "sqlite", "db", "properties", "env")

    private val fuseIllegalChars = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private val multiUnderscore = Regex("_+")

    fun classifyFileCategory(fileName: String, extension: String, relativePath: String): FileCategory {
        val ext = extension.lowercase()
        val lowerPath = "$relativePath/$fileName".lowercase()
        return when {
            ext in heavyMediaExts -> FileCategory.MEDIA_HEAVY
            ext in heavyArchiveExts || fileName.lowercase().endsWith(".tar.gz") -> FileCategory.ARCHIVE_BINARY
            ext in legalEvidenceExts && (
                lowerPath.contains("court") || lowerPath.contains("motion") || lowerPath.contains("filing") ||
                    lowerPath.contains("lyon") || lowerPath.contains("ada") || lowerPath.contains("writ") ||
                    lowerPath.contains("order") || lowerPath.contains("nrs") || lowerPath.contains("legal")
                ) -> FileCategory.LEGAL_EVIDENCE
            ext in codeDocExts || ext in legalEvidenceExts -> FileCategory.CODE_DOC
            ext in dataConfigExts -> FileCategory.DATA_CONFIG
            else -> FileCategory.GENERAL
        }
    }

    /**
     * Computes the adaptive flux threshold in bytes for a specific file category.
     */
    fun computeFluxThresholdBytes(
        telemetry: StorageTelemetry,
        category: FileCategory,
        config: FluxThresholdConfig = FluxThresholdConfig(),
        pendingBatchBytes: Long = 0L
    ): Long {
        val effectiveFree = (telemetry.freeBytes - pendingBatchBytes).coerceAtLeast(0L)
        val effectiveFreeRatio = if (telemetry.totalBytes > 0L) {
            (effectiveFree.toDouble() / telemetry.totalBytes.toDouble()).coerceIn(0.0, 1.0)
        } else {
            0.25
        }

        // Smooth nonlinear ratio factor:
        // - At 15% free -> ~0.28x (tight)
        // - At 30% free -> ~0.64x
        // - At 50% free (e.g., 500GB/1TB) -> ~1.18x
        // - At 75% free -> ~1.72x
        val ratioFactor = (0.20 + 2.15 * effectiveFreeRatio.pow(1.15)).coerceIn(0.20, 2.35)

        // Headroom multiplier rewards large absolute free space (1TB Pixel 9 Pro XL with 300-500GB free)
        val freeGb = effectiveFree.toDouble() / GB.toDouble()
        val headroomFactor = when {
            freeGb >= 400.0 -> 1.35
            freeGb >= 200.0 -> 1.18
            freeGb >= 80.0 -> 1.00
            freeGb >= 25.0 -> 0.78
            else -> 0.50
        }

        // Hard safety dampener as projected usage approaches the storage ceiling (default 85%)
        val projectedUsedPct = ((1.0 - effectiveFreeRatio) * 100.0)
        val ceilingDampener = when {
            projectedUsedPct >= config.storageCeilingPercent -> 0.25
            projectedUsedPct >= config.storageCeilingPercent - 8 -> 0.55
            else -> 1.0
        }

        val rawMb = config.baseAnchorMb *
            config.profile.multiplier *
            ratioFactor *
            headroomFactor *
            category.fluxWeight *
            ceilingDampener

        val clampedMb = rawMb.coerceIn(config.minFloorMb, config.maxCeilingMb)
        return (clampedMb * MB).roundToLong()
    }

    /**
     * Evaluates whether a single non-repo file should be FULL_COPY or POINTER_STUB.
     */
    fun evaluateFileAction(
        file: ScannedFileNode,
        telemetry: StorageTelemetry,
        config: FluxThresholdConfig,
        pendingBatchBytes: Long = 0L,
        isDuplicateOfEarlier: Boolean = false
    ): FluxDecision {
        val cutoffBytes = computeFluxThresholdBytes(telemetry, file.category, config, pendingBatchBytes)
        if (isDuplicateOfEarlier && config.deduplicateByHash) {
            return FluxDecision(
                action = CopyAction.DEDUP_COLLAPSED,
                effectiveCutoffBytes = cutoffBytes,
                categoryWeight = file.category.fluxWeight,
                reason = "Identical SHA-256 already staged; collapsed to zero-byte duplicate skip"
            )
        }

        return if (file.sizeBytes >= cutoffBytes) {
            FluxDecision(
                action = CopyAction.POINTER_STUB,
                effectiveCutoffBytes = cutoffBytes,
                categoryWeight = file.category.fluxWeight,
                reason = "${formatBytes(file.sizeBytes)} >= dynamic ${formatBytes(cutoffBytes)} flux cutoff (${file.category.label}) -> Pointer Stub + 1-tap Unfold"
            )
        } else {
            FluxDecision(
                action = CopyAction.FULL_COPY,
                effectiveCutoffBytes = cutoffBytes,
                categoryWeight = file.category.fluxWeight,
                reason = "${formatBytes(file.sizeBytes)} < dynamic ${formatBytes(cutoffBytes)} flux cutoff (${file.category.label}) -> SHA-256 verified full copy"
            )
        }
    }

    /**
     * Generates points across 5%..95% free storage for rendering the live Flux Curve in Compose Canvas.
     */
    fun computeCurvePreview(
        telemetry: StorageTelemetry,
        config: FluxThresholdConfig
    ): List<FluxCurvePoint> {
        val total = telemetry.totalBytes.coerceAtLeast(128L * GB)
        return (1..19).map { step ->
            val freeRatio = step * 0.05
            val syntheticTelemetry = telemetry.copy(
                totalBytes = total,
                freeBytes = (total * freeRatio).roundToLong()
            )
            val codeMb = computeFluxThresholdBytes(syntheticTelemetry, FileCategory.CODE_DOC, config).toFloat() / MB
            val mediaMb = computeFluxThresholdBytes(syntheticTelemetry, FileCategory.MEDIA_HEAVY, config).toFloat() / MB
            FluxCurvePoint(
                freeRatio = freeRatio.toFloat(),
                codeDocMb = codeMb,
                mediaArchiveMb = mediaMb
            )
        }
    }

    /**
     * Sanitizes a single path segment for Android /mnt/shared (virtiofs / FUSE / exFAT).
     * Strips \ / : * ? " < > | control chars, and trailing spaces/dots.
     */
    fun sanitizeFuseSegment(rawSegment: String): String {
        val cleaned = rawSegment
            .replace(fuseIllegalChars, "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.', ' ')
            .replace(multiUnderscore, "_")
            .trim('_')
        return if (cleaned.isEmpty()) "unnamed_item" else cleaned.take(120)
    }

    fun sanitizeFuseRelativePath(rawRelativePath: String): String {
        return rawRelativePath
            .split('/', '\\')
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .joinToString("/") { sanitizeFuseSegment(it) }
    }
}
