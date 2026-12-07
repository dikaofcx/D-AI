package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xhdpi")
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun readAppNameAndVerifyOnboardingToHomeNavigation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("D.A.I", context.getString(R.string.app_name))

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("onboarding_continue_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("onboarding_continue_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("home_command_input").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("nav_tab_providers").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("home_command_input").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_providers").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("add_provider_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("add_provider_button").assertIsDisplayed()
    }
}
