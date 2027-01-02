package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.data.local.LocalAppSettings
import com.example.data.model.UserProfile
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.theme.ReelsFlowTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.DashboardStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DashboardInteractionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dashboardButtonsAndAccountCardsRespondToClicks() {
        var youtubeClicked = false
        var instagramClicked = false
        var settingsClicked = false
        var discoverClicked = false
        var historyClicked = false
        var automationToggledTo: Boolean? = null

        composeRule.setContent {
            ReelsFlowTheme(themeMode = ThemeMode.DARK) {
                DashboardScreen(
                    profile = UserProfile(email = "tester@gmail.com", googleConnected = true),
                    stats = DashboardStats(),
                    logs = emptyList(),
                    settings = LocalAppSettings(),
                    onToggleAutomation = { automationToggledTo = it },
                    onTogglePause = {},
                    onConnectInstagram = { instagramClicked = true },
                    onConnectYouTube = { youtubeClicked = true },
                    onOpenDiscover = { discoverClicked = true },
                    onOpenHistory = { historyClicked = true },
                    onOpenSettings = { settingsClicked = true }
                )
            }
        }

        val list = composeRule.onNodeWithTag("dashboard_screen")

        list.performScrollToNode(hasTestTag("status_google_card"))
        composeRule.onNodeWithTag("status_google_card").assertIsDisplayed().performClick()
        assertTrue(settingsClicked)

        list.performScrollToNode(hasTestTag("status_youtube_card"))
        composeRule.onNodeWithTag("status_youtube_card").assertIsDisplayed().performClick()
        assertTrue(youtubeClicked)

        list.performScrollToNode(hasTestTag("status_instagram_card"))
        composeRule.onNodeWithTag("status_instagram_card").assertIsDisplayed().performClick()
        assertTrue(instagramClicked)

        list.performScrollToNode(hasTestTag("start_automation_button"))
        composeRule.onNodeWithTag("start_automation_button").assertIsDisplayed().performClick()
        assertEquals(true, automationToggledTo)

        list.performScrollToNode(hasTestTag("quick_discover_button"))
        composeRule.onNodeWithTag("quick_discover_button").assertIsDisplayed().performClick()
        assertTrue(discoverClicked)

        list.performScrollToNode(hasTestTag("quick_history_button"))
        composeRule.onNodeWithTag("quick_history_button").assertIsDisplayed().performClick()
        assertTrue(historyClicked)
    }

    @Test
    fun authScreenSkipButtonAllowsEnteringAppWithoutGoogleSignIn() {
        var skipped = false
        composeRule.setContent {
            ReelsFlowTheme(themeMode = ThemeMode.DARK) {
                AuthScreen(
                    onAuthSuccess = {},
                    onSkip = { skipped = true },
                    allowAccountPickerFallback = false
                )
            }
        }

        composeRule.onNodeWithTag("skip_signin_button").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(skipped)
    }
}
