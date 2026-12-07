package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.bridge.TaskStatus
import com.example.navigation.DaiRoutes
import com.example.ui.components.DAIBottomSheet
import com.example.ui.components.DaiFloatingPillDock
import com.example.ui.components.FloatingDockTab
import com.example.ui.components.LocalDockBottomPadding
import com.example.ui.components.daiPressScale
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
import com.example.ui.theme.BodyFontFamily
import com.example.ui.theme.DaiMotion
import com.example.ui.theme.DaiTheme
import com.example.ui.viewmodel.DaiViewModel
import com.example.update.GitHubAppUpdater
import com.example.update.UpdateDeepLinkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainActivity : ComponentActivity() {
    private val pendingUpdateDeepLink = MutableStateFlow<UpdateDeepLinkRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureDeepLink(intent)
        setContent {
            val vm: DaiViewModel = viewModel()
            val deepLink by pendingUpdateDeepLink.asStateFlow().collectAsStateWithLifecycle()
            DaiAppRoot(
                vm = vm,
                pendingUpdateDeepLink = deepLink,
                onConsumeUpdateDeepLink = { pendingUpdateDeepLink.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureDeepLink(intent)
    }

    private fun captureDeepLink(intent: Intent?) {
        val raw = intent?.dataString ?: return
        GitHubAppUpdater.parseUpdateDeepLink(raw)?.let { req ->
            pendingUpdateDeepLink.value = req
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaiAppRoot(
    vm: DaiViewModel,
    pendingUpdateDeepLink: UpdateDeepLinkRequest? = null,
    onConsumeUpdateDeepLink: () -> Unit = {}
) {
    val isPrefsLoaded by vm.isPreferencesLoaded.collectAsStateWithLifecycle()
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val snackbarMsg by vm.snackbarMessage.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshPermissions()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMsg) {
        if (!snackbarMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMsg!!)
            vm.clearSnackbar()
        }
    }

    DaiTheme(themeMode = prefs.themeMode) {
        if (!isPrefsLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            )
            return@DaiTheme
        }

        val navController = rememberNavController()
        val backEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backEntry?.destination?.route ?: DaiRoutes.HOME
        var showAllPagesSheet by remember { mutableStateOf(false) }

        val navigateTo: (String) -> Unit = remember(navController) {
            { route ->
                navController.navigate(route) {
                    launchSingleTop = true
                }
            }
        }

        LaunchedEffect(isPrefsLoaded, pendingUpdateDeepLink) {
            if (isPrefsLoaded && pendingUpdateDeepLink != null) {
                if (!prefs.onboardingCompleted) {
                    vm.completeOnboarding()
                }
                navController.navigate(DaiRoutes.SETTINGS) {
                    launchSingleTop = true
                }
                vm.handleUpdateDeepLink(pendingUpdateDeepLink)
                onConsumeUpdateDeepLink()
            }
        }

        if (showAllPagesSheet) {
            AllDestinationsSheet(
                currentRoute = currentRoute,
                reducedMotion = prefs.reducedMotion,
                onDismiss = { showAllPagesSheet = false },
                onSelect = { route ->
                    showAllPagesSheet = false
                    navigateTo(route)
                }
            )
        }

        val primaryTabs = remember {
            listOf(
                FloatingDockTab(DaiRoutes.HOME, "Home", Icons.Rounded.Home),
                FloatingDockTab(DaiRoutes.AGENT, "Agent", Icons.Rounded.SmartToy),
                FloatingDockTab(DaiRoutes.BROWSER, "Browser", Icons.Rounded.Public),
                FloatingDockTab(DaiRoutes.PROVIDERS, "Providers", Icons.Rounded.AutoAwesome),
                FloatingDockTab(DaiRoutes.SETTINGS, "Settings", Icons.Rounded.Settings)
            )
        }
        val primaryRoutes = remember(primaryTabs) { primaryTabs.map { it.route } }

        val showChrome = currentRoute != DaiRoutes.ONBOARDING
        val startDest = remember(isPrefsLoaded) {
            if (prefs.onboardingCompleted) DaiRoutes.HOME else DaiRoutes.ONBOARDING
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp
            val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            val showFloatingDock = showChrome && !useRail && !isImeVisible
            val dockBottomClearance = if (showChrome && !useRail) 104.dp else 16.dp
            val dockVisibilityState = remember { MutableTransitionState(false) }
            LaunchedEffect(showFloatingDock) {
                dockVisibilityState.targetState = showFloatingDock
            }

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.padding(
                            bottom = if (showChrome && !useRail) 86.dp else 8.dp
                        )
                    )
                },
                topBar = {
                    if (showChrome) {
                        TopAppBar(
                            title = {
                                Text(
                                    "D.A.I",
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            ),
                            actions = {
                                IconButton(
                                    onClick = { showAllPagesSheet = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("open_all_pages_sheet")
                                ) {
                                    Icon(Icons.Rounded.Tune, contentDescription = "All 12 D.A.I modules")
                                }
                            }
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (showChrome && useRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                primaryTabs.forEach { tab ->
                                    NavigationRailItem(
                                        selected = currentRoute == tab.route,
                                        onClick = { navigateTo(tab.route) },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = {
                                            Text(
                                                tab.label,
                                                fontFamily = BodyFontFamily,
                                                fontWeight = FontWeight.Medium,
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier.testTag("rail_tab_${tab.route}")
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 840.dp)
                                    .fillMaxSize()
                            ) {
                                CompositionLocalProvider(LocalDockBottomPadding provides dockBottomClearance) {
                                    NavHost(
                                        navController = navController,
                                        startDestination = startDest,
                                        enterTransition = {
                                            val fromRoute = initialState.destination.route
                                            val toRoute = targetState.destination.route
                                            if (prefs.reducedMotion || fromRoute == DaiRoutes.BROWSER || toRoute == DaiRoutes.BROWSER) {
                                                EnterTransition.None
                                            } else {
                                                val fromIdx = primaryRoutes.indexOf(fromRoute)
                                                val toIdx = primaryRoutes.indexOf(toRoute)
                                                if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                                                    slideInHorizontally(
                                                        animationSpec = DaiMotion.intOffsetSpec(
                                                            dampingRatio = DaiMotion.PANEL_ENTER_DAMPING,
                                                            stiffness = DaiMotion.PANEL_ENTER_STIFFNESS
                                                        ),
                                                        initialOffsetX = { w -> if (toIdx > fromIdx) w / 5 else -w / 5 }
                                                    ) + fadeIn(
                                                        DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.STATE_STIFFNESS)
                                                    )
                                                } else {
                                                    slideInVertically(
                                                        animationSpec = DaiMotion.intOffsetSpec(
                                                            dampingRatio = DaiMotion.PANEL_ENTER_DAMPING,
                                                            stiffness = DaiMotion.PANEL_ENTER_STIFFNESS
                                                        ),
                                                        initialOffsetY = { it / 14 }
                                                    ) + fadeIn(
                                                        DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.STATE_STIFFNESS)
                                                    )
                                                }
                                            }
                                        },
                                        exitTransition = {
                                            val fromRoute = initialState.destination.route
                                            val toRoute = targetState.destination.route
                                            if (prefs.reducedMotion || fromRoute == DaiRoutes.BROWSER || toRoute == DaiRoutes.BROWSER) {
                                                ExitTransition.None
                                            } else {
                                                val fromIdx = primaryRoutes.indexOf(fromRoute)
                                                val toIdx = primaryRoutes.indexOf(toRoute)
                                                if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                                                    slideOutHorizontally(
                                                        animationSpec = DaiMotion.intOffsetSpec(
                                                            dampingRatio = DaiMotion.PANEL_EXIT_DAMPING,
                                                            stiffness = DaiMotion.PANEL_EXIT_STIFFNESS
                                                        ),
                                                        targetOffsetX = { w -> if (toIdx > fromIdx) -w / 6 else w / 6 }
                                                    ) + fadeOut(
                                                        DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.PANEL_EXIT_STIFFNESS)
                                                    )
                                                } else {
                                                    fadeOut(
                                                        DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.PANEL_EXIT_STIFFNESS)
                                                    )
                                                }
                                            }
                                        },
                                        popEnterTransition = {
                                            val fromRoute = initialState.destination.route
                                            val toRoute = targetState.destination.route
                                            if (prefs.reducedMotion || fromRoute == DaiRoutes.BROWSER || toRoute == DaiRoutes.BROWSER) {
                                                EnterTransition.None
                                            } else {
                                                fadeIn(
                                                    DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.STATE_STIFFNESS)
                                                )
                                            }
                                        },
                                        popExitTransition = {
                                            val fromRoute = initialState.destination.route
                                            val toRoute = targetState.destination.route
                                            if (prefs.reducedMotion || fromRoute == DaiRoutes.BROWSER || toRoute == DaiRoutes.BROWSER) {
                                                ExitTransition.None
                                            } else {
                                                slideOutVertically(
                                                    animationSpec = DaiMotion.intOffsetSpec(
                                                        dampingRatio = DaiMotion.PANEL_EXIT_DAMPING,
                                                        stiffness = DaiMotion.PANEL_EXIT_STIFFNESS
                                                    ),
                                                    targetOffsetY = { it / 14 }
                                                ) + fadeOut(
                                                    DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.PANEL_EXIT_STIFFNESS)
                                                )
                                            }
                                        }
                                    ) {
                                        composable(DaiRoutes.ONBOARDING) {
                                            val permissions by vm.permissions.collectAsStateWithLifecycle()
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
                                            val agentState by vm.orchestrator.state.collectAsStateWithLifecycle()
                                            val providers by vm.providers.collectAsStateWithLifecycle()
                                            val models by vm.models.collectAsStateWithLifecycle()
                                            val history by vm.history.collectAsStateWithLifecycle()
                                            val overlayRunning by vm.overlayRunning.collectAsStateWithLifecycle()
                                            val updateState by vm.updateState.collectAsStateWithLifecycle()
                                            HomeScreen(
                                                agentState = agentState,
                                                providers = providers,
                                                models = models,
                                                recentHistory = history,
                                                overlayRunning = overlayRunning,
                                                reducedMotion = prefs.reducedMotion,
                                                updateState = updateState,
                                                onRunInstruction = { vm.submitCommand(it) },
                                                onToggleOverlay = {
                                                    if (!vm.toggleFloatingOverlay()) {
                                                        navigateTo(DaiRoutes.AUTOMATION)
                                                    }
                                                },
                                                onNavigate = navigateTo,
                                                onPauseResume = {
                                                    if (agentState.activeTask?.status == TaskStatus.PAUSED) {
                                                        vm.orchestrator.resumeTask()
                                                    } else {
                                                        vm.orchestrator.pauseTask()
                                                    }
                                                },
                                                onEmergencyStop = { vm.orchestrator.cancelTask(emergency = true) },
                                                onActivateModel = { vm.activateModel(it) },
                                                onDownloadUpdate = {
                                                    if (updateState.downloadedApkPath != null) {
                                                        vm.installDownloadedApk()
                                                    } else {
                                                        vm.downloadAndInstallUpdate()
                                                    }
                                                },
                                                onOpenUpdateSettings = { navigateTo(DaiRoutes.SETTINGS) }
                                            )
                                        }
                                        composable(DaiRoutes.AGENT) {
                                            val agentState by vm.orchestrator.state.collectAsStateWithLifecycle()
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
                                            val providers by vm.providers.collectAsStateWithLifecycle()
                                            val models by vm.models.collectAsStateWithLifecycle()
                                            val testingProviderId by vm.testingProviderId.collectAsStateWithLifecycle()
                                            ProvidersScreen(
                                                providers = providers,
                                                models = models,
                                                testingProviderId = testingProviderId,
                                                onToggleProvider = { p, en -> vm.toggleProvider(p, en) },
                                                onTestProvider = { vm.testProviderConnection(it) },
                                                onSaveProvider = { p, key -> vm.saveProvider(p, key) },
                                                onDeleteProvider = { vm.deleteProvider(it) },
                                                onActivateModel = { vm.activateModel(it) },
                                                onSaveModel = { vm.saveModel(it) },
                                                onDeleteModel = { vm.deleteModel(it) }
                                            )
                                        }
                                        composable(DaiRoutes.MODELS) {
                                            val models by vm.models.collectAsStateWithLifecycle()
                                            val providers by vm.providers.collectAsStateWithLifecycle()
                                            ModelsScreen(
                                                models = models,
                                                providers = providers,
                                                onActivateModel = { vm.activateModel(it) },
                                                onSaveModel = { vm.saveModel(it) },
                                                onDeleteModel = { vm.deleteModel(it) }
                                            )
                                        }
                                        composable(
                                            route = DaiRoutes.BROWSER,
                                            enterTransition = { EnterTransition.None },
                                            exitTransition = { ExitTransition.None },
                                            popEnterTransition = { EnterTransition.None },
                                            popExitTransition = { ExitTransition.None }
                                        ) {
                                            val browserState by vm.browserAdapter.state.collectAsStateWithLifecycle()
                                            BrowserScreen(
                                                browserState = browserState,
                                                browserAdapter = vm.browserAdapter,
                                                onSummarizePage = { cmd ->
                                                    vm.submitCommand(cmd)
                                                    navigateTo(DaiRoutes.AGENT)
                                                },
                                                reducedMotion = prefs.reducedMotion
                                            )
                                        }
                                        composable(DaiRoutes.SCREEN_VISION) {
                                            val visionState by vm.visionState.collectAsStateWithLifecycle()
                                            val captureActive by vm.captureActive.collectAsStateWithLifecycle()
                                            val accessibilityConnected by vm.accessibilityConnected.collectAsStateWithLifecycle()
                                            ScreenVisionScreen(
                                                visionState = visionState,
                                                captureActive = captureActive,
                                                accessibilityConnected = accessibilityConnected,
                                                sendScreenshotsEnabled = prefs.sendScreenshotsToVisionModels,
                                                onObserveScreen = { vm.observeActiveContext() },
                                                onOpenAccessibilitySettings = { vm.permissionMonitor.openAccessibilitySettings() },
                                                onPickPhotoForOcr = { vm.runOcrFromPickedImage(it) },
                                                onAnalyzeWithAi = { vm.analyzeCurrentObservationWithAi() },
                                                reducedMotion = prefs.reducedMotion
                                            )
                                        }
                                        composable(DaiRoutes.TRANSLATION) {
                                            val translationState by vm.translationState.collectAsStateWithLifecycle()
                                            val translationHistory by vm.translationHistory.collectAsStateWithLifecycle()
                                            TranslationScreen(
                                                translationState = translationState,
                                                sourceLang = prefs.translationSourceLang,
                                                targetLang = prefs.translationTargetLang,
                                                history = translationHistory,
                                                onInputChange = { vm.updateTranslationInput(it) },
                                                onLanguagesChange = { s, t -> vm.setTranslationLanguages(s, t) },
                                                onTranslateInput = { vm.translateTextLines(translationState.inputText) },
                                                onTranslateObservedScreen = { vm.translateObservedScreen() },
                                                onClearCache = { vm.clearTranslationCache() },
                                                reducedMotion = prefs.reducedMotion
                                            )
                                        }
                                        composable(DaiRoutes.AUTOMATION) {
                                            val permissions by vm.permissions.collectAsStateWithLifecycle()
                                            val overlayRunning by vm.overlayRunning.collectAsStateWithLifecycle()
                                            AutomationScreen(
                                                permissions = permissions,
                                                preferences = prefs,
                                                overlayRunning = overlayRunning,
                                                onToggleOverlay = { vm.toggleFloatingOverlay() },
                                                onOpenOverlaySettings = { vm.permissionMonitor.openOverlaySettings() },
                                                onOpenAccessibilitySettings = { vm.permissionMonitor.openAccessibilitySettings() },
                                                onOverlayLogoAlphaChange = { vm.setOverlayLogoAlpha(it) },
                                                onOverlayLogoVisibleChange = { vm.setOverlayLogoVisible(it) },
                                                onResetOverlayWindowSize = { vm.resetOverlayWindowSize() },
                                                onEmergencyStop = { vm.orchestrator.cancelTask(emergency = true) }
                                            )
                                        }
                                        composable(DaiRoutes.WORKFLOWS) {
                                            val workflows by vm.workflows.collectAsStateWithLifecycle()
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
                                            val memoryEntries by vm.memoryEntries.collectAsStateWithLifecycle()
                                            val memorySearch by vm.memorySearchQuery.collectAsStateWithLifecycle()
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
                                            val history by vm.history.collectAsStateWithLifecycle()
                                            val events by vm.executionEvents.collectAsStateWithLifecycle()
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
                                            val agentState by vm.orchestrator.state.collectAsStateWithLifecycle()
                                            val updateState by vm.updateState.collectAsStateWithLifecycle()
                                            val permissions by vm.permissions.collectAsStateWithLifecycle()
                                            SettingsScreen(
                                                preferences = prefs,
                                                runtimeEngineLabel = agentState.runtimeEngineLabel,
                                                updateState = updateState,
                                                notificationGranted = permissions.notificationGranted,
                                                onRefreshPermissions = { vm.refreshPermissions() },
                                                onThemeChange = { vm.setThemeMode(it) },
                                                onSendScreenshotsChange = { vm.setSendScreenshotsToVision(it) },
                                                onConfirmHighImpactChange = { vm.setConfirmHighImpact(it) },
                                                onReducedMotionChange = { vm.setReducedMotion(it) },
                                                onRetentionDaysChange = { vm.setRetentionDays(it) },
                                                onGithubRepoChange = { vm.setGithubRepoSlug(it) },
                                                onAutoCheckUpdatesChange = { vm.setAutoCheckUpdates(it) },
                                                onCheckForUpdates = { vm.checkForAppUpdates(silent = false) },
                                                onDownloadAndInstallUpdate = { vm.downloadAndInstallUpdate() },
                                                onInstallDownloadedApk = { vm.installDownloadedApk() },
                                                onWipeVault = { vm.wipeEncryptedVault() }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visibleState = dockVisibilityState,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        enter = if (prefs.reducedMotion) {
                            fadeIn(snap())
                        } else {
                            slideInVertically(
                                animationSpec = DaiMotion.intOffsetSpec(
                                    dampingRatio = DaiMotion.PANEL_ENTER_DAMPING,
                                    stiffness = DaiMotion.PANEL_ENTER_STIFFNESS
                                ),
                                initialOffsetY = { fullHeight -> fullHeight + 56 }
                            ) + fadeIn(
                                DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.STATE_STIFFNESS)
                            ) + scaleIn(
                                initialScale = 0.88f,
                                animationSpec = DaiMotion.floatSpec(
                                    dampingRatio = DaiMotion.DOCK_DAMPING,
                                    stiffness = DaiMotion.DOCK_STIFFNESS
                                )
                            )
                        },
                        exit = if (prefs.reducedMotion) {
                            fadeOut(snap())
                        } else {
                            slideOutVertically(
                                animationSpec = DaiMotion.intOffsetSpec(
                                    dampingRatio = DaiMotion.PANEL_EXIT_DAMPING,
                                    stiffness = DaiMotion.PANEL_EXIT_STIFFNESS
                                ),
                                targetOffsetY = { fullHeight -> fullHeight + 56 }
                            ) + fadeOut(
                                DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.PANEL_EXIT_STIFFNESS)
                            ) + scaleOut(
                                targetScale = 0.90f,
                                animationSpec = DaiMotion.floatSpec(
                                    dampingRatio = DaiMotion.PANEL_EXIT_DAMPING,
                                    stiffness = DaiMotion.PANEL_EXIT_STIFFNESS
                                )
                            )
                        }
                    ) {
                        DaiFloatingPillDock(
                            tabs = primaryTabs,
                            currentRoute = currentRoute,
                            onSelect = navigateTo,
                            reducedMotion = prefs.reducedMotion
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AllDestinationsSheet(
    currentRoute: String,
    reducedMotion: Boolean = false,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val destinations = remember {
        listOf(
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
    }

    DAIBottomSheet(title = "All D.A.I Modules (12)", onDismiss = onDismiss) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columns = when {
                maxWidth < 340.dp -> 1
                maxWidth < 580.dp -> 2
                else -> 3
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                destinations.chunked(columns).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (route, label, icon) ->
                            val isSelected = currentRoute == route
                            val interactionSource = remember { MutableInteractionSource() }
                            val tileBg by animateColorAsState(
                                targetValue = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                animationSpec = DaiMotion.colorSpec(reducedMotion),
                                label = "sheet_tile_bg"
                            )
                            val tileBorder by animateColorAsState(
                                targetValue = if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                                },
                                animationSpec = DaiMotion.colorSpec(reducedMotion),
                                label = "sheet_tile_border"
                            )
                            Surface(
                                onClick = { onSelect(route) },
                                interactionSource = interactionSource,
                                shape = RoundedCornerShape(22.dp),
                                color = tileBg,
                                tonalElevation = 2.dp,
                                border = BorderStroke(1.dp, tileBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 56.dp)
                                    .minimumInteractiveComponentSize()
                                    .daiPressScale(interactionSource, enabled = true, reducedMotion = reducedMotion)
                                    .testTag("sheet_nav_$route")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
