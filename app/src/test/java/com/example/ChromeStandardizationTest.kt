package com.example

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.ui.components.HomelyDetailTopBar
import com.example.ui.components.HomelyModuleTopBar
import com.example.ui.components.StandardEmptyStateCard
import com.example.ui.components.StandardFilterChip
import com.example.ui.theme.HomelyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class ChromeStandardizationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun moduleTopBar_rendersEyebrowHubPillAndAccessibleActionTargets() {
    var hubClicked = false
    var searchClicked = false
    var alertsClicked = false
    var syncClicked = false

    composeTestRule.setContent {
      HomelyTheme {
        HomelyModuleTopBar(
          title = "Orders",
          hubName = "Kannur Hub",
          onHubClick = { hubClicked = true },
          hubTestTag = "test_hub_pill",
          subtitle = "Dispatch Overview",
          onSearchClick = { searchClicked = true },
          searchTestTag = "test_search_button",
          notificationCount = 3,
          onNotificationsClick = { alertsClicked = true },
          notificationsTestTag = "test_alerts_button",
          onSyncClick = { syncClicked = true },
          syncTestTag = "test_sync_button",
          pendingSyncCount = 2,
        )
      }
    }

    composeTestRule.onNodeWithText("Orders").assertIsDisplayed()
    composeTestRule.onNodeWithText("Kannur Hub").assertIsDisplayed()
    composeTestRule.onNodeWithText("Dispatch Overview").assertIsDisplayed()
    composeTestRule.onNodeWithText("HOMELY BY HOMIE").assertDoesNotExist()
    composeTestRule.onNodeWithTag("test_hub_pill").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("test_search_button")
      .assertWidthIsAtLeast(48.dp)
      .assertHeightIsAtLeast(48.dp)
      .performClick()
    composeTestRule.onNodeWithTag("test_alerts_button")
      .assertWidthIsAtLeast(48.dp)
      .assertHeightIsAtLeast(48.dp)
      .performClick()
    composeTestRule.onNodeWithTag("test_sync_button")
      .assertWidthIsAtLeast(48.dp)
      .assertHeightIsAtLeast(48.dp)
      .performClick()

    assertTrue(hubClicked)
    assertTrue(searchClicked)
    assertTrue(alertsClicked)
    assertTrue(syncClicked)
  }

  @Test
  fun detailTopBar_filterChip_and_emptyStateCard_triggerCallbacksCorrectly() {
    var backClicked = false
    var chipClicked = false
    var emptyActionClicked = false

    composeTestRule.setContent {
      HomelyTheme {
        androidx.compose.foundation.layout.Column {
          HomelyDetailTopBar(
            title = "Register Shop",
            subtitle = "Shop Directory",
            leadingIcon = Icons.Rounded.Storefront,
            backTestTag = "test_detail_back",
            onBack = { backClicked = true },
          )
          StandardFilterChip(
            label = "All Shops (12)",
            selected = true,
            onClick = { chipClicked = true },
            modifier = Modifier.testTag("test_filter_chip"),
          )
          StandardEmptyStateCard(
            icon = Icons.Rounded.Inventory2,
            title = "No items matched",
            subtitle = "Try resetting filters to see all records.",
            actionLabel = "Reset",
            actionTestTag = "test_empty_action",
            onActionClick = { emptyActionClicked = true },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("test_detail_back")
      .assertIsDisplayed()
      .assertWidthIsAtLeast(40.dp)
      .assertHeightIsAtLeast(40.dp)
      .performClick()
    composeTestRule.onNodeWithTag("test_filter_chip").performClick()
    composeTestRule.onNodeWithTag("test_empty_action").performClick()
    composeTestRule.waitForIdle()

    assertTrue(backClicked)
    assertTrue(chipClicked)
    assertTrue(emptyActionClicked)
  }
}
