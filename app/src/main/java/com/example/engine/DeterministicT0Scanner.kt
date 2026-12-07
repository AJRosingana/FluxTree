package com.example.engine

import java.util.Locale
import kotlin.math.min

/**
 * Deterministic T0 Engine (0% LLM tokens) unifying:
 * - Variant 1: Evidentiary & Technical Signal Extraction (Case numbers, NRS/USC statutes, badges, synopses)
 * - Variant 2: Stage 0 Preliminary Directory Discovery & Triage Scout + Atomic Repo detection
 * - Variant 3: Copy-Only Restructure Planner + PROPOSED -> STAGED -> APPROVED collision & ceiling gate
 * - Variant 4: Rediscovery Scout (modern themes <45d, dormant gems >=90d, MD5/SHA-256 dedup, project routing)
 */
object DeterministicT0Scanner {

    private val noiseDirNames = setOf(
        ".thumbnails", ".trash", ".trash-1000", "lost.dir", "node_modules", ".gradle",
        "__pycache__", ".ipynb_checkpoints", ".cache", "intermediates", ".idea", "cache"
    )

    private val atomicRepoMarkers = setOf(
        ".git", "build.gradle.kts", "build.gradle", "settings.gradle.kts",
        "package.json", "cargo.toml", "pyproject.toml", "go.mod", "pubspec.yaml"
    )

    private val pathNoiseStopWords = setOf(
        "backup", "backups", "sdcard", "copy", "copy2", "shared", "download", "downloads",
        "temp", "tmp", "new", "old", "final", "draft", "drafts", "misc", "files", "data",
        "folder", "dir", "root", "android", "storage", "emulated", "mnt", "home", "user",
        "untitled", "document", "documents", "file", "test", "tests", "txt", "pdf", "json", "md"
    )

    private val nostalgiaCueTokens = setOf(
        "prototype", "research", "first", "original", "legacy", "v1", "genesis", "classic",
        "arena", "battler", "blueprint", "experiment", "sandbox", "early", "retro", "archive",
        "sentinel", "mesh", "portal", "mindmesh", "silverroses"
    )

    // Real-world legal & technical signal patterns (zero-hallucination regex, underscore-safe for filenames)
    private val caseNumberRegex = Regex(
        """(?<![A-Za-z0-9])(?:\d{2}-[A-Z]{2,3}-\d{3,6}|\d{2}\s+(?:CR|CV|TR)\s+\d{4,6}(?:\s+[A-Z0-9]{1,3})?)(?![A-Za-z0-9])"""
    )
    private val statuteRegex = Regex(
        """(?<![A-Za-z0-9])(?:NRS\s+\d+(?:\.\d+)?(?:\(\d+\))?|NRCP\s+\d+(?:\([a-z0-9]+\))?|\d+\s+U\.S\.C\.\s+§\s*\d+|(?:First|Fourth|Fifth|Sixth|Fourteenth)\s+Amendment)(?![A-Za-z0-9])"""
    )
    private val badgeRegex = Regex("""(?<![A-Za-z0-9])Badge\s*#\d{3,6}(?![A-Za-z0-9])""", RegexOption.IGNORE_CASE)

    fun extractSignals(fileName: String, text: String): Triple<List<String>, List<String>, List<String>> {
        val combined = "$fileName\n$text"
        val cases = caseNumberRegex.findAll(combined).map { it.value.trim() }.distinct().take(8).toList()
        val statutes = statuteRegex.findAll(combined).map { it.value.trim() }.distinct().take(12).toList()
        val badges = badgeRegex.findAll(combined).map { it.value.trim() }.distinct().take(6).toList()
        return Triple(cases, statutes, badges)
    }

    fun buildDeterministicSynopsis(fileName: String, text: String, cases: List<String>, statutes: List<String>): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return "Binary or non-text record '$fileName' indexed by metadata & SHA-256 checksum."
        }
        // Protect initials like A.J. from mid-name sentence splits
        val protected = trimmed.replace(Regex("""\b([A-Z])\.([A-Z])\."""), "$1_$2_")
        val sentences = protected
            .replace("\r", "\n")
            .split(Regex("""(?<=[.!?])\s+|\n+"""))
            .map { it.replace(Regex("""\b([A-Z])_([A-Z])_"""), "$1.$2.").trim() }
            .filter { it.length >= 24 && !it.startsWith("#") && !it.startsWith("---") }

        val picked = sentences.take(2).joinToString(" ")
        val base = if (picked.isNotBlank()) picked.take(240) else trimmed.take(180)
        val signalTail = buildString {
            if (cases.isNotEmpty()) append(" [Cases: ${cases.take(2).joinToString(", ")}]")
            if (statutes.isNotEmpty()) append(" [Statutes: ${statutes.take(2).joinToString(", ")}]")
        }
        return (base + signalTail).trim()
    }

    fun isNoiseDirectoryName(name: String): Boolean {
        val lower = name.lowercase(Locale.US)
        return lower in noiseDirNames || lower.startsWith(".trash")
    }

    fun detectAtomicRepoMarkers(childNames: Collection<String>): List<String> {
        return childNames
            .filter { it.lowercase(Locale.US) in atomicRepoMarkers }
            .distinct()
            .sorted()
    }

    fun recommendDestinationBucket(
        relativePath: String,
        name: String,
        isAtomicRepo: Boolean,
        cases: List<String>,
        statutes: List<String>
    ): String {
        val hay = "$relativePath/$name".lowercase(Locale.US)
        return when {
            isAtomicRepo -> "05_Atomic_Code_Repos"
            cases.isNotEmpty() || statutes.isNotEmpty() ||
                hay.contains("lyon") || hay.contains("court") || hay.contains("legal") ||
                hay.contains("filing") || hay.contains("ada") || hay.contains("grayhound") ||
                hay.contains("mandamus") -> "03_Legal_Evidentiary"
            hay.contains("pixel") || hay.contains("mesh") || hay.contains("portal") ||
                hay.contains("scrcpy") || hay.contains("adb") || hay.contains("antigravity") -> "01_Pixel_Mesh_Portal_Suite"
            hay.contains("manifest") || hay.contains("triage") || hay.contains("design_docs") ||
                hay.contains("dd_") || hay.contains("dd-") -> "02_Drive_Manifest_Suite"
            hay.contains("mindmesh") || hay.contains("research") || hay.contains("prototype") ||
                hay.contains("battler") || hay.contains("silverroses") || hay.contains("dashboard") -> "04_Research_And_Prototypes"
            hay.contains("video") || hay.contains("dcim") || hay.contains("media") ||
                hay.contains("backup") || hay.contains("apk") -> "06_Media_And_Backups"
            else -> "07_General_Workspace"
        }
    }

    /**
     * Scores a directory 0-100 deterministically (Variant 2 Stage 0 Scout).
     */
    fun scoreDirectory(
        name: String,
        relativePath: String,
        totalFiles: Int,
        totalBytes: Long,
        newestModifiedMs: Long,
        isAtomicRepo: Boolean,
        casesCount: Int,
        statutesCount: Int,
        nowMs: Long
    ): Pair<Int, TriageTier> {
        if (isNoiseDirectoryName(name)) {
            return 5 to TriageTier.SKIP_NOISE
        }
        var score = 28
        if (isAtomicRepo) score += 34
        val ageDays = ((nowMs - newestModifiedMs).coerceAtLeast(0L) / (1000L * 60L * 60L * 24L)).toInt()
        when {
            ageDays <= 14 -> score += 22
            ageDays <= 45 -> score += 16
            ageDays <= 120 -> score += 9
            else -> score += 3
        }
        score += min(18, totalFiles * 2)
        score += min(15, casesCount * 8 + statutesCount * 3)

        val lower = "$relativePath/$name".lowercase(Locale.US)
        if (lower.contains("pixel") || lower.contains("mesh") || lower.contains("lyon") ||
            lower.contains("design") || lower.contains("manifest") || lower.contains("silverroses") ||
            lower.contains("mindmesh")
        ) {
            score += 14
        }
        if (totalFiles == 0 && totalBytes == 0L) score = 12

        val finalScore = score.coerceIn(0, 100)
        val tier = when {
            isAtomicRepo -> TriageTier.ATOMIC_REPO
            finalScore >= 65 -> TriageTier.HIGH_SIGNAL
            finalScore >= 42 -> TriageTier.NORMAL
            else -> TriageTier.DEFER_ARCHIVE
        }
        return finalScore to tier
    }

    /**
     * Variant 4 Rediscovery Scout:
     * 1. Learns "modern themes" from files modified within 45 days (filtering path noise words)
     * 2. Scores dormant files (>= 90 days untouched) combining theme overlap, nostalgia cues, age, & code/doc value
     * 3. Collapses duplicates by SHA-256 (or cleaned title + size)
     * 4. Routes gems to Current-Project Bundles
     */
    fun discoverRediscoveryGems(
        files: List<ScannedFileNode>,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<List<String>, List<RediscoveryGem>> {
        val dayMs = 1000L * 60L * 60L * 24L
        val recentFiles = files.filter { ((nowMs - it.lastModifiedMs) / dayMs) <= 45L }
        val dormantFiles = files.filter { ((nowMs - it.lastModifiedMs) / dayMs) >= 90L && !it.isInsideAtomicRepo }

        // Step 1: Extract modern theme frequencies from recent files
        val themeCounts = mutableMapOf<String, Int>()
        for (file in recentFiles) {
            extractCleanTokens("${file.name} ${file.relativePath}").forEach { token ->
                themeCounts[token] = (themeCounts[token] ?: 0) + 1
            }
        }
        val modernThemes = themeCounts.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(18)
        val modernThemeSet = modernThemes.toSet()

        // Step 2: Score dormant candidates
        data class ScoredCandidate(
            val file: ScannedFileNode,
            val ageDays: Int,
            val score: Int,
            val matchedThemes: List<String>,
            val cues: List<String>,
            val dedupKey: String
        )

        val candidates = dormantFiles.mapNotNull { file ->
            val ageDays = ((nowMs - file.lastModifiedMs).coerceAtLeast(0L) / dayMs).toInt()
            val tokens = extractCleanTokens("${file.name} ${file.relativePath} ${file.textPreview.take(240)}")
            val matchedThemes = tokens.filter { it in modernThemeSet }.distinct().take(5)
            val matchedCues = tokens.filter { it in nostalgiaCueTokens }.distinct().take(4)

            var score = 20
            score += min(35, matchedThemes.size * 12)
            score += min(24, matchedCues.size * 10)
            score += min(15, (ageDays - 85) / 14)
            if (file.category == FileCategory.CODE_DOC || file.category == FileCategory.DATA_CONFIG) score += 12
            if (file.category == FileCategory.LEGAL_EVIDENCE) score += 10
            if (file.detectedCases.isNotEmpty() || file.detectedStatutes.isNotEmpty()) score += 8

            val finalScore = score.coerceIn(0, 100)
            if (finalScore < 35) return@mapNotNull null

            val normalizedName = file.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
            val dedupKey = if (file.sha256.isNotBlank() && file.sha256 != "meta-only") {
                "sha:${file.sha256}"
            } else {
                "meta:$normalizedName:${file.sizeBytes}"
            }

            ScoredCandidate(
                file = file,
                ageDays = ageDays,
                score = finalScore,
                matchedThemes = matchedThemes,
                cues = matchedCues,
                dedupKey = dedupKey
            )
        }

        // Step 3: Collapse duplicates keeping highest-scored copy
        val grouped = candidates.groupBy { it.dedupKey }
        val gems = grouped.values.map { group ->
            val winner = group.maxByOrNull { it.score }!!
            val bucket = recommendDestinationBucket(
                relativePath = winner.file.relativePath,
                name = winner.file.name,
                isAtomicRepo = false,
                cases = winner.file.detectedCases,
                statutes = winner.file.detectedStatutes
            )
            RediscoveryGem(
                fileId = winner.file.id,
                fileName = winner.file.name,
                relativePath = winner.file.relativePath,
                sourceUriOrPath = winner.file.sourceUriOrPath,
                isSafUri = winner.file.isSafUri,
                sizeBytes = winner.file.sizeBytes,
                ageDays = winner.ageDays,
                score = winner.score,
                matchedModernThemes = winner.matchedThemes,
                nostalgiaCues = winner.cues,
                targetProjectBucket = bucket,
                duplicateHiddenCount = (group.size - 1).coerceAtLeast(0),
                sha256 = winner.file.sha256,
                synopsis = winner.file.synopsis.ifBlank {
                    "Dormant ${winner.ageDays}d record matching ${winner.matchedThemes.joinToString(", ").ifBlank { "nostalgia archive signals" }}."
                },
                selectedForBundle = winner.score >= 52
            )
        }.sortedByDescending { it.score }

        return modernThemes to gems
    }

    /**
     * Variant 3 Copy-Only Planner:
     * Builds a PROPOSED plan from selected Triage directories + selected Rediscovery gems,
     * applying Atomic Repo Capsule detection and Adaptive Dynamic Flux Cutoff decisions.
     */
    fun buildProposedPlan(
        directories: List<DirectoryTriageItem>,
        files: List<ScannedFileNode>,
        gems: List<RediscoveryGem>,
        telemetry: StorageTelemetry,
        config: FluxThresholdConfig,
        destinationRootName: String = "00_PixXL_Restructured_2026"
    ): List<RestructurePlanRow> {
        val safeRoot = AdaptiveFluxEngine.sanitizeFuseSegment(destinationRootName)
        val rows = mutableListOf<RestructurePlanRow>()
        val selectedDirs = directories.filter { it.scrubSelected && it.tier != TriageTier.SKIP_NOISE }
        val seenHashes = mutableSetOf<String>()
        val plannedSourceIds = mutableSetOf<String>()
        var pendingBytes = 0L

        // 1. Atomic Repo Capsules first (preserve repo boundaries without scattering files)
        if (config.encapsulateAtomicRepos) {
            selectedDirs.filter { it.isAtomicRepo }.forEach { repoDir ->
                val safeRepoName = AdaptiveFluxEngine.sanitizeFuseSegment(repoDir.name)
                val destPath = "$safeRoot/${repoDir.recommendedBucket}/${safeRepoName}.repo_capsule"
                val capsuleSize = 8_192L // REPO_CAPSULE.json + README_CAPSULE.md + unfold_repo.sh
                pendingBytes += capsuleSize
                rows.add(
                    RestructurePlanRow(
                        id = "row_capsule_${repoDir.id}",
                        sourceId = repoDir.id,
                        sourceName = repoDir.name,
                        sourceRelativePath = repoDir.relativePath,
                        sourceUriOrPath = repoDir.sourceUriOrPath,
                        isSafUri = false,
                        destinationRelativePath = destPath,
                        targetBucket = repoDir.recommendedBucket,
                        action = CopyAction.ATOMIC_REPO_CAPSULE,
                        sizeBytes = repoDir.totalBytes,
                        estimatedWrittenBytes = capsuleSize,
                        fluxCutoffBytes = 0L,
                        sha256 = "capsule-${repoDir.id.take(12)}",
                        lastModifiedMs = repoDir.newestModifiedMs,
                        mimeType = "application/x-repo-capsule",
                        isAtomicRepo = true,
                        repoMarkers = repoDir.repoMarkers,
                        repoFileCount = repoDir.totalFileCount,
                        repoEntrypoints = repoDir.entrypoints,
                        approved = true,
                        reason = "Atomic repo (${repoDir.repoMarkers.joinToString(", ")}) -> lightweight .repo_capsule + unfold_repo.sh (saves ${formatBytes((repoDir.totalBytes - capsuleSize).coerceAtLeast(0L))})"
                    )
                )
            }
        }

        val atomicRepoPaths = selectedDirs.filter { it.isAtomicRepo && config.encapsulateAtomicRepos }
            .map { it.relativePath }
            .toSet()

        // 2. Selected Rediscovery Project Bundles
        gems.filter { it.selectedForBundle }.forEach { gem ->
            val fileNode = files.firstOrNull { it.id == gem.fileId }
            val safeName = AdaptiveFluxEngine.sanitizeFuseSegment(gem.fileName)
            val category = fileNode?.category ?: AdaptiveFluxEngine.classifyFileCategory(gem.fileName, gem.fileName.substringAfterLast('.', ""), gem.relativePath)
            val isDupe = gem.sha256.isNotBlank() && gem.sha256 != "meta-only" && !seenHashes.add(gem.sha256)
            val probeFile = fileNode ?: ScannedFileNode(
                id = gem.fileId,
                name = gem.fileName,
                relativePath = gem.relativePath,
                parentRelativePath = "",
                sourceUriOrPath = gem.sourceUriOrPath,
                isSafUri = gem.isSafUri,
                sizeBytes = gem.sizeBytes,
                lastModifiedMs = System.currentTimeMillis() - gem.ageDays * 86_400_000L,
                mimeType = "application/octet-stream",
                extension = gem.fileName.substringAfterLast('.', ""),
                sha256 = gem.sha256,
                category = category
            )
            val decision = AdaptiveFluxEngine.evaluateFileAction(probeFile, telemetry, config, pendingBytes, isDupe)
            val destPath = when (decision.action) {
                CopyAction.POINTER_STUB -> "$safeRoot/${gem.targetProjectBucket}/Rediscovered_Gems/${safeName}.shortcut.json"
                else -> "$safeRoot/${gem.targetProjectBucket}/Rediscovered_Gems/$safeName"
            }
            val estOut = when (decision.action) {
                CopyAction.FULL_COPY -> gem.sizeBytes
                CopyAction.POINTER_STUB -> 3_072L
                else -> 0L
            }
            pendingBytes += estOut
            plannedSourceIds.add(gem.fileId)

            rows.add(
                RestructurePlanRow(
                    id = "row_gem_${gem.fileId}",
                    sourceId = gem.fileId,
                    sourceName = gem.fileName,
                    sourceRelativePath = gem.relativePath,
                    sourceUriOrPath = gem.sourceUriOrPath,
                    isSafUri = gem.isSafUri,
                    destinationRelativePath = destPath,
                    targetBucket = gem.targetProjectBucket,
                    action = decision.action,
                    sizeBytes = gem.sizeBytes,
                    estimatedWrittenBytes = estOut,
                    fluxCutoffBytes = decision.effectiveCutoffBytes,
                    sha256 = gem.sha256,
                    lastModifiedMs = probeFile.lastModifiedMs,
                    mimeType = probeFile.mimeType,
                    approved = decision.action != CopyAction.DEDUP_COLLAPSED,
                    reason = "Rediscovery Bundle (${gem.ageDays}d) · ${decision.reason}",
                    isFromRediscoveryBundle = true
                )
            )
        }

        // 3. Files inside selected non-atomic directories
        val selectedDirMap = selectedDirs.filterNot { it.isAtomicRepo && config.encapsulateAtomicRepos }
            .associateBy { it.relativePath }

        files.forEach { file ->
            if (file.id in plannedSourceIds) return@forEach
            if (file.atomicRepoRootPath != null && file.atomicRepoRootPath in atomicRepoPaths) return@forEach

            val matchingDir = selectedDirMap.entries
                .filter { (dirPath, _) ->
                    dirPath.isEmpty() || file.relativePath == dirPath || file.relativePath.startsWith("$dirPath/")
                }
                .maxByOrNull { it.key.length }
                ?.value ?: return@forEach

            val isDupe = file.sha256.isNotBlank() && file.sha256 != "meta-only" && !seenHashes.add(file.sha256)
            val decision = AdaptiveFluxEngine.evaluateFileAction(file, telemetry, config, pendingBytes, isDupe)
            val safeSubPath = AdaptiveFluxEngine.sanitizeFuseRelativePath(file.relativePath)
            val destPath = when (decision.action) {
                CopyAction.POINTER_STUB -> "$safeRoot/${matchingDir.recommendedBucket}/${safeSubPath}.shortcut.json"
                else -> "$safeRoot/${matchingDir.recommendedBucket}/$safeSubPath"
            }
            val estOut = when (decision.action) {
                CopyAction.FULL_COPY -> file.sizeBytes
                CopyAction.POINTER_STUB -> 3_072L
                else -> 0L
            }
            pendingBytes += estOut
            plannedSourceIds.add(file.id)

            rows.add(
                RestructurePlanRow(
                    id = "row_file_${file.id}",
                    sourceId = file.id,
                    sourceName = file.name,
                    sourceRelativePath = file.relativePath,
                    sourceUriOrPath = file.sourceUriOrPath,
                    isSafUri = file.isSafUri,
                    destinationRelativePath = destPath,
                    targetBucket = matchingDir.recommendedBucket,
                    action = decision.action,
                    sizeBytes = file.sizeBytes,
                    estimatedWrittenBytes = estOut,
                    fluxCutoffBytes = decision.effectiveCutoffBytes,
                    sha256 = file.sha256,
                    lastModifiedMs = file.lastModifiedMs,
                    mimeType = file.mimeType,
                    approved = decision.action != CopyAction.DEDUP_COLLAPSED,
                    reason = decision.reason
                )
            )
        }

        return markCollisions(rows)
    }

    /**
     * Checks case-insensitive destination collisions (critical for Android FUSE / exFAT!)
     * and computes pre-flight storage ceiling validation.
     */
    fun markCollisions(rows: List<RestructurePlanRow>): List<RestructurePlanRow> {
        val activePaths = rows
            .filter { it.approved && it.action != CopyAction.DEDUP_COLLAPSED && it.action != CopyAction.SKIP_NOISE }
            .groupBy { it.destinationRelativePath.lowercase(Locale.US) }

        return rows.map { row ->
            val key = row.destinationRelativePath.lowercase(Locale.US)
            val collides = row.approved &&
                row.action != CopyAction.DEDUP_COLLAPSED &&
                (activePaths[key]?.size ?: 0) > 1
            row.copy(collisionDetected = collides)
        }
    }

    fun evaluateStagingSummary(
        rows: List<RestructurePlanRow>,
        currentStage: PlanStage,
        telemetry: StorageTelemetry,
        config: FluxThresholdConfig
    ): StagingValidationSummary {
        val checked = markCollisions(rows)
        val approvedRows = checked.filter { it.approved }
        val fullCopy = approvedRows.count { it.action == CopyAction.FULL_COPY }
        val stubs = approvedRows.count { it.action == CopyAction.POINTER_STUB }
        val capsules = approvedRows.count { it.action == CopyAction.ATOMIC_REPO_CAPSULE }
        val dedups = checked.count { it.action == CopyAction.DEDUP_COLLAPSED }
        val collisions = checked.count { it.collisionDetected }
        val totalSourceBytes = approvedRows.sumOf { it.sizeBytes }
        val estOutBytes = approvedRows.sumOf { it.estimatedWrittenBytes }
        val savedBytes = (totalSourceBytes - estOutBytes).coerceAtLeast(0L)

        val projectedUsedBytes = telemetry.usedBytes + estOutBytes
        val projectedUsedPct = if (telemetry.totalBytes > 0L) {
            ((projectedUsedBytes.toDouble() / telemetry.totalBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else {
            0
        }
        val exceedsCeiling = projectedUsedPct > config.storageCeilingPercent

        val blockers = mutableListOf<String>()
        if (approvedRows.isEmpty()) blockers.add("No approved rows selected in plan.")
        if (collisions > 0) blockers.add("$collisions case-insensitive FUSE destination collision(s) detected.")
        if (exceedsCeiling) blockers.add("Projected storage ($projectedUsedPct%) exceeds hard ${config.storageCeilingPercent}% ceiling.")

        return StagingValidationSummary(
            stage = currentStage,
            totalRows = checked.size,
            approvedRows = approvedRows.size,
            fullCopyCount = fullCopy,
            pointerStubCount = stubs,
            repoCapsuleCount = capsules,
            dedupSkippedCount = dedups,
            collisionCount = collisions,
            totalSourceBytes = totalSourceBytes,
            estimatedOutputBytes = estOutBytes,
            bytesSaved = savedBytes,
            projectedUsedPercent = projectedUsedPct,
            exceedsStorageCeiling = exceedsCeiling,
            blockingReasons = blockers
        )
    }

    private fun extractCleanTokens(input: String): List<String> {
        return input
            .lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 4 && it !in pathNoiseStopWords && !it.all { ch -> ch.isDigit() } }
            .distinct()
    }
}
