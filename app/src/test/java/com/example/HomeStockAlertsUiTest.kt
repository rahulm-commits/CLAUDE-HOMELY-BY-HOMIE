package com.example

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.example.data.model.StockItem
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.HomelyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeStockAlertsUiTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun homeStockAlerts_haveNoQuickDeltaButtons_qtyNotTappable_andSaveOnlyOnConfirm() {
    val updates = mutableListOf<Pair<String, Int>>()
    val stock = StockItem(
      id = "stk_test_1",
      productCode = "STK-TEST-01",
      productName = "Test Banana Chips",
      packSize = "250g",
      category = "Chips",
      quantity = 12,
      minThreshold = 20,
      unitPrice = 90.0,
    )

    composeTestRule.setContent {
      HomelyTheme {
        HomeScreen(
          shops = emptyList(),
          orders = emptyList(),
          stocks = listOf(stock),
          meta = null,
          userDisplayName = "Rahul",
          onSignOut = {},
          onUpdateStock = { id, qty, _ -> updates.add(id to qty) },
          onNavigateToShops = {},
          onNavigateToOrders = {},
        )
      }
    }
    composeTestRule.waitForIdle()

    // Scroll vertical LazyColumn so the Store Stock Alerts row is composed on screen
    composeTestRule.onNode(
      hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
    ).performScrollToNode(hasTestTag("home_stock_qty_STK-TEST-01"))
    composeTestRule.waitForIdle()

    // Quick delta buttons must not exist on Home stock alert rows
    composeTestRule.onNodeWithTag("home_quick_minus10_STK-TEST-01").assertDoesNotExist()
    composeTestRule.onNodeWithTag("home_quick_minus1_STK-TEST-01").assertDoesNotExist()
    composeTestRule.onNodeWithTag("home_quick_plus1_STK-TEST-01").assertDoesNotExist()
    composeTestRule.onNodeWithTag("home_quick_plus10_STK-TEST-01").assertDoesNotExist()
    composeTestRule.onNodeWithText("-10").assertDoesNotExist()
    composeTestRule.onNodeWithText("-1").assertDoesNotExist()
    composeTestRule.onNodeWithText("+1").assertDoesNotExist()
    composeTestRule.onNodeWithText("+10").assertDoesNotExist()

    // Quantity text must be visible and non-tappable (no click action; tapping does nothing)
    composeTestRule.onNodeWithTag("home_stock_qty_STK-TEST-01")
      .assertIsDisplayed()
      .assertHasNoClickAction()
      .performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("stock_adjust_input").assertDoesNotExist()
    assertTrue("Tapping quantity must not change stock", updates.isEmpty())

    // Open Update dialog, edit quantity, tap Cancel -> nothing changes
    composeTestRule.onNodeWithTag("update_stock_STK-TEST-01").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("stock_adjust_input").performTextReplacement("50")
    composeTestRule.onNodeWithText("Cancel").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("stock_adjust_input").assertDoesNotExist()
    assertTrue("Cancel must not change stock", updates.isEmpty())

    // Open Update dialog again, edit quantity, tap Save Stock -> updates stock
    composeTestRule.onNodeWithTag("update_stock_STK-TEST-01").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("stock_adjust_input").performTextReplacement("50")
    composeTestRule.onNodeWithTag("save_stock_confirm_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf("stk_test_1" to 50), updates)
  }
}
