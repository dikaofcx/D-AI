package com.example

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
}
