package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DeliveryRoute
import com.example.data.model.HubCatalog
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatus
import com.example.data.model.RoutesCatalog
import com.example.data.model.Shop
import com.example.ui.components.HomelyModuleTopBar
import com.example.ui.components.StandardCompactSearchBar
import com.example.ui.components.StandardEmptyStateCard
import com.example.ui.components.StandardFilterChip
import com.example.ui.components.StandardRouteDropdown
import com.example.ui.components.formatInr
import com.example.ui.theme.semanticColors

enum class OrderHistoryFilter(val label: String, val tagSuffix: String) {
  ALL("All", "all"),
  DELIVERED("Delivered", "delivered"),
  UNDELIVERED("Undelivered", "undelivered"),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OrderHistoryScreen(
  orders: List<OrderRecord>,
  shops: List<Shop>,
  routes: List<DeliveryRoute> = RoutesCatalog.starterRoutes,
  packedOrderOverrides: Map<String, Boolean> = emptyMap(),
  onDeleteOrderClick: (OrderRecord) -> Unit = {},
  onNavigateToOrders: () -> Unit = {},
  pendingQueueCount: Int = 0,
  onOpenSyncServers: () -> Unit = {},
  activeHubName: String = HubCatalog.DEFAULT_HUB_NAME,
  onOpenHubSwitcher: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var selectedRoute by remember { mutableStateOf(RoutesCatalog.ALL) }
  var searchQuery by remember { mutableStateOf("") }
  var selectedFilter by remember { mutableStateOf(OrderHistoryFilter.ALL) }
  var orderPendingDelete by remember { mutableStateOf<OrderRecord?>(null) }

  val shopsById = remember(shops) { shops.associateBy { it.id } }
  val shopsByCode = remember(shops) { shops.associateBy { it.shopCode } }
  val routesById = remember(routes) { routes.associateBy { it.id } }

  val settledOrdersAll = remember(orders) {
    orders
      .filter { OrderStatus.isTerminal(it.status) }
      .sortedWith(
        compareByDescending<OrderRecord> { it.orderDate }
          .thenByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
          .thenByDescending { it.orderCode }
      )
  }

  val routeAndSearchMatched = remember(settledOrdersAll, selectedRoute, searchQuery, routesById) {
    val q = searchQuery.trim().lowercase()
    settledOrdersAll.filter { ord ->
      val matchesRoute = selectedRoute == RoutesCatalog.ALL || ord.routeId == selectedRoute
      val routeInfo = routesById[ord.routeId]
      val matchesSearch = q.isEmpty() ||
        ord.shopName.lowercase().contains(q) ||
        ord.shopCode.lowercase().contains(q) ||
        ord.orderCode.lowercase().contains(q) ||
        ord.orderDate.lowercase().contains(q) ||
        ord.itemsSummary.lowercase().contains(q) ||
        ord.note.lowercase().contains(q) ||
        (routeInfo?.vehicle?.lowercase()?.contains(q) == true) ||
        (routeInfo?.driverName?.lowercase()?.contains(q) == true)
      matchesRoute && matchesSearch
    }
  }

  val deliveredOrders = remember(routeAndSearchMatched) {
    routeAndSearchMatched.filter { OrderStatus.isDelivered(it.status) }
  }
  val undeliveredOrders = remember(routeAndSearchMatched) {
    routeAndSearchMatched.filter { OrderStatus.isUndelivered(it.status) }
  }

  val displayedOrders = remember(routeAndSearchMatched, deliveredOrders, undeliveredOrders, selectedFilter) {
    when (selectedFilter) {
      OrderHistoryFilter.ALL -> routeAndSearchMatched
      OrderHistoryFilter.DELIVERED -> deliveredOrders
      OrderHistoryFilter.UNDELIVERED -> undeliveredOrders
    }
  }

  val deliveredTotal = remember(deliveredOrders) { deliveredOrders.sumOf { it.totalAmount } }
  val undeliveredTotal = remember(undeliveredOrders) { undeliveredOrders.sumOf { it.totalAmount } }

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("order_history_list"),
    contentPadding = PaddingValues(bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    item(key = "order_history_top_bar") {
      HomelyModuleTopBar(
        title = "Order History",
        hubName = activeHubName,
        onHubClick = onOpenHubSwitcher,
        hubTestTag = "order_history_hub_pill",
        subtitle = "${settledOrdersAll.size} archived (${settledOrdersAll.count { OrderStatus.isDelivered(it.status) }} delivered • ${settledOrdersAll.count { OrderStatus.isUndelivered(it.status) }} undelivered)",
        onSyncClick = onOpenSyncServers,
        syncTestTag = "order_history_sync_button",
        pendingSyncCount = pendingQueueCount,
        showBottomDivider = false,
      ) {
        StandardRouteDropdown(
          selectedRoute = selectedRoute,
          routes = routes,
          onRouteSelected = { selectedRoute = it },
          fieldTestTag = "order_history_route_filter",
        )
      }
    }

    stickyHeader(key = "order_history_sticky_controls") {
      Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            StandardCompactSearchBar(
              query = searchQuery,
              onQueryChange = { searchQuery = it },
              placeholder = "Search shop, order ID, date, vehicle, or reason...",
              fieldTestTag = "order_history_search_input",
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              OrderHistoryFilter.entries.forEach { filter ->
                val count = when (filter) {
                  OrderHistoryFilter.ALL -> routeAndSearchMatched.size
                  OrderHistoryFilter.DELIVERED -> deliveredOrders.size
                  OrderHistoryFilter.UNDELIVERED -> undeliveredOrders.size
                }
                StandardFilterChip(
                  label = "${filter.label} ($count)",
                  selected = selectedFilter == filter,
                  onClick = { selectedFilter = filter },
                  modifier = Modifier.testTag("order_history_filter_${filter.tagSuffix}"),
                )
              }
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        }
      }
    }

    item(key = "order_history_summary_kpis") {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        HistoryKpiCard(
          label = "Delivered (${deliveredOrders.size})",
          amountText = formatInr(deliveredTotal),
          containerColor = MaterialTheme.semanticColors.successContainer,
          accentColor = MaterialTheme.semanticColors.success,
          modifier = Modifier
            .weight(1f)
            .testTag("order_history_kpi_delivered"),
        )
        HistoryKpiCard(
          label = "Undelivered (${undeliveredOrders.size})",
          amountText = formatInr(undeliveredTotal),
          containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
          accentColor = MaterialTheme.colorScheme.error,
          modifier = Modifier
            .weight(1f)
            .testTag("order_history_kpi_undelivered"),
        )
      }
    }

    if (displayedOrders.isEmpty()) {
      item(key = "order_history_empty") {
        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
          StandardEmptyStateCard(
            icon = Icons.Rounded.History,
            title = "No completed or returned orders",
            subtitle = "Orders appear here with full date, vehicle, and delivery/return records as soon as trips complete in Transport.",
            actionLabel = "Go to Orders",
            actionTestTag = "order_history_empty_orders_cta",
            onActionClick = onNavigateToOrders,
          )
        }
      }
    } else {
      items(
        items = displayedOrders,
        key = { it.id.ifBlank { it.orderCode } },
        contentType = { "order_history_card" },
      ) { order ->
        val shop = shopsById[order.shopId] ?: shopsByCode[order.shopCode]
        val route = routesById[order.routeId]
        OrderHistoryCard(
          order = order,
          shop = shop,
          route = route,
          wasPackedInSession = packedOrderOverrides[order.id] == true,
          onRequestDelete = { orderPendingDelete = order },
          modifier = Modifier.padding(horizontal = 12.dp),
        )
      }
    }
  }

  orderPendingDelete?.let { targetOrder ->
    AlertDialog(
      onDismissRequest = { orderPendingDelete = null },
      title = { Text("Remove History Record?", fontWeight = FontWeight.Bold) },
      text = {
        Text(
          "Delete ${targetOrder.orderCode} for ${targetOrder.shopName} (${OrderStatus.displayLabel(targetOrder.status)}) from saved history and synced servers?",
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteOrderClick(targetOrder)
            orderPendingDelete = null
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_delete_history_order_button"),
        ) {
          Text("Delete", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { orderPendingDelete = null },
          modifier = Modifier.testTag("cancel_delete_history_order_button"),
        ) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
private fun HistoryKpiCard(
  label: String,
  amountText: String,
  containerColor: androidx.compose.ui.graphics.Color,
  accentColor: androidx.compose.ui.graphics.Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = containerColor,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = accentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = amountText,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = accentColor,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun OrderHistoryCard(
  order: OrderRecord,
  shop: Shop?,
  route: DeliveryRoute?,
  wasPackedInSession: Boolean,
  onRequestDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isUndelivered = OrderStatus.isUndelivered(order.status)
  val statusBg = if (isUndelivered) MaterialTheme.colorScheme.errorContainer else MaterialTheme.semanticColors.successContainer
  val statusFg = if (isUndelivered) MaterialTheme.colorScheme.error else MaterialTheme.semanticColors.success
  val statusIcon = if (isUndelivered) Icons.Rounded.Cancel else Icons.Rounded.CheckCircle
  val statusLabel = OrderStatus.displayLabel(order.status)
  val isCancelledReturned = isUndelivered && (
    order.note.contains("cancel", ignoreCase = true) ||
      order.note.contains("return", ignoreCase = true) ||
      order.note.isBlank()
    )

  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      1.dp,
      if (isUndelivered) MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
      else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
    ),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
    modifier = modifier
      .fillMaxWidth()
      .testTag("order_history_card_${order.orderCode}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = order.orderCode,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Event,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp),
              )
              Text(
                text = order.orderDate.ifBlank { "—" },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Surface(
              color = statusBg,
              shape = RoundedCornerShape(999.dp),
              border = BorderStroke(1.dp, statusFg.copy(alpha = 0.35f)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = statusIcon,
                  contentDescription = null,
                  tint = statusFg,
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = statusLabel,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = statusFg,
                )
              }
            }
            IconButton(
              onClick = onRequestDelete,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("delete_history_order_${order.orderCode}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete history record ${order.orderCode}",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

      Column(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = order.shopName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = formatInr(order.totalAmount),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (isUndelivered) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
          )
        }

        if (shop != null && shop.phone.isNotBlank()) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Phone,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = "${order.shopCode} • ${shop.phone}${if (shop.address.isNotBlank()) " • ${shop.address}" else ""}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            imageVector = if (route != null) Icons.Rounded.LocalShipping else Icons.AutoMirrored.Rounded.AltRoute,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(14.dp),
          )
          val vehicleSuffix = route?.let {
            listOf(it.vehicle.ifBlank { null }, it.driverName.ifBlank { null })
              .filterNotNull()
              .joinToString(" • ")
          }.orEmpty()
          Text(
            text = buildString {
              append(order.routeId.ifBlank { RoutesCatalog.UNALLOCATED })
              if (vehicleSuffix.isNotBlank()) {
                append(" • ")
                append(vehicleSuffix)
              }
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Inventory2,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = "${order.itemCount} pkts • ${order.itemsSummary}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        val reasonOrNote = when {
          order.note.isNotBlank() -> order.note
          isUndelivered -> "Cancelled / Returned • Inventory restored"
          wasPackedInSession -> "Packed & Delivered"
          else -> "Delivered & settled"
        }
        Surface(
          color = if (isUndelivered) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
          } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
          },
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.Notes,
              contentDescription = null,
              tint = if (isUndelivered) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(14.dp),
            )
            Text(
              text = if (isCancelledReturned && !reasonOrNote.contains("Returned", ignoreCase = true)) {
                "Cancelled / Returned • $reasonOrNote"
              } else {
                reasonOrNote
              },
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (isUndelivered) FontWeight.SemiBold else FontWeight.Normal,
              color = if (isUndelivered) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}
