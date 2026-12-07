package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppTab
import com.example.ui.FluxViewModel
import com.example.ui.screens.GemsScreen
import com.example.ui.screens.ScoutScreen
import com.example.ui.screens.StageScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.FluxTreeTheme
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            FluxTreeTheme {
                FluxTreeApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluxTreeApp(viewModel: FluxViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val runHistory by viewModel.runHistory.collectAsStateWithLifecycle()
    val provenanceEntries by viewModel.provenanceEntries.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var pendingSaveContent by remember { mutableStateOf<String?>(null) }

    // Zero-Permission Android SAF Source Folder Picker
    val safSourceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.scanSafSourceTree(uri)
        }
    }

    // Zero-Permission Android SAF Destination Root Picker (Copy-Only target)
    val safDestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val label = DocumentFile.fromTreeUri(context, uri)?.name ?: uri.lastPathSegment ?: "Selected Folder"
            viewModel.setDestinationSafTree(uri, label)
        }
    }

    // Zero-Permission SAF CreateDocument exporter for AGY CLI / AI Studio Kit
    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val content = pendingSaveContent
        pendingSaveContent = null
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                coroutineScope.launch { snackbarHostState.showSnackbar("Saved artifact to storage via SAF.") }
            }.onFailure { err ->
                coroutineScope.launch { snackbarHostState.showSnackbar("Save failed: ${err.message}") }
            }
        }
    }

    // Predictive Back / BackHandler for secondary tabs
    BackHandler(enabled = state.activeTab != AppTab.SCOUT) {
        viewModel.selectTab(AppTab.SCOUT)
    }

    // Artifact Inspector Modal (Pointer Stub / Atomic Repo Capsule / unfold_repo.sh)
    if (state.inspectedArtifactTitle != null && state.inspectedArtifactBody != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissInspectedArtifact() },
            title = {
                Text(
                    text = state.inspectedArtifactTitle ?: "",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily)
                )
            },
            text = {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.inspectedArtifactBody ?: "",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        copyToClipboard(context, state.inspectedArtifactTitle ?: "artifact", state.inspectedArtifactBody ?: "")
                        coroutineScope.launch { snackbarHostState.showSnackbar("Copied artifact preview to clipboard.") }
                        viewModel.dismissInspectedArtifact()
                    },
                    modifier = Modifier.testTag("dialog_copy_artifact_button")
                ) {
                    Text("Copy")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissInspectedArtifact() },
                    modifier = Modifier.testTag("dialog_close_artifact_button")
                ) {
                    Text("Close")
                }
            }
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useNavigationRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Column {
                            Text(
                                text = "FluxTree",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = state.statusMessage,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = state.activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(12.dp))
                        AppTab.entries.forEach { tab ->
                            val selected = state.activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = 860.dp)
                            .fillMaxWidth()
                    ) {
                        when (state.activeTab) {
                            AppTab.SCOUT -> ScoutScreen(
                                state = state,
                                onMountSafSource = { safSourceLauncher.launch(null) },
                                onRunLocalSandbox = { viewModel.scanLocalSandbox() },
                                onToggle1TbPreset = { viewModel.toggle1TbPreset(it) },
                                onSelectFluxProfile = { viewModel.setFluxProfile(it) },
                                onToggleDirectoryScrub = { viewModel.toggleDirectoryScrub(it) }
                            )

                            AppTab.GEMS -> GemsScreen(
                                state = state,
                                onToggleGemSelection = { viewModel.toggleGemSelection(it) }
                            )

                            AppTab.STAGE -> StageScreen(
                                state = state,
                                onDestinationNameChange = { viewModel.updateDestinationRootName(it) },
                                onPickSafDestination = { safDestLauncher.launch(null) },
                                onToggleAtomicCapsules = { viewModel.toggleEncapsulateAtomicRepos(it) },
                                onToggleDedup = { viewModel.toggleDeduplicateByHash(it) },
                                onStagePlan = { viewModel.advanceToStaged() },
                                onApprovePlan = { viewModel.approveStagedPlan() },
                                onRunDryRun = { viewModel.executePlan(isDryRun = true) },
                                onExecuteCopyOnly = { viewModel.executePlan(isDryRun = false) },
                                onToggleRowApproved = { viewModel.togglePlanRowApproved(it) },
                                onInspectRow = { viewModel.inspectPlanRowArtifact(it) }
                            )

                            AppTab.VAULT -> VaultScreen(
                                state = state,
                                runHistory = runHistory,
                                provenanceEntries = provenanceEntries,
                                onUnfoldStub = { viewModel.unfoldStub(it) },
                                onCopyArtifact = { name, body ->
                                    copyToClipboard(context, name, body)
                                    coroutineScope.launch { snackbarHostState.showSnackbar("Copied $name to clipboard.") }
                                },
                                onShareArtifact = { name, body ->
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "FluxTree Export: $name")
                                        putExtra(Intent.EXTRA_TEXT, body)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Export $name"))
                                },
                                onSaveArtifactViaSaf = { name, body ->
                                    pendingSaveContent = body
                                    safExportLauncher.launch(name)
                                },
                                buildExportArtifact = { kind -> viewModel.buildExportArtifact(kind) }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.SCOUT -> if (selected) Icons.Filled.Radar else Icons.Outlined.Radar
    AppTab.GEMS -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
    AppTab.STAGE -> if (selected) Icons.Filled.AccountTree else Icons.Outlined.AccountTree
    AppTab.VAULT -> if (selected) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
}
