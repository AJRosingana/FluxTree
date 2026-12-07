package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.CopyAction
import com.example.engine.PlanStage
import com.example.engine.RestructurePlanRow
import com.example.engine.formatBytes
import com.example.ui.FluxUiState
import com.example.ui.components.MetricStatTile
import com.example.ui.components.PipelineGateStepper
import com.example.ui.components.TacticalPill
import com.example.ui.theme.MonoFontFamily

@Composable
fun StageScreen(
    state: FluxUiState,
    onDestinationNameChange: (String) -> Unit,
    onPickSafDestination: () -> Unit,
    onToggleAtomicCapsules: (Boolean) -> Unit,
    onToggleDedup: (Boolean) -> Unit,
    onStagePlan: () -> Unit,
    onApprovePlan: () -> Unit,
    onRunDryRun: () -> Unit,
    onExecuteCopyOnly: () -> Unit,
    onToggleRowApproved: (String) -> Unit,
    onInspectRow: (RestructurePlanRow) -> Unit,
    modifier: Modifier = Modifier
) {
    val summary = state.stagingSummary
    val canApprove = state.planStage == PlanStage.STAGED && (summary?.blockingReasons?.isEmpty() == true)
    val canExecuteLive = state.planStage == PlanStage.APPROVED && !state.isExecuting

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Pipeline Gate Stepper + Safety Invariants
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Variant 3 · Gated Staging", style = MaterialTheme.typography.headlineSmall)
                        TacticalPill(
                            text = "COPY-ONLY · 0 MOVES",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }

                    PipelineGateStepper(currentStage = state.planStage)

                    OutlinedTextField(
                        value = state.destinationRootName,
                        onValueChange = onDestinationNameChange,
                        label = { Text("Destination Root Folder (FUSE-Sanitized)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dest_root_name_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Output Mount Target", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = state.destSafLabel,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onPickSafDestination,
                            modifier = Modifier.testTag("pick_saf_dest_button")
                        ) {
                            Icon(Icons.Filled.FolderSpecial, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pick SAF")
                        }
                    }

                    // Policy switches
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Atomic Repo Capsules (.repo_capsule)", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = state.fluxConfig.encapsulateAtomicRepos,
                            onCheckedChange = onToggleAtomicCapsules,
                            modifier = Modifier.testTag("switch_atomic_capsules")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Collapse Exact SHA-256 Duplicates", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = state.fluxConfig.deduplicateByHash,
                            onCheckedChange = onToggleDedup,
                            modifier = Modifier.testTag("switch_sha_dedup")
                        )
                    }

                    if (summary != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricStatTile(
                                label = "COLLISIONS",
                                value = "${summary.collisionCount}",
                                accent = if (summary.collisionCount == 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            MetricStatTile(
                                label = "WRITE SIZE",
                                value = formatBytes(summary.estimatedOutputBytes),
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            MetricStatTile(
                                label = "FLUX SAVED",
                                value = formatBytes(summary.bytesSaved),
                                accent = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TacticalPill(
                                text = "Copy: ${summary.fullCopyCount}",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            TacticalPill(
                                text = "Stubs: ${summary.pointerStubCount}",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            TacticalPill(
                                text = "Capsules: ${summary.repoCapsuleCount}",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            TacticalPill(
                                text = "Disk: ${summary.projectedUsedPercent}%/${state.fluxConfig.storageCeilingPercent}%",
                                containerColor = if (summary.exceedsStorageCeiling) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (summary.exceedsStorageCeiling) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (summary.blockingReasons.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = summary.blockingReasons.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }

                    if (state.isExecuting) {
                        LinearProgressIndicator(
                            progress = { state.executionProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                        )
                    }

                    // Gate Action Deck
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onStagePlan,
                            enabled = !state.isExecuting && state.planRows.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("stage_plan_button")
                        ) {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("1. Stage", maxLines = 1)
                        }
                        Button(
                            onClick = onApprovePlan,
                            enabled = canApprove && !state.isExecuting,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("approve_plan_button")
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("2. Approve", maxLines = 1)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRunDryRun,
                            enabled = !state.isExecuting && state.planRows.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dry_run_button")
                        ) {
                            Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Dry Run", maxLines = 1)
                        }
                        Button(
                            onClick = onExecuteCopyOnly,
                            enabled = canExecuteLive,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("execute_copy_button")
                        ) {
                            Icon(
                                imageVector = if (canExecuteLive) Icons.Filled.PlayArrow else Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("3. Copy-Only", maxLines = 1)
                        }
                    }
                }
            }
        }

        // 2. Planned Tree Rows
        item {
            Text(
                text = "Planned Outline (${state.planRows.size} entries · Tap code icon to preview stub/capsule)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(state.planRows, key = { it.id }) { row ->
            PlanRowCard(
                row = row,
                onToggleApproved = { onToggleRowApproved(row.id) },
                onInspect = { onInspectRow(row) }
            )
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun PlanRowCard(
    row: RestructurePlanRow,
    onToggleApproved: () -> Unit,
    onInspect: () -> Unit
) {
    val actionColors = when (row.action) {
        CopyAction.FULL_COPY -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        CopyAction.POINTER_STUB -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        CopyAction.ATOMIC_REPO_CAPSULE -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        CopyAction.DEDUP_COLLAPSED, CopyAction.SKIP_NOISE -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            when {
                row.collisionDetected -> MaterialTheme.colorScheme.error
                row.approved -> MaterialTheme.colorScheme.outline
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspect)
            .testTag("plan_row_${row.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Checkbox(
                checked = row.approved,
                onCheckedChange = { onToggleApproved() },
                modifier = Modifier.testTag("plan_row_check_${row.id}")
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TacticalPill(
                        text = row.action.label,
                        containerColor = actionColors.first,
                        contentColor = actionColors.second
                    )
                    Text(
                        text = "${formatBytes(row.sizeBytes)} -> ${formatBytes(row.estimatedWrittenBytes)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = row.sourceName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "-> ${row.destinationRelativePath}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = row.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onInspect,
                modifier = Modifier.testTag("inspect_row_${row.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Code,
                    contentDescription = stringResource(R.string.cd_inspect_capsule),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
