package com.example

import com.example.data.model.DeliveryRoute
import com.example.data.model.RoutesCatalog
import com.example.data.model.Shop
import com.example.ui.components.computeCenteredPointCamera
import com.example.ui.components.prepareMapRenderData
import com.example.ui.components.projectLatLngToScreen
import com.example.ui.screens.computeUpdatedPendingStopOrders
import com.example.ui.screens.swapShopOrderIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteOrderingAndCenteringUnitTest {

  @Test
  fun computeCenteredPointCamera_centersShopInClearUnobstructedMapArea() {
    val targetLat = 11.8745
    val targetLng = 75.3704

    // Without obstructions, shop lands at exact geometric center (w/2, h/2)
    val plainCam = computeCenteredPointCamera(
      targetLat = targetLat,
      targetLng = targetLng,
      zoom = 14.5f,
      widthPx = 1000f,
      heightPx = 800f,
      worldScale = 2f,
    )
    val plainPt = projectLatLngToScreen(
      lat = targetLat,
      lng = targetLng,
      camera = plainCam,
      widthPx = 1000f,
      heightPx = 800f,
      worldScale = 2f,
    )
    assertEquals(500f, plainPt.x, 0.5f)
    assertEquals(400f, plainPt.y, 0.5f)

    // With top bar (180px) and bottom popup (300px), clear band is 180..500 -> y = 340px
    val shiftedCam = computeCenteredPointCamera(
      targetLat = targetLat,
      targetLng = targetLng,
      zoom = 14.5f,
      widthPx = 1000f,
      heightPx = 800f,
      topObstructionPx = 180f,
      bottomObstructionPx = 300f,
      worldScale = 2f,
    )
    val shiftedPt = projectLatLngToScreen(
      lat = targetLat,
      lng = targetLng,
      camera = shiftedCam,
      widthPx = 1000f,
      heightPx = 800f,
      worldScale = 2f,
    )
    assertEquals(500f, shiftedPt.x, 0.5f)
    assertEquals(340f, shiftedPt.y, 1.0f)
    assertTrue("Selected shop pin must stay above bottom popup", shiftedPt.y < 500f)
    assertTrue("Selected shop pin must stay below top overlay", shiftedPt.y > 180f)

    // When map is zoomed out (e.g. 6.5f), centering must preserve the exact zoomed-out zoom size
    val zoomedOutCam = computeCenteredPointCamera(
      targetLat = targetLat,
      targetLng = targetLng,
      zoom = 6.5f,
      widthPx = 1000f,
      heightPx = 800f,
      topObstructionPx = 180f,
      bottomObstructionPx = 300f,
      worldScale = 2f,
    )
    assertEquals(6.5f, zoomedOutCam.zoom, 0.001f)
    val zoomedOutPt = projectLatLngToScreen(
      lat = targetLat,
      lng = targetLng,
      camera = zoomedOutCam,
      widthPx = 1000f,
      heightPx = 800f,
      worldScale = 2f,
    )
    assertEquals(500f, zoomedOutPt.x, 0.5f)
    assertEquals(340f, zoomedOutPt.y, 1.5f)
  }

  @Test
  fun sortShopsByRouteSequence_andMapRenderData_reflectReorderedStopIds() {
    val shops = listOf(
      Shop(id = "s1", shopCode = "S1", name = "First", routeId = "R1", latitude = 11.87, longitude = 75.37),
      Shop(id = "s2", shopCode = "S2", name = "Second", routeId = "R1", latitude = 11.90, longitude = 75.40),
      Shop(id = "s3", shopCode = "S3", name = "Third", routeId = "R1", latitude = 11.93, longitude = 75.43),
    )
    val reorderedRoute = DeliveryRoute(
      id = "R1",
      name = "Route 1",
      stopOrderIds = listOf("s3", "s1", "s2"),
    )

    val sorted = RoutesCatalog.sortShopsByRouteSequence(shops, reorderedRoute)
    assertEquals(listOf("s3", "s1", "s2"), sorted.map { it.id })

    val (pins, tracks) = prepareMapRenderData(
      shops = shops,
      routes = listOf(reorderedRoute),
      selectedRouteId = "R1",
    )
    assertEquals(1, pins.first { it.shop.id == "s3" }.stopNumber)
    assertEquals(2, pins.first { it.shop.id == "s1" }.stopNumber)
    assertEquals(3, pins.first { it.shop.id == "s2" }.stopNumber)
    assertEquals(
      listOf(11.93 to 75.43, 11.87 to 75.37, 11.90 to 75.40),
      tracks.single().coordinates,
    )
  }

  @Test
  fun swapShopOrderIds_andPendingOrderStaging_detectsChangesAndClearsOnRevert() {
    val routes = listOf(
      DeliveryRoute(id = "R1", name = "Route 1", stopOrderIds = listOf("s1", "s2", "s3")),
    )
    val shops = listOf(
      Shop(id = "s1", shopCode = "S1", name = "First", routeId = "R1"),
      Shop(id = "s2", shopCode = "S2", name = "Second", routeId = "R1"),
      Shop(id = "s3", shopCode = "S3", name = "Third", routeId = "R1"),
    )

    val swapped = swapShopOrderIds(listOf("s1", "s2", "s3"), fromShopId = "s1", toShopId = "s3")
    assertEquals(listOf("s2", "s3", "s1"), swapped)

    // Staging a different sequence records pending change
    val pending = computeUpdatedPendingStopOrders(
      pendingStopOrders = emptyMap(),
      savedRoutes = routes,
      shops = shops,
      routeId = "R1",
      newOrder = swapped,
    )
    assertEquals(mapOf("R1" to listOf("s2", "s3", "s1")), pending)

    // Dragging back to original sequence automatically clears pending change
    val reverted = computeUpdatedPendingStopOrders(
      pendingStopOrders = pending,
      savedRoutes = routes,
      shops = shops,
      routeId = "R1",
      newOrder = listOf("s1", "s2", "s3"),
    )
    assertTrue(reverted.isEmpty())
  }

  @Test
  fun snapDrawerHeightFraction_expandsToHideMapOnSlideUpAndRestoresOnSlideDown() {
    // Sliding up from default split snaps to full-height (map hidden)
    assertEquals(
      com.example.ui.screens.DRAWER_FULL_EXPANDED_FRACTION,
      com.example.ui.screens.snapDrawerHeightFraction(
        startFraction = com.example.ui.screens.DRAWER_DEFAULT_FRACTION,
        currentFraction = 0.62f,
        cumulativeDragY = -80f,
      ),
      0.001f,
    )

    // Sliding down from full-height restores default split view (map visible)
    assertEquals(
      com.example.ui.screens.DRAWER_DEFAULT_FRACTION,
      com.example.ui.screens.snapDrawerHeightFraction(
        startFraction = com.example.ui.screens.DRAWER_FULL_EXPANDED_FRACTION,
        currentFraction = 0.85f,
        cumulativeDragY = 90f,
      ),
      0.001f,
    )

    // Sliding further down gives extra map space
    assertEquals(
      com.example.ui.screens.DRAWER_MIN_FRACTION,
      com.example.ui.screens.snapDrawerHeightFraction(
        startFraction = com.example.ui.screens.DRAWER_DEFAULT_FRACTION,
        currentFraction = 0.39f,
        cumulativeDragY = 100f,
      ),
      0.001f,
    )
  }
}
