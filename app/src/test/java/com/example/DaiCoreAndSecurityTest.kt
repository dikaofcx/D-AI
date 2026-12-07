package com.example

import com.example.agent.AgentDecisionParser
import com.example.bridge.ActionRisk
import com.example.bridge.BridgeErrorCode
import com.example.bridge.PermissionSnapshot
import com.example.bridge.PlanStep
import com.example.bridge.ProtocolAgentCoreBridge
import com.example.bridge.ToolKind
import com.example.browser.InternalWebViewBrowserAdapter
import com.example.data.local.ModelEntity
import com.example.data.local.ProviderEntity
import com.example.data.local.ProviderType
import com.example.data.local.TaskCategory
import com.example.providers.MultiProviderClient
import com.example.providers.ProviderRouter
import com.example.security.SecretRedactor
import com.example.ui.theme.DaiMotion
import com.example.ui.theme.IosSpringInterpolator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DaiCoreAndSecurityTest {

    private val bridge = ProtocolAgentCoreBridge()

    @Test
    fun highImpactActionRequiresConfirmationGate() {
        val steps = bridge.buildInitialPlan("Send payment of 50000 to merchant")
        val targetStep = steps.last()
        assertEquals(ActionRisk.HIGH_IMPACT, targetStep.risk)

        val blocked = bridge.validateStep(
            targetStep,
            PermissionSnapshot(
                overlayGranted = true,
                accessibilityEnabled = true,
                captureConsented = true,
                browserReady = true,
                userConfirmedHighImpact = false
            )
        )
        assertFalse(blocked.allowed)
        assertEquals(BridgeErrorCode.HIGH_IMPACT_CONFIRMATION_REQUIRED, blocked.errorCode)

        val allowed = bridge.validateStep(
            targetStep,
            PermissionSnapshot(
                overlayGranted = true,
                accessibilityEnabled = true,
                captureConsented = true,
                browserReady = true,
                userConfirmedHighImpact = true
            )
        )
        assertTrue(allowed.allowed)
    }

    @Test
    fun accessibilityStepBlockedWhenPermissionMissing() {
        val step = PlanStep(
            stepId = "s1",
            title = "Tap Submit",
            tool = ToolKind.ACCESSIBILITY_TAP,
            target = "Submit",
            expectedOutcome = "Clicked"
        )
        val result = bridge.validateStep(
            step,
            PermissionSnapshot(
                overlayGranted = true,
                accessibilityEnabled = false,
                captureConsented = false,
                browserReady = true,
                userConfirmedHighImpact = false
            )
        )
        assertFalse(result.allowed)
        assertEquals(BridgeErrorCode.PERMISSION_MISSING, result.errorCode)
    }

    @Test
    fun browserAndTranslationPlansGenerateExpectedTools() {
        val browserPlan = bridge.buildInitialPlan("Open https://example.com and summarize")
        assertTrue(browserPlan.any { it.tool == ToolKind.BROWSER_OPEN })
        assertTrue(browserPlan.any { it.tool == ToolKind.BROWSER_EXTRACT })

        val translatePlan = bridge.buildInitialPlan("Translate screen text to Indonesian")
        assertTrue(translatePlan.any { it.tool == ToolKind.TRANSLATE_SCREEN })
    }

    @Test
    fun secretRedactorScrubsAndMasksApiKeys() {
        val raw = "Failed calling endpoint with Authorization: Bearer sk-1234567890abcdef and AIzaSyD1234567890abcdef"
        val redacted = SecretRedactor.redact(raw)
        assertFalse(redacted.contains("sk-1234567890"))
        assertFalse(redacted.contains("AIzaSyD1234567890"))
        assertTrue(redacted.contains("[REDACTED_SECRET]"))
        assertEquals("••••••••cdef", SecretRedactor.maskKeyHint("sk-123456abcdef"))
    }

    @Test
    fun providerRouterRespectsVisionCapabilityAndUrlValidation() {
        val client = MultiProviderClient()
        assertTrue(client.isValidEndpointUrl("https://api.openai.com"))
        assertFalse(client.isValidEndpointUrl("javascript:alert(1)"))

        val browserAdapter = InternalWebViewBrowserAdapter()
        assertTrue(browserAdapter.isSafeWebUrl("https://en.wikipedia.org"))
        assertFalse(browserAdapter.isSafeWebUrl("file:///etc/passwd"))

        val router = ProviderRouter()
        val p1 = ProviderEntity(
            id = "p1",
            displayName = "Gemini",
            providerType = ProviderType.GEMINI.name,
            baseUrl = "https://generativelanguage.googleapis.com",
            endpointPath = "/v1beta/models/{model}:generateContent",
            secretRef = "ref1",
            maskedKeyHint = "••••1234",
            enabled = true
        )
        val textOnly = ModelEntity("m1", "p1", "text-only", "Text", supportsVision = false, defaultTaskCategory = TaskCategory.VISION_ANALYSIS.name)
        val vision = ModelEntity("m2", "p1", "vision-pro", "Vision", supportsVision = true, defaultTaskCategory = TaskCategory.VISION_ANALYSIS.name)

        val selected = router.selectRoute(
            category = TaskCategory.VISION_ANALYSIS,
            providers = listOf(p1),
            models = listOf(textOnly, vision),
            hasApiKey = { true },
            requireVision = true
        )
        assertNotNull(selected)
        assertEquals("m2", selected?.second?.id)
    }

    @Test
    fun inputBackAndMemoryPlansGenerateExpectedTools() {
        val inputPlan = bridge.buildInitialPlan("type hello world into search box")
        val inputStep = inputPlan.last()
        assertEquals(ToolKind.ACCESSIBILITY_INPUT, inputStep.tool)
        assertEquals("search box", inputStep.target)
        assertTrue(inputStep.parametersJson.contains("hello world"))

        val backPlan = bridge.buildInitialPlan("go back")
        assertTrue(backPlan.any { it.tool == ToolKind.ACCESSIBILITY_BACK })

        val memoryPlan = bridge.buildInitialPlan("remember prefer dark obsidian mode")
        val memStep = memoryPlan.last()
        assertEquals(ToolKind.SAVE_MEMORY, memStep.tool)
        assertEquals("prefer dark obsidian mode", memStep.target)
    }

    @Test
    fun agentDecisionParserSupportsToolParametersAndReplanLoop() {
        val rawPlan = """
            ```json
            [
              {"title": "Open Docs", "tool": "BROWSER_OPEN", "target": "https://developer.android.com", "expectedOutcome": "Page loaded", "risk": "LOW"},
              {"title": "Fill Search", "tool": "BROWSER_FILL", "target": "input[name='q']", "parameters": {"value": "WorkManager"}, "expectedOutcome": "Query filled", "risk": "HIGH_IMPACT"}
            ]
            ```
        """.trimIndent()
        val parsed = AgentDecisionParser.parsePlanStepsJson(rawPlan)
        assertEquals(2, parsed.size)
        assertEquals(ToolKind.BROWSER_OPEN, parsed[0].tool)
        assertEquals(ToolKind.BROWSER_FILL, parsed[1].tool)
        assertEquals(ActionRisk.HIGH_IMPACT, parsed[1].risk)
        assertEquals("WorkManager", AgentDecisionParser.extractParam(parsed[1].parametersJson, "value"))

        val continueJson = """
            {"done": false, "steps": [{"title": "Click Search", "tool": "BROWSER_CLICK", "target": "Search", "risk": "LOW"}]}
        """.trimIndent()
        val contDecision = AgentDecisionParser.parseReplanDecision(continueJson)
        assertNotNull(contDecision)
        assertFalse(contDecision!!.done)
        assertEquals(1, contDecision.nextSteps.size)
        assertEquals(ToolKind.BROWSER_CLICK, contDecision.nextSteps[0].tool)

        val doneJson = """{"done": true, "finalAnswer": "Verified WorkManager docs summary."}"""
        val doneDecision = AgentDecisionParser.parseReplanDecision(doneJson)
        assertNotNull(doneDecision)
        assertTrue(doneDecision!!.done)
        assertEquals("Verified WorkManager docs summary.", doneDecision.finalAnswer)
    }

    @Test
    fun screenControlHomeScrollTapAndOpenAppPlans() {
        val homePlan = bridge.buildInitialPlan("go home")
        assertTrue(homePlan.any { it.tool == ToolKind.ACCESSIBILITY_HOME })

        val scrollLeftPlan = bridge.buildInitialPlan("scroll left")
        val scrollStep = scrollLeftPlan.last()
        assertEquals(ToolKind.ACCESSIBILITY_SCROLL, scrollStep.tool)
        assertEquals("left", scrollStep.target)

        val coordTapPlan = bridge.buildInitialPlan("tap 540,1200")
        val tapStep = coordTapPlan.first { it.tool == ToolKind.ACCESSIBILITY_TAP }
        assertEquals("540,1200", tapStep.target)

        val openAppPlan = bridge.buildInitialPlan("open app Settings")
        val appStep = openAppPlan.first { it.tool == ToolKind.OPEN_APP }
        assertEquals("Settings", appStep.target)
    }

    @Test
    fun fullAndroidControlToolsPlanningAndValidation() {
        val longPress = bridge.buildInitialPlan("long press Message")
        assertTrue(longPress.any { it.tool == ToolKind.ACCESSIBILITY_LONG_PRESS && it.target == "Message" })

        val swipe = bridge.buildInitialPlan("swipe 500,1400 -> 500,400")
        assertTrue(swipe.any { it.tool == ToolKind.ACCESSIBILITY_SWIPE })

        val recents = bridge.buildInitialPlan("open recent apps")
        assertTrue(recents.any { it.tool == ToolKind.ACCESSIBILITY_RECENTS })

        val notifs = bridge.buildInitialPlan("open quick settings")
        assertTrue(notifs.any { it.tool == ToolKind.OPEN_NOTIFICATIONS && it.target == "quick_settings" })

        val clipRead = bridge.buildInitialPlan("read clipboard")
        assertTrue(clipRead.any { it.tool == ToolKind.CLIPBOARD_ACTION && it.target == "read" })

        val clipCopy = bridge.buildInitialPlan("copy Hello D.A.I")
        assertTrue(clipCopy.any { it.tool == ToolKind.CLIPBOARD_ACTION && it.target == "copy" && it.parametersJson.contains("Hello D.A.I") })

        val vol = bridge.buildInitialPlan("volume down")
        assertTrue(vol.any { it.tool == ToolKind.DEVICE_VOLUME_MEDIA && it.target == "volume_down" })

        val settings = bridge.buildInitialPlan("open wifi settings")
        assertTrue(settings.any { it.tool == ToolKind.OPEN_SYSTEM_SETTINGS && it.target == "wifi" })

        val recall = bridge.buildInitialPlan("recall workspace notes")
        assertTrue(recall.any { it.tool == ToolKind.SEARCH_MEMORY && it.target == "workspace notes" })

        val blockedNotif = bridge.validateStep(
            notifs.last(),
            PermissionSnapshot(
                overlayGranted = true,
                accessibilityEnabled = false,
                captureConsented = false,
                browserReady = true,
                userConfirmedHighImpact = false
            )
        )
        assertFalse(blockedNotif.allowed)
        assertEquals(BridgeErrorCode.PERMISSION_MISSING, blockedNotif.errorCode)
    }

    @Test
    fun compoundMultiStepPlanningChainsSequentialToolsCleanly() {
        val plan = bridge.buildInitialPlan("open app Chrome then wait 800 then scroll down then copy hello")
        assertTrue(plan.size >= 5)
        assertEquals(ToolKind.OBSERVE_SCREEN, plan[0].tool)
        assertTrue(plan.any { it.tool == ToolKind.OPEN_APP && it.target == "Chrome" })
        assertTrue(plan.any { it.tool == ToolKind.WAIT_DELAY && it.target == "800" })
        assertTrue(plan.any { it.tool == ToolKind.ACCESSIBILITY_SCROLL && it.target == "down" })
        assertTrue(plan.any { it.tool == ToolKind.CLIPBOARD_ACTION && it.target == "copy" && it.parametersJson.contains("hello") })
        plan.forEachIndexed { idx, step ->
            assertEquals("step_${idx + 1}", step.stepId)
        }
    }

    @Test
    fun newHumanTouchAndDeviceControlToolsPlanAndValidate() {
        val doubleTap = bridge.buildInitialPlan("double tap Likes")
        assertTrue(doubleTap.any { it.tool == ToolKind.ACCESSIBILITY_DOUBLE_TAP && it.target == "Likes" })

        val drag = bridge.buildInitialPlan("drag Card -> Trash")
        assertTrue(drag.any { it.tool == ToolKind.ACCESSIBILITY_DRAG && it.target == "Card -> Trash" })

        val enter = bridge.buildInitialPlan("press enter")
        assertTrue(enter.any { it.tool == ToolKind.ACCESSIBILITY_PRESS_ENTER })

        val clear = bridge.buildInitialPlan("clear input Search")
        assertTrue(clear.any { it.tool == ToolKind.ACCESSIBILITY_CLEAR_TEXT && it.target == "Search" })

        val share = bridge.buildInitialPlan("share Check out D.A.I")
        val shareStep = share.first { it.tool == ToolKind.SYSTEM_SHARE }
        assertTrue(shareStep.parametersJson.contains("Check out D.A.I"))

        val dial = bridge.buildInitialPlan("dial 123456")
        assertTrue(dial.any { it.tool == ToolKind.OPEN_DIALER && it.target == "123456" })

        val missingPerm = PermissionSnapshot(
            overlayGranted = true,
            accessibilityEnabled = false,
            captureConsented = false,
            browserReady = true,
            userConfirmedHighImpact = false
        )
        val grantedPerm = missingPerm.copy(accessibilityEnabled = true)

        listOf(doubleTap, drag, enter, clear).forEach { steps ->
            val toolStep = steps.first {
                it.tool in setOf(
                    ToolKind.ACCESSIBILITY_DOUBLE_TAP,
                    ToolKind.ACCESSIBILITY_DRAG,
                    ToolKind.ACCESSIBILITY_PRESS_ENTER,
                    ToolKind.ACCESSIBILITY_CLEAR_TEXT
                )
            }
            assertFalse(bridge.validateStep(toolStep, missingPerm).allowed)
            assertEquals(BridgeErrorCode.PERMISSION_MISSING, bridge.validateStep(toolStep, missingPerm).errorCode)
            assertTrue(bridge.validateStep(toolStep, grantedPerm).allowed)
        }

        // System share and dialer should work even without Accessibility enabled
        assertTrue(bridge.validateStep(shareStep, missingPerm).allowed)
        assertTrue(bridge.validateStep(dial.first { it.tool == ToolKind.OPEN_DIALER }, missingPerm).allowed)
    }

    @Test
    fun agentDecisionParserParsesAllNewAgenticToolKinds() {
        val rawJson = """
            [
              {"title": "Double Tap", "tool": "ACCESSIBILITY_DOUBLE_TAP", "target": "540,960"},
              {"title": "Drag Slider", "tool": "ACCESSIBILITY_DRAG", "target": "100,500->800,500"},
              {"title": "Clear Search", "tool": "ACCESSIBILITY_CLEAR_TEXT", "target": "Search"},
              {"title": "Submit Search", "tool": "ACCESSIBILITY_PRESS_ENTER", "target": "active_field"},
              {"title": "Share Note", "tool": "SYSTEM_SHARE", "target": "Report ready", "parameters": {"text": "Report ready"}},
              {"title": "Open Dialer", "tool": "OPEN_DIALER", "target": "081234567"}
            ]
        """.trimIndent()
        val parsed = AgentDecisionParser.parsePlanStepsJson(rawJson)
        assertEquals(6, parsed.size)
        assertEquals(ToolKind.ACCESSIBILITY_DOUBLE_TAP, parsed[0].tool)
        assertEquals(ToolKind.ACCESSIBILITY_DRAG, parsed[1].tool)
        assertEquals(ToolKind.ACCESSIBILITY_CLEAR_TEXT, parsed[2].tool)
        assertEquals(ToolKind.ACCESSIBILITY_PRESS_ENTER, parsed[3].tool)
        assertEquals(ToolKind.SYSTEM_SHARE, parsed[4].tool)
        assertEquals("Report ready", AgentDecisionParser.extractParam(parsed[4].parametersJson, "text"))
        assertEquals(ToolKind.OPEN_DIALER, parsed[5].tool)
    }

    @Test
    fun iosSpringInterpolatorAndMotionConstantsBehaveSmoothly() {
        assertTrue(DaiMotion.DOCK_DAMPING in 0.6f..0.95f)
        assertTrue(DaiMotion.PANEL_ENTER_DAMPING in 0.65f..0.95f)
        assertTrue(DaiMotion.PRESS_DAMPING < DaiMotion.PANEL_EXIT_DAMPING)
        assertTrue(DaiMotion.DOCK_STIFFNESS in 250f..600f)

        val pressSpring = IosSpringInterpolator(
            dampingRatio = DaiMotion.PRESS_DAMPING,
            stiffness = DaiMotion.PRESS_STIFFNESS,
            durationSeconds = 0.29f
        )
        assertEquals(0f, pressSpring.getInterpolation(0f), 0.0001f)
        assertEquals(1f, pressSpring.getInterpolation(1f), 0.0001f)

        val samples = (1..20).map { i -> pressSpring.getInterpolation(i / 20f) }
        assertTrue(samples.first() > 0f)
        assertTrue(samples.any { it > 1f }) // Subtle under-damped iOS rebound

        val criticalSpring = IosSpringInterpolator(
            dampingRatio = 1.0f,
            stiffness = DaiMotion.PANEL_EXIT_STIFFNESS,
            durationSeconds = 0.30f
        )
        assertEquals(0f, criticalSpring.getInterpolation(0f), 0.0001f)
        assertEquals(1f, criticalSpring.getInterpolation(1f), 0.0001f)
        val criticalSamples = (1..19).map { i -> criticalSpring.getInterpolation(i / 20f) }
        assertTrue(criticalSamples.all { it in 0f..1.0001f })
    }

    @Test
    fun discoveryFindAndTapAndSmartCompoundChainingWorkCorrectly() {
        val settingsPlan = bridge.buildInitialPlan("open Settings")
        assertTrue(settingsPlan.any { it.tool == ToolKind.OPEN_SYSTEM_SETTINGS && it.target == "main" })

        val compound = bridge.buildInitialPlan("open Chrome and find and tap Downloads and copy summary")
        assertTrue(compound.any { it.tool == ToolKind.OPEN_APP && it.target == "Chrome" })
        assertTrue(compound.any { it.tool == ToolKind.FIND_AND_TAP && it.target == "Downloads" })
        assertTrue(compound.any { it.tool == ToolKind.CLIPBOARD_ACTION && it.parametersJson.contains("@last_output") })

        val inAppSearch = bridge.buildInitialPlan("search Kotlin in YouTube")
        assertTrue(inAppSearch.any { it.tool == ToolKind.OPEN_APP && it.target == "YouTube" })
        assertTrue(inAppSearch.any { it.tool == ToolKind.FIND_AND_TAP && it.target == "Search" })
        assertTrue(inAppSearch.any { it.tool == ToolKind.ACCESSIBILITY_INPUT && it.parametersJson.contains("Kotlin") })
        assertTrue(inAppSearch.any { it.tool == ToolKind.ACCESSIBILITY_PRESS_ENTER })

        val listApps = bridge.buildInitialPlan("list installed apps")
        val listStep = listApps.first { it.tool == ToolKind.LIST_INSTALLED_APPS }

        val shareSummary = bridge.buildInitialPlan("share summary")
        assertTrue(shareSummary.any { it.tool == ToolKind.SYSTEM_SHARE && it.parametersJson.contains("@last_output") })

        val missingA11y = PermissionSnapshot(
            overlayGranted = true,
            accessibilityEnabled = false,
            captureConsented = false,
            browserReady = true,
            userConfirmedHighImpact = false
        )
        assertFalse(bridge.validateStep(compound.first { it.tool == ToolKind.FIND_AND_TAP }, missingA11y).allowed)
        assertTrue(bridge.validateStep(listStep, missingA11y).allowed)

        assertTrue(bridge.isActionGoal("open Chrome and search Android"))
        assertFalse(bridge.isActionGoal("what is on my screen right now?"))

        val parsed = AgentDecisionParser.parsePlanStepsJson(
            """[{"title":"Check Apps","tool":"LIST_INSTALLED_APPS","target":"music"},{"title":"Find","tool":"FIND_AND_TAP","target":"Battery usage"}]"""
        )
        assertEquals(ToolKind.LIST_INSTALLED_APPS, parsed[0].tool)
        assertEquals("music", parsed[0].target)
        assertEquals(ToolKind.FIND_AND_TAP, parsed[1].tool)
        assertEquals("Battery usage", parsed[1].target)
    }

    @Test
    fun screenObservationFingerprintAndDiffDetectUiChanges() {
        val itemA = com.example.bridge.VisibleTextItem(text = "Settings")
        val itemB = com.example.bridge.VisibleTextItem(text = "Battery")
        val obs1 = com.example.bridge.ScreenObservation(
            observationId = "o1",
            packageName = "com.android.settings",
            windowTitle = "Settings",
            visibleItems = listOf(itemA)
        )
        val obs1Same = obs1.copy(observationId = "o2")
        val obs2 = com.example.bridge.ScreenObservation(
            observationId = "o3",
            packageName = "com.android.settings",
            windowTitle = "Settings",
            visibleItems = listOf(itemA, itemB)
        )
        assertEquals(obs1.uiFingerprint(), obs1Same.uiFingerprint())
        assertTrue(obs1Same.diffSummaryFrom(obs1).contains("Screen changed: false"))
        assertTrue(obs2.diffSummaryFrom(obs1).contains("Screen changed: true"))
        assertTrue(obs2.diffSummaryFrom(obs1).contains("Battery"))
    }

    @Test
    fun newAndroidSystemAppAndBrowserControlToolsPlanParseAndValidate() {
        val telemetry = bridge.buildInitialPlan("check device status")
        assertTrue(telemetry.any { it.tool == ToolKind.GET_DEVICE_STATUS })

        val appInfo = bridge.buildInitialPlan("open app info for WhatsApp")
        assertTrue(appInfo.any { it.tool == ToolKind.OPEN_APP_INFO && it.target == "WhatsApp" })

        val timer = bridge.buildInitialPlan("set timer 5 minutes")
        assertTrue(timer.any { it.tool == ToolKind.SET_TIMER_ALARM && it.target == "timer:5 minutes" })

        val alarm = bridge.buildInitialPlan("set alarm 06:30")
        assertTrue(alarm.any { it.tool == ToolKind.SET_TIMER_ALARM && it.target == "alarm:06:30" })

        val calendar = bridge.buildInitialPlan("schedule meeting Design Review")
        assertTrue(calendar.any { it.tool == ToolKind.CREATE_CALENDAR_EVENT && it.target == "Design Review" })

        val media = bridge.buildInitialPlan("play song Bohemian Rhapsody")
        assertTrue(media.any { it.tool == ToolKind.MEDIA_PLAY_SEARCH && it.target == "Bohemian Rhapsody" })

        val nav = bridge.buildInitialPlan("navigate to Monas Jakarta")
        assertTrue(nav.any { it.tool == ToolKind.OPEN_DEEP_LINK && it.target.startsWith("geo:0,0?q=") })

        val email = bridge.buildInitialPlan("email team@example.com")
        assertTrue(email.any { it.tool == ToolKind.OPEN_DEEP_LINK && it.target == "mailto:team@example.com" })

        val sms = bridge.buildInitialPlan("sms 08123456789 Hello there")
        assertTrue(sms.any { it.tool == ToolKind.OPEN_DEEP_LINK && it.target.startsWith("smsto:08123456789?body=") })

        val screenshot = bridge.buildInitialPlan("take screenshot")
        val screenshotStep = screenshot.first { it.tool == ToolKind.SYSTEM_GLOBAL_ACTION }
        assertEquals("screenshot", screenshotStep.target)
        assertEquals(ActionRisk.LOW, screenshotStep.risk)

        val lockScreen = bridge.buildInitialPlan("lock screen")
        val lockStep = lockScreen.first { it.tool == ToolKind.SYSTEM_GLOBAL_ACTION }
        assertEquals("lock_screen", lockStep.target)
        assertEquals(ActionRisk.HIGH_IMPACT, lockStep.risk)

        val browserCtrl = bridge.buildInitialPlan("extract links")
        assertTrue(browserCtrl.any { it.tool == ToolKind.BROWSER_NAVIGATE_CONTROL && it.target == "extract_links" })

        val missingA11y = PermissionSnapshot(
            overlayGranted = true,
            accessibilityEnabled = false,
            captureConsented = false,
            browserReady = true,
            userConfirmedHighImpact = false
        )
        assertFalse(bridge.validateStep(screenshotStep, missingA11y).allowed)
        assertEquals(BridgeErrorCode.PERMISSION_MISSING, bridge.validateStep(screenshotStep, missingA11y).errorCode)

        val grantedA11yNoConfirm = missingA11y.copy(accessibilityEnabled = true, userConfirmedHighImpact = false)
        assertTrue(bridge.validateStep(screenshotStep, grantedA11yNoConfirm).allowed)
        assertFalse(bridge.validateStep(lockStep, grantedA11yNoConfirm).allowed)
        assertEquals(BridgeErrorCode.HIGH_IMPACT_CONFIRMATION_REQUIRED, bridge.validateStep(lockStep, grantedA11yNoConfirm).errorCode)

        // Zero-permission intents and telemetry run even without Accessibility enabled
        assertTrue(bridge.validateStep(telemetry.first { it.tool == ToolKind.GET_DEVICE_STATUS }, missingA11y).allowed)
        assertTrue(bridge.validateStep(timer.first { it.tool == ToolKind.SET_TIMER_ALARM }, missingA11y).allowed)
        assertTrue(bridge.validateStep(nav.first { it.tool == ToolKind.OPEN_DEEP_LINK }, missingA11y).allowed)

        val parsed = AgentDecisionParser.parsePlanStepsJson(
            """
            [
              {"title":"Telemetry","tool":"GET_DEVICE_STATUS","target":"all"},
              {"title":"Info","tool":"OPEN_APP_INFO","target":"Chrome"},
              {"title":"Timer","tool":"SET_TIMER_ALARM","target":"timer:2 minutes","parameters":{"spec":"2 minutes"}},
              {"title":"Event","tool":"CREATE_CALENDAR_EVENT","target":"Sync","parameters":{"title":"Sync","description":"@last_output"}},
              {"title":"Link","tool":"OPEN_DEEP_LINK","target":"geo:0,0?q=Jakarta"},
              {"title":"Music","tool":"MEDIA_PLAY_SEARCH","target":"Lo-Fi Beats"},
              {"title":"Shot","tool":"SYSTEM_GLOBAL_ACTION","target":"screenshot"},
              {"title":"WebCtrl","tool":"BROWSER_NAVIGATE_CONTROL","target":"reload"}
            ]
            """.trimIndent()
        )
        assertEquals(8, parsed.size)
        assertEquals(ToolKind.GET_DEVICE_STATUS, parsed[0].tool)
        assertEquals(ToolKind.OPEN_APP_INFO, parsed[1].tool)
        assertEquals(ToolKind.SET_TIMER_ALARM, parsed[2].tool)
        assertEquals(ToolKind.CREATE_CALENDAR_EVENT, parsed[3].tool)
        assertEquals("@last_output", AgentDecisionParser.extractParam(parsed[3].parametersJson, "description"))
        assertEquals(ToolKind.OPEN_DEEP_LINK, parsed[4].tool)
        assertEquals(ToolKind.MEDIA_PLAY_SEARCH, parsed[5].tool)
        assertEquals(ToolKind.SYSTEM_GLOBAL_ACTION, parsed[6].tool)
        assertEquals(ToolKind.BROWSER_NAVIGATE_CONTROL, parsed[7].tool)
    }

    @Test
    fun providerModelCatalogCoversEveryProviderAndBrowserLiteModeBlocksHeavyAssets() {
        ProviderType.entries.forEach { type ->
            val presets = com.example.providers.ProviderModelCatalog.presetsFor(type)
            assertTrue("Expected presets for $type", presets.isNotEmpty())
        }

        val browser = InternalWebViewBrowserAdapter()
        assertTrue(browser.state.value.liteMode)
        assertTrue(browser.shouldBlockLightweightRequest("https://cdn.example.com/hero.mp4?v=1"))
        assertTrue(browser.shouldBlockLightweightRequest("https://fonts.example.com/font.woff2"))
        assertTrue(browser.shouldBlockLightweightRequest("https://www.googletagmanager.com/gtag/js"))
        assertFalse(browser.shouldBlockLightweightRequest("https://en.wikipedia.org/wiki/Kotlin"))

        val toggled = browser.toggleLiteMode()
        assertFalse(toggled)
        assertFalse(browser.shouldBlockLightweightRequest("https://cdn.example.com/hero.mp4?v=1"))
        assertTrue(browser.shouldBlockLightweightRequest("https://www.googletagmanager.com/gtag/js"))
    }

    @Test
    fun autonomousAiToolNormalizationAndSpecCoverage() {
        val rawAliasJson = """
            [
              {"title": "Tap Save", "tool": "tap", "label": "Save"},
              {"title": "Scroll Down", "tool": "scroll", "action": "down"},
              {"title": "Check Telemetry", "tool": "device_status"},
              {"title": "Open YouTube", "tool": "launch_app", "app": "YouTube"}
            ]
        """.trimIndent()
        val steps = AgentDecisionParser.parsePlanStepsJson(rawAliasJson)
        assertEquals(4, steps.size)
        assertEquals(ToolKind.ACCESSIBILITY_TAP, steps[0].tool)
        assertEquals("Save", steps[0].target)
        assertEquals(ToolKind.ACCESSIBILITY_SCROLL, steps[1].tool)
        assertEquals("down", steps[1].target)
        assertEquals(ToolKind.GET_DEVICE_STATUS, steps[2].tool)
        assertEquals("all", steps[2].target)
        assertEquals(ToolKind.OPEN_APP, steps[3].tool)
        assertEquals("YouTube", steps[3].target)

        val openBrowserPlan = bridge.buildInitialPlan("open browser")
        assertTrue(openBrowserPlan.any { it.tool == ToolKind.BROWSER_OPEN })
        assertTrue(bridge.isActionGoal("check my battery and wifi"))

        // Verify AUTONOMOUS_TOOLS_SPEC documents every ToolKind for AI-only execution
        val spec = com.example.agent.AgentOrchestrator.AUTONOMOUS_TOOLS_SPEC
        ToolKind.entries.forEach { tool ->
            assertTrue("Missing ${tool.name} in AUTONOMOUS_TOOLS_SPEC", spec.contains(tool.name))
        }
    }

    @Test
    fun githubAppUpdaterParsesReleasesValidatesUrlsAndComparesVersions() {
        assertTrue(com.example.update.GitHubAppUpdater.isValidRepoSlug("dikacodefx/D-AI"))
        assertFalse(com.example.update.GitHubAppUpdater.isValidRepoSlug("https://github.com/dikacodefx/D-AI"))
        assertFalse(com.example.update.GitHubAppUpdater.isValidRepoSlug("onlyowner"))

        assertTrue(com.example.update.GitHubAppUpdater.isAllowedDownloadUrl("https://github.com/dikacodefx/D-AI/releases/download/v1.0.12/DAI-v1.0.12-release.apk"))
        assertTrue(com.example.update.GitHubAppUpdater.isAllowedDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset/123.apk"))
        assertFalse(com.example.update.GitHubAppUpdater.isAllowedDownloadUrl("http://github.com/dikacodefx/D-AI/app.apk"))
        assertFalse(com.example.update.GitHubAppUpdater.isAllowedDownloadUrl("https://evil.example.com/fake.apk"))

        val releaseJson = """
            {
              "tag_name": "v1.0.12",
              "name": "D.A.I Release v1.0.12",
              "body": "Signed release build with auto-updater.",
              "html_url": "https://github.com/dikacodefx/D-AI/releases/tag/v1.0.12",
              "published_at": "2026-12-07T00:00:00Z",
              "assets": [
                {
                  "id": 201,
                  "name": "DAI-unsigned.apk",
                  "browser_download_url": "https://github.com/dikacodefx/D-AI/releases/download/v1.0.12/DAI-unsigned.apk",
                  "size": 10240000
                },
                {
                  "id": 202,
                  "name": "DAI-v1.0.12-release.apk",
                  "browser_download_url": "https://github.com/dikacodefx/D-AI/releases/download/v1.0.12/DAI-v1.0.12-release.apk",
                  "size": 15728640
                }
              ]
            }
        """.trimIndent()
        val parsed = com.example.update.GitHubAppUpdater.parseReleaseJson(releaseJson)
        assertEquals("v1.0.12", parsed.tagName)
        assertEquals(112, parsed.parsedVersionCode)
        assertNotNull(parsed.apkAsset)
        assertEquals(202L, parsed.apkAsset?.id)
        assertEquals("DAI-v1.0.12-release.apk", parsed.apkAsset?.name)

        assertTrue(
            com.example.update.GitHubAppUpdater.isRemoteReleaseNewer(
                release = parsed,
                installedVersionCode = 110,
                installedVersionName = "1.0.10",
                lastInstalledAssetId = 0L
            )
        )
        assertFalse(
            com.example.update.GitHubAppUpdater.isRemoteReleaseNewer(
                release = parsed,
                installedVersionCode = 112,
                installedVersionName = "1.0.12",
                lastInstalledAssetId = 202L
            )
        )
        assertTrue(com.example.update.GitHubAppUpdater.compareVersionStrings("v1.0.12", "1.0.9") > 0)
        assertEquals(0, com.example.update.GitHubAppUpdater.compareVersionStrings("1.0.12", "v1.0.12"))

        val deepLinkUri = com.example.update.GitHubAppUpdater.buildUpdateDeepLinkUri("v1.0.12", autoDownload = true)
        assertEquals("dai://update/install?tag=v1.0.12&autoDownload=true", deepLinkUri)
        val parsedLink = com.example.update.GitHubAppUpdater.parseUpdateDeepLink(deepLinkUri)
        assertNotNull(parsedLink)
        assertEquals("v1.0.12", parsedLink?.tag)
        assertTrue(parsedLink?.autoDownload == true)

        val openOnlyLink = com.example.update.GitHubAppUpdater.parseUpdateDeepLink("dai://update/install")
        assertNotNull(openOnlyLink)
        assertFalse(openOnlyLink?.autoDownload == true)
        assertEquals(null, com.example.update.GitHubAppUpdater.parseUpdateDeepLink("https://evil.example.com/update"))

        val semverParsedCode = com.example.update.GitHubAppUpdater.parseVersionCodeFromNames(
            tagName = "v1.1.0-b125",
            assetName = "DAI-v1.1.0.5-b125-release.apk"
        )
        assertEquals(125, semverParsedCode)
        assertTrue(com.example.update.GitHubAppUpdater.compareVersionStrings("v1.1.0.5", "1.1.0") > 0)
        assertTrue(BuildConfig.VERSION_CODE >= 110)
        assertTrue(BuildConfig.VERSION_NAME.isNotBlank())
        assertTrue(BuildConfig.RELEASE_CHANNEL.isNotBlank())
        assertTrue(BuildConfig.RELEASE_SUMMARY.isNotBlank())
    }
}
