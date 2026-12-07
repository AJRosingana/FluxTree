package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ScanRunEntity
import com.example.engine.CopyAction
import com.example.engine.ProvenanceEntry
import com.example.engine.formatBytes
import com.example.ui.FluxUiState
import com.example.ui.components.TacticalPill
import com.example.ui.theme.MonoFontFamily

@Composable
fun VaultScreen(
    state: FluxUiState,
    runHistory: List<ScanRunEntity>,
    provenanceEntries: List<ProvenanceEntry>,
    onUnfoldStub: (ProvenanceEntry) -> Unit,
    onCopyArtifact: (String, String) -> Unit,
    onShareArtifact: (String, String) -> Unit,
    onSaveArtifactViaSaf: (String, String) -> Unit,
    buildExportArtifact: (String) -> Pair<String, String>,
    modifier: Modifier = Modifier
) {
    val exportOptions = listOf(
        "plan_json" to "restructure_plan.json",
        "agy_cli" to "AGY CLI (/mnt/shared)",
        "ai_studio_prompt" to "AI Studio Prompt",
        "triage_md" to "DIRECTORY_TRIAGE.md",
        "rediscovery_md" to "REDISCOVERY.md"
    )
    var selectedExportKind by remember { mutableStateOf("plan_json") }
    val (exportFilename, exportContent) = remember(selectedExportKind, state.planRows, state.planStage, state.destinationRootName) {
        buildExportArtifact(selectedExportKind)
    }

    val unfoldableEntries = provenanceEntries.filter {
        it.action == CopyAction.POINTER_STUB || it.action == CopyAction.ATOMIC_REPO_CAPSULE
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Route 1 + Route 3 Sync Bridge (AGY CLI & AI Studio Kit)
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Route 1 + 3 · AGY CLI & AI Studio Kit", style = MaterialTheme.typography.headlineSmall)
                            Text(
                                "Export compact T0 JSON/Markdown schemas to Pixel Debian Terminal (/mnt/shared) or Google AI Studio",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        exportOptions.forEach { (key, label) ->
                            FilterChip(
                                selected = selectedExportKind == key,
                                onClick = { selectedExportKind = key },
                                label = { Text(label) },
                                modifier = Modifier.testTag("export_tab_$key")
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = exportContent.take(900) + if (exportContent.length > 900) "\n... (${exportContent.length} chars total)" else "",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onCopyArtifact(exportFilename, exportContent) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("copy_export_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.cd_copy_cli), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copy")
                        }
                        OutlinedButton(
                            onClick = { onShareArtifact(exportFilename, exportContent) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_export_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Share")
                        }
                        Button(
                            onClick = { onSaveArtifactViaSaf(exportFilename, exportContent) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_saf_export_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Save")
                        }
                    }
                }
            }
        }

        // 2. Live Pointer Stubs & Atomic Capsules (1-Tap Unfold)
        item {
            Text(
                text = "Pointer Stubs & Repo Capsules (${unfoldableEntries.size})",
                style = MaterialTheme.typography.titleMedium
            )
        }

        if (unfoldableEntries.isEmpty()) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Approve and run Execute Copy-Only on the Stage tab to populate live Pointer Stubs (with 1-tap SHA-256 Unfold) and Atomic Repo Capsules here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(unfoldableEntries, key = { it.id }) { entry ->
                StubOrCapsuleVaultCard(
                    entry = entry,
                    isUnfolding = state.unfoldingEntryId == entry.id,
                    onUnfold = { onUnfoldStub(entry) }
                )
            }
        }

        // 3. Verified Run History Ledger (Persisted in Room)
        item {
            Text(
                text = "Copy-Only Run Ledger (${runHistory.size})",
                style = MaterialTheme.typography.titleMedium
            )
        }

        if (runHistory.isEmpty()) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No copy-only runs recorded yet. Every dry run and live verified execution is logged permanently in Room.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(runHistory, key = { it.runId }) { run ->
                RunHistoryCard(run = run)
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun StubOrCapsuleVaultCard(
    entry: ProvenanceEntry,
    isUnfolding: Boolean,
    onUnfold: () -> Unit
) {
    val isStub = entry.action == CopyAction.POINTER_STUB
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vault_entry_${entry.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TacticalPill(
                        text = if (entry.isUnfolded) "UNFOLDED · SHA-256 OK" else entry.action.label,
                        containerColor = if (entry.isUnfolded) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (entry.isUnfolded) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    TacticalPill(
                        text = formatBytes(entry.originalSizeBytes),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = entry.sourceName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.destRelativePath,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isStub) {
                Spacer(Modifier.width(10.dp))
                if (entry.isUnfolded) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Stub unfolded and verified",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Button(
                        onClick = onUnfold,
                        enabled = !isUnfolding,
                        modifier = Modifier.testTag("unfold_stub_button_${entry.id}")
                    ) {
                        if (isUnfolding) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.UnfoldMore,
                                contentDescription = stringResource(R.string.cd_unfold_stub),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Unfold")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RunHistoryCard(run: ScanRunEntity) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Verified,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = run.runId,
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily)
                    )
                }
                TacticalPill(
                    text = if (run.isDryRun) "DRY RUN" else "LIVE · 0 MUTATIONS",
                    containerColor = if (run.isDryRun) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = if (run.isDryRun) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Text(
                text = "${run.sourceLabel} -> ${run.destinationLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Copied: ${run.totalCopied} · Stubs: ${run.totalStubs} · Capsules: ${run.totalCapsules} · SHA-256 OK: ${run.totalVerifiedOk} · Saved: ${formatBytes(run.bytesSaved)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
