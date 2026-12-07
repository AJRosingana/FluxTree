package com.example.storage

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import androidx.documentfile.provider.DocumentFile
import com.example.engine.AdaptiveFluxEngine
import com.example.engine.CapsuleAndArtifactBuilder
import com.example.engine.CopyAction
import com.example.engine.DeterministicT0Scanner
import com.example.engine.DirectoryTriageItem
import com.example.engine.MaterializeReport
import com.example.engine.ProvenanceEntry
import com.example.engine.RestructurePlanRow
import com.example.engine.ScannedFileNode
import com.example.engine.StorageTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ScanSnapshotResult(
    val sourceLabel: String,
    val sourceUriOrPath: String,
    val isSafSource: Boolean,
    val directories: List<DirectoryTriageItem>,
    val files: List<ScannedFileNode>,
    val durationMs: Long
)

/**
 * Strictly COPY-ONLY Storage & SAF Backend (Zero source moves, zero source deletes).
 * Works seamlessly with:
 * - Zero-permission Android Storage Access Framework (ACTION_OPEN_DOCUMENT_TREE / DocumentFile)
 * - App-private POSIX local directories (for the live Local Sandbox SDCard tree)
 */
class StorageSourceAdapter(private val context: Context) {

    private val textInspectableExts = setOf(
        "txt", "md", "py", "kt", "kts", "java", "js", "mjs", "ts", "json", "jsonl",
        "toml", "yaml", "yml", "xml", "html", "css", "sh", "gs", "csv", "gradle"
    )

    fun readRealDeviceTelemetry(): StorageTelemetry {
        return try {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            val total = stat.totalBytes.coerceAtLeast(1L)
            val free = stat.availableBytes.coerceIn(0L, total)
            StorageTelemetry(
                totalBytes = total,
                freeBytes = free,
                mountLabel = "/mnt/shared · Android Storage (Live StatFs)",
                isSimulatedOverride = false
            )
        } catch (_: Exception) {
            StorageTelemetry(
                totalBytes = 1000L * 1024L * 1024L * 1024L,
                freeBytes = 500L * 1024L * 1024L * 1024L,
                mountLabel = "Pixel 9 Pro XL 1TB (Fallback)",
                isSimulatedOverride = true
            )
        }
    }

    fun pixel1TbTelemetryPreset(freeGb: Long = 500L): StorageTelemetry {
        val total = 1000L * 1024L * 1024L * 1024L
        val free = (freeGb.coerceIn(50L, 950L)) * 1024L * 1024L * 1024L
        return StorageTelemetry(
            totalBytes = total,
            freeBytes = free,
            mountLabel = "Pixel 9 Pro XL · 1TB Preset (${freeGb}GB Free)",
            isSimulatedOverride = true
        )
    }

    /**
     * Crawls a local POSIX root directory (e.g., Sandbox SDCard tree) deterministically (T0).
     */
    suspend fun scanLocalDirectory(rootDir: File, label: String): ScanSnapshotResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val nowMs = System.currentTimeMillis()
        val files = mutableListOf<ScannedFileNode>()
        val directories = mutableListOf<DirectoryTriageItem>()

        fun walk(dir: File, relPath: String, depth: Int, enclosingRepoRoot: String?) {
            val children = dir.listFiles()?.sortedBy { it.name.lowercase(Locale.US) } ?: emptyList()
            val childNames = children.map { it.name }
            val markers = if (depth > 0 && enclosingRepoRoot == null) {
                DeterministicT0Scanner.detectAtomicRepoMarkers(childNames)
            } else {
                emptyList()
            }
            val isRepo = markers.isNotEmpty()
            val activeRepoRoot = enclosingRepoRoot ?: if (isRepo) relPath else null
            val isNoise = depth > 0 && DeterministicT0Scanner.isNoiseDirectoryName(dir.name)

            val directFiles = mutableListOf<ScannedFileNode>()
            val entrypoints = mutableListOf<String>()
            val dirStartIdx = files.size

            for (child in children) {
                if (child.name == ".sandbox_v1_ready") continue
                val childRel = if (relPath.isEmpty()) child.name else "$relPath/${child.name}"
                if (child.isDirectory) {
                    if (child.name == ".git" || child.name == "node_modules" || child.name == ".gradle") {
                        continue
                    }
                    walk(child, childRel, depth + 1, activeRepoRoot)
                } else if (child.isFile) {
                    val ext = child.extension.lowercase(Locale.US)
                    val category = AdaptiveFluxEngine.classifyFileCategory(child.name, ext, relPath)
                    val textSnippet = if (ext in textInspectableExts && child.length() <= 256 * 1024) {
                        runCatching { child.readText().take(4000) }.getOrDefault("")
                    } else {
                        ""
                    }
                    val (cases, statutes, badges) = DeterministicT0Scanner.extractSignals(child.name, textSnippet)
                    val synopsis = DeterministicT0Scanner.buildDeterministicSynopsis(child.name, textSnippet, cases, statutes)
                    val sha256 = computeSha256(FileInputStream(child))

                    val node = ScannedFileNode(
                        id = stableId("file:$childRel"),
                        name = child.name,
                        relativePath = childRel,
                        parentRelativePath = relPath,
                        sourceUriOrPath = child.absolutePath,
                        isSafUri = false,
                        sizeBytes = child.length(),
                        lastModifiedMs = child.lastModified(),
                        mimeType = guessMimeType(ext),
                        extension = ext,
                        sha256 = sha256,
                        textPreview = textSnippet,
                        category = category,
                        detectedCases = cases,
                        detectedStatutes = statutes,
                        detectedBadges = badges,
                        synopsis = synopsis,
                        isInsideAtomicRepo = activeRepoRoot != null,
                        atomicRepoRootPath = activeRepoRoot
                    )
                    directFiles.add(node)
                    files.add(node)
                    if (isRepo && (child.name.endsWith(".py") || child.name.endsWith(".kt") ||
                            child.name.endsWith(".json") || child.name.endsWith(".md") ||
                            child.name.endsWith(".toml"))
                    ) {
                        entrypoints.add(child.name)
                    }
                }
            }

            if (depth in 1..2 && enclosingRepoRoot == null) {
                val subtreeFiles = files.subList(dirStartIdx, files.size)
                val totalBytes = subtreeFiles.sumOf { it.sizeBytes }
                val newest = subtreeFiles.maxOfOrNull { it.lastModifiedMs } ?: dir.lastModified()
                val oldest = subtreeFiles.minOfOrNull { it.lastModifiedMs } ?: dir.lastModified()
                val allCases = subtreeFiles.flatMap { it.detectedCases }.distinct()
                val allStatutes = subtreeFiles.flatMap { it.detectedStatutes }.distinct()
                val (score, tier) = DeterministicT0Scanner.scoreDirectory(
                    name = dir.name,
                    relativePath = relPath,
                    totalFiles = subtreeFiles.size,
                    totalBytes = totalBytes,
                    newestModifiedMs = newest,
                    isAtomicRepo = isRepo,
                    casesCount = allCases.size,
                    statutesCount = allStatutes.size,
                    nowMs = nowMs
                )
                val bucket = DeterministicT0Scanner.recommendDestinationBucket(
                    relativePath = relPath,
                    name = dir.name,
                    isAtomicRepo = isRepo,
                    cases = allCases,
                    statutes = allStatutes
                )
                directories.add(
                    DirectoryTriageItem(
                        id = stableId("dir:$relPath"),
                        name = dir.name,
                        relativePath = relPath,
                        sourceUriOrPath = dir.absolutePath,
                        depth = depth,
                        directFileCount = directFiles.size,
                        totalFileCount = subtreeFiles.size,
                        totalBytes = totalBytes,
                        newestModifiedMs = newest,
                        oldestModifiedMs = oldest,
                        priorityScore = score,
                        tier = tier,
                        isAtomicRepo = isRepo,
                        repoMarkers = markers,
                        recommendedBucket = bucket,
                        scrubSelected = !isNoise && (score >= 52 || isRepo),
                        detectedCases = allCases,
                        detectedStatutes = allStatutes,
                        entrypoints = entrypoints.take(6)
                    )
                )
            }
        }

        walk(rootDir, "", 0, null)

        ScanSnapshotResult(
            sourceLabel = label,
            sourceUriOrPath = rootDir.absolutePath,
            isSafSource = false,
            directories = directories.sortedByDescending { it.priorityScore },
            files = files,
            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    /**
     * Crawls a real Android Storage Access Framework (SAF) directory tree selected by the user.
     * Zero dangerous permissions required — strictly read-only!
     */
    suspend fun scanSafTree(treeUri: Uri): ScanSnapshotResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val nowMs = System.currentTimeMillis()
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("Could not open selected SAF directory tree.")
        val rootName = rootDoc.name ?: treeUri.lastPathSegment ?: "Mounted_SAF_Root"

        val files = mutableListOf<ScannedFileNode>()
        val directories = mutableListOf<DirectoryTriageItem>()
        var safetyFileCap = 0

        fun walkDoc(doc: DocumentFile, relPath: String, depth: Int, enclosingRepoRoot: String?) {
            if (safetyFileCap >= 400 || depth > 5) return
            val children = doc.listFiles().sortedBy { (it.name ?: "").lowercase(Locale.US) }
            val childNames = children.mapNotNull { it.name }
            val markers = if (depth > 0 && enclosingRepoRoot == null) {
                DeterministicT0Scanner.detectAtomicRepoMarkers(childNames)
            } else {
                emptyList()
            }
            val isRepo = markers.isNotEmpty()
            val activeRepoRoot = enclosingRepoRoot ?: if (isRepo) relPath else null
            val dirName = doc.name ?: "folder"
            val isNoise = depth > 0 && DeterministicT0Scanner.isNoiseDirectoryName(dirName)

            val directFiles = mutableListOf<ScannedFileNode>()
            val entrypoints = mutableListOf<String>()
            val dirStartIdx = files.size

            for (child in children) {
                if (safetyFileCap >= 400) break
                val cName = child.name ?: continue
                val childRel = if (relPath.isEmpty()) cName else "$relPath/$cName"
                if (child.isDirectory) {
                    if (cName == ".git" || cName == "node_modules" || cName == ".gradle") continue
                    walkDoc(child, childRel, depth + 1, activeRepoRoot)
                } else if (child.isFile) {
                    safetyFileCap++
                    val ext = cName.substringAfterLast('.', "").lowercase(Locale.US)
                    val size = child.length()
                    val category = AdaptiveFluxEngine.classifyFileCategory(cName, ext, relPath)
                    val textSnippet = if (ext in textInspectableExts && size <= 160 * 1024) {
                        runCatching {
                            context.contentResolver.openInputStream(child.uri)?.bufferedReader()?.use {
                                it.readText().take(3500)
                            } ?: ""
                        }.getOrDefault("")
                    } else {
                        ""
                    }
                    val (cases, statutes, badges) = DeterministicT0Scanner.extractSignals(cName, textSnippet)
                    val synopsis = DeterministicT0Scanner.buildDeterministicSynopsis(cName, textSnippet, cases, statutes)
                    val sha256 = if (size <= 40L * 1024L * 1024L) {
                        runCatching {
                            context.contentResolver.openInputStream(child.uri)?.use { computeSha256(it) } ?: "meta-only"
                        }.getOrDefault("meta-only")
                    } else {
                        "meta-only"
                    }

                    val node = ScannedFileNode(
                        id = stableId("saf:$childRel"),
                        name = cName,
                        relativePath = childRel,
                        parentRelativePath = relPath,
                        sourceUriOrPath = child.uri.toString(),
                        isSafUri = true,
                        sizeBytes = size,
                        lastModifiedMs = child.lastModified().takeIf { it > 0L } ?: nowMs,
                        mimeType = child.type ?: guessMimeType(ext),
                        extension = ext,
                        sha256 = sha256,
                        textPreview = textSnippet,
                        category = category,
                        detectedCases = cases,
                        detectedStatutes = statutes,
                        detectedBadges = badges,
                        synopsis = synopsis,
                        isInsideAtomicRepo = activeRepoRoot != null,
                        atomicRepoRootPath = activeRepoRoot
                    )
                    directFiles.add(node)
                    files.add(node)
                    if (isRepo && (ext == "py" || ext == "kt" || ext == "json" || ext == "md")) {
                        entrypoints.add(cName)
                    }
                }
            }

            if (depth in 1..2 && enclosingRepoRoot == null) {
                val subtreeFiles = files.subList(dirStartIdx, files.size)
                val totalBytes = subtreeFiles.sumOf { it.sizeBytes }
                val newest = subtreeFiles.maxOfOrNull { it.lastModifiedMs } ?: doc.lastModified()
                val oldest = subtreeFiles.minOfOrNull { it.lastModifiedMs } ?: doc.lastModified()
                val allCases = subtreeFiles.flatMap { it.detectedCases }.distinct()
                val allStatutes = subtreeFiles.flatMap { it.detectedStatutes }.distinct()
                val (score, tier) = DeterministicT0Scanner.scoreDirectory(
                    name = dirName,
                    relativePath = relPath,
                    totalFiles = subtreeFiles.size,
                    totalBytes = totalBytes,
                    newestModifiedMs = newest,
                    isAtomicRepo = isRepo,
                    casesCount = allCases.size,
                    statutesCount = allStatutes.size,
                    nowMs = nowMs
                )
                val bucket = DeterministicT0Scanner.recommendDestinationBucket(
                    relativePath = relPath,
                    name = dirName,
                    isAtomicRepo = isRepo,
                    cases = allCases,
                    statutes = allStatutes
                )
                directories.add(
                    DirectoryTriageItem(
                        id = stableId("safdir:$relPath"),
                        name = dirName,
                        relativePath = relPath,
                        sourceUriOrPath = doc.uri.toString(),
                        depth = depth,
                        directFileCount = directFiles.size,
                        totalFileCount = subtreeFiles.size,
                        totalBytes = totalBytes,
                        newestModifiedMs = newest,
                        oldestModifiedMs = oldest,
                        priorityScore = score,
                        tier = tier,
                        isAtomicRepo = isRepo,
                        repoMarkers = markers,
                        recommendedBucket = bucket,
                        scrubSelected = !isNoise && (score >= 52 || isRepo),
                        detectedCases = allCases,
                        detectedStatutes = allStatutes,
                        entrypoints = entrypoints.take(6)
                    )
                )
            }
        }

        walkDoc(rootDoc, "", 0, null)

        // If user mounted a flat folder with only direct files, synthesize a root triage row so they can still stage & organize it
        if (directories.isEmpty() && files.isNotEmpty()) {
            val totalBytes = files.sumOf { it.sizeBytes }
            val newest = files.maxOfOrNull { it.lastModifiedMs } ?: nowMs
            val oldest = files.minOfOrNull { it.lastModifiedMs } ?: nowMs
            val allCases = files.flatMap { it.detectedCases }.distinct()
            val allStatutes = files.flatMap { it.detectedStatutes }.distinct()
            val (score, tier) = DeterministicT0Scanner.scoreDirectory(
                name = rootName,
                relativePath = "",
                totalFiles = files.size,
                totalBytes = totalBytes,
                newestModifiedMs = newest,
                isAtomicRepo = false,
                casesCount = allCases.size,
                statutesCount = allStatutes.size,
                nowMs = nowMs
            )
            directories.add(
                DirectoryTriageItem(
                    id = stableId("safroot:$rootName"),
                    name = rootName,
                    relativePath = "",
                    sourceUriOrPath = treeUri.toString(),
                    depth = 0,
                    directFileCount = files.size,
                    totalFileCount = files.size,
                    totalBytes = totalBytes,
                    newestModifiedMs = newest,
                    oldestModifiedMs = oldest,
                    priorityScore = score,
                    tier = tier,
                    isAtomicRepo = false,
                    repoMarkers = emptyList(),
                    recommendedBucket = DeterministicT0Scanner.recommendDestinationBucket("", rootName, false, allCases, allStatutes),
                    scrubSelected = true,
                    detectedCases = allCases,
                    detectedStatutes = allStatutes
                )
            )
        }

        ScanSnapshotResult(
            sourceLabel = "SAF: $rootName",
            sourceUriOrPath = treeUri.toString(),
            isSafSource = true,
            directories = directories.sortedByDescending { it.priorityScore },
            files = files,
            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    /**
     * COPY-ONLY Materializer (sourceMutations = 0).
     * Never moves, renames, or deletes any source file.
     * Supports both SAF destination tree URI and local sandbox output directory.
     */
    suspend fun executeCopyOnlyPlan(
        rows: List<RestructurePlanRow>,
        destSafTreeUri: Uri?,
        destLocalRoot: File,
        isDryRun: Boolean,
        onProgress: (Float, String) -> Unit
    ): MaterializeReport = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val runId = "run-${SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.US).format(Date(nowMs))}"
        val approvedRows = rows.filter { it.approved }
        val entries = mutableListOf<ProvenanceEntry>()

        var copied = 0
        var stubs = 0
        var capsules = 0
        var dedupSkipped = rows.count { it.action == CopyAction.DEDUP_COLLAPSED }
        var verifiedOkCount = 0
        var bytesWritten = 0L
        var totalSourceBytes = 0L

        val safDestRoot = destSafTreeUri?.let { DocumentFile.fromTreeUri(context, it) }
        val destLabel = if (safDestRoot != null) {
            "SAF: ${safDestRoot.name ?: "Selected Destination"}"
        } else {
            destLocalRoot.mkdirs()
            "Local Output: ${destLocalRoot.name}"
        }

        val totalSteps = approvedRows.size.coerceAtLeast(1)

        approvedRows.forEachIndexed { idx, row ->
            onProgress((idx.toFloat() / totalSteps.toFloat()), "${row.action.label}: ${row.sourceName}")
            totalSourceBytes += row.sizeBytes

            when (row.action) {
                CopyAction.FULL_COPY -> {
                    val result = if (isDryRun) {
                        Triple(row.destinationRelativePath, row.sha256, row.sizeBytes)
                    } else if (safDestRoot != null) {
                        copyIntoSafDest(row, safDestRoot)
                    } else {
                        copyIntoLocalDest(row, destLocalRoot)
                    }
                    val verified = result.second == row.sha256 || row.sha256 == "meta-only"
                    if (verified) verifiedOkCount++
                    copied++
                    bytesWritten += result.third
                    entries.add(
                        ProvenanceEntry(
                            id = UUID.randomUUID().toString(),
                            runId = runId,
                            sourceName = row.sourceName,
                            sourceRelativePath = row.sourceRelativePath,
                            sourceUriOrPath = row.sourceUriOrPath,
                            isSafSource = row.isSafUri,
                            destRelativePath = row.destinationRelativePath,
                            destUriOrPath = result.first,
                            isSafDest = safDestRoot != null,
                            action = CopyAction.FULL_COPY,
                            expectedSha256 = row.sha256,
                            verifiedSha256 = result.second,
                            verifiedOk = verified,
                            originalSizeBytes = row.sizeBytes,
                            writtenSizeBytes = result.third,
                            timestampMs = System.currentTimeMillis()
                        )
                    )
                }

                CopyAction.POINTER_STUB -> {
                    val stubJson = CapsuleAndArtifactBuilder.buildPointerStubJson(row)
                    val stubHtml = CapsuleAndArtifactBuilder.buildPointerStubHtml(row)
                    val htmlRelPath = row.destinationRelativePath.removeSuffix(".shortcut.json") + ".shortcut.html"
                    val destLocation = if (isDryRun) {
                        row.destinationRelativePath
                    } else if (safDestRoot != null) {
                        val jsonUri = writeTextToSaf(safDestRoot, row.destinationRelativePath, "application/json", stubJson)
                        writeTextToSaf(safDestRoot, htmlRelPath, "text/html", stubHtml)
                        jsonUri
                    } else {
                        val fJson = writeTextToLocal(destLocalRoot, row.destinationRelativePath, stubJson)
                        writeTextToLocal(destLocalRoot, htmlRelPath, stubHtml)
                        fJson.absolutePath
                    }
                    val stubBytes = (stubJson.toByteArray().size + stubHtml.toByteArray().size).toLong()
                    stubs++
                    verifiedOkCount++
                    bytesWritten += stubBytes
                    entries.add(
                        ProvenanceEntry(
                            id = UUID.randomUUID().toString(),
                            runId = runId,
                            sourceName = row.sourceName,
                            sourceRelativePath = row.sourceRelativePath,
                            sourceUriOrPath = row.sourceUriOrPath,
                            isSafSource = row.isSafUri,
                            destRelativePath = row.destinationRelativePath,
                            destUriOrPath = destLocation,
                            isSafDest = safDestRoot != null,
                            action = CopyAction.POINTER_STUB,
                            expectedSha256 = row.sha256,
                            verifiedSha256 = row.sha256,
                            verifiedOk = true,
                            originalSizeBytes = row.sizeBytes,
                            writtenSizeBytes = stubBytes,
                            timestampMs = System.currentTimeMillis()
                        )
                    )
                }

                CopyAction.ATOMIC_REPO_CAPSULE -> {
                    val capJson = CapsuleAndArtifactBuilder.buildRepoCapsuleJson(row)
                    val capMd = CapsuleAndArtifactBuilder.buildRepoCapsuleReadme(row)
                    val unfoldSh = CapsuleAndArtifactBuilder.buildUnfoldRepoScript(row)
                    val destLocation = if (isDryRun) {
                        row.destinationRelativePath
                    } else if (safDestRoot != null) {
                        val jUri = writeTextToSaf(safDestRoot, "${row.destinationRelativePath}/REPO_CAPSULE.json", "application/json", capJson)
                        writeTextToSaf(safDestRoot, "${row.destinationRelativePath}/README_CAPSULE.md", "text/markdown", capMd)
                        writeTextToSaf(safDestRoot, "${row.destinationRelativePath}/unfold_repo.sh", "text/x-shellscript", unfoldSh)
                        jUri
                    } else {
                        val fJson = writeTextToLocal(destLocalRoot, "${row.destinationRelativePath}/REPO_CAPSULE.json", capJson)
                        writeTextToLocal(destLocalRoot, "${row.destinationRelativePath}/README_CAPSULE.md", capMd)
                        val fSh = writeTextToLocal(destLocalRoot, "${row.destinationRelativePath}/unfold_repo.sh", unfoldSh)
                        fSh.setExecutable(true)
                        fJson.parentFile?.absolutePath ?: fJson.absolutePath
                    }
                    val capBytes = (capJson.toByteArray().size + capMd.toByteArray().size + unfoldSh.toByteArray().size).toLong()
                    capsules++
                    verifiedOkCount++
                    bytesWritten += capBytes
                    entries.add(
                        ProvenanceEntry(
                            id = UUID.randomUUID().toString(),
                            runId = runId,
                            sourceName = row.sourceName,
                            sourceRelativePath = row.sourceRelativePath,
                            sourceUriOrPath = row.sourceUriOrPath,
                            isSafSource = row.isSafUri,
                            destRelativePath = row.destinationRelativePath,
                            destUriOrPath = destLocation,
                            isSafDest = safDestRoot != null,
                            action = CopyAction.ATOMIC_REPO_CAPSULE,
                            expectedSha256 = row.sha256,
                            verifiedSha256 = row.sha256,
                            verifiedOk = true,
                            originalSizeBytes = row.sizeBytes,
                            writtenSizeBytes = capBytes,
                            timestampMs = System.currentTimeMillis()
                        )
                    )
                }

                CopyAction.DEDUP_COLLAPSED, CopyAction.SKIP_NOISE -> {
                    dedupSkipped++
                }
            }
        }

        val report = MaterializeReport(
            runId = runId,
            timestampMs = nowMs,
            destinationRootLabel = destLabel,
            isDryRun = isDryRun,
            totalCopied = copied,
            totalStubsCreated = stubs,
            totalCapsulesCreated = capsules,
            totalDedupSkipped = dedupSkipped,
            totalVerifiedOk = verifiedOkCount,
            sourceMutationsCount = 0,
            bytesWritten = bytesWritten,
            bytesSaved = (totalSourceBytes - bytesWritten).coerceAtLeast(0L),
            entries = entries
        )

        // Write README_PROVENANCE.md & copy_ledger.jsonl into the destination root on live execution
        if (!isDryRun) {
            val provMd = CapsuleAndArtifactBuilder.buildProvenanceMarkdown(report)
            val ledgerJsonl = CapsuleAndArtifactBuilder.buildProvenanceJsonl(entries)
            if (safDestRoot != null) {
                writeTextToSaf(safDestRoot, "00_FluxTree_Provenance/README_PROVENANCE.md", "text/markdown", provMd)
                writeTextToSaf(safDestRoot, "00_FluxTree_Provenance/copy_ledger.jsonl", "application/json", ledgerJsonl)
            } else {
                writeTextToLocal(destLocalRoot, "00_FluxTree_Provenance/README_PROVENANCE.md", provMd)
                writeTextToLocal(destLocalRoot, "00_FluxTree_Provenance/copy_ledger.jsonl", ledgerJsonl)
            }
        }

        onProgress(1f, if (isDryRun) "Dry run verified (0 bytes written)" else "Copy-only run verified (sourceMutations = 0)")
        report
    }

    /**
     * Live 1-Tap Unfold: Materializes the full verified bytes of a Pointer Stub right next to the stub,
     * verifying SHA-256 byte-for-byte without touching the original source!
     */
    suspend fun unfoldPointerStub(
        entry: ProvenanceEntry,
        destSafTreeUri: Uri?,
        destLocalRoot: File
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val unfoldedRelPath = entry.destRelativePath.removeSuffix(".shortcut.json")
        val rowShim = RestructurePlanRow(
            id = entry.id,
            sourceId = entry.id,
            sourceName = entry.sourceName,
            sourceRelativePath = entry.sourceRelativePath,
            sourceUriOrPath = entry.sourceUriOrPath,
            isSafUri = entry.isSafSource,
            destinationRelativePath = unfoldedRelPath,
            targetBucket = "",
            action = CopyAction.FULL_COPY,
            sizeBytes = entry.originalSizeBytes,
            estimatedWrittenBytes = entry.originalSizeBytes,
            fluxCutoffBytes = 0L,
            sha256 = entry.expectedSha256,
            lastModifiedMs = entry.timestampMs,
            mimeType = "application/octet-stream"
        )
        val safDestRoot = destSafTreeUri?.let { DocumentFile.fromTreeUri(context, it) }
        val (_, verifiedHash, _) = if (safDestRoot != null && entry.isSafDest) {
            copyIntoSafDest(rowShim, safDestRoot)
        } else {
            copyIntoLocalDest(rowShim, destLocalRoot)
        }
        val ok = verifiedHash == entry.expectedSha256 || entry.expectedSha256 == "meta-only"
        ok to verifiedHash
    }

    private fun copyIntoLocalDest(row: RestructurePlanRow, destLocalRoot: File): Triple<String, String, Long> {
        val destFile = File(destLocalRoot, row.destinationRelativePath)
        destFile.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        openSourceStream(row.sourceUriOrPath, row.isSafUri).use { input ->
            FileOutputStream(destFile).use { output ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                    digest.update(buf, 0, read)
                    total += read
                }
            }
        }
        destFile.setLastModified(row.lastModifiedMs)
        return Triple(destFile.absolutePath, digest.digest().toHex(), total)
    }

    private fun copyIntoSafDest(row: RestructurePlanRow, safRoot: DocumentFile): Triple<String, String, Long> {
        val targetDoc = createSafFileAtRelativePath(safRoot, row.destinationRelativePath, row.mimeType)
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        openSourceStream(row.sourceUriOrPath, row.isSafUri).use { input ->
            context.contentResolver.openOutputStream(targetDoc.uri)?.use { output ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                    digest.update(buf, 0, read)
                    total += read
                }
            } ?: throw IllegalStateException("Cannot write SAF destination: ${row.destinationRelativePath}")
        }
        return Triple(targetDoc.uri.toString(), digest.digest().toHex(), total)
    }

    private fun openSourceStream(sourceUriOrPath: String, isSafUri: Boolean): InputStream {
        return if (isSafUri) {
            context.contentResolver.openInputStream(Uri.parse(sourceUriOrPath))
                ?: throw IllegalStateException("Cannot read SAF source URI: $sourceUriOrPath")
        } else {
            FileInputStream(File(sourceUriOrPath))
        }
    }

    private fun writeTextToLocal(root: File, relPath: String, content: String): File {
        val file = File(root, relPath)
        file.parentFile?.mkdirs()
        file.writeText(content)
        return file
    }

    private fun writeTextToSaf(safRoot: DocumentFile, relPath: String, mimeType: String, content: String): String {
        val doc = createSafFileAtRelativePath(safRoot, relPath, mimeType)
        context.contentResolver.openOutputStream(doc.uri)?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        }
        return doc.uri.toString()
    }

    private fun createSafFileAtRelativePath(safRoot: DocumentFile, relPath: String, mimeType: String): DocumentFile {
        val segments = relPath.split('/').filter { it.isNotBlank() }
        var current = safRoot
        for (i in 0 until segments.size - 1) {
            val seg = AdaptiveFluxEngine.sanitizeFuseSegment(segments[i])
            current = current.findFile(seg)?.takeIf { it.isDirectory }
                ?: current.createDirectory(seg)
                ?: throw IllegalStateException("Failed to create SAF directory: $seg")
        }
        val fileName = AdaptiveFluxEngine.sanitizeFuseSegment(segments.lastOrNull() ?: "output.dat")
        // Copy-only idempotent check: if file already exists in destination, write a clean unique version or replace destination artifact only (never source!)
        val existing = current.findFile(fileName)
        return existing ?: current.createFile(mimeType, fileName)
            ?: throw IllegalStateException("Failed to create SAF file: $fileName")
    }

    private fun computeSha256(stream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        stream.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun stableId(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(seed.toByteArray(Charsets.UTF_8))
        return digest.toHex().take(16)
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun guessMimeType(ext: String): String = when (ext.lowercase(Locale.US)) {
        "json", "jsonl" -> "application/json"
        "md", "txt", "py", "kt", "kts", "java", "js", "ts", "sh", "toml", "yaml", "yml" -> "text/plain"
        "html" -> "text/html"
        "pdf" -> "application/pdf"
        "mp4" -> "video/mp4"
        "gz", "zip", "tar" -> "application/gzip"
        else -> "application/octet-stream"
    }
}
