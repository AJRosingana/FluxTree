package com.example.data

import android.content.Context
import android.net.Uri
import com.example.engine.CopyAction
import com.example.engine.MaterializeReport
import com.example.engine.ProvenanceEntry
import com.example.engine.RestructurePlanRow
import com.example.engine.StorageTelemetry
import com.example.storage.SandboxTreeSeeder
import com.example.storage.ScanSnapshotResult
import com.example.storage.StorageSourceAdapter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class FluxRepository(
    private val context: Context,
    private val dao: FluxDao,
    private val storageAdapter: StorageSourceAdapter
) {
    val runHistory: Flow<List<ScanRunEntity>> = dao.observeRuns()

    val provenanceEntries: Flow<List<ProvenanceEntry>> = dao.observeProvenanceRecords().map { list ->
        list.map { r ->
            ProvenanceEntry(
                id = r.id,
                runId = r.runId,
                sourceName = r.sourceName,
                sourceRelativePath = r.sourceRelativePath,
                sourceUriOrPath = r.sourceUriOrPath,
                isSafSource = r.isSafSource,
                destRelativePath = r.destRelativePath,
                destUriOrPath = r.destUriOrPath,
                isSafDest = r.isSafDest,
                action = runCatching { CopyAction.valueOf(r.actionName) }.getOrDefault(CopyAction.FULL_COPY),
                expectedSha256 = r.expectedSha256,
                verifiedSha256 = r.verifiedSha256,
                verifiedOk = r.verifiedOk,
                originalSizeBytes = r.originalSizeBytes,
                writtenSizeBytes = r.writtenSizeBytes,
                isUnfolded = r.isUnfolded,
                timestampMs = r.timestampMs
            )
        }
    }

    fun readRealDeviceTelemetry(): StorageTelemetry = storageAdapter.readRealDeviceTelemetry()

    fun pixel1TbPresetTelemetry(freeGb: Long = 500L): StorageTelemetry =
        storageAdapter.pixel1TbTelemetryPreset(freeGb)

    suspend fun scanSandboxTree(): ScanSnapshotResult {
        val root = SandboxTreeSeeder.ensureSeeded(context)
        return storageAdapter.scanLocalDirectory(root, "Local Sandbox SDCard (/pixxl_sandbox_sdcard)")
    }

    suspend fun scanSafTree(uri: Uri): ScanSnapshotResult = storageAdapter.scanSafTree(uri)

    suspend fun executeAndPersistPlan(
        rows: List<RestructurePlanRow>,
        sourceLabel: String,
        destSafTreeUri: Uri?,
        isDryRun: Boolean,
        onProgress: (Float, String) -> Unit
    ): MaterializeReport {
        val localOut = SandboxTreeSeeder.getSandboxOutputRoot(context)
        val report = storageAdapter.executeCopyOnlyPlan(
            rows = rows,
            destSafTreeUri = destSafTreeUri,
            destLocalRoot = localOut,
            isDryRun = isDryRun,
            onProgress = onProgress
        )

        dao.insertRun(
            ScanRunEntity(
                runId = report.runId,
                timestampMs = report.timestampMs,
                sourceLabel = sourceLabel,
                destinationLabel = report.destinationRootLabel,
                isDryRun = report.isDryRun,
                totalCopied = report.totalCopied,
                totalStubs = report.totalStubsCreated,
                totalCapsules = report.totalCapsulesCreated,
                totalVerifiedOk = report.totalVerifiedOk,
                sourceMutationsCount = report.sourceMutationsCount,
                bytesWritten = report.bytesWritten,
                bytesSaved = report.bytesSaved
            )
        )

        if (!isDryRun && report.entries.isNotEmpty()) {
            dao.insertProvenanceRecords(
                report.entries.map { e ->
                    ProvenanceRecordEntity(
                        id = e.id,
                        runId = e.runId,
                        sourceName = e.sourceName,
                        sourceRelativePath = e.sourceRelativePath,
                        sourceUriOrPath = e.sourceUriOrPath,
                        isSafSource = e.isSafSource,
                        destRelativePath = e.destRelativePath,
                        destUriOrPath = e.destUriOrPath,
                        isSafDest = e.isSafDest,
                        actionName = e.action.name,
                        expectedSha256 = e.expectedSha256,
                        verifiedSha256 = e.verifiedSha256,
                        verifiedOk = e.verifiedOk,
                        originalSizeBytes = e.originalSizeBytes,
                        writtenSizeBytes = e.writtenSizeBytes,
                        isUnfolded = e.isUnfolded,
                        timestampMs = e.timestampMs
                    )
                }
            )
        }
        return report
    }

    suspend fun unfoldPointerStub(
        entry: ProvenanceEntry,
        destSafTreeUri: Uri?
    ): Pair<Boolean, String> {
        val localOut = SandboxTreeSeeder.getSandboxOutputRoot(context)
        val result = storageAdapter.unfoldPointerStub(entry, destSafTreeUri, localOut)
        if (result.first) {
            dao.markUnfolded(entry.id, result.second, true)
        }
        return result
    }
}
