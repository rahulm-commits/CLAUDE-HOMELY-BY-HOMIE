package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material.icons.rounded.WrongLocation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import java.util.Locale
import com.example.data.model.DeliveryRoute
import com.example.data.model.HubCatalog
import com.example.data.model.RoutesCatalog
import com.example.data.model.Shop
import com.example.ui.components.CompactDropdownMenuItem
import com.example.ui.components.StandardCompactSearchBar
import com.example.ui.components.haversineDistanceMeters
import com.example.ui.components.openDialer
import com.example.ui.components.openWhatsApp
import com.example.ui.theme.RouteColorDot
import com.example.ui.theme.RouteColorPalette
import com.example.ui.theme.RouteProgressBar
import com.example.ui.theme.semanticColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.roundToInt

enum class DispatchDrawerTab {
  SHOPS,
  UNALLOCATED,
  MISSING_GPS,
}

private val vehiclePresets = listOf(
  "Tata Ace (KL-07-CD-4190)" to 32,
  "Mahindra Bolero Maxi (KL-07-CB-9081)" to 40,
  "Ashok Leyland Dost (KL-07-CC-1120)" to 30,
  "Eicher Pro 2049 (KL-07-BX-4450)" to 60,
)

private val stagingBayPresets = listOf(
  "Bay #03 - North Dock",
  "Bay #01 - South Dock",
  "Bay #02 - Main Facility",
  "Bay #05 - Central Dock",
)

internal const val DRAWER_MIN_FRACTION = 0.34f
internal const val DRAWER_DEFAULT_FRACTION = 0.52f
internal const val DRAWER_FULL_EXPANDED_FRACTION = 1.0f

internal fun snapDrawerHeightFraction(
  startFraction: Float,
  currentFraction: Float,
  cumulativeDragY: Float,
): Float {
  return when {
    cumulativeDragY < -20f -> {
      when {
        startFraction < 0.45f && currentFraction < 0.62f -> DRAWER_DEFAULT_FRACTION
        currentFraction >= 0.58f -> DRAWER_FULL_EXPANDED_FRACTION
        else -> DRAWER_DEFAULT_FRACTION
      }
    }
    cumulativeDragY > 20f -> {
      when {
        currentFraction <= 0.43f -> DRAWER_MIN_FRACTION
        currentFraction <= 0.92f -> DRAWER_DEFAULT_FRACTION
        else -> DRAWER_FULL_EXPANDED_FRACTION
      }
    }
    else -> {
      listOf(DRAWER_MIN_FRACTION, DRAWER_DEFAULT_FRACTION, DRAWER_FULL_EXPANDED_FRACTION)
        .minBy { abs(it - currentFraction) }
    }
  }
}

internal fun swapShopOrderIds(
  currentOrder: List<String>,
  fromShopId: String,
  toShopId: String,
): List<String> {
  val fromIdx = currentOrder.indexOf(fromShopId)
  val toIdx = currentOrder.indexOf(toShopId)
  if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return currentOrder
  return currentOrder.toMutableList().apply {
    val moved = removeAt(fromIdx)
    add(toIdx, moved)
  }
}

internal fun computeUpdatedPendingStopOrders(
  pendingStopOrders: Map<String, List<String>>,
  savedRoutes: List<DeliveryRoute>,
  shops: List<Shop>,
  routeId: String,
  newOrder: List<String>,
): Map<String, List<String>> {
  val savedRoute = savedRoutes.firstOrNull { it.id == routeId } ?: return pendingStopOrders
  val savedSequence = RoutesCatalog.sortShopsByRouteSequence(
    shops.filter { it.routeId == routeId },
    savedRoute,
  ).map { it.id }
  return if (newOrder == savedSequence) {
    pendingStopOrders - routeId
  } else {
    pendingStopOrders + (routeId to newOrder)
  }
}

@Composable
fun AllocationDispatchDrawer(
  shops: List<Shop>,
  routes: List<DeliveryRoute>,
  selectedRouteId: String,
  selectedShopId: String?,
  activeTab: DispatchDrawerTab,
  isExpanded: Boolean,
  checkedShopIds: Set<String>,
  onToggleExpand: () -> Unit,
  onSelectTab: (DispatchDrawerTab) -> Unit,
  onToggleShopChecked: (String) -> Unit,
  onFocusShopOnMap: (Shop) -> Unit,
  onEditRoute: (DeliveryRoute) -> Unit,
  onCreateNewRoute: () -> Unit,
  onEditSelectedRouteShops: (DeliveryRoute) -> Unit,
  onRemoveShopFromRoute: (Shop) -> Unit,
  onAutoGroupUnallocated: (List<Shop>) -> Unit,
  onAssignShopToRoute: (Shop, String) -> Unit = { _, _ -> },
  onBatchAssignUnallocatedToRoute: (List<Shop>, String) -> Unit = { _, _ -> },
  onMoveShopStopOrder: (DeliveryRoute, List<String>) -> Unit = { _, _ -> },
  isDragReorderEnabled: Boolean = true,
  hasPendingOrderChanges: Boolean = false,
  pendingOrderRouteCount: Int = 0,
  onStageShopStopOrder: (routeId: String, newStopOrderIds: List<String>) -> Unit = { _, _ -> },
  onDragReorderFinished: () -> Unit = {},
  onRequestSavePendingOrder: () -> Unit = {},
  onSavePendingOrderNow: () -> Unit = onRequestSavePendingOrder,
  onDiscardPendingOrder: () -> Unit = {},
  onVerticalDragStart: () -> Unit = {},
  onVerticalDragDelta: (Float) -> Unit = {},
  onVerticalDragEnd: () -> Unit = {},
  onVerticalDragCancel: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current
  var shopsListQuery by remember { mutableStateOf("") }
  var unallocatedQuery by remember { mutableStateOf("") }
  var selectedUnallocIds by remember { mutableStateOf(setOf<String>()) }

  val routeMap = remember(routes) { routes.associateBy { it.id } }

  val unallocatedShops = remember(shops, unallocatedQuery) {
    val q = unallocatedQuery.trim().lowercase()
    shops.filter { shop ->
      val isUnalloc = shop.routeId == RoutesCatalog.UNALLOCATED || shop.routeId.isBlank()
      val matchesSearch = q.isEmpty() ||
        shop.name.lowercase().contains(q) ||
        shop.address.lowercase().contains(q) ||
        shop.phone.lowercase().contains(q) ||
        shop.shopCode.lowercase().contains(q)
      isUnalloc && matchesSearch
    }
  }
  val totalUnallocatedCount = remember(shops) {
    shops.count { it.routeId == RoutesCatalog.UNALLOCATED || it.routeId.isBlank() }
  }
  val missingGpsShops = remember(shops) {
    shops.filter { it.latitude == 0.0 && it.longitude == 0.0 }
  }

  val routeStopIdsByRouteId = remember(shops, routes) {
    routes.associate { route ->
      route.id to RoutesCatalog.sortShopsByRouteSequence(
        shops.filter { it.routeId == route.id },
        route,
      ).map { it.id }
    }
  }
  val selectedRoute = remember(routes, selectedRouteId) {
    routes.firstOrNull { it.id == selectedRouteId }
  }
  val selectedRouteShops = remember(shops, selectedRouteId, selectedRoute) {
    if (selectedRoute == null) {
      emptyList()
    } else {
      RoutesCatalog.sortShopsByRouteSequence(
        shops.filter { it.routeId == selectedRouteId },
        selectedRoute,
      )
    }
  }
  val directoryShops = remember(shops, routes, shopsListQuery, selectedRoute) {
    if (selectedRoute != null) {
      emptyList()
    } else {
      val q = shopsListQuery.trim().lowercase()
      val ordered = buildList {
        routes.forEach { route ->
          addAll(RoutesCatalog.sortShopsByRouteSequence(shops.filter { it.routeId == route.id }, route))
        }
        val mappedIds = map { it.id }.toSet()
        addAll(shops.filter { it.id !in mappedIds })
      }
      if (q.isEmpty()) {
        ordered
      } else {
        ordered.filter { shop ->
          shop.name.lowercase().contains(q) ||
            shop.shopCode.lowercase().contains(q) ||
            shop.address.lowercase().contains(q) ||
            shop.phone.lowercase().contains(q)
        }
      }
    }
  }

  val listState = rememberLazyListState()
  var draggedShopKey by remember { mutableStateOf<String?>(null) }
  var draggedRouteId by remember { mutableStateOf<String?>(null) }
  var draggingOffsetY by remember { mutableFloatStateOf(0f) }
  var autoScrollSpeed by remember { mutableFloatStateOf(0f) }

  val canDragReorder = isDragReorderEnabled && activeTab == DispatchDrawerTab.SHOPS && shopsListQuery.isBlank()
  val draggableShops = if (selectedRoute != null) selectedRouteShops else directoryShops
  val hasAnyReorderableRoute = remember(selectedRoute, selectedRouteShops, routeStopIdsByRouteId) {
    if (selectedRoute != null) {
      selectedRouteShops.size > 1
    } else {
      routeStopIdsByRouteId.values.any { it.size > 1 }
    }
  }
  val itemSpacingPx = with(density) { 7.dp.toPx() }
  val autoScrollEdgePx = with(density) { 52.dp.toPx() }
  val maxAutoScrollStepPx = with(density) { 10.dp.toPx() }

  val latestDraggableShops by rememberUpdatedState(draggableShops)
  val latestRouteStopIdsByRouteId by rememberUpdatedState(routeStopIdsByRouteId)
  val latestHasPendingOrderChanges by rememberUpdatedState(hasPendingOrderChanges)
  val latestOnStageShopStopOrder by rememberUpdatedState(onStageShopStopOrder)
  val latestOnDragReorderFinished by rememberUpdatedState(onDragReorderFinished)
  val latestOnVerticalDragStart by rememberUpdatedState(onVerticalDragStart)
  val latestOnVerticalDragDelta by rememberUpdatedState(onVerticalDragDelta)
  val latestOnVerticalDragEnd by rememberUpdatedState(onVerticalDragEnd)
  val latestOnVerticalDragCancel by rememberUpdatedState(onVerticalDragCancel)

  val drawerSlideModifier = Modifier.pointerInput(Unit) {
    detectVerticalDragGestures(
      onDragStart = { latestOnVerticalDragStart() },
      onVerticalDrag = { change, dragAmount ->
        change.consume()
        latestOnVerticalDragDelta(dragAmount)
      },
      onDragEnd = { latestOnVerticalDragEnd() },
      onDragCancel = { latestOnVerticalDragCancel() },
    )
  }

  fun trySwapDraggedShopStep(): Boolean {
    val activeKey = draggedShopKey ?: return false
    val activeRoute = draggedRouteId ?: return false
    val visible = listState.layoutInfo.visibleItemsInfo
    val pos = visible.indexOfFirst { it.key == activeKey }
    if (pos < 0) return false
    val currentInfo = visible[pos]
    val shopsList = latestDraggableShops
    val currentShop = shopsList.firstOrNull { it.id.ifBlank { it.shopCode } == activeKey } ?: return false
    val draggedCenterY = currentInfo.offset + (currentInfo.size / 2f) + draggingOffsetY

    if (draggingOffsetY > 0f && pos < visible.lastIndex) {
      val nextInfo = visible[pos + 1]
      val nextShop = shopsList.firstOrNull { it.id.ifBlank { it.shopCode } == nextInfo.key }
      if (nextShop != null && nextShop.routeId == activeRoute) {
        val nextCenterY = nextInfo.offset + (nextInfo.size / 2f)
        if (draggedCenterY > nextCenterY) {
          val routeOrder = latestRouteStopIdsByRouteId[activeRoute].orEmpty()
          val swapped = swapShopOrderIds(routeOrder, currentShop.id, nextShop.id)
          if (swapped != routeOrder) {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOff = listState.firstVisibleItemScrollOffset
            latestOnStageShopStopOrder(activeRoute, swapped)
            listState.requestScrollToItem(firstIdx, firstOff)
            draggingOffsetY -= (nextInfo.size + itemSpacingPx)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            return true
          }
        }
      }
    } else if (draggingOffsetY < 0f && pos > 0) {
      val prevInfo = visible[pos - 1]
      val prevShop = shopsList.firstOrNull { it.id.ifBlank { it.shopCode } == prevInfo.key }
      if (prevShop != null && prevShop.routeId == activeRoute) {
        val prevCenterY = prevInfo.offset + (prevInfo.size / 2f)
        if (draggedCenterY < prevCenterY) {
          val routeOrder = latestRouteStopIdsByRouteId[activeRoute].orEmpty()
          val swapped = swapShopOrderIds(routeOrder, currentShop.id, prevShop.id)
          if (swapped != routeOrder) {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOff = listState.firstVisibleItemScrollOffset
            latestOnStageShopStopOrder(activeRoute, swapped)
            listState.requestScrollToItem(firstIdx, firstOff)
            draggingOffsetY += (prevInfo.size + itemSpacingPx)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            return true
          }
        }
      }
    }
    return false
  }

  LaunchedEffect(draggedShopKey, autoScrollSpeed) {
    if (draggedShopKey != null && autoScrollSpeed != 0f) {
      while (isActive && draggedShopKey != null && autoScrollSpeed != 0f) {
        val scrolled = listState.scrollBy(autoScrollSpeed)
        if (abs(scrolled) < 0.5f) break
        draggingOffsetY += scrolled
        trySwapDraggedShopStep()
        delay(16L)
      }
    }
  }

  LaunchedEffect(selectedShopId, activeTab, selectedRouteId) {
    if (selectedShopId == null || draggedShopKey != null) return@LaunchedEffect
    when (activeTab) {
      DispatchDrawerTab.SHOPS -> {
        if (selectedRoute != null) {
          val idx = selectedRouteShops.indexOfFirst { it.id == selectedShopId }
          if (idx >= 0) {
            // +1 accounts for the SelectedRouteDispatchSummaryCard header item
            listState.animateScrollToItem(idx + 1)
          }
        } else {
          val idx = directoryShops.indexOfFirst { it.id == selectedShopId }
          if (idx >= 0) {
            listState.animateScrollToItem(idx)
          }
        }
      }
      DispatchDrawerTab.UNALLOCATED -> {
        val idx = unallocatedShops.indexOfFirst { it.id == selectedShopId }
        if (idx >= 0) {
          listState.animateScrollToItem(idx)
        }
      }
      DispatchDrawerTab.MISSING_GPS -> {
        val idx = missingGpsShops.indexOfFirst { it.id == selectedShopId }
        if (idx >= 0) {
          listState.animateScrollToItem(idx)
        }
      }
    }
  }

  Surface(
    color = MaterialTheme.colorScheme.background,
    shape = RoundedCornerShape(
      topStart = if (isExpanded) 0.dp else 20.dp,
      topEnd = if (isExpanded) 0.dp else 20.dp,
    ),
    shadowElevation = if (isExpanded) 0.dp else 8.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
    ) {
      // Fixed Drawer Handle & Dispatch Sheet Header (tap to expand/hide map OR slide vertically)
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .then(drawerSlideModifier)
          .clickable(onClick = onToggleExpand)
          .padding(top = 8.dp, bottom = 6.dp)
          .testTag("drawer_header_toggle"),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier = Modifier
            .width(44.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(
              if (isExpanded) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
              } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
              }
            ),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
          ) {
            Icon(
              imageVector = Icons.Rounded.LocalShipping,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = selectedRoute?.name?.substringAfter(":")?.trim()?.ifBlank { selectedRoute.name }?.let {
                "$it Stops"
              } ?: "Shop Dispatch List",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (hasPendingOrderChanges) {
              Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                shadowElevation = 2.dp,
                modifier = Modifier
                  .size(34.dp)
                  .clip(CircleShape)
                  .clickable(onClick = onSavePendingOrderNow)
                  .testTag("drawer_header_save_order_button"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Rounded.Save,
                    contentDescription = "Save rearranged shop order",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
            Surface(
              color = if (totalUnallocatedCount > 0) MaterialTheme.semanticColors.dangerContainer else MaterialTheme.colorScheme.secondaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "$totalUnallocatedCount Unallocated",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (totalUnallocatedCount > 0) MaterialTheme.semanticColors.danger else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
            if (isExpanded) {
              Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                  .clip(RoundedCornerShape(999.dp))
                  .clickable(onClick = onToggleExpand)
                  .testTag("drawer_show_map_pill"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = "Show map and restore split view",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = "Map",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            } else {
              Icon(
                imageVector = Icons.Rounded.ExpandLess,
                contentDescription = "Expand list and hide map",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      // Fixed Segmented Tabs: Shop List / Unallocated / No GPS (also accepts vertical slide to expand/collapse)
      Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier
          .fillMaxWidth()
          .then(drawerSlideModifier)
          .padding(horizontal = 12.dp, vertical = 4.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(4.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          val primaryLabel = if (selectedRoute != null) {
            "Route Stops (${selectedRouteShops.size})"
          } else {
            "Shop List (${shops.size})"
          }
          DrawerSegmentedTab(
            label = primaryLabel,
            selected = activeTab == DispatchDrawerTab.SHOPS,
            onClick = { onSelectTab(DispatchDrawerTab.SHOPS) },
            modifier = Modifier
              .weight(1f)
              .testTag("dispatch_tab_shops"),
          )
          DrawerSegmentedTab(
            label = "Unallocated ($totalUnallocatedCount)",
            selected = activeTab == DispatchDrawerTab.UNALLOCATED,
            onClick = { onSelectTab(DispatchDrawerTab.UNALLOCATED) },
            modifier = Modifier
              .weight(1f)
              .testTag("dispatch_tab_unallocated"),
          )
          DrawerSegmentedTab(
            label = "No GPS (${missingGpsShops.size})",
            selected = activeTab == DispatchDrawerTab.MISSING_GPS,
            onClick = { onSelectTab(DispatchDrawerTab.MISSING_GPS) },
            modifier = Modifier
              .weight(1f)
              .testTag("dispatch_tab_missing_gps"),
          )
        }
      }

      // Sticky Tab Subheader (Search / Batch Assign Controls)
      if (activeTab == DispatchDrawerTab.SHOPS && selectedRoute == null) {
        StandardCompactSearchBar(
          query = shopsListQuery,
          onQueryChange = { shopsListQuery = it },
          placeholder = "Search shops in list...",
          fieldTestTag = "shops_list_search_input",
          containerColor = MaterialTheme.colorScheme.surface,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
      } else if (activeTab == DispatchDrawerTab.UNALLOCATED) {
        val unallocIdSet = remember(unallocatedShops) { unallocatedShops.map { it.id }.toSet() }
        val activeSelectedUnalloc = remember(selectedUnallocIds, unallocIdSet) {
          selectedUnallocIds.intersect(unallocIdSet)
        }
        val selectedBatchShops = remember(unallocatedShops, activeSelectedUnalloc) {
          unallocatedShops.filter { it.id in activeSelectedUnalloc }
        }
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          StandardCompactSearchBar(
            query = unallocatedQuery,
            onQueryChange = { unallocatedQuery = it },
            placeholder = "Search unallocated shops...",
            fieldTestTag = "unallocated_search_input",
            containerColor = MaterialTheme.colorScheme.surface,
          )
          if (selectedBatchShops.isNotEmpty() && routes.isNotEmpty()) {
            Card(
              shape = RoundedCornerShape(14.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
              border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("unallocated_batch_assign_bar"),
            ) {
              Column(
                modifier = Modifier.padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "Assign ${selectedBatchShops.size} selected shop(s) to:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                      .clip(RoundedCornerShape(6.dp))
                      .clickable { selectedUnallocIds = emptySet() }
                      .padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  routes.forEachIndexed { idx, route ->
                    val spec = RouteColorPalette.specForIndex(route.colorIndex)
                    val shortName = route.name.substringAfter(":").trim().ifBlank { route.name }
                    Surface(
                      color = spec.primary,
                      shape = RoundedCornerShape(9.dp),
                      modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable {
                          onBatchAssignUnallocatedToRoute(selectedBatchShops, route.id)
                          selectedUnallocIds = emptySet()
                        }
                        .testTag("batch_assign_route_${route.id}"),
                    ) {
                      Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                      ) {
                        RouteColorDot(spec = spec, size = 9.dp)
                        Text(
                          text = "R${idx + 1} $shortName",
                          style = MaterialTheme.typography.labelSmall,
                          fontWeight = FontWeight.Bold,
                          color = spec.contrastInk,
                          maxLines = 1,
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      } else if (activeTab == DispatchDrawerTab.MISSING_GPS) {
        Surface(
          color = MaterialTheme.semanticColors.dangerContainer,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
          Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.WrongLocation,
              contentDescription = null,
              tint = MaterialTheme.semanticColors.danger,
              modifier = Modifier.size(22.dp),
            )
            Column {
              Text(
                text = "${missingGpsShops.size} Stores Need GPS Coordinates",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.semanticColors.danger,
              )
              Text(
                text = "Request shopkeeper WhatsApp pin or edit shop GPS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.semanticColors.danger.copy(alpha = 0.85f),
              )
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

      if (hasPendingOrderChanges) {
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .testTag("pending_order_save_bar"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.weight(1f),
            ) {
              Icon(
                imageVector = Icons.Rounded.SwapVert,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Unsaved order (${pendingOrderRouteCount.coerceAtLeast(1)} route${if (pendingOrderRouteCount > 1) "s" else ""})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Row(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier
                  .clip(RoundedCornerShape(8.dp))
                  .clickable(onClick = onDiscardPendingOrder)
                  .testTag("inline_discard_shop_order_button"),
              ) {
                Text(
                  text = "Discard",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                )
              }
              Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                  .clip(RoundedCornerShape(8.dp))
                  .clickable(onClick = onSavePendingOrderNow)
                  .testTag("inline_save_shop_order_button"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Save,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(13.dp),
                  )
                  Text(
                    text = "Save",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                  )
                }
              }
            }
          }
        }
      } else if (canDragReorder && hasAnyReorderableRoute) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .testTag("drag_reorder_hint"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.DragIndicator,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = "Press, hold & drag any shop row to rearrange stop order",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      // Independently Scrollable Shop List (ONLY this LazyColumn scrolls, keeping top map & dropdown fixed)
      LazyColumn(
        state = listState,
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f)
          .pointerInput(canDragReorder, activeTab, selectedRouteId) {
            if (!canDragReorder) return@pointerInput
            detectDragGesturesAfterLongPress(
              onDragStart = { startOffset ->
                val hitItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                  startOffset.y >= item.offset.toFloat() &&
                    startOffset.y <= (item.offset + item.size).toFloat()
                } ?: return@detectDragGesturesAfterLongPress
                val hitShop = latestDraggableShops.firstOrNull {
                  it.id.ifBlank { it.shopCode } == hitItem.key
                } ?: return@detectDragGesturesAfterLongPress
                val routeOrder = latestRouteStopIdsByRouteId[hitShop.routeId].orEmpty()
                if (routeOrder.size <= 1) return@detectDragGesturesAfterLongPress
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                draggedShopKey = hitShop.id.ifBlank { hitShop.shopCode }
                draggedRouteId = hitShop.routeId
                draggingOffsetY = 0f
                autoScrollSpeed = 0f
              },
              onDrag = { change, dragAmount ->
                if (draggedShopKey == null) return@detectDragGesturesAfterLongPress
                change.consume()
                draggingOffsetY += dragAmount.y
                trySwapDraggedShopStep()

                val viewportHeight = listState.layoutInfo.viewportSize.height.toFloat()
                val y = change.position.y
                autoScrollSpeed = when {
                  viewportHeight <= 0f -> 0f
                  y > viewportHeight - autoScrollEdgePx -> {
                    val ratio = ((y - (viewportHeight - autoScrollEdgePx)) / autoScrollEdgePx).coerceIn(0.2f, 1f)
                    maxAutoScrollStepPx * ratio
                  }
                  y < autoScrollEdgePx -> {
                    val ratio = ((autoScrollEdgePx - y) / autoScrollEdgePx).coerceIn(0.2f, 1f)
                    -maxAutoScrollStepPx * ratio
                  }
                  else -> 0f
                }
              },
              onDragEnd = {
                val hadDrag = draggedShopKey != null
                draggedShopKey = null
                draggedRouteId = null
                draggingOffsetY = 0f
                autoScrollSpeed = 0f
                if (hadDrag && latestHasPendingOrderChanges) {
                  latestOnDragReorderFinished()
                }
              },
              onDragCancel = {
                draggedShopKey = null
                draggedRouteId = null
                draggingOffsetY = 0f
                autoScrollSpeed = 0f
              },
            )
          }
          .testTag("route_shop_list_scroll"),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
      ) {
        when (activeTab) {
          DispatchDrawerTab.SHOPS -> {
            if (selectedRoute != null) {
              item(key = "selected_route_dispatch_summary") {
                SelectedRouteDispatchSummaryCard(
                  route = selectedRoute,
                  routeShops = selectedRouteShops,
                  checkedCount = selectedRouteShops.count { it.id in checkedShopIds },
                  onEditRouteDetails = { onEditRoute(selectedRoute) },
                  onEditRouteShops = { onEditSelectedRouteShops(selectedRoute) },
                  onReorderStops = { orderedIds ->
                    onStageShopStopOrder(selectedRoute.id, orderedIds)
                    onDragReorderFinished()
                  },
                )
              }

              if (selectedRouteShops.isEmpty()) {
                item(key = "selected_route_empty") {
                  Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Text(
                        text = "No shops assigned to this route yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      Text(
                        text = "+ Add Stops",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                          .clip(RoundedCornerShape(6.dp))
                          .clickable { onEditSelectedRouteShops(selectedRoute) }
                          .padding(horizontal = 6.dp, vertical = 4.dp),
                      )
                    }
                  }
                }
              } else {
                val routeSpec = RouteColorPalette.specForIndex(selectedRoute.colorIndex)
                itemsIndexed(
                  items = selectedRouteShops,
                  key = { _, shop -> shop.id.ifBlank { shop.shopCode } },
                ) { index, shop ->
                  val itemKey = shop.id.ifBlank { shop.shopCode }
                  val isDragging = draggedShopKey == itemKey
                  ChecklistStopRowCard(
                    index = index,
                    totalCount = selectedRouteShops.size,
                    shop = shop,
                    spec = routeSpec,
                    checked = shop.id in checkedShopIds,
                    isSelectedOnMap = shop.id == selectedShopId,
                    isReorderable = canDragReorder && selectedRouteShops.size > 1,
                    isDragging = isDragging,
                    dragTranslationY = if (isDragging) draggingOffsetY else 0f,
                    onToggleChecked = { onToggleShopChecked(shop.id) },
                    onFocusShopOnMap = { onFocusShopOnMap(shop) },
                    onCall = { openDialer(context, shop.phone) },
                    onRemoveFromRoute = { onRemoveShopFromRoute(shop) },
                  )
                }
              }
            } else {
              if (directoryShops.isEmpty()) {
                item(key = "all_shops_empty") {
                  Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Column(
                      modifier = Modifier.padding(14.dp),
                      verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Text(
                        text = if (shopsListQuery.isNotBlank()) "No shops match \"$shopsListQuery\"." else "No active shops found.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      if (routes.isEmpty()) {
                        Button(
                          onClick = onCreateNewRoute,
                          shape = RoundedCornerShape(12.dp),
                          modifier = Modifier.testTag("create_new_route_button"),
                        ) {
                          Icon(Icons.Rounded.AddCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                          Spacer(modifier = Modifier.width(6.dp))
                          Text("Create New Delivery Route")
                        }
                      }
                    }
                  }
                }
              } else {
                itemsIndexed(
                  items = directoryShops,
                  key = { _, shop -> shop.id.ifBlank { shop.shopCode } },
                ) { index, shop ->
                  val shopRoute = routeMap[shop.routeId]
                  val spec = shopRoute?.let { RouteColorPalette.specForIndex(it.colorIndex) }
                  val routeStopIds = shopRoute?.let { routeStopIdsByRouteId[it.id] }.orEmpty()
                  val stopIndexInRoute = routeStopIds.indexOf(shop.id)
                  val itemKey = shop.id.ifBlank { shop.shopCode }
                  val isDragging = draggedShopKey == itemKey
                  AllShopsDirectoryRowCard(
                    displayNumber = index + 1,
                    shop = shop,
                    route = shopRoute,
                    spec = spec,
                    stopIndexInRoute = stopIndexInRoute,
                    routeStopCount = routeStopIds.size,
                    isSelected = shop.id == selectedShopId,
                    isReorderable = canDragReorder && shopRoute != null && routeStopIds.size > 1 && stopIndexInRoute >= 0,
                    isDragging = isDragging,
                    dragTranslationY = if (isDragging) draggingOffsetY else 0f,
                    onSelectShop = { onFocusShopOnMap(shop) },
                    onCall = { openDialer(context, shop.phone) },
                  )
                }
              }
            }
          }

          DispatchDrawerTab.UNALLOCATED -> {
            val unallocIdSet = unallocatedShops.map { it.id }.toSet()
            val activeSelectedUnalloc = selectedUnallocIds.intersect(unallocIdSet)
            val routeStopCounts = routes.associate { r -> r.id to shops.count { it.routeId == r.id } }

            if (unallocatedShops.isEmpty()) {
              item(key = "unallocated_empty") {
                Card(
                  shape = RoundedCornerShape(14.dp),
                  colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                  elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = "All active shops are assigned to delivery routes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                  )
                }
              }
            } else {
              items(
                items = unallocatedShops,
                key = { it.id.ifBlank { it.shopCode } },
              ) { shop ->
                val isChecked = shop.id in activeSelectedUnalloc
                val isHighlighted = shop.id == selectedShopId || isChecked
                Card(
                  shape = RoundedCornerShape(14.dp),
                  colors = CardDefaults.cardColors(
                    containerColor = when {
                      shop.id == selectedShopId -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                      isChecked -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                      else -> MaterialTheme.colorScheme.surface
                    },
                  ),
                  border = BorderStroke(
                    width = if (isHighlighted) 1.8.dp else 1.dp,
                    color = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                  ),
                  elevation = CardDefaults.cardElevation(defaultElevation = if (isHighlighted) 4.dp else 2.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onFocusShopOnMap(shop) }
                    .testTag("unallocated_shop_card_${shop.shopCode}"),
                ) {
                  Column(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                      ) {
                        Checkbox(
                          checked = isChecked,
                          onCheckedChange = { checked ->
                            selectedUnallocIds = if (checked) {
                              selectedUnallocIds + shop.id
                            } else {
                              selectedUnallocIds - shop.id
                            }
                          },
                          colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary),
                          modifier = Modifier.testTag("unalloc_check_${shop.shopCode}"),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                          Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                          ) {
                            Text(
                              text = shop.name,
                              style = MaterialTheme.typography.titleSmall,
                              fontWeight = if (shop.id == selectedShopId) FontWeight.Bold else FontWeight.SemiBold,
                              color = MaterialTheme.colorScheme.onSurface,
                              maxLines = 1,
                              overflow = TextOverflow.Ellipsis,
                              modifier = Modifier.weight(1f, fill = false),
                            )
                            if (shop.id == selectedShopId) {
                              Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(999.dp),
                              ) {
                                Text(
                                  text = "Selected",
                                  style = MaterialTheme.typography.labelSmall,
                                  fontWeight = FontWeight.Bold,
                                  color = MaterialTheme.colorScheme.onPrimary,
                                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                              }
                            }
                          }
                          Text(
                            text = "${shop.address} • ${shop.phone}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                          Text(
                            text = "Unallocated • ${shop.shopCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.semanticColors.danger,
                          )
                        }
                      }
                      Spacer(modifier = Modifier.width(6.dp))
                      Surface(
                        color = if (shop.id == selectedShopId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier
                          .height(34.dp)
                          .clip(RoundedCornerShape(9.dp))
                          .clickable { onFocusShopOnMap(shop) }
                          .testTag("unalloc_focus_map_${shop.shopCode}"),
                      ) {
                        Row(
                          modifier = Modifier.padding(horizontal = 9.dp),
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                          Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = "Locate ${shop.name} on map",
                            tint = if (shop.id == selectedShopId) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                          )
                          Text(
                            text = "Map",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (shop.id == selectedShopId) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                          )
                        }
                      }
                    }

                    // Inline 1-Tap Route Assignment Pills directly inside the Unallocated card
                    Column(
                      modifier = Modifier.padding(start = 10.dp),
                      verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                      Text(
                        text = if (routes.isEmpty()) "No routes created yet" else "Allocate directly to route:",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      if (routes.isEmpty()) {
                        Surface(
                          color = MaterialTheme.colorScheme.primary,
                          shape = RoundedCornerShape(9.dp),
                          modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable(onClick = onCreateNewRoute),
                        ) {
                          Box(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                          ) {
                            Text(
                              text = "+ Create New Route",
                              style = MaterialTheme.typography.labelSmall,
                              fontWeight = FontWeight.Bold,
                              color = MaterialTheme.colorScheme.onPrimary,
                            )
                          }
                        }
                      } else {
                        Row(
                          modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                          horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                          routes.forEachIndexed { idx, route ->
                            val spec = RouteColorPalette.specForIndex(route.colorIndex)
                            val count = routeStopCounts[route.id] ?: 0
                            val cleanName = route.name.substringAfter(":").trim().ifBlank { route.name }
                            Surface(
                              color = spec.primary.copy(alpha = 0.14f),
                              shape = RoundedCornerShape(9.dp),
                              border = BorderStroke(1.dp, spec.primary.copy(alpha = 0.65f)),
                              modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable {
                                  selectedUnallocIds = selectedUnallocIds - shop.id
                                  onAssignShopToRoute(shop, route.id)
                                }
                                .testTag("unalloc_assign_${shop.shopCode}_${route.id}"),
                            ) {
                              Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                              ) {
                                RouteColorDot(spec = spec, size = 9.dp)
                                Text(
                                  text = "+ R${idx + 1} $cleanName ($count)",
                                  style = MaterialTheme.typography.labelSmall,
                                  fontWeight = FontWeight.Bold,
                                  color = MaterialTheme.colorScheme.onSurface,
                                  maxLines = 1,
                                )
                              }
                            }
                          }
                        }
                      }
                    }
                  }
                }
              }

              item(key = "smart_route_optimizer_footer") {
                Card(
                  shape = RoundedCornerShape(14.dp),
                  colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                  elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                      modifier = Modifier.weight(1f),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(22.dp),
                      )
                      Column {
                        Text(
                          text = "Smart Route Optimizer",
                          style = MaterialTheme.typography.labelLarge,
                          fontWeight = FontWeight.Bold,
                          color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                          text = "Auto-assign remaining ${unallocatedShops.size} stops",
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        )
                      }
                    }
                    Surface(
                      color = MaterialTheme.colorScheme.secondary,
                      shape = RoundedCornerShape(9.dp),
                      modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onAutoGroupUnallocated(unallocatedShops) }
                        .testTag("auto_group_unallocated_button"),
                    ) {
                      Box(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                      ) {
                        Text(
                          text = "Auto Group",
                          style = MaterialTheme.typography.labelSmall,
                          fontWeight = FontWeight.Bold,
                          color = MaterialTheme.colorScheme.onSecondary,
                        )
                      }
                    }
                  }
                }
              }
            }
          }

          DispatchDrawerTab.MISSING_GPS -> {
            if (missingGpsShops.isEmpty()) {
              item(key = "missing_gps_empty") {
                Card(
                  shape = RoundedCornerShape(14.dp),
                  colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                  elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = "All active shops already have real GPS coordinates locked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                  )
                }
              }
            } else {
              items(
                items = missingGpsShops,
                key = { it.id.ifBlank { it.shopCode } },
              ) { shop ->
                val isSelected = shop.id == selectedShopId
                Card(
                  shape = RoundedCornerShape(14.dp),
                  colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                  ),
                  border = BorderStroke(
                    width = if (isSelected) 1.8.dp else 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                  ),
                  elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 4.dp else 2.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onFocusShopOnMap(shop) },
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = shop.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = shop.address,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                      color = MaterialTheme.colorScheme.secondaryContainer,
                      shape = RoundedCornerShape(9.dp),
                      modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable {
                          openWhatsApp(
                            context,
                            shop.phone,
                            "Please share live GPS location pin for ${shop.name} (${shop.shopCode}) for Homely by Homie dispatch.",
                          )
                        },
                    ) {
                      Box(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                      ) {
                        Text(
                          text = "Request GPS",
                          style = MaterialTheme.typography.labelSmall,
                          fontWeight = FontWeight.Bold,
                          color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SelectedRouteDispatchSummaryCard(
  route: DeliveryRoute,
  routeShops: List<Shop>,
  checkedCount: Int,
  onEditRouteDetails: () -> Unit,
  onEditRouteShops: () -> Unit,
  onReorderStops: (List<String>) -> Unit,
) {
  val context = LocalContext.current
  val spec = RouteColorPalette.specForIndex(route.colorIndex)
  val assignedCount = routeShops.size
  val pct = if (route.maxCrates > 0) {
    ((assignedCount.toFloat() / route.maxCrates.toFloat()) * 100f).roundToInt().coerceAtLeast(0)
  } else 0
  val progress = if (route.maxCrates > 0) {
    (assignedCount.toFloat() / route.maxCrates.toFloat()).coerceIn(0f, 1f)
  } else 0f

  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    border = BorderStroke(1.2.dp, spec.primary.copy(alpha = 0.55f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("selected_route_checklist_panel"),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          RouteColorDot(spec = spec, size = 14.dp)
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "${route.name} • Dispatch Info",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = if (routeShops.size > 1) {
                "${routeShops.size} stops (1→${routeShops.size}) • $checkedCount verified"
              } else {
                "${routeShops.size} stops assigned • $checkedCount verified"
              },
              style = MaterialTheme.typography.labelSmall,
              color = spec.primary,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val hasGpsStops = routeShops.count { it.latitude != 0.0 || it.longitude != 0.0 } >= 2
          if (routeShops.size > 1 && hasGpsStops) {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                  val ordered = nearestNeighborOrder(routeShops)
                  onReorderStops(ordered.map { s -> s.id })
                }
                .testTag("route_optimize_order_button"),
            ) {
              Text(
                text = "Nearest",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
              )
            }
          }
          Surface(
            color = spec.primary,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .clip(RoundedCornerShape(8.dp))
              .clickable(onClick = onEditRouteShops)
              .testTag("manage_route_stops_button"),
          ) {
            Text(
              text = "Edit Stops",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = spec.contrastInk,
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            )
          }
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = CircleShape,
            modifier = Modifier
              .size(30.dp)
              .clip(CircleShape)
              .clickable(onClick = onEditRouteDetails)
              .testTag("edit_route_${route.id}"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Edit route & driver details",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${route.driverName} • ${route.vehicle}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "$assignedCount / ${route.maxCrates} Crates ($pct%)",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = spec.primary,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${route.stagingBay} • ${route.dispatchWindow}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (route.driverPhone.isNotBlank()) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .clip(RoundedCornerShape(8.dp))
              .clickable { openDialer(context, route.driverPhone) },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Call,
                contentDescription = "Call driver ${route.driverName}",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(12.dp),
              )
              Text(
                text = "Driver",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
          }
        }
      }

      RouteProgressBar(
        progress = progress.coerceAtLeast(if (assignedCount > 0) 0.05f else 0f),
        spec = spec,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
          .fillMaxWidth()
          .height(6.dp),
      )
    }
  }
}

@Composable
private fun ChecklistStopRowCard(
  index: Int,
  totalCount: Int,
  shop: Shop,
  spec: com.example.ui.theme.RouteColorSpec,
  checked: Boolean,
  isSelectedOnMap: Boolean,
  isReorderable: Boolean,
  isDragging: Boolean,
  dragTranslationY: Float,
  onToggleChecked: () -> Unit,
  onFocusShopOnMap: () -> Unit,
  onCall: () -> Unit,
  onRemoveFromRoute: () -> Unit,
) {
  Surface(
    color = when {
      isDragging -> spec.primary.copy(alpha = 0.22f)
      isSelectedOnMap -> spec.primary.copy(alpha = 0.16f)
      else -> MaterialTheme.colorScheme.surface
    },
    shape = RoundedCornerShape(12.dp),
    shadowElevation = when {
      isDragging -> 10.dp
      isSelectedOnMap -> 4.dp
      else -> 1.dp
    },
    border = BorderStroke(
      width = if (isDragging || isSelectedOnMap) 2.dp else 1.dp,
      color = if (isDragging || isSelectedOnMap) spec.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
    ),
    modifier = Modifier
      .fillMaxWidth()
      .zIndex(if (isDragging) 1f else 0f)
      .graphicsLayer {
        if (isDragging) {
          translationY = dragTranslationY
          scaleX = 1.02f
          scaleY = 1.02f
        }
      }
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onFocusShopOnMap)
      .testTag("checklist_shop_${shop.shopCode}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 4.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Checkbox(
        checked = checked,
        onCheckedChange = { onToggleChecked() },
        colors = CheckboxDefaults.colors(checkedColor = spec.primary),
      )
      Surface(
        color = if (isSelectedOnMap || isDragging) spec.primary else spec.primary.copy(alpha = 0.14f),
        shape = CircleShape,
        modifier = Modifier.size(28.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Text(
            text = "${index + 1}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (isSelectedOnMap || isDragging) spec.contrastInk else spec.primary,
          )
        }
      }
      Spacer(modifier = Modifier.width(8.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = shop.name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isSelectedOnMap || isDragging) FontWeight.Bold else FontWeight.SemiBold,
            textDecoration = if (checked) TextDecoration.LineThrough else null,
            color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (isSelectedOnMap && !isDragging) {
            Surface(
              color = spec.primary,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "Selected",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = spec.contrastInk,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
              )
            }
          }
        }
        Text(
          text = "${shop.shopCode} • ${shop.address}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (isReorderable && totalCount > 1) {
        Icon(
          imageVector = Icons.Rounded.DragIndicator,
          contentDescription = "Hold and drag ${shop.name} to reorder",
          tint = if (isDragging) spec.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
          modifier = Modifier
            .padding(horizontal = 4.dp)
            .size(20.dp)
            .semantics(mergeDescendants = true) {}
            .testTag("drag_handle_${shop.shopCode}"),
        )
      }
      Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = CircleShape,
        modifier = Modifier
          .size(30.dp)
          .clip(CircleShape)
          .clickable(onClick = onCall),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Rounded.Call,
            contentDescription = "Call ${shop.name}",
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(15.dp),
          )
        }
      }
      Spacer(modifier = Modifier.width(4.dp))
      Surface(
        color = MaterialTheme.semanticColors.dangerContainer,
        shape = CircleShape,
        modifier = Modifier
          .size(30.dp)
          .clip(CircleShape)
          .clickable(onClick = onRemoveFromRoute),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Rounded.RemoveCircleOutline,
            contentDescription = "Remove ${shop.name} from route",
            tint = MaterialTheme.semanticColors.danger,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun AllShopsDirectoryRowCard(
  displayNumber: Int,
  shop: Shop,
  route: DeliveryRoute?,
  spec: com.example.ui.theme.RouteColorSpec?,
  stopIndexInRoute: Int,
  routeStopCount: Int,
  isSelected: Boolean,
  isReorderable: Boolean,
  isDragging: Boolean,
  dragTranslationY: Float,
  onSelectShop: () -> Unit,
  onCall: () -> Unit,
) {
  val accentColor = spec?.primary ?: MaterialTheme.colorScheme.primary
  Surface(
    color = when {
      isDragging -> accentColor.copy(alpha = 0.2f)
      isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
      else -> MaterialTheme.colorScheme.surface
    },
    shape = RoundedCornerShape(14.dp),
    shadowElevation = when {
      isDragging -> 10.dp
      isSelected -> 4.dp
      else -> 1.5.dp
    },
    border = BorderStroke(
      width = if (isDragging || isSelected) 2.dp else 1.dp,
      color = if (isDragging || isSelected) accentColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
    ),
    modifier = Modifier
      .fillMaxWidth()
      .zIndex(if (isDragging) 1f else 0f)
      .graphicsLayer {
        if (isDragging) {
          translationY = dragTranslationY
          scaleX = 1.02f
          scaleY = 1.02f
        }
      }
      .clip(RoundedCornerShape(14.dp))
      .clickable(onClick = onSelectShop)
      .testTag("shop_list_item_${shop.shopCode}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        color = if (isSelected || isDragging) accentColor else (spec?.primary?.copy(alpha = 0.14f) ?: MaterialTheme.colorScheme.surfaceVariant),
        shape = CircleShape,
        modifier = Modifier.size(30.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Text(
            text = "$displayNumber",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (isSelected || isDragging) (spec?.contrastInk ?: MaterialTheme.colorScheme.onPrimary) else (spec?.primary ?: MaterialTheme.colorScheme.onSurfaceVariant),
          )
        }
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = shop.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (isSelected && !isDragging) {
            Surface(
              color = accentColor,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "Selected",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = spec?.contrastInk ?: MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
              )
            }
          }
        }

        Text(
          text = "${shop.shopCode} • ${shop.address}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            color = spec?.primary?.copy(alpha = 0.14f) ?: MaterialTheme.semanticColors.dangerContainer,
            shape = RoundedCornerShape(999.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              if (spec != null) {
                RouteColorDot(spec = spec, size = 8.dp)
              }
              val routeShortName = route?.name?.substringAfter(":")?.trim()?.ifBlank { route.name }
              val pillText = when {
                routeShortName == null -> "Unallocated"
                routeStopCount > 1 && stopIndexInRoute >= 0 -> "$routeShortName • #${stopIndexInRoute + 1}"
                else -> routeShortName
              }
              Text(
                text = pillText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = spec?.primary ?: MaterialTheme.semanticColors.danger,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      if (isReorderable && route != null && routeStopCount > 1 && stopIndexInRoute >= 0) {
        Icon(
          imageVector = Icons.Rounded.DragIndicator,
          contentDescription = "Hold and drag ${shop.name} to reorder",
          tint = if (isDragging) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
          modifier = Modifier
            .size(22.dp)
            .semantics(mergeDescendants = true) {}
            .testTag("drag_handle_${shop.shopCode}"),
        )
      }

      Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = CircleShape,
        modifier = Modifier
          .size(32.dp)
          .clip(CircleShape)
          .clickable(onClick = onCall),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Rounded.Call,
            contentDescription = "Call ${shop.name}",
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(15.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun DrawerSegmentedTab(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
    shape = RoundedCornerShape(9.dp),
    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)) else null,
    shadowElevation = if (selected) 2.dp else 0.dp,
    modifier = modifier
      .height(36.dp)
      .clip(RoundedCornerShape(9.dp))
      .clickable(onClick = onClick),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 4.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditRouteBottomSheet(
  initialRoute: DeliveryRoute?,
  usedColorIndices: Set<Int>,
  assignedCratesCount: Int,
  nextRouteNumber: Int,
  activeHubId: String = HubCatalog.DEFAULT_HUB_ID,
  activeHubCode: String = HubCatalog.DEFAULT_HUB_CODE,
  onDismiss: () -> Unit,
  onSaveRoute: (DeliveryRoute) -> Unit,
) {
  val isCreate = initialRoute == null
  val defaultColorIndex = remember(initialRoute, usedColorIndices) {
    initialRoute?.colorIndex ?: RouteColorPalette.nextUnusedColorIndex(usedColorIndices)
  }
  val defaultPreset = remember(nextRouteNumber) {
    vehiclePresets[nextRouteNumber % vehiclePresets.size]
  }
  val initialVehicleSummary = remember(initialRoute?.vehicle, defaultPreset) {
    parseVehicleSummary(initialRoute?.vehicle ?: defaultPreset.first)
  }

  var routeName by remember {
    mutableStateOf(
      initialRoute?.name ?: "Route $nextRouteNumber: New Corridor"
    )
  }
  var vehicleModel by remember { mutableStateOf(initialVehicleSummary.modelName) }
  var vehicleNumber by remember { mutableStateOf(initialVehicleSummary.plateNumber) }
  var vehicleDetails by remember { mutableStateOf(initialVehicleSummary.extraDetails) }
  var maxCratesText by remember {
    mutableStateOf((initialRoute?.maxCrates ?: defaultPreset.second).toString())
  }
  var driverName by remember {
    mutableStateOf(initialRoute?.driverName ?: "Anand V.")
  }
  var driverPhone by remember {
    mutableStateOf(initialRoute?.driverPhone ?: "+91 98450 99887")
  }
  var stagingBay by remember {
    mutableStateOf(initialRoute?.stagingBay ?: stagingBayPresets[nextRouteNumber % stagingBayPresets.size])
  }
  var dispatchWindow by remember {
    mutableStateOf(initialRoute?.dispatchWindow ?: "06:30 AM – 10:30 AM")
  }
  var selectedColorIndex by remember { mutableIntStateOf(defaultColorIndex) }
  var vehicleDropdownOpen by remember { mutableStateOf(false) }
  var bayDropdownOpen by remember { mutableStateOf(false) }

  val maxCrates = maxCratesText.trim().toIntOrNull()?.coerceIn(1, 500) ?: 35
  val colorSpec = RouteColorPalette.specForIndex(selectedColorIndex)
  val loadPct = if (maxCrates > 0) ((assignedCratesCount.toFloat() / maxCrates) * 100f).roundToInt() else 0
  val loadProgress = if (maxCrates > 0) (assignedCratesCount.toFloat() / maxCrates).coerceIn(0f, 1f) else 0f

  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (isCreate) "CREATE DELIVERY ROUTE" else "EDIT ROUTE, VEHICLE & DRIVER",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = routeName.ifBlank { "New Route" },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = CircleShape,
          modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onDismiss),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f, fill = false)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Inventory2,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.secondary,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = "Crate Load Capacity",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Text(
                text = "$assignedCratesCount / $maxCrates Crates ($loadPct%)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = colorSpec.primary,
              )
            }
            RouteProgressBar(
              progress = loadProgress.coerceAtLeast(if (assignedCratesCount > 0) 0.05f else 0f),
              spec = colorSpec,
              trackColor = MaterialTheme.colorScheme.surface,
              modifier = Modifier
                .fillMaxWidth()
                .height(9.dp),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = if (colorSpec.isCombination) "Overflow Combination Pattern" else "Palette Color",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = colorSpec.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colorSpec.primary,
              )
            }
          }
        }

        OutlinedTextField(
          value = routeName,
          onValueChange = { routeName = it },
          label = { Text("Route Name") },
          leadingIcon = {
            Icon(Icons.AutoMirrored.Rounded.AltRoute, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("modal_route_name_input"),
        )

        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.DirectionsCar,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = "Vehicle Details",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }

              Box {
                Surface(
                  color = MaterialTheme.colorScheme.primaryContainer,
                  shape = RoundedCornerShape(999.dp),
                  modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { vehicleDropdownOpen = true }
                    .testTag("modal_vehicle_preset_button"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Text(
                      text = "Load Preset",
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Icon(
                      imageVector = Icons.Rounded.UnfoldMore,
                      contentDescription = "Choose vehicle preset",
                      tint = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.size(14.dp),
                    )
                  }
                }
                DropdownMenu(
                  expanded = vehicleDropdownOpen,
                  onDismissRequest = { vehicleDropdownOpen = false },
                  modifier = Modifier
                    .widthIn(min = 220.dp, max = 300.dp)
                    .heightIn(max = 240.dp),
                ) {
                  vehiclePresets.forEach { (vehName, cap) ->
                    val presetSummary = parseVehicleSummary(vehName)
                    CompactDropdownMenuItem(
                      text = "$vehName • Cap: $cap Crates",
                      selected = vehicleNumber.equals(presetSummary.plateNumber, ignoreCase = true),
                      onClick = {
                        vehicleModel = presetSummary.modelName
                        vehicleNumber = presetSummary.plateNumber
                        vehicleDetails = presetSummary.extraDetails
                        maxCratesText = cap.toString()
                        vehicleDropdownOpen = false
                      },
                    )
                  }
                }
              }
            }

            OutlinedTextField(
              value = vehicleModel,
              onValueChange = { vehicleModel = it },
              label = { Text("Vehicle Model / Name") },
              placeholder = { Text("e.g., Tata Ace Gold, Bolero Pickup") },
              leadingIcon = {
                Icon(Icons.Rounded.LocalShipping, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              },
              singleLine = true,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("modal_vehicle_model_input"),
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = vehicleNumber,
                onValueChange = { input ->
                  vehicleNumber = input.uppercase(Locale.US)
                },
                label = { Text("Vehicle Number") },
                placeholder = { Text("KL-07-CD-4190") },
                leadingIcon = {
                  Icon(Icons.Rounded.Pin, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .weight(1.35f)
                  .testTag("modal_vehicle_number_input"),
              )
              OutlinedTextField(
                value = maxCratesText,
                onValueChange = { raw ->
                  val digits = raw.filter { it.isDigit() }.take(3)
                  maxCratesText = digits
                },
                label = { Text("Max Crates") },
                placeholder = { Text("35") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .weight(0.85f)
                  .testTag("modal_vehicle_capacity_input"),
              )
            }

            OutlinedTextField(
              value = vehicleDetails,
              onValueChange = { vehicleDetails = it },
              label = { Text("Vehicle Details / Body & Notes") },
              placeholder = { Text("e.g., Covered Mini Truck, Reefer, Permit info") },
              leadingIcon = {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
              },
              singleLine = true,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("modal_vehicle_details_input"),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = driverName,
            onValueChange = { driverName = it },
            label = { Text("Driver Name") },
            leadingIcon = {
              Icon(Icons.Rounded.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .weight(1f)
              .testTag("modal_driver_name_input"),
          )
          OutlinedTextField(
            value = driverPhone,
            onValueChange = { driverPhone = it },
            label = { Text("Driver Contact") },
            leadingIcon = {
              Icon(Icons.Rounded.Call, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .weight(1f)
              .testTag("modal_driver_phone_input"),
          )
        }

        com.example.driver.DriverAccessSection(route = initialRoute, driverName = driverName)

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(modifier = Modifier.weight(1f)) {
            OutlinedTextField(
              value = stagingBay,
              onValueChange = { stagingBay = it },
              label = { Text("Staging Bay") },
              leadingIcon = {
                Icon(Icons.Rounded.Warehouse, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
              },
              trailingIcon = {
                Icon(
                  imageVector = Icons.Rounded.ArrowDropDown,
                  contentDescription = "Choose staging bay",
                  modifier = Modifier
                    .clip(CircleShape)
                    .clickable { bayDropdownOpen = true },
                )
              },
              singleLine = true,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("modal_staging_bay_input"),
            )
            DropdownMenu(
              expanded = bayDropdownOpen,
              onDismissRequest = { bayDropdownOpen = false },
              modifier = Modifier
                .widthIn(min = 190.dp, max = 280.dp)
                .heightIn(max = 240.dp),
            ) {
              stagingBayPresets.forEach { bay ->
                CompactDropdownMenuItem(
                  text = bay,
                  selected = stagingBay == bay,
                  onClick = {
                    stagingBay = bay
                    bayDropdownOpen = false
                  },
                )
              }
            }
          }

          OutlinedTextField(
            value = dispatchWindow,
            onValueChange = { dispatchWindow = it },
            label = { Text("Dispatch Window") },
            leadingIcon = {
              Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .weight(1f)
              .testTag("modal_dispatch_window_input"),
          )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Route Color / Combination (${colorSpec.label})",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          val displayPresets = remember(selectedColorIndex) {
            val base = RouteColorPalette.allPresets.take(25)
            val current = RouteColorPalette.specForIndex(selectedColorIndex)
            if (base.any { it.index == current.index }) base else base + current
          }
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            displayPresets.forEach { preset ->
              val isPicked = selectedColorIndex == preset.index
              Surface(
                color = if (isPicked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                shape = CircleShape,
                border = BorderStroke(
                  width = if (isPicked) 2.5.dp else 1.dp,
                  color = if (isPicked) preset.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                ),
                modifier = Modifier
                  .size(38.dp)
                  .clip(CircleShape)
                  .clickable { selectedColorIndex = preset.index }
                  .testTag("color_swatch_${preset.index}"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  RouteColorDot(spec = preset, size = 22.dp)
                }
              }
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onDismiss),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = "Cancel",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }

        Button(
          onClick = {
            val safeName = routeName.trim().ifBlank { "Route $nextRouteNumber" }
            val slug = safeName.uppercase().replace(Regex("[^A-Z0-9]+"), "-").trim('-').take(20)
            val resolvedHubId = initialRoute?.hubId?.takeIf { it.isNotBlank() } ?: activeHubId
            val hubPrefix = if (HubCatalog.belongsToHub(resolvedHubId, HubCatalog.DEFAULT_HUB_ID)) {
              ""
            } else {
              "${HubCatalog.sanitizeDocId(activeHubCode).uppercase()}-"
            }
            val generatedId = initialRoute?.id ?: buildString {
              append(hubPrefix)
              append("R")
              append(nextRouteNumber.toString().padStart(2, '0'))
              append("-")
              append(slug.ifBlank { "ROUTE-$nextRouteNumber" })
            }
            val formattedVehicle = formatVehicleSummary(
              modelName = vehicleModel,
              plateNumber = vehicleNumber,
              extraDetails = vehicleDetails,
            )
            onSaveRoute(
              DeliveryRoute(
                id = generatedId,
                name = safeName,
                vehicle = formattedVehicle,
                maxCrates = maxCrates,
                driverName = driverName.trim().ifBlank { "Field Driver" },
                driverPhone = driverPhone.trim(),
                dispatchWindow = dispatchWindow.trim(),
                stagingBay = stagingBay.trim().ifBlank { "Central Dock" },
                colorIndex = selectedColorIndex,
                isActive = initialRoute?.isActive ?: true,
                stopOrderIds = initialRoute?.stopOrderIds.orEmpty(),
                hubId = resolvedHubId,
              )
            )
          },
          shape = RoundedCornerShape(12.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier
            .weight(2f)
            .height(48.dp)
            .testTag("save_route_modal_button"),
        ) {
          Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "Save Route",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditRouteShopsSheet(
  route: DeliveryRoute,
  allShops: List<Shop>,
  onDismiss: () -> Unit,
  onApplyChanges: (toAssignIds: List<String>, toUnassignIds: List<String>, orderedStopIds: List<String>) -> Unit,
) {
  val spec = RouteColorPalette.specForIndex(route.colorIndex)
  var query by remember { mutableStateOf("") }
  val selectedShopIds = remember(route.id, allShops) {
    mutableStateListOf<String>().apply {
      addAll(
        RoutesCatalog.sortShopsByRouteSequence(
          allShops.filter { it.routeId == route.id },
          route,
        ).map { it.id },
      )
    }
  }

  val shopMap = remember(allShops) { allShops.associateBy { it.id } }
  val filtered = remember(allShops, selectedShopIds.toList(), query) {
    val q = query.trim().lowercase()
    val matches: (Shop) -> Boolean = { s ->
      q.isEmpty() ||
        s.name.lowercase().contains(q) ||
        s.shopCode.lowercase().contains(q) ||
        s.address.lowercase().contains(q)
    }
    val selectedOrdered = selectedShopIds.mapNotNull { shopMap[it] }.filter(matches)
    val selectedSet = selectedShopIds.toSet()
    val unselected = allShops.filter { it.id !in selectedSet && matches(it) }
    selectedOrdered + unselected
  }

  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          RouteColorDot(spec = spec, size = 16.dp)
          Column {
            Text(
              text = "EDIT & REORDER ROUTE STOPS",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = spec.primary,
            )
            Text(
              text = "${route.name} (${selectedShopIds.size} selected)",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = CircleShape,
          modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onDismiss),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, contentDescription = "Close")
          }
        }
      }

      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text("Search shop to add/remove from route...") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 6.dp),
      )

      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 380.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        items(filtered, key = { it.id.ifBlank { it.shopCode } }) { shop ->
          val selectedIndex = selectedShopIds.indexOf(shop.id)
          val checked = selectedIndex >= 0
          Surface(
            color = if (checked) {
              MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
              MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .clickable {
                if (checked) selectedShopIds.remove(shop.id) else selectedShopIds.add(shop.id)
              },
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = checked,
                onCheckedChange = { isNowChecked ->
                  if (isNowChecked && shop.id !in selectedShopIds) {
                    selectedShopIds.add(shop.id)
                  } else if (!isNowChecked) {
                    selectedShopIds.remove(shop.id)
                  }
                },
                colors = CheckboxDefaults.colors(checkedColor = spec.primary),
              )
              if (checked) {
                Surface(
                  color = spec.primary,
                  shape = CircleShape,
                  modifier = Modifier.size(24.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(
                      text = "${selectedIndex + 1}",
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = spec.contrastInk,
                    )
                  }
                }
                Spacer(modifier = Modifier.width(8.dp))
              }
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = shop.name,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp),
                  )
                  Text(
                    text = "${shop.shopCode} • Currently: ${shop.routeId.substringBefore("-")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              if (checked && selectedShopIds.size > 1) {
                Surface(
                  color = MaterialTheme.colorScheme.surfaceVariant,
                  shape = CircleShape,
                  modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(enabled = selectedIndex > 0) {
                      if (selectedIndex > 0) {
                        val moved = selectedShopIds.removeAt(selectedIndex)
                        selectedShopIds.add(selectedIndex - 1, moved)
                      }
                    }
                    .testTag("sheet_move_up_${shop.shopCode}"),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = Icons.Rounded.KeyboardArrowUp,
                      contentDescription = "Move ${shop.name} earlier",
                      tint = if (selectedIndex > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
                Spacer(modifier = Modifier.width(4.dp))
                Surface(
                  color = MaterialTheme.colorScheme.surfaceVariant,
                  shape = CircleShape,
                  modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(enabled = selectedIndex < selectedShopIds.lastIndex) {
                      if (selectedIndex in 0 until selectedShopIds.lastIndex) {
                        val moved = selectedShopIds.removeAt(selectedIndex)
                        selectedShopIds.add(selectedIndex + 1, moved)
                      }
                    }
                    .testTag("sheet_move_down_${shop.shopCode}"),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = Icons.Rounded.KeyboardArrowDown,
                      contentDescription = "Move ${shop.name} later",
                      tint = if (selectedIndex < selectedShopIds.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .weight(1f)
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onDismiss),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text("Cancel", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
          }
        }

        Button(
          onClick = {
            val originallyInRoute = allShops.filter { it.routeId == route.id }.map { it.id }.toSet()
            val orderedSelected = selectedShopIds.toList()
            val targetSet = orderedSelected.toSet()
            val toAssign = orderedSelected.filter { it !in originallyInRoute }
            val toUnassign = originallyInRoute.filter { it !in targetSet }
            onApplyChanges(toAssign, toUnassign, orderedSelected)
          },
          shape = RoundedCornerShape(12.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier
            .weight(2f)
            .height(46.dp)
            .testTag("apply_route_shops_button"),
        ) {
          Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Apply Route Stops", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}

private fun nearestNeighborOrder(shops: List<Shop>): List<Shop> {
  if (shops.size <= 2) return shops
  val withGps = shops.filter { it.latitude != 0.0 || it.longitude != 0.0 }.toMutableList()
  val withoutGps = shops.filter { it.latitude == 0.0 && it.longitude == 0.0 }
  if (withGps.size <= 1) return shops

  val result = mutableListOf<Shop>()
  var current = withGps.removeAt(0)
  result.add(current)
  while (withGps.isNotEmpty()) {
    val nextIdx = withGps.indices.minByOrNull { idx ->
      val cand = withGps[idx]
      haversineDistanceMeters(current.latitude, current.longitude, cand.latitude, cand.longitude)
    } ?: 0
    current = withGps.removeAt(nextIdx)
    result.add(current)
  }
  return result + withoutGps
}
