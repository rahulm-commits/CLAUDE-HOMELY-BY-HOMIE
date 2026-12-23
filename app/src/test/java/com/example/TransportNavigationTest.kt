package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ServerConfigStore
import com.example.data.local.HomelyDatabase
import com.example.data.model.DeliveryRoute
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatus
import com.example.data.model.RoutesCatalog
import com.example.data.model.Shop
import com.example.data.model.SnackCatalog
import com.example.data.remote.LaptopServerClient
import com.example.data.remote.OsrmRoutingClient
import com.example.data.repository.LocalTestRepository
import com.example.data.repository.SyncCoordinatorRepository
import com.example.ui.screens.TransportScreen
import com.example.ui.screens.TransportStopFilter
import com.example.ui.screens.buildTransportRoutePlanState
import com.example.ui.theme.HomelyTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class TransportNavigationTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var roomDb: HomelyDatabase
  private lateinit var coordinator: SyncCoordinatorRepository

  private val sampleRoute = DeliveryRoute(
    id = "KL-07-KC04",
    name = "Route #KC-04: Kochi North",
    vehicle = "Tata Ace (KL-07-AB-1234)",
    maxCrates = 50,
    driverName = "Rajan K.",
    driverPhone = "+91 98450 11223",
    stagingBay = "Bay #03 Departed",
    dispatchWindow = "06:30 AM - 01:30 PM",
    isActive = true,
    stopOrderIds = listOf("s_edappally", "s_toll", "s_pathadipalam", "s_priya"),
  )

  private val sampleShops = listOf(
    Shop(
      id = "s_priya",
      shopCode = "SHOP-000129",
      name = "Priya Supermarket",
      ownerName = "K. Varghese",
      phone = "9845210982",
      address = "Premier Junction, Kalamassery",
      pinCode = "683104",
      routeId = "KL-07-KC04",
      latitude = 10.0561,
      longitude = 76.3225,
    ),
    Shop(
      id = "s_edappally",
      shopCode = "SHOP-000126",
      name = "Edappally Green Valley Stores",
      ownerName = "Rajesh Kumar",
      phone = "9845001122",
      address = "Edappally Bypass",
      pinCode = "682024",
      routeId = "KL-07-KC04",
      latitude = 10.0261,
      longitude = 76.3125,
    ),
    Shop(
      id = "s_toll",
      shopCode = "SHOP-000127",
      name = "Toll Fresh Mart",
      ownerName = "Anil Menon",
      phone = "9845002233",
      address = "Edappally Toll",
      pinCode = "682024",
      routeId = "KL-07-KC04",
      latitude = 10.0325,
      longitude = 76.3150,
    ),
    Shop(
      id = "s_pathadipalam",
      shopCode = "SHOP-000128",
      name = "Pathadipalam Daily Needs",
      ownerName = "Suresh Nair",
      phone = "9845003344",
      address = "Pathadipalam",
      pinCode = "682024",
      routeId = "KL-07-KC04",
      latitude = 10.0442,
      longitude = 76.3189,
    ),
  )

  private val sampleOrders = listOf(
    OrderRecord(
      id = "ord_1",
      orderCode = "ORD-2026-00126",
      shopId = "s_edappally",
      shopCode = "SHOP-000126",
      shopName = "Edappally Green Valley Stores",
      routeId = "KL-07-KC04",
      itemsSummary = "20 × Banana Chips",
      totalAmount = 2400.0,
      itemCount = 20,
      status = OrderStatus.PENDING,
      note = "COD",
    ),
    OrderRecord(
      id = "ord_2",
      orderCode = "ORD-2026-00127",
      shopId = "s_toll",
      shopCode = "SHOP-000127",
      shopName = "Toll Fresh Mart",
      routeId = "KL-07-KC04",
      itemsSummary = "15 × Murukku",
      totalAmount = 1500.0,
      itemCount = 15,
      status = OrderStatus.CONFIRMED,
      note = "Prepaid (UPI Verified)",
    ),
    OrderRecord(
      id = "ord_3",
      orderCode = "ORD-2026-00128",
      shopId = "s_pathadipalam",
      shopCode = "SHOP-000128",
      shopName = "Pathadipalam Daily Needs",
      routeId = "KL-07-KC04",
      itemsSummary = "25 × Banana Chips",
      totalAmount = 3000.0,
      itemCount = 25,
      status = OrderStatus.PENDING,
      note = "Cheque",
    ),
    OrderRecord(
      id = "ord_4",
      orderCode = "ORD-2026-00129",
      shopId = "s_priya",
      shopCode = "SHOP-000129",
      shopName = "Priya Supermarket",
      routeId = "KL-07-KC04",
      itemsSummary = "30 × Banana Chips",
      totalAmount = 4200.0,
      itemCount = 30,
      status = OrderStatus.PENDING,
      note = "Cash COD",
    ),
  )

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    roomDb = Room.inMemoryDatabaseBuilder(context, HomelyDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    coordinator = SyncCoordinatorRepository(
      appContext = context,
      primary = LocalTestRepository(),
      dao = roomDb.homelyDao(),
      configStore = ServerConfigStore(context),
      laptopClient = LaptopServerClient(),
      currentUserId = LocalTestRepository.LOCAL_UID,
      isLocalTestMode = true,
    )
  }

  @After
  fun tearDown() {
    roomDb.close()
  }

  @Test
  fun sequentialStopPlan_ordersShopsByRouteSequenceAndPrioritizesUserToStop1() {
    val userLat = 10.0150
    val userLng = 76.3050

    val plan = buildTransportRoutePlanState(
      route = sampleRoute,
      allShops = sampleShops,
      allOrders = sampleOrders,
      userLatitude = userLat,
      userLongitude = userLng,
    )

    // Must respect Route Planning orderIds 1, 2, 3, 4 rather than input shop list order
    assertEquals(
      listOf("s_edappally", "s_toll", "s_pathadipalam", "s_priya"),
      plan.stops.map { it.shop.id },
    )
    assertEquals(listOf(1, 2, 3, 4), plan.stops.map { it.stopNumber })

    // Priority target is Stop 01
    assertEquals("s_edappally", plan.activeTargetStop?.shop?.id)
    assertEquals(4, plan.totalStops)
    assertEquals(0, plan.completedCount)
    assertEquals(4, plan.pendingCount)

    // Waypoints start at User GPS -> Stop 1 -> Stop 2 -> Stop 3 -> Stop 4
    assertTrue(plan.hasUserOriginForRouting)
    assertEquals(5, plan.orderedWaypointsForMap.size)
    assertEquals(userLat to userLng, plan.orderedWaypointsForMap[0])
    assertEquals(10.0261 to 76.3125, plan.orderedWaypointsForMap[1])

    // Far away -> hasArrivedByGps must be false until within 150m or manually bypassed
    assertFalse(plan.activeTargetStop!!.hasArrivedByGps)
    assertFalse(plan.activeTargetStop!!.isReadyToCompleteDelivery)

    // Completing Stop 01 shifts priority target cleanly to Stop 02 while preserving numbers 1..4
    val afterStop1 = buildTransportRoutePlanState(
      route = sampleRoute,
      allShops = sampleShops,
      allOrders = sampleOrders,
      locallyCompletedShopIds = setOf("s_edappally"),
      localPodNotesByShopId = mapOf("s_edappally" to "POD Signed by Rajesh"),
      userLatitude = userLat,
      userLongitude = userLng,
    )
    assertEquals("s_toll", afterStop1.activeTargetStop?.shop?.id)
    assertEquals(2, afterStop1.activeTargetStop?.stopNumber)
    assertEquals(1, afterStop1.completedCount)
    assertEquals(3, afterStop1.pendingCount)
    assertEquals(4, afterStop1.orderedWaypointsForMap.size)

    // Moving within 150m of Stop 02 automatically marks hasArrivedByGps = true
    val arrivedNearStop2 = buildTransportRoutePlanState(
      route = sampleRoute,
      allShops = sampleShops,
      allOrders = sampleOrders,
      locallyCompletedShopIds = setOf("s_edappally"),
      userLatitude = 10.0326,
      userLongitude = 76.3151,
    )
    assertTrue(arrivedNearStop2.activeTargetStop!!.hasArrivedByGps)
    assertTrue(arrivedNearStop2.activeTargetStop!!.isReadyToCompleteDelivery)
  }

  @Test
  fun updateOrderStatus_persistsDeliveredToRoomAndAdvancesRouteProgress() = runBlocking {
    val shop = sampleShops.first { it.id == "s_edappally" }
    coordinator.saveShop(shop)
    coordinator.placeOrder(
      shop = shop,
      items = listOf(SnackCatalog.products.first() to 10),
      note = "COD",
    )

    val initialOrders = coordinator.observeOrders(LocalTestRepository.LOCAL_UID).first()
    val createdOrder = initialOrders.first { it.shopId == "s_edappally" }
    assertEquals(OrderStatus.CONFIRMED, createdOrder.status)

    val res = coordinator.updateOrderStatus(
      orderId = createdOrder.id,
      newStatus = OrderStatus.DELIVERED,
      note = "POD Signed by Rajesh Kumar • Cash Collected",
    )
    assertTrue(res.isSuccess)

    val updatedOrders = coordinator.observeOrders(LocalTestRepository.LOCAL_UID).first()
    val deliveredOrder = updatedOrders.first { it.id == createdOrder.id }
    assertEquals(OrderStatus.DELIVERED, deliveredOrder.status)
    assertEquals("POD Signed by Rajesh Kumar • Cash Collected", deliveredOrder.note)
  }

  @Test
  fun osrmRoutingClient_parsesTurnByTurnGeoJsonAndComputesOfflineFallback() {
    val mockOsrmJson = """
      {
        "code": "Ok",
        "routes": [{
          "distance": 4520.0,
          "duration": 540.0,
          "geometry": {
            "type": "LineString",
            "coordinates": [[76.3050, 10.0150], [76.3125, 10.0261], [76.3150, 10.0325]]
          },
          "legs": [
            {
              "distance": 1820.0,
              "duration": 210.0,
              "steps": [
                {
                  "distance": 450.0,
                  "duration": 60.0,
                  "name": "Pukkattupady Rd",
                  "geometry": { "type": "LineString", "coordinates": [[76.3050, 10.0150], [76.3090, 10.0200]] },
                  "maneuver": { "type": "turn", "modifier": "right", "location": [76.3050, 10.0150] }
                },
                {
                  "distance": 1370.0,
                  "duration": 150.0,
                  "name": "NH 47 Bypass",
                  "geometry": { "type": "LineString", "coordinates": [[76.3090, 10.0200], [76.3125, 10.0261]] },
                  "maneuver": { "type": "arrive", "modifier": "straight", "location": [76.3125, 10.0261] }
                }
              ]
            },
            {
              "distance": 2700.0,
              "duration": 330.0,
              "steps": [
                {
                  "distance": 2700.0,
                  "duration": 330.0,
                  "name": "Edappally Toll Rd",
                  "geometry": { "type": "LineString", "coordinates": [[76.3125, 10.0261], [76.3150, 10.0325]] },
                  "maneuver": { "type": "continue", "modifier": "straight", "location": [76.3125, 10.0261] }
                }
              ]
            }
          ]
        }]
      }
    """.trimIndent()

    val waypoints = listOf(
      10.0150 to 76.3050,
      10.0261 to 76.3125,
      10.0325 to 76.3150,
    )
    val parsed = OsrmRoutingClient.parseOsrmRouteResponse(
      jsonText = mockOsrmJson,
      fallbackWaypoints = waypoints,
      hasUserOrigin = true,
      primaryStopName = "Edappally",
    )
    assertNotNull(parsed)
    assertTrue(parsed!!.isRoadNetworkRoute)
    assertEquals(1820.0, parsed.activeLegDistanceMeters, 1.0)
    assertEquals(3, parsed.activeLegGeometry.size)
    assertEquals(2, parsed.upcomingGeometry.size)
    assertEquals("Turn right onto Pukkattupady Rd", parsed.activeLegSteps.first().instruction)

    val fallback = OsrmRoutingClient.buildFallbackRoute(
      waypoints = waypoints,
      hasUserOrigin = true,
      primaryStopName = "Edappally",
    )
    assertFalse(fallback.isRoadNetworkRoute)
    assertTrue(fallback.activeLegDistanceMeters > 1000.0)
    assertTrue(fallback.activeLegSteps.first().instruction.contains("Edappally"))
  }

  @Test
  fun transportScreen_rendersFullDashboardAndAllowsFilterAndRouteSelection() {
    composeTestRule.setContent {
      HomelyTheme {
        TransportScreen(
          shops = sampleShops,
          orders = sampleOrders,
          routes = listOf(sampleRoute),
          userDisplayName = "Arun Kumar",
          onMarkOrderDelivered = { _, _, _ -> },
          onNavigateToRoutes = {},
          onOpenSyncServers = {},
          onShowFeedback = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Transport").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_route_selector").assertIsDisplayed()
    composeTestRule.onNodeWithTag("real_osm_map_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_turn_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_navigate_primary_btn").assertIsDisplayed()

    // Check filter interaction
    composeTestRule.onNodeWithTag("transport_filter_${TransportStopFilter.PENDING.name.lowercase()}")
      .performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun transportScreen_enforcesSequentialDeliveryCompletion() {
    val deliveredOrderIds = mutableListOf<String>()
    val feedbackMessages = mutableListOf<String>()

    composeTestRule.setContent {
      HomelyTheme {
        TransportScreen(
          shops = sampleShops,
          orders = sampleOrders,
          routes = listOf(sampleRoute),
          userDisplayName = "Arun Kumar",
          onMarkOrderDelivered = { orderId, _, _ -> deliveredOrderIds += orderId },
          onNavigateToRoutes = {},
          onOpenSyncServers = {},
          onShowFeedback = { msg -> feedbackMessages += msg },
        )
      }
    }

    composeTestRule.waitForIdle()
    val stopList = composeTestRule.onNodeWithTag("transport_stop_list")

    // Stop 01 is active: shows "I have reached the location" bypass first, hiding Complete Delivery until arrived
    stopList.performScrollToNode(hasTestTag("transport_upcoming_stop_1"))
    composeTestRule.onNodeWithTag("transport_upcoming_stop_1").assertIsDisplayed()
    stopList.performScrollToNode(hasTestTag("transport_arrived_bypass_1"))
    composeTestRule.onNodeWithTag("transport_arrived_bypass_1").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_mark_delivered_1").assertDoesNotExist()

    // Select Stop 02: must NOT allow Mark Delivered or Arrival Bypass out of order; shows locked sequential indicator instead
    stopList.performScrollToNode(hasTestTag("transport_upcoming_stop_2"))
    composeTestRule.onNodeWithTag("transport_upcoming_stop_2").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("transport_mark_delivered_2").assertDoesNotExist()
    composeTestRule.onNodeWithTag("transport_arrived_bypass_2").assertDoesNotExist()
    stopList.performScrollToNode(hasTestTag("transport_upcoming_stop_3"))
    composeTestRule.onNodeWithTag("transport_locked_stop_2").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_locked_stop_2").performClick()
    composeTestRule.waitForIdle()
    assertTrue(deliveredOrderIds.isEmpty())
    assertTrue(feedbackMessages.any { it.contains("01") })

    // Confirm arrival via bypass on Stop 01 -> unlocks Complete Delivery button
    stopList.performScrollToNode(hasTestTag("transport_arrived_bypass_1"))
    composeTestRule.onNodeWithTag("transport_arrived_bypass_1").performClick()
    composeTestRule.waitForIdle()
    stopList.performScrollToNode(hasTestTag("transport_mark_delivered_1"))
    composeTestRule.onNodeWithTag("transport_mark_delivered_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("confirm_pod_delivered_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(listOf("ord_1"), deliveredOrderIds)
    // Automatically advances to Stop 02 with its own "I have reached the location" prompt
    stopList.performScrollToNode(hasTestTag("transport_arrived_bypass_2"))
    composeTestRule.onNodeWithTag("transport_arrived_bypass_2").assertIsDisplayed()
  }

  @Test
  fun deliveryPodDialog_opensAndConfirms() {
    val stop = buildTransportRoutePlanState(
      route = sampleRoute,
      allShops = sampleShops,
      allOrders = sampleOrders,
    ).stops.first()
    var confirmedNote: String? = null
    composeTestRule.setContent {
      HomelyTheme {
        com.example.ui.screens.DeliveryPodDialog(
          stop = stop,
          onConfirmDelivered = { confirmedNote = it },
          onDismiss = {},
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("confirm_pod_delivered_button").performClick()
    composeTestRule.waitForIdle()
    assertNotNull(confirmedNote)
  }

  @Test
  fun shortestPathDefaultOrdering_picksClosestChainRegardlessOfManualStopOrderIds() {
    // User is next to Priya Supermarket (10.0561, 76.3225), while manual stopOrderIds starts at Edappally (south end).
    // Shortest path from north end must run southwards: Priya -> Pathadipalam -> Toll -> Edappally.
    val northPlan = buildTransportRoutePlanState(
      route = sampleRoute,
      allShops = sampleShops,
      allOrders = sampleOrders,
      userLatitude = 10.0580,
      userLongitude = 76.3230,
    )
    assertTrue(northPlan.isShortestPathMode)
    assertEquals(
      listOf("s_priya", "s_pathadipalam", "s_toll", "s_edappally"),
      northPlan.stops.map { it.shop.id },
    )
    assertEquals(listOf(1, 2, 3, 4), northPlan.stops.map { it.stopNumber })

    // Disabling shortest path restores manual stopOrderIds order
    val manualPlan = buildTransportRoutePlanState(
      route = sampleRoute,
      allShops = sampleShops,
      allOrders = sampleOrders,
      userLatitude = 10.0580,
      userLongitude = 76.3230,
      useShortestPath = false,
    )
    assertFalse(manualPlan.isShortestPathMode)
    assertEquals(
      listOf("s_edappally", "s_toll", "s_pathadipalam", "s_priya"),
      manualPlan.stops.map { it.shop.id },
    )
  }

  @Test
  fun transportScreen_showsAllShopsToDeliverAndStartNavigationOpensNumberedMap() {
    val deliveredOrderIds = mutableListOf<String>()
    val feedbackMessages = mutableListOf<String>()

    composeTestRule.setContent {
      HomelyTheme {
        TransportScreen(
          shops = sampleShops,
          orders = sampleOrders,
          routes = listOf(sampleRoute),
          userDisplayName = "Arun Kumar",
          onMarkOrderDelivered = { orderId, _, _ -> deliveredOrderIds += orderId },
          onNavigateToRoutes = {},
          onOpenSyncServers = {},
          onShowFeedback = { msg -> feedbackMessages += msg },
        )
      }
    }

    composeTestRule.waitForIdle()
    val stopList = composeTestRule.onNodeWithTag("transport_stop_list")

    // All 4 shops must be in the list immediately without truncation or expand button
    composeTestRule.onNodeWithTag("transport_expand_upcoming_btn").assertDoesNotExist()
    stopList.performScrollToNode(hasTestTag("transport_upcoming_stop_4"))
    composeTestRule.onNodeWithTag("transport_upcoming_stop_4").assertIsDisplayed()

    val compactTurnBannerHeight = composeTestRule.onNodeWithTag("transport_turn_banner").getUnclippedBoundsInRoot().height
    // Start Navigation button opens fullscreen map immediately with numbered chips 1, 2, 3, 4 and directions to Stop 1
    composeTestRule.onNodeWithText("Start Navigation").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_navigate_primary_btn").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("transport_exit_fullscreen_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_direction_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("fullscreen_fit_route_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("fullscreen_recenter_gps_button").assertIsDisplayed()
    val headerBounds = composeTestRule.onNodeWithTag("nav_direction_header").getUnclippedBoundsInRoot()
    val fitButtonBounds = composeTestRule.onNodeWithTag("fullscreen_fit_route_button").getUnclippedBoundsInRoot()
    assertTrue(
      "Fullscreen navigation green banner (${headerBounds.height}) must remain proportional to compact banner ($compactTurnBannerHeight)",
      headerBounds.height <= compactTurnBannerHeight * 1.6f,
    )
    assertTrue(
      "Fit button (${fitButtonBounds.top}) must appear cleanly below nav banner (${headerBounds.bottom})",
      fitButtonBounds.top >= headerBounds.bottom,
    )
    composeTestRule.onNodeWithTag("nav_stop_chip_1").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_stop_chip_2").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_stop_chip_3").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_stop_chip_4").assertIsDisplayed()

    // Complete Delivery is gated until arriving or tapping "I have reached the location"
    composeTestRule.onNodeWithTag("nav_bypass_arrived_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("fullscreen_mark_delivered_button").assertDoesNotExist()

    // Navigate forward to Shop 2 using Next button -> shows Jump to #1
    composeTestRule.onNodeWithTag("nav_next_stop_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_jump_active_stop_button").assertIsDisplayed()

    // Jump back to active Stop 1 via chip, tap "I have reached the location", then Complete Delivery
    composeTestRule.onNodeWithTag("nav_stop_chip_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_bypass_arrived_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fullscreen_mark_delivered_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("fullscreen_mark_delivered_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("confirm_pod_delivered_button").performClick()
    composeTestRule.waitForIdle()

    // Completing Stop 1 automatically redirects to Stop 2 and requires arrival at Stop 2
    assertEquals(listOf("ord_1"), deliveredOrderIds)
    assertTrue(feedbackMessages.any { it.contains("Redirecting to Stop 02") })
    composeTestRule.onNodeWithText("REDIRECTING TO STOP #2 • TOLL FRESH MART").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_bypass_arrived_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("fullscreen_mark_delivered_button").assertDoesNotExist()

    // Bypass arrival at Stop 2 and complete Stop 2 -> automatically redirects to Stop 3
    composeTestRule.onNodeWithTag("nav_bypass_arrived_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("fullscreen_mark_delivered_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("confirm_pod_delivered_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(listOf("ord_1", "ord_2"), deliveredOrderIds)
    assertTrue(feedbackMessages.any { it.contains("Redirecting to Stop 03") })
    composeTestRule.onNodeWithText("REDIRECTING TO STOP #3 • PATHADIPALAM DAILY NEEDS").assertIsDisplayed()
  }

  @Test
  fun allRoutesMode_preservesPerRouteStopSequencesAndMapTracks() {
    val route2 = DeliveryRoute(
      id = "KL-11-KZ02",
      name = "Route #KZ-02: Kochi South",
      vehicle = "Mahindra Bolero (KL-11-CD-8899)",
      maxCrates = 40,
      driverName = "Sajeev P.",
      driverPhone = "+91 98470 55443",
      stagingBay = "Bay #05 Ready",
      dispatchWindow = "07:00 AM - 02:00 PM",
      colorIndex = 1,
      isActive = true,
      stopOrderIds = listOf("s_fort", "s_mattancherry"),
    )
    val route2Shops = listOf(
      Shop(
        id = "s_fort",
        shopCode = "SHOP-000201",
        name = "Fort Kochi Traders",
        ownerName = "Hameed",
        phone = "9847011111",
        address = "Fort Kochi",
        pinCode = "682001",
        routeId = route2.id,
        latitude = 9.9500,
        longitude = 76.2620,
      ),
      Shop(
        id = "s_mattancherry",
        shopCode = "SHOP-000202",
        name = "Mattancherry Spice Mart",
        ownerName = "Faisal",
        phone = "9847022222",
        address = "Mattancherry",
        pinCode = "682002",
        routeId = route2.id,
        latitude = 9.9680,
        longitude = 76.2420,
      ),
    )
    val allShops = sampleShops.take(2) + route2Shops
    val allOrders = sampleOrders.take(2) + listOf(
      OrderRecord(
        id = "ord_r2_1",
        orderCode = "ORD-2026-00201",
        shopId = "s_fort",
        shopCode = "SHOP-000201",
        shopName = "Fort Kochi Traders",
        routeId = route2.id,
        itemsSummary = "10 × Chips",
        totalAmount = 1200.0,
        itemCount = 10,
        status = OrderStatus.CONFIRMED,
        note = "COD",
      ),
    )

    val allPlan = buildTransportRoutePlanState(
      route = null,
      allShops = allShops,
      allOrders = allOrders,
      selectedRouteId = RoutesCatalog.ALL,
      allRoutes = listOf(sampleRoute, route2),
    )
    assertTrue(allPlan.isAllRoutesMode)
    assertEquals(2, allPlan.fleetSummaries.size)
    assertEquals(4, allPlan.totalStops)
    assertEquals("s_edappally", allPlan.activeTargetForRoute(sampleRoute.id)?.shop?.id)
    assertEquals("s_fort", allPlan.activeTargetForRoute(route2.id)?.shop?.id)
    assertEquals(listOf(1, 2), allPlan.fleetSummaries[0].stops.map { it.stopNumber })
    assertEquals(listOf(1, 2), allPlan.fleetSummaries[1].stops.map { it.stopNumber })

    val (_, tracks) = com.example.ui.components.prepareMapRenderData(
      shops = allShops,
      routes = listOf(sampleRoute, route2),
      selectedRouteId = RoutesCatalog.ALL,
    )
    assertEquals(listOf(sampleRoute.id, route2.id), tracks.map { it.route.id })
  }

  @Test
  fun transportScreen_allRoutesDropdownAndMultiRouteWorkflow() {
    val route2 = DeliveryRoute(
      id = "KL-11-KZ02",
      name = "Route #KZ-02: Kochi South",
      vehicle = "Mahindra Bolero (KL-11-CD-8899)",
      maxCrates = 40,
      driverName = "Sajeev P.",
      driverPhone = "+91 98470 55443",
      stagingBay = "Bay #05 Ready",
      dispatchWindow = "07:00 AM - 02:00 PM",
      colorIndex = 1,
      isActive = true,
      stopOrderIds = listOf("s_fort", "s_mattancherry"),
    )
    val route2Shops = listOf(
      Shop(
        id = "s_fort",
        shopCode = "SHOP-000201",
        name = "Fort Kochi Traders",
        ownerName = "Hameed",
        phone = "9847011111",
        address = "Fort Kochi",
        pinCode = "682001",
        routeId = route2.id,
        latitude = 9.9500,
        longitude = 76.2620,
      ),
      Shop(
        id = "s_mattancherry",
        shopCode = "SHOP-000202",
        name = "Mattancherry Spice Mart",
        ownerName = "Faisal",
        phone = "9847022222",
        address = "Mattancherry",
        pinCode = "682002",
        routeId = route2.id,
        latitude = 9.9680,
        longitude = 76.2420,
      ),
    )
    val allShops = sampleShops.take(2) + route2Shops
    val allOrders = sampleOrders.take(2) + listOf(
      OrderRecord(
        id = "ord_r2_1",
        orderCode = "ORD-2026-00201",
        shopId = "s_fort",
        shopCode = "SHOP-000201",
        shopName = "Fort Kochi Traders",
        routeId = route2.id,
        itemsSummary = "10 × Chips",
        totalAmount = 1200.0,
        itemCount = 10,
        status = OrderStatus.CONFIRMED,
        note = "COD",
      ),
    )
    val deliveredOrderIds = mutableListOf<String>()

    composeTestRule.setContent {
      HomelyTheme {
        TransportScreen(
          shops = allShops,
          orders = allOrders,
          routes = listOf(sampleRoute, route2),
          userDisplayName = "Arun Kumar",
          onMarkOrderDelivered = { orderId, _, _ -> deliveredOrderIds += orderId },
          onNavigateToRoutes = {},
          onOpenSyncServers = {},
          onShowFeedback = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    // Standard route selector defaults to All Routes
    composeTestRule.onNodeWithTag("transport_route_selector").assertIsDisplayed()
    composeTestRule.onNodeWithText("All Routes").assertIsDisplayed()
    composeTestRule.onNodeWithText("All Vehicle Fleet (2 Routes)").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_vehicle_closed_progress_bar", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithText("All 2 Vehicle Routes Shown").assertIsDisplayed()
    composeTestRule.onNodeWithText("View Fleet Map").assertIsDisplayed()

    // Expand vehicle details to verify multi-vehicle fleet summary rows
    composeTestRule.onNodeWithTag("transport_vehicle_details_card").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("transport_fleet_vehicle_row_${sampleRoute.id}", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_fleet_vehicle_row_${route2.id}", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_vehicle_details_card").performClick()
    composeTestRule.waitForIdle()

    val stopList = composeTestRule.onNodeWithTag("transport_stop_list")
    stopList.performScrollToKey("all_routes_legend")
    composeTestRule.onNodeWithTag("transport_all_routes_legend", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_legend_route_${sampleRoute.id}").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transport_legend_route_${route2.id}").assertIsDisplayed()

    // Route 2 Stop 1 can be completed independently while Route 1 Stop 1 is still pending
    stopList.performScrollToKey("up_group_${route2.id}")
    composeTestRule.onNodeWithTag("transport_route_group_${route2.id}").assertIsDisplayed()
    stopList.performScrollToKey("up_${route2.id}_s_fort")
    composeTestRule.onNodeWithTag("transport_${route2.id}_arrived_bypass_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("transport_${route2.id}_mark_delivered_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("confirm_pod_delivered_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf("ord_r2_1"), deliveredOrderIds)

    // Switch via StandardRouteDropdown to Route 2 specifically
    stopList.performScrollToKey("route_trigger")
    composeTestRule.onNodeWithTag("transport_route_selector").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("transport_route_selector_option_${route2.id}").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Start Navigation").assertIsDisplayed()
    composeTestRule.onNodeWithText("Mahindra Bolero", useUnmergedTree = true).assertIsDisplayed()

    // Switch back to All Routes via the same StandardRouteDropdown
    composeTestRule.onNodeWithTag("transport_route_selector").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("transport_route_selector_option_${RoutesCatalog.ALL}").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("All Vehicle Fleet (2 Routes)", useUnmergedTree = true).assertIsDisplayed()
  }
}
