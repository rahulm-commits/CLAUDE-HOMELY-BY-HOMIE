package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DeliveryRoute
import com.example.data.model.HubCatalog
import com.example.data.model.HubProfile
import com.example.data.model.RoutesCatalog
import com.example.data.model.Shop
import com.example.data.model.ShopStatus
import com.example.ui.components.HomelyHeaderIconButton
import com.example.ui.components.HomelyModuleTopBar
import com.example.ui.components.StandardCompactSearchBar
import com.example.ui.components.fetchCurrentDeviceLocation
import com.example.ui.components.hasLocationPermission
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RoutePlanScreen(
  shops: List<Shop>,
  routes: List<DeliveryRoute>,
  onSaveRoute: (DeliveryRoute, String) -> Unit,
  onUpdateShopRoute: (shopId: String, newRouteId: String, feedbackMsg: String) -> Unit,
  onBulkAssignShopsToRoute: (shopIds: List<String>, targetRouteId: String, feedbackMsg: String) -> Unit,
  onOpenSyncServers: () -> Unit = {},
  externalLeaveTrigger: Int = 0,
  onPendingStopOrderChanged: (Boolean) -> Unit = {},
  onPendingLeaveResolved: () -> Unit = {},
  onPendingLeaveCancelled: () -> Unit = {},
  activeHub: HubProfile = HubCatalog.DEFAULT_HUB,
  onOpenHubSwitcher: () -> Unit = {},
  pendingQueueCount: Int = 0,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val activeShops = remember(shops) { shops.filter { it.status == ShopStatus.ACTIVE } }

  var selectedRouteId by rememberSaveable { mutableStateOf(RoutesCatalog.ALL) }
  var selectedShopId by rememberSaveable { mutableStateOf<String?>(null) }
  var focusShopTrigger by remember { mutableIntStateOf(0) }
  var showPolylines by rememberSaveable { mutableStateOf(true) }
  var isFullscreenMap by rememberSaveable { mutableStateOf(false) }
  var drawerTargetFraction by rememberSaveable { mutableFloatStateOf(DRAWER_DEFAULT_FRACTION) }
  val drawerFractionAnim = remember { Animatable(drawerTargetFraction) }
  var isManuallySlidingDrawer by remember { mutableStateOf(false) }
  var dragStartDrawerFraction by remember { mutableFloatStateOf(DRAWER_DEFAULT_FRACTION) }
  var cumulativeDrawerDragY by remember { mutableFloatStateOf(0f) }
  val drawerScope = rememberCoroutineScope()
  val isDrawerExpanded = drawerTargetFraction >= 0.95f
  var activeDrawerTab by rememberSaveable { mutableStateOf(DispatchDrawerTab.SHOPS) }
  var showTopSearch by rememberSaveable { mutableStateOf(false) }
  var topSearchQuery by rememberSaveable { mutableStateOf("") }
  var checkedShopIds by remember { mutableStateOf(setOf<String>()) }

  var userLatitude by remember { mutableStateOf<Double?>(null) }
  var userLongitude by remember { mutableStateOf<Double?>(null) }
  var isFetchingLocation by remember { mutableStateOf(false) }

  var recentStatusChipText by remember { mutableStateOf<String?>(null) }
  var routeBeingEdited by remember { mutableStateOf<DeliveryRoute?>(null) }
  var showRouteModal by remember { mutableStateOf(false) }
  var routeManagingStops by remember { mutableStateOf<DeliveryRoute?>(null) }
  var editDraft by remember { mutableStateOf<MapRouteEditorDraft?>(null) }
  var pendingStopOrdersByRouteId by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
  var showSaveStopOrderDialog by remember { mutableStateOf(false) }
  var pendingLocalLeaveAction by remember { mutableStateOf<(() -> Unit)?>(null) }

  var lastActiveHubId by remember { mutableStateOf(activeHub.id) }
  LaunchedEffect(activeHub.id) {
    if (lastActiveHubId != activeHub.id) {
      lastActiveHubId = activeHub.id
      selectedRouteId = RoutesCatalog.ALL
      selectedShopId = null
      editDraft = null
      checkedShopIds = emptySet()
      pendingStopOrdersByRouteId = emptyMap()
      routeBeingEdited = null
      routeManagingStops = null
    }
  }

  val effectiveRoutes = remember(routes, pendingStopOrdersByRouteId) {
    if (pendingStopOrdersByRouteId.isEmpty()) {
      routes
    } else {
      routes.map { r ->
        pendingStopOrdersByRouteId[r.id]?.let { r.copy(stopOrderIds = it) } ?: r
      }
    }
  }

  val commitPendingStopOrders: () -> Unit = {
    pendingStopOrdersByRouteId.forEach { (routeId, newOrderIds) ->
      routes.firstOrNull { it.id == routeId }?.let { route ->
        onSaveRoute(route.copy(stopOrderIds = newOrderIds), "Saved ${route.name} stop order")
      }
    }
    if (pendingStopOrdersByRouteId.isNotEmpty()) {
      recentStatusChipText = "Stop Order Saved"
    }
    pendingStopOrdersByRouteId = emptyMap()
    showSaveStopOrderDialog = false
    val exitAction = pendingLocalLeaveAction
    pendingLocalLeaveAction = null
    exitAction?.invoke()
    onPendingLeaveResolved()
  }

  val discardPendingStopOrders: () -> Unit = {
    pendingStopOrdersByRouteId = emptyMap()
    showSaveStopOrderDialog = false
    recentStatusChipText = "Order Reverted"
    val exitAction = pendingLocalLeaveAction
    pendingLocalLeaveAction = null
    exitAction?.invoke()
    onPendingLeaveResolved()
  }

  val cancelSaveOrderDialogAndStay: () -> Unit = {
    showSaveStopOrderDialog = false
    pendingLocalLeaveAction = null
    onPendingLeaveCancelled()
  }

  val readActualGps: () -> Unit = {
    isFetchingLocation = true
    fetchCurrentDeviceLocation(
      context = context,
      highAccuracy = true,
      onSuccess = { lat, lng, _ ->
        isFetchingLocation = false
        userLatitude = lat
        userLongitude = lng
      },
      onError = { msg ->
        isFetchingLocation = false
        recentStatusChipText = msg.take(26)
      },
    )
  }

  val locationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) { permissions ->
    val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
      permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    if (granted) {
      readActualGps()
    } else {
      recentStatusChipText = "Location permission needed"
    }
  }

  val requestActualLocation: () -> Unit = {
    if (hasLocationPermission(context)) {
      readActualGps()
    } else {
      locationPermissionLauncher.launch(
        arrayOf(
          Manifest.permission.ACCESS_FINE_LOCATION,
          Manifest.permission.ACCESS_COARSE_LOCATION,
        )
      )
    }
  }

  // Automatically fetch live device GPS when permission is already granted
  LaunchedEffect(Unit) {
    if (hasLocationPermission(context)) {
      readActualGps()
    }
  }

  LaunchedEffect(recentStatusChipText) {
    if (recentStatusChipText != null) {
      delay(2800L)
      recentStatusChipText = null
    }
  }

  LaunchedEffect(pendingStopOrdersByRouteId.isNotEmpty()) {
    onPendingStopOrderChanged(pendingStopOrdersByRouteId.isNotEmpty())
  }

  LaunchedEffect(externalLeaveTrigger) {
    if (externalLeaveTrigger > 0 && pendingStopOrdersByRouteId.isNotEmpty()) {
      showSaveStopOrderDialog = true
    }
  }

  LaunchedEffect(drawerTargetFraction, isManuallySlidingDrawer) {
    if (!isManuallySlidingDrawer && drawerFractionAnim.value != drawerTargetFraction) {
      drawerFractionAnim.animateTo(
        targetValue = drawerTargetFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      )
    }
  }

  BackHandler(enabled = editDraft != null) {
    editDraft = null
  }

  BackHandler(enabled = pendingStopOrdersByRouteId.isNotEmpty() && editDraft == null && !isFullscreenMap && !showSaveStopOrderDialog) {
    showSaveStopOrderDialog = true
  }

  BackHandler(enabled = isDrawerExpanded && pendingStopOrdersByRouteId.isEmpty() && editDraft == null && !isFullscreenMap && !showSaveStopOrderDialog) {
    drawerTargetFraction = DRAWER_DEFAULT_FRACTION
  }

  BackHandler(enabled = isFullscreenMap && editDraft == null) {
    isFullscreenMap = false
  }

  val enterMapEditMode: () -> Unit = {
    if (routes.isEmpty()) {
      routeBeingEdited = null
      showRouteModal = true
    } else {
      selectedShopId = null
      val initialTarget = if (selectedRouteId != RoutesCatalog.ALL && routes.any { it.id == selectedRouteId }) {
        selectedRouteId
      } else {
        routes.first().id
      }
      editDraft = createInitialMapRouteEditorDraft(
        shops = activeShops,
        routes = routes,
        initialTargetRouteId = initialTarget,
      )
    }
  }

  val saveMapEditDraft: () -> Unit = {
    val draft = editDraft
    if (draft != null) {
      val changedByTarget = draft.changedShopsByTargetRoute()
      val totalChanged = draft.pendingChangeCount
      changedByTarget.forEach { (targetId, shopIds) ->
        val targetName = routes.firstOrNull { it.id == targetId }?.name ?: "Unallocated"
        onBulkAssignShopsToRoute(
          shopIds,
          targetId,
          "Updated ${shopIds.size} shop(s) -> $targetName",
        )
      }
      val touchedRoutes = draft.affectedRouteIds()
      routes.forEach { route ->
        val draftedOrder = draft.draftRouteStopOrders[route.id]
        if (draftedOrder != null && (draftedOrder != route.stopOrderIds || route.id in touchedRoutes)) {
          onSaveRoute(
            route.copy(stopOrderIds = draftedOrder),
            "Updated ${route.name} stops",
          )
        }
      }
      recentStatusChipText = if (totalChanged > 0) {
        "Saved $totalChanged edit(s)"
      } else {
        "Routes Up to Date"
      }
      editDraft = null
    }
  }

  val displayedShops = remember(activeShops, topSearchQuery) {
    val q = topSearchQuery.trim().lowercase()
    if (q.isEmpty()) {
      activeShops
    } else {
      activeShops.filter { s ->
        s.name.lowercase().contains(q) ||
          s.shopCode.lowercase().contains(q) ||
          s.address.lowercase().contains(q) ||
          s.ownerName.lowercase().contains(q) ||
          s.phone.lowercase().contains(q)
      }
    }
  }

  val selectedShop = remember(displayedShops, selectedShopId) {
    displayedShops.firstOrNull { it.id == selectedShopId }
  }

  val unallocatedCount = remember(activeShops) {
    activeShops.count { it.routeId == RoutesCatalog.UNALLOCATED || it.routeId.isBlank() }
  }

  if (isFullscreenMap) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background),
    ) {
      InteractiveRouteMapViewport(
        shops = displayedShops,
        routes = effectiveRoutes,
        selectedRouteId = selectedRouteId,
        selectedShop = selectedShop,
        showPolylines = showPolylines,
        isFullscreen = true,
        userLatitude = userLatitude,
        userLongitude = userLongitude,
        isFetchingLocation = isFetchingLocation,
        recentStatusChipText = recentStatusChipText,
        onSelectRouteFilter = { routeId ->
          selectedRouteId = routeId
          if (routeId != RoutesCatalog.ALL && selectedShop?.routeId != routeId) {
            selectedShopId = displayedShops.firstOrNull { it.routeId == routeId }?.id
          }
        },
        onCreateNewRouteClick = {
          routeBeingEdited = null
          showRouteModal = true
        },
        onTogglePolylines = { showPolylines = !showPolylines },
        onToggleFullscreen = { isFullscreenMap = false },
        onRequestActualLocation = requestActualLocation,
        onSelectShop = { shop ->
          selectedShopId = shop?.id
          if (shop != null) {
            focusShopTrigger++
          }
        },
        onReassignShopRoute = { shop, targetRouteId ->
          val targetRoute = routes.firstOrNull { it.id == targetRouteId }
          val targetName = targetRoute?.name ?: "Unallocated"
          onUpdateShopRoute(shop.id, targetRouteId, "${shop.name} moved to $targetName")
          if (targetRoute != null && shop.id !in targetRoute.stopOrderIds) {
            val existingIds = RoutesCatalog.sortShopsByRouteSequence(
              activeShops.filter { it.routeId == targetRoute.id },
              targetRoute,
            ).map { it.id }
            onSaveRoute(
              targetRoute.copy(stopOrderIds = (existingIds + shop.id).distinct()),
              "${shop.name} added to $targetName",
            )
          }
          recentStatusChipText = "Moved to ${targetName.substringAfter(":").trim().take(18)}"
        },
        onEditSelectedRouteShopsClick = routes.firstOrNull { it.id == selectedRouteId }?.let { focusedRoute ->
          { routeManagingStops = focusedRoute }
        },
        editDraft = editDraft,
        onEnterMapEditMode = enterMapEditMode,
        onSelectEditTargetRoute = { routeId ->
          editDraft = editDraft?.withTargetRoute(routeId)
        },
        onToggleShopInEditMode = { shop ->
          editDraft = editDraft?.toggleShopSelection(shop)
        },
        onUndoMapEdit = {
          editDraft = editDraft?.undoLastChange()
        },
        onCancelMapEdit = {
          editDraft = null
        },
        onSaveMapEdit = saveMapEditDraft,
        focusShopTrigger = focusShopTrigger,
        defaultCenterLat = activeHub.latitude,
        defaultCenterLng = activeHub.longitude,
        modifier = Modifier.fillMaxSize(),
      )
    }
  } else {
    Column(
      modifier = modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background),
    ) {
      // Standardized Module Top Bar
      HomelyModuleTopBar(
        title = "Route Planning",
        hubName = activeHub.name,
        onHubClick = onOpenHubSwitcher,
        hubTestTag = "route_hub_pill",
        subtitle = "${routes.size} routes • ${activeShops.size} shops",
        onSearchClick = {
          showTopSearch = !showTopSearch
          if (!showTopSearch) topSearchQuery = ""
        },
        isSearchActive = showTopSearch,
        searchTestTag = "route_top_search_button",
        searchContentDescription = "Search Routes and Stores",
        notificationCount = unallocatedCount,
        onNotificationsClick = {
          activeDrawerTab = DispatchDrawerTab.UNALLOCATED
          drawerTargetFraction = DRAWER_FULL_EXPANDED_FRACTION
        },
        notificationsTestTag = "route_notifications_button",
        notificationsContentDescription = "Pending route allocations",
        onSyncClick = {
          if (pendingStopOrdersByRouteId.isNotEmpty()) {
            pendingLocalLeaveAction = onOpenSyncServers
            showSaveStopOrderDialog = true
          } else {
            onOpenSyncServers()
          }
        },
        syncTestTag = "route_profile_sync_button",
        syncContentDescription = "Sync and Server Settings",
        pendingSyncCount = pendingQueueCount,
        extraActions = {
          if (pendingStopOrdersByRouteId.isNotEmpty()) {
            HomelyHeaderIconButton(
              icon = Icons.Rounded.Save,
              contentDescription = "Save rearranged shop order",
              onClick = commitPendingStopOrders,
              containerColor = MaterialTheme.colorScheme.primary,
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.testTag("route_top_save_order_button"),
            )
          }
        },
        bottomContent = if (showTopSearch) {
          {
            StandardCompactSearchBar(
              query = topSearchQuery,
              onQueryChange = { topSearchQuery = it },
              placeholder = "Filter map pins & routes by shop, code or city...",
              fieldTestTag = "route_top_search_input",
              containerColor = MaterialTheme.colorScheme.surface,
            )
          }
        } else {
          null
        },
      )

      // Split-pane Body: Map on top + Expandable / Manually Slidable Shop List Drawer below
      BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
      ) {
        val density = LocalDensity.current
        val totalHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val activeDrawerFraction = drawerFractionAnim.value.coerceIn(DRAWER_MIN_FRACTION, DRAWER_FULL_EXPANDED_FRACTION)
        val mapFraction = (1f - activeDrawerFraction).coerceIn(0f, 1f)
        val mapHeight = maxHeight * mapFraction
        val drawerHeight = maxHeight * activeDrawerFraction

        Column(
          modifier = Modifier.fillMaxSize(),
        ) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(mapHeight)
              .clipToBounds()
              .testTag("route_map_viewport_container"),
          ) {
            InteractiveRouteMapViewport(
              shops = displayedShops,
              routes = effectiveRoutes,
              selectedRouteId = selectedRouteId,
              selectedShop = selectedShop,
              showPolylines = showPolylines,
              isFullscreen = false,
              userLatitude = userLatitude,
              userLongitude = userLongitude,
              isFetchingLocation = isFetchingLocation,
              recentStatusChipText = recentStatusChipText,
              onSelectRouteFilter = { routeId ->
                selectedRouteId = routeId
                if (routeId != RoutesCatalog.ALL && selectedShop?.routeId != routeId) {
                  selectedShopId = null
                }
              },
              onCreateNewRouteClick = {
                routeBeingEdited = null
                showRouteModal = true
              },
              onTogglePolylines = { showPolylines = !showPolylines },
              onToggleFullscreen = { isFullscreenMap = true },
              onRequestActualLocation = requestActualLocation,
              onSelectShop = { shop ->
                selectedShopId = shop?.id
                if (shop != null) {
                  focusShopTrigger++
                }
              },
              onReassignShopRoute = { shop, targetRouteId ->
                val targetRoute = routes.firstOrNull { it.id == targetRouteId }
                val targetName = targetRoute?.name ?: "Unallocated"
                onUpdateShopRoute(shop.id, targetRouteId, "${shop.name} moved to $targetName")
                if (targetRoute != null && shop.id !in targetRoute.stopOrderIds) {
                  val existingIds = RoutesCatalog.sortShopsByRouteSequence(
                    activeShops.filter { it.routeId == targetRoute.id },
                    targetRoute,
                  ).map { it.id }
                  onSaveRoute(
                    targetRoute.copy(stopOrderIds = (existingIds + shop.id).distinct()),
                    "${shop.name} added to $targetName",
                  )
                }
                recentStatusChipText = "Moved to ${targetName.substringAfter(":").trim().take(18)}"
              },
              onEditSelectedRouteShopsClick = routes.firstOrNull { it.id == selectedRouteId }?.let { focusedRoute ->
                { routeManagingStops = focusedRoute }
              },
              editDraft = editDraft,
              onEnterMapEditMode = enterMapEditMode,
              onSelectEditTargetRoute = { routeId ->
                editDraft = editDraft?.withTargetRoute(routeId)
              },
              onToggleShopInEditMode = { shop ->
                editDraft = editDraft?.toggleShopSelection(shop)
              },
              onUndoMapEdit = {
                editDraft = editDraft?.undoLastChange()
              },
              onCancelMapEdit = {
                editDraft = null
              },
              onSaveMapEdit = saveMapEditDraft,
              focusShopTrigger = focusShopTrigger,
              defaultCenterLat = activeHub.latitude,
              defaultCenterLng = activeHub.longitude,
              modifier = Modifier.fillMaxSize(),
            )
          }

          AllocationDispatchDrawer(
            shops = displayedShops,
            routes = effectiveRoutes,
            selectedRouteId = selectedRouteId,
            selectedShopId = selectedShopId,
            activeTab = activeDrawerTab,
            isExpanded = activeDrawerFraction >= 0.95f,
            checkedShopIds = checkedShopIds,
            onToggleExpand = {
              drawerTargetFraction = if (drawerTargetFraction >= 0.95f) {
                DRAWER_DEFAULT_FRACTION
              } else {
                DRAWER_FULL_EXPANDED_FRACTION
              }
            },
          onSelectTab = { activeDrawerTab = it },
          onToggleShopChecked = { shopId ->
            checkedShopIds = if (shopId in checkedShopIds) {
              checkedShopIds - shopId
            } else {
              checkedShopIds + shopId
            }
          },
          onFocusShopOnMap = { shop ->
            selectedShopId = if (selectedShopId == shop.id) null else shop.id
            if (selectedShopId != null) {
              focusShopTrigger++
            }
          },
          onEditRoute = { route ->
            routeBeingEdited = route
            showRouteModal = true
          },
          onCreateNewRoute = {
            routeBeingEdited = null
            showRouteModal = true
          },
          onEditSelectedRouteShops = { route ->
            routeManagingStops = route
          },
          onRemoveShopFromRoute = { shop ->
            onUpdateShopRoute(shop.id, RoutesCatalog.UNALLOCATED, "${shop.name} removed from route")
            recentStatusChipText = "Unallocated ${shop.shopCode}"
          },
          onAutoGroupUnallocated = { unallocatedList ->
            if (routes.isNotEmpty() && unallocatedList.isNotEmpty()) {
              unallocatedList.forEachIndexed { idx, shop ->
                val targetRoute = routes[idx % routes.size]
                onUpdateShopRoute(
                  shop.id,
                  targetRoute.id,
                  "Auto-grouped ${unallocatedList.size} shops across ${routes.size} routes",
                )
              }
              recentStatusChipText = "Auto-grouped ${unallocatedList.size} stops"
              activeDrawerTab = DispatchDrawerTab.SHOPS
            }
          },
          onAssignShopToRoute = { shop, targetRouteId ->
            val targetRoute = routes.firstOrNull { it.id == targetRouteId }
            val targetName = targetRoute?.name ?: targetRouteId
            onUpdateShopRoute(shop.id, targetRouteId, "${shop.name} allocated to $targetName")
            if (targetRoute != null && shop.id !in targetRoute.stopOrderIds) {
              val existingIds = RoutesCatalog.sortShopsByRouteSequence(
                activeShops.filter { it.routeId == targetRoute.id },
                targetRoute,
              ).map { it.id }
              onSaveRoute(
                targetRoute.copy(stopOrderIds = (existingIds + shop.id).distinct()),
                "${shop.name} allocated to $targetName",
              )
            }
            recentStatusChipText = "Assigned to ${targetName.substringAfter(":").trim().take(18)}"
          },
          onBatchAssignUnallocatedToRoute = { batchShops, targetRouteId ->
            val targetRoute = routes.firstOrNull { it.id == targetRouteId }
            val targetName = targetRoute?.name ?: targetRouteId
            val batchIds = batchShops.map { it.id }
            onBulkAssignShopsToRoute(
              batchIds,
              targetRouteId,
              "Allocated ${batchIds.size} shop(s) to $targetName",
            )
            if (targetRoute != null) {
              val existingIds = RoutesCatalog.sortShopsByRouteSequence(
                activeShops.filter { it.routeId == targetRoute.id },
                targetRoute,
              ).map { it.id }
              onSaveRoute(
                targetRoute.copy(stopOrderIds = (existingIds + batchIds).distinct()),
                "Allocated ${batchIds.size} shop(s) to $targetName",
              )
            }
            recentStatusChipText = "Assigned ${batchIds.size} to ${targetName.substringAfter(":").trim().take(14)}"
          },
          onMoveShopStopOrder = { route, newStopOrderIds ->
            pendingStopOrdersByRouteId = computeUpdatedPendingStopOrders(
              pendingStopOrders = pendingStopOrdersByRouteId,
              savedRoutes = routes,
              shops = activeShops,
              routeId = route.id,
              newOrder = newStopOrderIds,
            )
            if (pendingStopOrdersByRouteId.isNotEmpty()) {
              recentStatusChipText = "Order changed • tap Save icon"
            }
          },
          isDragReorderEnabled = topSearchQuery.isBlank(),
          hasPendingOrderChanges = pendingStopOrdersByRouteId.isNotEmpty(),
          pendingOrderRouteCount = pendingStopOrdersByRouteId.size,
          onStageShopStopOrder = { routeId, newStopOrderIds ->
            pendingStopOrdersByRouteId = computeUpdatedPendingStopOrders(
              pendingStopOrders = pendingStopOrdersByRouteId,
              savedRoutes = routes,
              shops = activeShops,
              routeId = routeId,
              newOrder = newStopOrderIds,
            )
          },
          onDragReorderFinished = {
            if (pendingStopOrdersByRouteId.isNotEmpty()) {
              recentStatusChipText = "Order changed • tap Save icon"
            }
          },
          onRequestSavePendingOrder = commitPendingStopOrders,
          onSavePendingOrderNow = commitPendingStopOrders,
          onDiscardPendingOrder = discardPendingStopOrders,
          onVerticalDragStart = {
            dragStartDrawerFraction = drawerFractionAnim.value
            cumulativeDrawerDragY = 0f
            isManuallySlidingDrawer = true
          },
          onVerticalDragDelta = { dragAmountY ->
            cumulativeDrawerDragY += dragAmountY
            val nextFraction = (dragStartDrawerFraction - (cumulativeDrawerDragY / totalHeightPx))
              .coerceIn(DRAWER_MIN_FRACTION, DRAWER_FULL_EXPANDED_FRACTION)
            drawerScope.launch {
              drawerFractionAnim.snapTo(nextFraction)
            }
          },
          onVerticalDragEnd = {
            val currentFraction = drawerFractionAnim.value
            val snapped = snapDrawerHeightFraction(
              startFraction = dragStartDrawerFraction,
              currentFraction = currentFraction,
              cumulativeDragY = cumulativeDrawerDragY,
            )
            isManuallySlidingDrawer = false
            drawerTargetFraction = snapped
          },
          onVerticalDragCancel = {
            isManuallySlidingDrawer = false
          },
          modifier = Modifier
            .fillMaxWidth()
            .height(drawerHeight),
        )
        }
      }
    }
  }

  // Edit / Create Route Modal Sheet
  if (showRouteModal) {
    val editing = routeBeingEdited
    val usedColors = remember(routes, editing) {
      routes.filter { it.id != editing?.id }.map { it.colorIndex }.toSet()
    }
    val assignedCrates = remember(activeShops, editing) {
      if (editing == null) 0 else activeShops.count { it.routeId == editing.id }
    }
    EditRouteBottomSheet(
      initialRoute = editing,
      usedColorIndices = usedColors,
      assignedCratesCount = assignedCrates,
      nextRouteNumber = routes.size + 1,
      activeHubId = activeHub.id,
      activeHubCode = activeHub.code,
      onDismiss = { showRouteModal = false },
      onSaveRoute = { savedRoute ->
        val actionMsg = if (editing == null) {
          "Created ${savedRoute.name}"
        } else {
          "Saved ${savedRoute.name} & driver details"
        }
        onSaveRoute(savedRoute, actionMsg)
        editDraft = editDraft?.let { current ->
          val updatedOrders = current.draftRouteStopOrders.toMutableMap()
          if (!updatedOrders.containsKey(savedRoute.id)) {
            updatedOrders[savedRoute.id] = savedRoute.stopOrderIds
          }
          current.copy(targetRouteId = savedRoute.id, draftRouteStopOrders = updatedOrders)
        }
        recentStatusChipText = "Route & Driver Updated"
        showRouteModal = false
      },
    )
  }

  // Manage Shops inside a Selected Route
  routeManagingStops?.let { targetRoute ->
    EditRouteShopsSheet(
      route = targetRoute,
      allShops = activeShops,
      onDismiss = { routeManagingStops = null },
      onApplyChanges = { toAssignIds, toUnassignIds, orderedStopIds ->
        if (toAssignIds.isNotEmpty()) {
          onBulkAssignShopsToRoute(
            toAssignIds,
            targetRoute.id,
            "Assigned ${toAssignIds.size} shop(s) to ${targetRoute.name}",
          )
        }
        if (toUnassignIds.isNotEmpty()) {
          onBulkAssignShopsToRoute(
            toUnassignIds,
            RoutesCatalog.UNALLOCATED,
            "Updated ${targetRoute.name} stops",
          )
        }
        if (toAssignIds.isNotEmpty() || toUnassignIds.isNotEmpty() || orderedStopIds != targetRoute.stopOrderIds) {
          onSaveRoute(
            targetRoute.copy(stopOrderIds = orderedStopIds),
            "Updated ${targetRoute.name} stops",
          )
          recentStatusChipText = "${targetRoute.name.substringAfter(":").trim().take(14)} Updated"
        }
        routeManagingStops = null
      },
    )
  }

  // Ask to Save Shop Order Dialog when leaving page with unsaved arrangement
  if (showSaveStopOrderDialog && pendingStopOrdersByRouteId.isNotEmpty()) {
    val shopById = remember(activeShops) { activeShops.associateBy { it.id } }
    AlertDialog(
      onDismissRequest = cancelSaveOrderDialogAndStay,
      icon = {
        Icon(
          imageVector = Icons.Rounded.SwapVert,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
      },
      title = {
        Text(
          text = "Save Shop Order?",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "You have unsaved changes to the shop stop order. Save them before leaving or discard to revert?",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          pendingStopOrdersByRouteId.entries.take(2).forEach { (routeId, stopIds) ->
            val routeName = routes.firstOrNull { it.id == routeId }?.name ?: routeId
            val previewStops = stopIds.mapIndexedNotNull { idx, id ->
              shopById[id]?.let { "${idx + 1}. ${it.name}" }
            }.take(4).joinToString(" → ")
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text(
                  text = routeName,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                if (previewStops.isNotBlank()) {
                  Text(
                    text = previewStops + if (stopIds.size > 4) " …" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
          TextButton(
            onClick = cancelSaveOrderDialogAndStay,
            modifier = Modifier
              .align(Alignment.End)
              .testTag("keep_arranging_shop_order_button"),
          ) {
            Text("Keep Arranging")
          }
        }
      },
      confirmButton = {
        Button(
          onClick = commitPendingStopOrders,
          modifier = Modifier.testTag("confirm_save_shop_order_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Save,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Save Order")
        }
      },
      dismissButton = {
        TextButton(
          onClick = discardPendingStopOrders,
          modifier = Modifier.testTag("discard_shop_order_button"),
        ) {
          Text(
            text = "Discard",
            color = MaterialTheme.colorScheme.error,
          )
        }
      },
      modifier = Modifier.testTag("save_shop_order_dialog"),
    )
  }
}
