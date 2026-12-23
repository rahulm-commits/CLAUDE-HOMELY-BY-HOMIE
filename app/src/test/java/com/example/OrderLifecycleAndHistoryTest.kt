package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.HomelyDatabase
import com.example.data.local.ServerConfigStore
import com.example.data.model.DeliveryRoute
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatus
import com.example.data.model.Shop
import com.example.data.model.SnackCatalog
import com.example.data.model.UndeliveredReasonsCatalog
import com.example.data.remote.LaptopServerClient
import com.example.data.repository.LocalTestRepository
import com.example.data.repository.SyncCoordinatorRepository
import com.example.ui.components.AppDestination
import com.example.ui.components.HomelyBottomBar
import com.example.ui.screens.OrderHistoryScreen
import com.example.ui.screens.TransportScreen
import com.example.ui.screens.buildPackingSnapshot
import com.example.ui.screens.buildTransportRoutePlanState
import com.example.ui.theme.HomelyTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class OrderLifecycleAndHistoryTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

  private val testRoute = DeliveryRoute(
    id = "R1-TEST",
    name = "Route #1: Kozhikode North",
    vehicle = "Tata Ace (KL-11-AA-9001)",
    maxCrates = 40,
    driverName = "Arun Raj",
    driverPhone = "9845011223",
    stagingBay = "Bay #1",
    dispatchWindow = "06:30 AM - 01:30 PM",
    isActive = true,
    stopOrderIds = listOf("s_alpha", "s_beta"),
  )

  private val shopAlpha = Shop(
    id = "s_alpha",
    shopCode = "SHP-101",
    name = "Alpha Bakers",
    ownerName = "Manoj",
    phone = "9845001111",
    address = "Beach Road",
    pinCode = "673001",
    routeId = testRoute.id,
    latitude = 11.2588,
    longitude = 75.7804,
  )

  private val shopBeta = Shop(
    id = "s_beta",
    shopCode = "SHP-102",
    name = "Beta Grocers",
    ownerName = "Salim",
    phone = "9845002222",
    address = "Mavoor Road",
    pinCode = "673004",
    routeId = testRoute.id,
    latitude = 11.2640,
    longitude = 75.7920,
  )

  private var dbToClose: HomelyDatabase? = null

  @After
  fun tearDown() {
    dbToClose?.close()
    dbToClose = null
  }

  @Test
  fun packingToTransportGate_and_settledOrderDisappearsFromPackingAndPrinting() {
    val today = todayIso()
    val confirmedOrder = OrderRecord(
      id = "ord_101",
      orderCode = "ORD-101",
      shopId = shopAlpha.id,
      shopCode = shopAlpha.shopCode,
      shopName = shopAlpha.name,
      routeId = testRoute.id,
      status = OrderStatus.CONFIRMED,
      totalAmount = 600.0,
      itemCount = 4,
      itemsSummary = "BC100 x4",
      orderDate = today,
    )

    // 1. Placed CONFIRMED order appears in Packing & Print/Export snapshot
    val activePackingSnapshot = buildPackingSnapshot(
      selectedRouteId = testRoute.id,
      shops = listOf(shopAlpha, shopBeta),
      orders = listOf(confirmedOrder),
      routes = listOf(testRoute),
      stocks = emptyList(),
      packedOrderOverrides = emptyMap(),
      catalogProducts = SnackCatalog.products,
    )
    assertEquals(1, activePackingSnapshot.shopSlips.size)
    assertEquals(4, activePackingSnapshot.totalOrderedPacks)

    // 2. Until marked Packed, Transport keeps it in awaitingPackingCount and NOT in active stops
    val unpackedTransportState = buildTransportRoutePlanState(
      route = testRoute,
      allShops = listOf(shopAlpha, shopBeta),
      allOrders = listOf(confirmedOrder),
      packedOrderOverrides = emptyMap(),
      activeTripDate = today,
    )
    assertEquals(1, unpackedTransportState.awaitingPackingCount)
    assertEquals(0, unpackedTransportState.upcomingStops.size)

    // 3. Marking order Packed reveals it inside active Transport stops
    val packedTransportState = buildTransportRoutePlanState(
      route = testRoute,
      allShops = listOf(shopAlpha, shopBeta),
      allOrders = listOf(confirmedOrder),
      packedOrderOverrides = mapOf(confirmedOrder.id to true),
      activeTripDate = today,
    )
    assertEquals(0, packedTransportState.awaitingPackingCount)
    assertEquals(1, packedTransportState.upcomingStops.size)

    // 4. Marking Undelivered/REJECTED removes it from Packing & marks vehicle completed in Transport
    val undeliveredOrder = confirmedOrder.copy(
      status = OrderStatus.REJECTED,
      note = "Undelivered: Shop Closed",
    )
    val clearedPackingSnapshot = buildPackingSnapshot(
      selectedRouteId = testRoute.id,
      shops = listOf(shopAlpha, shopBeta),
      orders = listOf(undeliveredOrder),
      routes = listOf(testRoute),
      stocks = emptyList(),
      packedOrderOverrides = mapOf(undeliveredOrder.id to true),
      catalogProducts = SnackCatalog.products,
    )
    assertTrue(clearedPackingSnapshot.shopSlips.isEmpty())
    assertEquals(0, clearedPackingSnapshot.totalOrderedPacks)

    val completedTransportState = buildTransportRoutePlanState(
      route = testRoute,
      allShops = listOf(shopAlpha, shopBeta),
      allOrders = listOf(undeliveredOrder),
      packedOrderOverrides = emptyMap(),
      activeTripDate = today,
    )
    assertTrue(completedTransportState.isVehicleCompleted)
    assertEquals(1, completedTransportState.undeliveredCount)
    assertEquals(0, completedTransportState.pendingCount)
  }

  @Test
  fun syncCoordinator_markUndelivered_restoresStockAndClearsPackedFlags() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val roomDb = Room.inMemoryDatabaseBuilder(context, HomelyDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    dbToClose = roomDb
    val configStore = ServerConfigStore(context)
    configStore.updateServerConfig(
      globalSyncEnabled = false,
      laptopServerEnabled = false,
      laptopServerUrl = "",
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )
    val repo = SyncCoordinatorRepository(
      appContext = context,
      primary = LocalTestRepository(),
      dao = roomDb.homelyDao(),
      configStore = configStore,
      laptopClient = LaptopServerClient(),
      currentUserId = LocalTestRepository.LOCAL_UID,
      isLocalTestMode = true,
      isOnlineProvider = { false },
    )

    val product = SnackCatalog.products.first()
    val initialQty = repo.observeStocks(LocalTestRepository.LOCAL_UID).first()
      .first { it.productCode == product.code }.quantity

    val placeRes = repo.placeOrder(shopAlpha, listOf(product to 6), "Morning dispatch")
    assertTrue(placeRes.isSuccess)
    val placedOrderId = placeRes.getOrThrow()

    val afterPlaceQty = repo.observeStocks(LocalTestRepository.LOCAL_UID).first()
      .first { it.productCode == product.code }.quantity
    assertEquals(initialQty - 6, afterPlaceQty)

    configStore.setOrderPacked(placedOrderId, true)
    assertTrue(configStore.packedOrderOverridesFlow.first()[placedOrderId] == true)

    val reasonNote = UndeliveredReasonsCatalog.formatUndeliveredNote("Shop Closed", "Shuttered at 11 AM")
    val undelRes = repo.updateOrderStatus(placedOrderId, OrderStatus.REJECTED, reasonNote)
    assertTrue(undelRes.isSuccess)

    val afterUndelQty = repo.observeStocks(LocalTestRepository.LOCAL_UID).first()
      .first { it.productCode == product.code }.quantity
    assertEquals(initialQty, afterUndelQty)
    assertFalse(configStore.packedOrderOverridesFlow.first()[placedOrderId] == true)

    val updatedOrder = repo.observeOrders(LocalTestRepository.LOCAL_UID).first()
      .first { it.id == placedOrderId }
    assertEquals(OrderStatus.REJECTED, updatedOrder.status)
    assertEquals(reasonNote, updatedOrder.note)
  }

  @Test
  fun transportScreen_markShopClosedUndelivered_advancesNextStopAndShowsUndeliveredReason() {
    val today = todayIso()
    val ord1 = OrderRecord(
      id = "ord_u1",
      orderCode = "ORD-8801",
      shopId = shopAlpha.id,
      shopCode = shopAlpha.shopCode,
      shopName = shopAlpha.name,
      routeId = testRoute.id,
      status = OrderStatus.CONFIRMED,
      totalAmount = 450.0,
      itemCount = 3,
      itemsSummary = "BC100 x3",
      orderDate = today,
    )
    val ord2 = OrderRecord(
      id = "ord_u2",
      orderCode = "ORD-8802",
      shopId = shopBeta.id,
      shopCode = shopBeta.shopCode,
      shopName = shopBeta.name,
      routeId = testRoute.id,
      status = OrderStatus.CONFIRMED,
      totalAmount = 520.0,
      itemCount = 4,
      itemsSummary = "MM250 x4",
      orderDate = today,
    )

    var capturedOrderId: String? = null
    var capturedReason: String? = null

    composeTestRule.setContent {
      HomelyTheme(darkTheme = false) {
        TransportScreen(
          shops = listOf(shopAlpha, shopBeta),
          orders = listOf(ord1, ord2),
          routes = listOf(testRoute),
          userDisplayName = "Arun Raj",
          onMarkOrderDelivered = { _, _, _ -> },
          onMarkOrderUndelivered = { id, _, reason ->
            capturedOrderId = id
            capturedReason = reason
          },
          packedOrderOverrides = mapOf(ord1.id to true, ord2.id to true),
          onNavigateToRoutes = {},
          onOpenSyncServers = {},
          onShowFeedback = {},
          onSaveRoute = { _, _ -> },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("transport_stop_list")
      .performScrollToNode(hasTestTag("transport_mark_undelivered_1"))
    composeTestRule.onNodeWithTag("transport_mark_undelivered_1").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    // Select "Shop Closed" reason chip and add note
    composeTestRule.onNodeWithTag("undelivered_reason_chip_0").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("undelivered_note_input").performTextInput("Owner away")
    composeTestRule.onNodeWithTag("confirm_mark_undelivered_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(ord1.id, capturedOrderId)
    assertTrue(capturedReason?.contains("Shop Closed") == true)

    // Verify Stop 1 moved into settled/undelivered list and Stop 2 is now active next stop
    composeTestRule.onNodeWithTag("transport_stop_list")
      .performScrollToNode(hasTestTag("transport_delivered_stop_1"))
    composeTestRule.onNodeWithTag("transport_delivered_stop_1").assertIsDisplayed()
    composeTestRule.onNodeWithText("Undelivered").assertIsDisplayed()
  }

  @Test
  fun transportScreen_vehicleCompleted_showsOrderHistoryCtaBanner() {
    val today = todayIso()
    val deliveredOrder = OrderRecord(
      id = "ord_done_1",
      orderCode = "ORD-9901",
      shopId = shopAlpha.id,
      shopCode = shopAlpha.shopCode,
      shopName = shopAlpha.name,
      routeId = testRoute.id,
      status = OrderStatus.DELIVERED,
      totalAmount = 750.0,
      itemCount = 5,
      itemsSummary = "BC100 x5",
      orderDate = today,
      note = "POD: Handed to cashier",
    )

    var openedHistory = false

    composeTestRule.setContent {
      HomelyTheme(darkTheme = false) {
        TransportScreen(
          shops = listOf(shopAlpha),
          orders = listOf(deliveredOrder),
          routes = listOf(testRoute),
          userDisplayName = "Arun Raj",
          onMarkOrderDelivered = { _, _, _ -> },
          onMarkOrderUndelivered = { _, _, _ -> },
          packedOrderOverrides = emptyMap(),
          onNavigateToRoutes = {},
          onNavigateToOrderHistory = { openedHistory = true },
          onOpenSyncServers = {},
          onShowFeedback = {},
          onSaveRoute = { _, _ -> },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("transport_stop_list")
      .performScrollToNode(hasTestTag("transport_open_order_history_btn"))
    composeTestRule.onNodeWithTag("transport_vehicle_completed_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_open_order_history_btn").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    assertTrue(openedHistory)
  }

  @Test
  fun bottomBarMoreMenu_displays10thModuleOrderHistory_and_orderHistoryFiltersWork() {
    var selectedTab = AppDestination.HOME
    var isMoreExpanded = true

    val deliveredOrd = OrderRecord(
      id = "hist_del_1",
      orderCode = "ORD-5001",
      shopId = shopAlpha.id,
      shopCode = shopAlpha.shopCode,
      shopName = shopAlpha.name,
      routeId = testRoute.id,
      status = OrderStatus.DELIVERED,
      totalAmount = 1200.0,
      itemCount = 8,
      itemsSummary = "BC100 x8",
      orderDate = "2026-12-08",
      note = "Delivered cleanly",
    )
    val undeliveredOrd = OrderRecord(
      id = "hist_und_2",
      orderCode = "ORD-5002",
      shopId = shopBeta.id,
      shopCode = shopBeta.shopCode,
      shopName = shopBeta.name,
      routeId = testRoute.id,
      status = OrderStatus.REJECTED,
      totalAmount = 640.0,
      itemCount = 4,
      itemsSummary = "MM250 x4",
      orderDate = "2026-12-09",
      note = "Undelivered: Customer Cancelled / Returned",
    )
    val activeConfirmedOrd = OrderRecord(
      id = "act_ord_3",
      orderCode = "ORD-5003",
      shopId = shopAlpha.id,
      shopCode = shopAlpha.shopCode,
      shopName = shopAlpha.name,
      routeId = testRoute.id,
      status = OrderStatus.CONFIRMED,
      totalAmount = 320.0,
      itemCount = 2,
      itemsSummary = "BC100 x2",
      orderDate = "2026-12-09",
    )

    composeTestRule.setContent {
      HomelyTheme(darkTheme = false) {
        androidx.compose.foundation.layout.Column {
          OrderHistoryScreen(
            orders = listOf(deliveredOrd, undeliveredOrd, activeConfirmedOrd),
            shops = listOf(shopAlpha, shopBeta),
            routes = listOf(testRoute),
            modifier = androidx.compose.ui.Modifier.weight(1f),
          )
          HomelyBottomBar(
            currentDestination = selectedTab,
            isMoreExpanded = isMoreExpanded,
            onToggleMore = { isMoreExpanded = !isMoreExpanded },
            onSelectDestination = { selectedTab = it },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    // All 5 expanded More modules appear in a single horizontal row
    composeTestRule.onNodeWithText("More Modules (5)").assertIsDisplayed()
    val expandedTags = listOf("nav_suppliers", "nav_routes", "nav_payments", "nav_products", "nav_order_history")
    val topYs = expandedTags.map { tag ->
      composeTestRule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot().top.value
    }
    assertTrue("Expected all 5 More menu items in one row, topYs=$topYs", topYs.max() - topYs.min() < 2f)
    composeTestRule.onNodeWithTag("nav_order_history").performClick()
    assertEquals(AppDestination.ORDER_HISTORY, selectedTab)

    // Order History shows both settled orders, omits active CONFIRMED order
    composeTestRule.onNodeWithTag("order_history_list")
      .performScrollToNode(hasTestTag("order_history_card_ORD-5002"))
    composeTestRule.onNodeWithTag("order_history_card_ORD-5002").assertIsDisplayed()
    composeTestRule.onNodeWithTag("order_history_list")
      .performScrollToNode(hasTestTag("order_history_card_ORD-5001"))
    composeTestRule.onNodeWithTag("order_history_card_ORD-5001").assertIsDisplayed()
    assertEquals(0, composeTestRule.onAllNodes(hasTestTag("order_history_card_ORD-5003")).fetchSemanticsNodes().size)

    // Filter strictly by Undelivered
    composeTestRule.onNodeWithTag("order_history_filter_undelivered").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("order_history_list")
      .performScrollToNode(hasTestTag("order_history_card_ORD-5002"))
    composeTestRule.onNodeWithTag("order_history_card_ORD-5002").assertIsDisplayed()
    assertEquals(0, composeTestRule.onAllNodes(hasTestTag("order_history_card_ORD-5001")).fetchSemanticsNodes().size)
  }
}
