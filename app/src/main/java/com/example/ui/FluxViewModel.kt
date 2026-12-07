package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FluxDatabase
import com.example.data.FluxRepository
import com.example.data.ScanRunEntity
import com.example.engine.AdaptiveFluxEngine
import com.example.engine.CapsuleAndArtifactBuilder
import com.example.engine.CopyAction
import com.example.engine.DeterministicT0Scanner
import com.example.engine.DirectoryTriageItem
import com.example.engine.FileCategory
import com.example.engine.FluxCurvePoint
import com.example.engine.FluxProfile
import com.example.engine.FluxThresholdConfig
import com.example.engine.MaterializeReport
import com.example.engine.PlanStage
import com.example.engine.ProvenanceEntry
import com.example.engine.RediscoveryGem
import com.example.engine.RestructurePlanRow
import com.example.engine.ScannedFileNode
import com.example.engine.StagingValidationSummary
import com.example.engine.StorageTelemetry
import com.example.storage.StorageSourceAdapter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    SCOUT("Scout"),
    GEMS("Gems"),
    STAGE("Stage"),
    VAULT("Vault")
}

data class FluxUiState(
    val activeTab: AppTab = AppTab.SCOUT,
    val isScanning: Boolean = false,
    val isExecuting: Boolean = false,
    val executionProgress: Float = 0f,
    val statusMessage: String = "Ready · Deterministic T0 Engine (0% LLM)",
    val sourceLabel: String = "Not mounted yet",
    val scanDurationMs: Long = 0L,
    val telemetry: StorageTelemetry = StorageTelemetry(1000L * 1024 * 1024 * 1024, 500L * 1024 * 1024 * 1024),
    val use1TbPixelPreset: Boolean = false,
    val fluxConfig: FluxThresholdConfig = FluxThresholdConfig(),
    val fluxCurvePoints: List<FluxCurvePoint> = emptyList(),
    val currentCodeCutoffMb: Float = 64f,
    val currentMediaCutoffMb: Float = 20f,
    val directories: List<DirectoryTriageItem> = emptyList(),
    val files: List<ScannedFileNode> = emptyList(),
    val modernThemes: List<String> = emptyList(),
    val rediscoveryGems: List<RediscoveryGem> = emptyList(),
    val destinationRootName: String = "00_PixXL_Restructured_2026",
    val destSafTreeUri: Uri? = null,
    val destSafLabel: String = "Local Sandbox Output (or Pick SAF Folder)",
    val planStage: PlanStage = PlanStage.PROPOSED,
    val planRows: List<RestructurePlanRow> = emptyList(),
    val stagingSummary: StagingValidationSummary? = null,
    val lastReport: MaterializeReport? = null,
    val inspectedArtifactTitle: String? = null,
    val inspectedArtifactBody: String? = null,
    val unfoldingEntryId: String? = null
)

class FluxViewModel(application: Application) : AndroidViewModel(application) {

    private val database = FluxDatabase.getInstance(application)
    private val storageAdapter = StorageSourceAdapter(application)
    private val repository = FluxRepository(application, database.fluxDao(), storageAdapter)

    private val _uiState = MutableStateFlow(FluxUiState())
    val uiState: StateFlow<FluxUiState> = _uiState.asStateFlow()

    val runHistory: StateFlow<List<ScanRunEntity>> = repository.runHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val provenanceEntries: StateFlow<List<ProvenanceEntry>> = repository.provenanceEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        val realTelemetry = repository.readRealDeviceTelemetry()
        _uiState.update { it.copy(telemetry = realTelemetry) }
        recomputeFluxCurve()
        // Auto-load the tangible local sandbox SDCard tree on first launch so user sees live T0 telemetry immediately
        scanLocalSandbox()
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun toggle1TbPreset(enabled: Boolean) {
        val telemetry = if (enabled) {
            repository.pixel1TbPresetTelemetry(freeGb = 500L)
        } else {
            repository.readRealDeviceTelemetry()
        }
        _uiState.update { it.copy(use1TbPixelPreset = enabled, telemetry = telemetry) }
        recomputeFluxCurve()
        rebuildProposedPlan()
    }

    fun setFluxProfile(profile: FluxProfile) {
        _uiState.update { it.copy(fluxConfig = it.fluxConfig.copy(profile = profile)) }
        recomputeFluxCurve()
        rebuildProposedPlan()
    }

    fun toggleEncapsulateAtomicRepos(enabled: Boolean) {
        _uiState.update { it.copy(fluxConfig = it.fluxConfig.copy(encapsulateAtomicRepos = enabled)) }
        rebuildProposedPlan()
    }

    fun toggleDeduplicateByHash(enabled: Boolean) {
        _uiState.update { it.copy(fluxConfig = it.fluxConfig.copy(deduplicateByHash = enabled)) }
        rebuildProposedPlan()
    }

    fun updateDestinationRootName(name: String) {
        _uiState.update { it.copy(destinationRootName = name) }
        rebuildProposedPlan()
    }

    fun setDestinationSafTree(uri: Uri, label: String) {
        _uiState.update {
            it.copy(
                destSafTreeUri = uri,
                destSafLabel = "SAF: $label",
                statusMessage = "Destination root mounted: SAF/$label (Copy-Only)"
            )
        }
    }

    fun scanLocalSandbox() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, statusMessage = "Running Stage 0 Scout + Variant 4 Rediscovery on Sandbox SDCard...") }
            try {
                val snap = repository.scanSandboxTree()
                applyScanSnapshot(snap.sourceLabel, snap.directories, snap.files, snap.durationMs)
            } catch (e: Exception) {
                _uiState.update { it.copy(isScanning = false, statusMessage = "Sandbox scan failed: ${e.message}") }
            }
        }
    }

    fun scanSafSourceTree(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, statusMessage = "Crawling mounted Android SAF tree (read-only, T0)...") }
            try {
                val snap = repository.scanSafTree(uri)
                applyScanSnapshot(snap.sourceLabel, snap.directories, snap.files, snap.durationMs)
            } catch (e: Exception) {
                _uiState.update { it.copy(isScanning = false, statusMessage = "SAF scan error: ${e.message}") }
            }
        }
    }

    private fun applyScanSnapshot(
        sourceLabel: String,
        directories: List<DirectoryTriageItem>,
        files: List<ScannedFileNode>,
        durationMs: Long
    ) {
        val (themes, gems) = DeterministicT0Scanner.discoverRediscoveryGems(files)
        _uiState.update {
            it.copy(
                isScanning = false,
                sourceLabel = sourceLabel,
                scanDurationMs = durationMs,
                directories = directories,
                files = files,
                modernThemes = themes,
                rediscoveryGems = gems,
                planStage = PlanStage.PROPOSED,
                statusMessage = "Scout complete in ${durationMs}ms · ${directories.size} dirs · ${files.size} files · ${gems.size} gems"
            )
        }
        rebuildProposedPlan()
    }

    fun toggleDirectoryScrub(dirId: String) {
        _uiState.update { state ->
            val updated = state.directories.map { d ->
                if (d.id == dirId) d.copy(scrubSelected = !d.scrubSelected) else d
            }
            state.copy(directories = updated, planStage = PlanStage.PROPOSED)
        }
        rebuildProposedPlan()
    }

    fun toggleGemSelection(fileId: String) {
        _uiState.update { state ->
            val updated = state.rediscoveryGems.map { g ->
                if (g.fileId == fileId) g.copy(selectedForBundle = !g.selectedForBundle) else g
            }
            state.copy(rediscoveryGems = updated, planStage = PlanStage.PROPOSED)
        }
        rebuildProposedPlan()
    }

    fun togglePlanRowApproved(rowId: String) {
        _uiState.update { state ->
            val updated = DeterministicT0Scanner.markCollisions(
                state.planRows.map { r -> if (r.id == rowId) r.copy(approved = !r.approved) else r }
            )
            val newStage = if (state.planStage == PlanStage.APPROVED || state.planStage == PlanStage.EXECUTED) {
                PlanStage.STAGED
            } else {
                state.planStage
            }
            val summary = DeterministicT0Scanner.evaluateStagingSummary(updated, newStage, state.telemetry, state.fluxConfig)
            state.copy(planRows = updated, planStage = newStage, stagingSummary = summary)
        }
    }

    fun advanceToStaged() {
        _uiState.update { state ->
            val checked = DeterministicT0Scanner.markCollisions(state.planRows)
            val summary = DeterministicT0Scanner.evaluateStagingSummary(checked, PlanStage.STAGED, state.telemetry, state.fluxConfig)
            val msg = if (summary.blockingReasons.isEmpty()) {
                "Plan STAGED · 0 collisions · ${summary.approvedRows} rows ready for approval"
            } else {
                "Plan STAGED with ${summary.blockingReasons.size} blocker(s)"
            }
            state.copy(planRows = checked, planStage = PlanStage.STAGED, stagingSummary = summary, statusMessage = msg)
        }
    }

    fun approveStagedPlan() {
        _uiState.update { state ->
            val summary = DeterministicT0Scanner.evaluateStagingSummary(state.planRows, PlanStage.STAGED, state.telemetry, state.fluxConfig)
            if (summary.blockingReasons.isNotEmpty()) {
                state.copy(statusMessage = "Cannot approve: ${summary.blockingReasons.first()}")
            } else {
                val approvedSummary = summary.copy(stage = PlanStage.APPROVED)
                state.copy(
                    planStage = PlanStage.APPROVED,
                    stagingSummary = approvedSummary,
                    statusMessage = "Plan APPROVED · Copy-Only Execution unlocked (sourceMutations = 0)"
                )
            }
        }
    }

    fun executePlan(isDryRun: Boolean) {
        val state = _uiState.value
        if (!isDryRun && state.planStage != PlanStage.APPROVED) {
            _uiState.update { it.copy(statusMessage = "Gate locked: Plan must be APPROVED with 0 collisions before live copy.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExecuting = true,
                    executionProgress = 0.05f,
                    statusMessage = if (isDryRun) "Running Dry Run simulation..." else "Executing verified Copy-Only materialization..."
                )
            }
            try {
                val report = repository.executeAndPersistPlan(
                    rows = state.planRows,
                    sourceLabel = state.sourceLabel,
                    destSafTreeUri = state.destSafTreeUri,
                    isDryRun = isDryRun,
                    onProgress = { progress, msg ->
                        _uiState.update { it.copy(executionProgress = progress, statusMessage = msg) }
                    }
                )
                val nextStage = if (isDryRun) state.planStage else PlanStage.EXECUTED
                val updatedSummary = DeterministicT0Scanner.evaluateStagingSummary(state.planRows, nextStage, state.telemetry, state.fluxConfig)
                _uiState.update {
                    it.copy(
                        isExecuting = false,
                        executionProgress = 1f,
                        planStage = nextStage,
                        stagingSummary = updatedSummary,
                        lastReport = report,
                        statusMessage = if (isDryRun) {
                            "Dry Run PASS · ${report.totalCopied} copies, ${report.totalStubsCreated} stubs, ${report.totalCapsulesCreated} capsules (0 bytes written)"
                        } else {
                            "Executed LIVE Copy-Only · ${report.totalVerifiedOk} SHA-256 verified · sourceMutations = 0"
                        }
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExecuting = false,
                        statusMessage = "Copy execution error: ${e.message}"
                    )
                }
            }
        }
    }

    fun unfoldStub(entry: ProvenanceEntry) {
        viewModelScope.launch {
            _uiState.update { it.copy(unfoldingEntryId = entry.id, statusMessage = "Unfolding ${entry.sourceName} & verifying SHA-256...") }
            try {
                val (ok, hash) = repository.unfoldPointerStub(entry, _uiState.value.destSafTreeUri)
                _uiState.update {
                    it.copy(
                        unfoldingEntryId = null,
                        statusMessage = if (ok) {
                            "Unfolded '${entry.sourceName}' · SHA-256 verified (${hash.take(12)})"
                        } else {
                            "Unfold checksum mismatch on '${entry.sourceName}'"
                        }
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        unfoldingEntryId = null,
                        statusMessage = "Unfold failed: ${e.message}"
                    )
                }
            }
        }
    }

    fun inspectPlanRowArtifact(row: RestructurePlanRow) {
        val (title, body) = when (row.action) {
            CopyAction.POINTER_STUB -> "${row.sourceName}.shortcut.json" to CapsuleAndArtifactBuilder.buildPointerStubJson(row)
            CopyAction.ATOMIC_REPO_CAPSULE -> "${row.sourceName}.repo_capsule / unfold_repo.sh" to (
                CapsuleAndArtifactBuilder.buildRepoCapsuleReadme(row) +
                    "\n\n--- unfold_repo.sh ---\n" +
                    CapsuleAndArtifactBuilder.buildUnfoldRepoScript(row)
                )
            else -> row.sourceName to "Destination: ${row.destinationRelativePath}\nSHA-256: ${row.sha256}\nDecision: ${row.reason}"
        }
        _uiState.update { it.copy(inspectedArtifactTitle = title, inspectedArtifactBody = body) }
    }

    fun dismissInspectedArtifact() {
        _uiState.update { it.copy(inspectedArtifactTitle = null, inspectedArtifactBody = null) }
    }

    fun buildExportArtifact(kind: String): Pair<String, String> {
        val s = _uiState.value
        val summary = s.stagingSummary ?: DeterministicT0Scanner.evaluateStagingSummary(s.planRows, s.planStage, s.telemetry, s.fluxConfig)
        val triageMd = CapsuleAndArtifactBuilder.buildDirectoryTriageMarkdown(s.directories, s.sourceLabel)
        val rediscoMd = CapsuleAndArtifactBuilder.buildRediscoveryMarkdown(s.modernThemes, s.rediscoveryGems)
        return when (kind) {
            "plan_json" -> "restructure_plan.json" to CapsuleAndArtifactBuilder.buildRestructurePlanJson(
                rows = s.planRows,
                summary = summary,
                telemetry = s.telemetry,
                config = s.fluxConfig,
                sourceRootLabel = s.sourceLabel,
                destRootLabel = s.destinationRootName
            )
            "triage_md" -> "DIRECTORY_TRIAGE.md" to triageMd
            "rediscovery_md" -> "REDISCOVERY.md" to rediscoMd
            "ai_studio_prompt" -> "AI_STUDIO_SYSTEM_PROMPT.md" to CapsuleAndArtifactBuilder.buildAiStudioArchitectPrompt(
                triageMd = triageMd,
                rediscoveryMd = rediscoMd,
                telemetry = s.telemetry
            )
            else -> "agy_cli_commands.sh" to CapsuleAndArtifactBuilder.buildAgyCliCommands(s.destinationRootName)
        }
    }

    private fun recomputeFluxCurve() {
        _uiState.update { s ->
            val curve = AdaptiveFluxEngine.computeCurvePreview(s.telemetry, s.fluxConfig)
            val codeMb = AdaptiveFluxEngine.computeFluxThresholdBytes(s.telemetry, FileCategory.CODE_DOC, s.fluxConfig).toFloat() / (1024f * 1024f)
            val mediaMb = AdaptiveFluxEngine.computeFluxThresholdBytes(s.telemetry, FileCategory.MEDIA_HEAVY, s.fluxConfig).toFloat() / (1024f * 1024f)
            s.copy(
                fluxCurvePoints = curve,
                currentCodeCutoffMb = codeMb,
                currentMediaCutoffMb = mediaMb
            )
        }
    }

    private fun rebuildProposedPlan() {
        _uiState.update { s ->
            val rows = DeterministicT0Scanner.buildProposedPlan(
                directories = s.directories,
                files = s.files,
                gems = s.rediscoveryGems,
                telemetry = s.telemetry,
                config = s.fluxConfig,
                destinationRootName = s.destinationRootName.ifBlank { "00_PixXL_Restructured_2026" }
            )
            val stage = if (s.planStage == PlanStage.EXECUTED) PlanStage.PROPOSED else s.planStage
            val summary = DeterministicT0Scanner.evaluateStagingSummary(rows, stage, s.telemetry, s.fluxConfig)
            s.copy(planRows = rows, planStage = stage, stagingSummary = summary)
        }
    }
}
