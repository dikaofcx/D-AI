package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.navigation.DaiRoutes
import com.example.ui.components.DAIBottomSheet
import com.example.ui.components.DAIButton
import com.example.ui.components.DaiButtonStyle
import com.example.ui.screens.AgentWorkspaceScreen
import com.example.ui.screens.AutomationScreen
import com.example.ui.screens.BrowserScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.ModelsScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ProvidersScreen
import com.example.ui.screens.ScreenVisionScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TranslationScreen
import com.example.ui.screens.WorkflowsScreen
import com.example.ui.theme.DaiTheme
import com.example.ui.viewmodel.DaiViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

private data class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: DaiViewModel = viewModel()
            DaiAppRoot(vm)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaiAppRoot(vm: DaiViewModel) {
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()
    val models by vm.models.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val workflows by vm.workflows.collectAsStateWithLifecycle()
    val memoryEntries by vm.memoryEntries.collectAsStateWithLifecycle()
    val memorySearch by vm.memorySearchQuery.collectAsStateWithLifecycle()
    val translationHistory by vm.translationHistory.collectAsStateWithLifecycle()
    val events by vm.executionEvents.collectAsStateWithLifecycle()
    val permissions by vm.permissions.collectAsStateWithLifecycle()
    val overlayRunning by vm.overlayRunning.collectAsStateWithLifecycle()
    val accessibilityConnected by vm.accessibilityConnected.collectAsStateWithLifecycle()
    val captureActive by vm.captureActive.collectAsStateWithLifecycle()
    val testingProviderId by vm.testingProviderId.collectAsStateWithLifecycle()
    val visionState by vm.visionState.collectAsStateWithLifecycle()
    val translationState by vm.translationState.collectAsStateWithLifecycle()
    val agentState by vm.orchestrator.state.collectAsStateWithLifecycle()
    val browserState by vm.browserAdapter.state.collectAsStateWithLifecycle()
    val snackbarMsg by vm.snackbarMessage.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshPermissions()
    }

    val captureConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        vm.onMediaProjectionResult(result.resultCode, result.data)
    }

    val requestCaptureConsent = {
        val intent = vm.captureManager.createCaptureConsentIntent()
        if (intent != null) {
            captureConsentLauncher.launch(intent)
        } else {
            vm.showMessage("MediaProjection service unavailable on this device.")
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMsg) {
        if (!snackbarMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMsg!!)
            vm.clearSnackbar()
        }
    }

    DaiTheme(themeMode = prefs.themeMode) {
        val navController = rememberNavController()
        val backEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backEntry?.destination?.route ?: DaiRoutes.HOME
        var showAllPagesSheet by remember { mutableStateOf(false) }

        val navigateTo: (String) -> Unit = { route ->
            navController.navigate(route) {
                launchSingleTop = true
            }
        }

        if (showAllPagesSheet) {
            AllDestinationsSheet(
                onDismiss = { showAllPagesSheet = false },
                onSelect = { route ->
                    showAllPagesSheet = false
                    navigateTo(route)
                }
            )
        }

        val primaryTabs = listOf(
            NavTab(DaiRoutes.HOME, "Home", Icons.Rounded.Home),
            NavTab(DaiRoutes.AGENT, "Agent", Icons.Rounded.SmartToy),
            NavTab(DaiRoutes.BROWSER, "Browser", Icons.Rounded.Public),
            NavTab(DaiRoutes.PROVIDERS, "Providers", Icons.Rounded.AutoAwesome),
            NavTab(DaiRoutes.SETTINGS, "Settings", Icons.Rounded.Settings)
        )

        val showChrome = currentRoute != DaiRoutes.ONBOARDING

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    if (showChrome) {
                        TopAppBar(
                            title = { Text("D.A.I", style = MaterialTheme.typography.titleLarge) },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            ),
                            actions = {
                                IconButton(
                                    onClick = { showAllPagesSheet = true },
                                    modifier = Modifier.testTag("open_all_pages_sheet")
                                ) {
                                    Icon(Icons.Rounded.Tune, contentDescription = "All 12 D.A.I modules")
                                }
                            }
                        )
                    }
                },
                bottomBar = {
                    if (showChrome && !isExpanded) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            primaryTabs.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentRoute == tab.route,
                                    onClick = { navigateTo(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1) },
                                    modifier = Modifier.testTag("nav_tab_${tab.route}")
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
                    if (showChrome && isExpanded) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            primaryTabs.forEach { tab ->
                                NavigationRailItem(
                                    selected = currentRoute == tab.route,
                                    onClick = { navigateTo(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("rail_tab_${tab.route}")
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Box(modifier = Modifier.widthIn(max = 780.dp).fillMaxSize()) {
                            val startDest = if (prefs.onboardingCompleted) DaiRoutes.HOME else DaiRoutes.ONBOARDING
                            NavHost(navController = navController, startDestination = startDest) {
                                composable(DaiRoutes.ONBOARDING) {
                                    OnboardingScreen(
                                        permissions = permissions,
                                        onOpenOverlaySettings = { vm.permissionMonitor.openOverlaySettings() },
                                        onOpenAccessibilitySettings = { vm.permissionMonitor.openAccessibilitySettings() },
                                        onRefreshPermissions = { vm.refreshPermissions() },
                                        onFinish = {
                                            vm.completeOnboarding()
                                            navController.navigate(DaiRoutes.HOME) {
                                                popUpTo(DaiRoutes.ONBOARDING) { inclusive = true }
                                            }
                                        }
                                    )
                                }
                                composable(DaiRoutes.HOME) {
                                    HomeScreen(
                                        agentState = agentState,
                                        providers = providers,
                                        models = models,
                                        recentHistory = history,
                                        overlayRunning = overlayRunning,
                                        reducedMotion = prefs.reducedMotion,
                                        onRunInstruction = { vm.submitCommand(it) },
                                        onToggleOverlay = {
                                            if (!vm.toggleFloatingOverlay()) {
                                                navigateTo(DaiRoutes.AUTOMATION)
                                            }
                                        },
                                        onNavigate = navigateTo,
                                        onPauseResume = {
                                            if (agentState.activeTask?.status == com.example.bridge.TaskStatus.PAUSED) {
                                                vm.orchestrator.resumeTask()
                                            } else {
                                                vm.orchestrator.pauseTask()
                                            }
                                        },
                                        onEmergencyStop = { vm.orchestrator.cancelTask(emergency = true) }
                                    )
                                }
                                composable(DaiRoutes.AGENT) {
                                    AgentWorkspaceScreen(
                                        agentState = agentState,
                                        reducedMotion = prefs.reducedMotion,
                                        onRunInstruction = { vm.submitCommand(it) },
                                        onPause = { vm.orchestrator.pauseTask() },
                                        onResume = { vm.orchestrator.resumeTask() },
                                        onCancel = { vm.orchestrator.cancelTask(emergency = false) },
                                        onEmergencyStop = { vm.orchestrator.cancelTask(emergency = true) },
                                        onConfirmHighImpact = { vm.orchestrator.confirmPendingHighImpact(it) }
                                    )
                                }
                                composable(DaiRoutes.PROVIDERS) {
                                    ProvidersScreen(
                                        providers = providers,
                                        testingProviderId = testingProviderId,
                                        onToggleProvider = { p, en -> vm.toggleProvider(p, en) },
                                        onTestProvider = { vm.testProviderConnection(it) },
                                        onSaveProvider = { p, key -> vm.saveProvider(p, key) },
                                        onDeleteProvider = { vm.deleteProvider(it) }
                                    )
                                }
                                composable(DaiRoutes.MODELS) {
                                    ModelsScreen(
                                        models = models,
                                        providers = providers,
                                        onActivateModel = { vm.activateModel(it) },
                                        onSaveModel = { vm.saveModel(it) },
                                        onDeleteModel = { vm.deleteModel(it) }
                                    )
                                }
                                composable(DaiRoutes.BROWSER) {
                                    BrowserScreen(
                                        browserState = browserState,
                                        browserAdapter = vm.browserAdapter,
                                        onSummarizePage = { cmd ->
                                            vm.submitCommand(cmd)
                                            navigateTo(DaiRoutes.AGENT)
                                        }
                                    )
                                }
                                composable(DaiRoutes.SCREEN_VISION) {
                                    ScreenVisionScreen(
                                        visionState = visionState,
                                        captureActive = captureActive,
                                        accessibilityConnected = accessibilityConnected,
                                        sendScreenshotsEnabled = prefs.sendScreenshotsToVisionModels,
                                        onObserveScreen = { vm.observeActiveContext() },
                                        onRequestCaptureConsent = requestCaptureConsent,
                                        onStopCapture = { vm.stopMediaProjection() },
                                        onPickPhotoForOcr = { vm.runOcrFromPickedImage(it) },
                                        onAnalyzeWithAi = { vm.analyzeCurrentObservationWithAi() }
                                    )
                                }
                                composable(DaiRoutes.TRANSLATION) {
                                    TranslationScreen(
                                        translationState = translationState,
                                        sourceLang = prefs.translationSourceLang,
                                        targetLang = prefs.translationTargetLang,
                                        history = translationHistory,
                                        onInputChange = { vm.updateTranslationInput(it) },
                                        onLanguagesChange = { s, t -> vm.setTranslationLanguages(s, t) },
                                        onTranslateInput = { vm.translateTextLines(translationState.inputText) },
                                        onTranslateObservedScreen = { vm.translateObservedScreen() },
                                        onClearCache = { vm.clearTranslationCache() }
                                    )
                                }
                                composable(DaiRoutes.AUTOMATION) {
                                    AutomationScreen(
                                        permissions = permissions,
                                        overlayRunning = overlayRunning,
                                        onToggleOverlay = { vm.toggleFloatingOverlay() },
                                        onOpenOverlaySettings = { vm.permissionMonitor.openOverlaySettings() },
                                        onOpenAccessibilitySettings = { vm.permissionMonitor.openAccessibilitySettings() },
                                        onRequestCaptureConsent = requestCaptureConsent,
                                        onStopCapture = { vm.stopMediaProjection() },
                                        onEmergencyStop = { vm.orchestrator.cancelTask(emergency = true) }
                                    )
                                }
                                composable(DaiRoutes.WORKFLOWS) {
                                    WorkflowsScreen(
                                        workflows = workflows,
                                        onRunWorkflow = {
                                            vm.runWorkflow(it)
                                            navigateTo(DaiRoutes.AGENT)
                                        },
                                        onSaveWorkflow = { n, d, s, p -> vm.saveWorkflow(n, d, s, p) },
                                        onDeleteWorkflow = { vm.deleteWorkflow(it) }
                                    )
                                }
                                composable(DaiRoutes.MEMORY) {
                                    MemoryScreen(
                                        entries = memoryEntries,
                                        searchQuery = memorySearch,
                                        retentionDays = prefs.memoryRetentionDays,
                                        onSearchChange = { vm.setMemorySearch(it) },
                                        onAddMemory = { c, t, body -> vm.addMemory(c, t, body) },
                                        onDeleteMemory = { vm.deleteMemory(it) },
                                        onPruneRetention = { vm.pruneExpiredMemory() },
                                        onClearAll = { vm.clearAllMemory() }
                                    )
                                }
                                composable(DaiRoutes.HISTORY) {
                                    HistoryScreen(
                                        history = history,
                                        events = events,
                                        onDeleteHistory = { vm.deleteHistoryItem(it) },
                                        onClearHistory = { vm.clearHistory() },
                                        onRerun = { cmd ->
                                            vm.submitCommand(cmd)
                                            navigateTo(DaiRoutes.AGENT)
                                        }
                                    )
                                }
                                composable(DaiRoutes.SETTINGS) {
                                    SettingsScreen(
                                        preferences = prefs,
                                        runtimeEngineLabel = agentState.runtimeEngineLabel,
                                        onThemeChange = { vm.setThemeMode(it) },
                                        onSendScreenshotsChange = { vm.setSendScreenshotsToVision(it) },
                                        onConfirmHighImpactChange = { vm.setConfirmHighImpact(it) },
                                        onReducedMotionChange = { vm.setReducedMotion(it) },
                                        onRetentionDaysChange = { vm.setRetentionDays(it) },
                                        onWipeVault = { vm.wipeEncryptedVault() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AllDestinationsSheet(
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val destinations = listOf(
        Triple(DaiRoutes.HOME, "Home", Icons.Rounded.Home),
        Triple(DaiRoutes.AGENT, "Agent Workspace", Icons.Rounded.SmartToy),
        Triple(DaiRoutes.PROVIDERS, "AI Providers", Icons.Rounded.AutoAwesome),
        Triple(DaiRoutes.MODELS, "Models & Routing", Icons.Rounded.Bolt),
        Triple(DaiRoutes.BROWSER, "Browser Agent", Icons.Rounded.Public),
        Triple(DaiRoutes.SCREEN_VISION, "Screen Vision & OCR", Icons.Rounded.RemoveRedEye),
        Triple(DaiRoutes.TRANSLATION, "Live Translation", Icons.Rounded.Language),
        Triple(DaiRoutes.AUTOMATION, "Automation & Overlay", Icons.Rounded.Layers),
        Triple(DaiRoutes.WORKFLOWS, "Workflows", Icons.Rounded.Tune),
        Triple(DaiRoutes.MEMORY, "Memory", Icons.Rounded.Memory),
        Triple(DaiRoutes.HISTORY, "Execution History", Icons.Rounded.History),
        Triple(DaiRoutes.SETTINGS, "Settings", Icons.Rounded.Settings)
    )

    DAIBottomSheet(title = "All D.A.I Modules (12)", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            destinations.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { (route, label, icon) ->
                        DAIButton(
                            text = label,
                            onClick = { onSelect(route) },
                            style = DaiButtonStyle.TONAL,
                            icon = icon,
                            modifier = Modifier.weight(1f),
                            testTag = "sheet_nav_$route"
                        )
                    }
                }
            }
        }
    }
}
