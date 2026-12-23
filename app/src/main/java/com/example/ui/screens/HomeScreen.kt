package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CurrencyRupee
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Factory
import androidx.compose.material.icons.rounded.Inventory
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.HubCatalog
import com.example.data.model.HubProfile
import com.example.data.model.InquiryStatus
import com.example.data.model.OperationsMeta
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatus
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentLedgerHelper
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.ProductStatus
import com.example.data.model.Shop
import com.example.data.model.ShopStatus
import com.example.data.model.StockAlertHelper
import com.example.data.model.StockItem
import com.example.data.model.SupplierBill
import com.example.data.model.UnifiedStockAlert
import com.example.data.model.UnifiedStockSource
import com.example.ui.components.HomelyHeaderIconButton
import com.example.ui.components.HomelyHeaderSyncPill
import com.example.ui.components.QuickStockAdjustDialog
import com.example.ui.components.StandardCompactSearchBar
import com.example.ui.components.StandardFilterChip
import com.example.ui.components.formatInr
import com.example.ui.components.isNetworkAvailable
import com.example.ui.theme.semanticColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class ReportPeriod(val label: String, val subtitle: String) {
  TODAY("Today", "Today's orders"),
  YESTERDAY("Yesterday", "Previous day orders"),
  WEEK("This Week", "Monday to today"),
  MONTH("This Month", "1st to today"),
}

internal data class PeriodDashboardMetrics(
  val totalSales: Double,
  val totalOrders: Int,
  val pendingOrders: Int,
  val deliveredOrders: Int,
  val rejectedOrders: Int,
  val toCollectAmount: Double,
  val toCollectShops: Int,
  val toSuppliersAmount: Double,
  val toSuppliersCount: Int,
)

@Composable
fun HomeScreen(
  shops: List<Shop>,
  orders: List<OrderRecord>,
  stocks: List<StockItem>,
  meta: OperationsMeta?,
  userDisplayName: String,
  isLocalTestMode: Boolean = false,
  isSigningIn: Boolean = false,
  pendingQueueCount: Int = 0,
  laptopServerEnabled: Boolean = false,
  onOpenSyncServers: () -> Unit = {},
  onSignInWithGoogle: () -> Unit = {},
  onSignOut: () -> Unit,
  onUpdateStock: (stockId: String, newQty: Int, productName: String) -> Unit,
  onNavigateToShops: () -> Unit,
  onNavigateToOrders: () -> Unit,
  payments: List<PaymentTransaction> = emptyList(),
  supplierBills: List<SupplierBill> = emptyList(),
  onNavigateToPayments: (String) -> Unit = {},
  products: List<Product> = emptyList(),
  onUpdateProductStock: (productId: String, newQty: Int, productName: String) -> Unit = { _, _, _ -> },
  onNavigateToProducts: () -> Unit = {},
  onAddProductClick: () -> Unit = {},
  activeHub: HubProfile = HubCatalog.DEFAULT_HUB,
  onOpenHubSwitcher: () -> Unit = {},
  cloudError: String? = null,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val periods = ReportPeriod.entries
  val pagerState = rememberPagerState(initialPage = 0, pageCount = { periods.size })

  var isOnline by remember { mutableStateOf(isNetworkAvailable(context)) }
  var editingAlert by remember { mutableStateOf<UnifiedStockAlert?>(null) }
  var showOnlyLowStockAlerts by remember { mutableStateOf(false) }
  var stockSearchQuery by remember { mutableStateOf("") }

  val unifiedStockAlerts = remember(products, stocks) {
    StockAlertHelper.buildUnifiedAlerts(products = products, stocks = stocks)
  }
  val lowStockAlertsCount = remember(unifiedStockAlerts) {
    unifiedStockAlerts.count { it.isLow }
  }
  val visibleStockAlerts = remember(unifiedStockAlerts, showOnlyLowStockAlerts, stockSearchQuery) {
    val q = stockSearchQuery.trim().lowercase()
    unifiedStockAlerts.filter { alert ->
      val matchesFilter = !showOnlyLowStockAlerts || alert.isLow
      val matchesSearch = q.isEmpty() ||
        alert.name.lowercase().contains(q) ||
        alert.code.lowercase().contains(q) ||
        alert.secondaryCode.lowercase().contains(q) ||
        alert.category.lowercase().contains(q)
      matchesFilter && matchesSearch
    }
  }

  val applyQuickStockChange: (UnifiedStockAlert, Int) -> Unit = { alert, targetQty ->
    val safeQty = targetQty.coerceAtLeast(0)
    when (alert.source) {
      UnifiedStockSource.PRODUCT -> onUpdateProductStock(alert.targetId, safeQty, alert.name)
      UnifiedStockSource.STOCK_ITEM -> onUpdateStock(alert.targetId, safeQty, alert.name)
    }
  }

  DisposableEffect(context) {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val callback = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        isOnline = true
      }

      override fun onLost(network: Network) {
        isOnline = isNetworkAvailable(context)
      }
    }
    if (cm != null) {
      runCatching {
        val request = NetworkRequest.Builder()
          .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
          .build()
        cm.registerNetworkCallback(request, callback)
      }
    }
    onDispose {
      if (cm != null) {
        runCatching { cm.unregisterNetworkCallback(callback) }
      }
    }
  }

  val activeShops = remember(shops) { shops.filter { it.status == ShopStatus.ACTIVE } }
  val pendingInquiryCount = remember(activeShops) {
    activeShops.count { it.inquiryStatus == InquiryStatus.PENDING_INQUIRY }
  }
  val pendingSyncCount = remember(shops, orders, pendingQueueCount) {
    maxOf(pendingQueueCount, shops.count { it.isPendingSync } + orders.count { it.isPendingSync })
  }

  val todayEpochDay = remember { System.currentTimeMillis() / 86_400_000L }
  val todayStr = remember(todayEpochDay) {
    homeIsoDateFormatLocal.get()!!.format(Date())
  }
  val yesterdayStr = remember(todayEpochDay) {
    Calendar.getInstance().apply {
      add(Calendar.DAY_OF_YEAR, -1)
    }.let { homeIsoDateFormatLocal.get()!!.format(it.time) }
  }

  val opsMeta = meta ?: OperationsMeta(
    hubId = activeHub.id,
    seeded = false,
  )
  val liveToCollectStats = remember(shops, orders, payments) {
    val ledgers = PaymentLedgerHelper.computeShopLedgers(shops, orders, payments)
    val outstandingShops = ledgers.filter { it.outstandingBalance > 0.5 }
    outstandingShops.sumOf { it.outstandingBalance } to outstandingShops.size
  }
  val liveToSuppliersStats = remember(supplierBills) {
    val pendingBills = supplierBills.filter { it.outstandingAmount > 0.5 }
    pendingBills.sumOf { it.outstandingAmount } to pendingBills.size
  }

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background),
    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 18.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // 1. Top Header with Live Date/Time + Connectivity + Sign Out
    item(key = "home_header", contentType = "home_header") {
      Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(
              Brush.horizontalGradient(
                colors = listOf(
                  MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                  MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.20f),
                  MaterialTheme.colorScheme.surface,
                )
              )
            )
            .padding(12.dp)
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(
                modifier = Modifier
                  .weight(1f)
                  .padding(end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
              ) {
                Text(
                  text = "HOMELY BY HOMIE",
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    letterSpacing = 0.8.sp,
                  ),
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = "Operations Overview",
                  style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                  ),
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = if (userDisplayName.isNotBlank()) "Executive: $userDisplayName" else "Field Distribution",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                val showCloudError = isOnline && !cloudError.isNullOrBlank()
                HomelyHeaderSyncPill(
                  label = when {
                    showCloudError -> "Cloud Error"
                    pendingSyncCount > 0 -> "$pendingSyncCount Pending Sync"
                    isLocalTestMode && laptopServerEnabled -> "Laptop Sync On"
                    isLocalTestMode -> "Servers & Queue"
                    isOnline && laptopServerEnabled -> "Cloud + Laptop"
                    isOnline -> "Online • Sync"
                    else -> "Offline Queue"
                  },
                  onClick = onOpenSyncServers,
                  icon = if (isOnline && !showCloudError) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                  contentDescription = "Open Phone Queue and Server Settings",
                  isAlertState = !isOnline || pendingSyncCount > 0 || showCloudError,
                  isHealthyState = isOnline && pendingSyncCount == 0 && !showCloudError,
                  modifier = Modifier.testTag("open_sync_servers_pill"),
                )
                HomelyHeaderIconButton(
                  icon = Icons.AutoMirrored.Rounded.Logout,
                  contentDescription = "Sign out",
                  onClick = onSignOut,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.testTag("sign_out_button"),
                )
              }
            }

            HomeLiveClockStrip()

            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
              modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenHubSwitcher)
                .testTag("home_active_hub_pill"),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(7.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Hub,
                    contentDescription = "Switch distribution hub",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = activeHub.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                  )
                  val cityState = listOf(activeHub.city, activeHub.state)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                  if (cityState.isNotBlank()) {
                    Text(
                      text = "• $cityState",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                  Text(
                    text = activeHub.code.ifBlank { "HUB" },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary,
                  )
                  Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }

            if (isOnline && !cloudError.isNullOrBlank()) {
              Surface(
                color = MaterialTheme.semanticColors.dangerContainer,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.semanticColors.danger.copy(alpha = 0.4f)),
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable(onClick = onOpenSyncServers),
              ) {
                Text(
                  text = "Cloud error: $cloudError",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.semanticColors.danger,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                )
              }
            }

            if (isLocalTestMode) {
              Surface(
                color = MaterialTheme.semanticColors.warningContainer.copy(alpha = 0.72f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.semanticColors.warning.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(
                    modifier = Modifier
                      .weight(1f)
                      .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                  ) {
                    Text(
                      text = if (pendingSyncCount > 0) {
                        "$pendingSyncCount record(s) queued on phone"
                      } else {
                        "Test Mode (No Login)"
                      },
                      style = MaterialTheme.typography.labelLarge,
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                      text = if (laptopServerEnabled) {
                        "Laptop LAN sync active • Sign in for Cloud"
                      } else {
                        "Sign in with Google to sync to Cloud, or use Laptop LAN"
                      },
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Button(
                    onClick = onSignInWithGoogle,
                    enabled = !isSigningIn,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("home_google_sign_in_button"),
                  ) {
                    if (isSigningIn) {
                      CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                      )
                    } else {
                      Text(
                        text = "Sign in",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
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

    // 2. Period Toggle + Swipeable HorizontalPager for 4-Card Dashboard
    item(key = "home_dashboard_pager", contentType = "home_dashboard_pager") {
      Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          periods.forEachIndexed { index, period ->
            val selected = pagerState.currentPage == index
            Surface(
              color = if (selected) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.surface
              },
              shape = RoundedCornerShape(12.dp),
              tonalElevation = 0.dp,
              shadowElevation = if (selected) 2.dp else 1.dp,
              border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                  scope.launch { pagerState.animateScrollToPage(index) }
                }
                .testTag("period_tab_${period.name.lowercase()}"),
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
              ) {
                Text(
                  text = period.label,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }

        HorizontalPager(
          state = pagerState,
          modifier = Modifier.fillMaxWidth(),
          pageSpacing = 12.dp,
        ) { pageIndex ->
          val period = periods[pageIndex]
          val metrics = remember(period, orders, todayStr, yesterdayStr, liveToCollectStats, liveToSuppliersStats) {
            computePeriodMetrics(
              period = period,
              orders = orders,
              todayStr = todayStr,
              yesterdayStr = yesterdayStr,
              liveToCollect = liveToCollectStats,
              liveToSuppliers = liveToSuppliersStats,
            )
          }
          DashboardQuadGrid(
            period = period,
            metrics = metrics,
            onCollectClick = { onNavigateToPayments(PaymentDirection.COLLECT) },
            onSuppliersClick = { onNavigateToPayments(PaymentDirection.PAY_SUPPLIER) },
          )
        }
      }
    }

    // 3. Today's Work Section
    item(key = "home_todays_work", contentType = "home_todays_work") {
      Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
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
            Text(
              text = "Today's Work",
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "Live Field Status",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
              )
            }
          }

          val completedRegs = activeShops.size
          val targetRegs = opsMeta.shopRegTarget.coerceAtLeast(1)
          val regProgress = (completedRegs.toFloat() / targetRegs.toFloat()).coerceIn(0f, 1f)

          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
            modifier = Modifier
              .fillMaxWidth()
              .clickable(onClick = onNavigateToShops),
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Storefront,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text = "Shops Registration Target",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }
                Text(
                  text = "$completedRegs / $targetRegs completed",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              LinearProgressIndicator(
                progress = { regProgress },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(8.dp)
                  .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
          ) {
            WorkMetricTile(
              icon = Icons.Rounded.Call,
              label = "Inquiry Calls Due",
              value = "$pendingInquiryCount",
              accent = MaterialTheme.semanticColors.warning,
              container = MaterialTheme.semanticColors.warningContainer,
              onClick = onNavigateToOrders,
              modifier = Modifier.weight(1f),
            )
            WorkMetricTile(
              icon = Icons.AutoMirrored.Rounded.ReceiptLong,
              label = "Total Orders Placed",
              value = "${orders.size}",
              accent = MaterialTheme.semanticColors.success,
              container = MaterialTheme.semanticColors.successContainer,
              onClick = onNavigateToOrders,
              modifier = Modifier.weight(1f),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
          ) {
            WorkMetricTile(
              icon = Icons.Rounded.LocalShipping,
              label = "To Dispatch",
              value = "${opsMeta.vehiclesToDispatch} Vans",
              accent = MaterialTheme.semanticColors.info,
              container = MaterialTheme.semanticColors.infoContainer,
              onClick = null,
              modifier = Modifier.weight(1f),
            )
            WorkMetricTile(
              icon = Icons.Rounded.LocalShipping,
              label = "Vehicles On Road",
              value = "${opsMeta.vehiclesOnRoad} Active",
              accent = MaterialTheme.colorScheme.secondary,
              container = MaterialTheme.colorScheme.secondaryContainer,
              onClick = null,
              modifier = Modifier.weight(1f),
            )
          }

          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                  .weight(1f)
                  .padding(end = 8.dp),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.AssignmentReturn,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = "Pending Order Returns Collected",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
              Text(
                text = "${opsMeta.returnsCollected} Crates",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }
      }
    }

    // 4. Unified Stock Alert Section (All Products + Stock Items, including newly added products)
    item(key = "home_stock_alerts_header", contentType = "home_stock_header") {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            Icon(
              imageVector = Icons.Rounded.WarningAmber,
              contentDescription = null,
              tint = if (lowStockAlertsCount > 0) MaterialTheme.semanticColors.danger else MaterialTheme.semanticColors.success,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = "Store Stock Alerts",
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onBackground,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (lowStockAlertsCount > 0) {
              Surface(
                color = MaterialTheme.semanticColors.dangerContainer,
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(
                  text = "$lowStockAlertsCount Low Stock",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.semanticColors.danger,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            } else {
              Surface(
                color = MaterialTheme.semanticColors.successContainer,
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(
                  text = "All Healthy",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.semanticColors.success,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          StandardFilterChip(
            label = "All (${unifiedStockAlerts.size})",
            selected = !showOnlyLowStockAlerts,
            onClick = { showOnlyLowStockAlerts = false },
            modifier = Modifier.testTag("home_stock_filter_all"),
          )
          StandardFilterChip(
            label = "Low Alerts ($lowStockAlertsCount)",
            selected = showOnlyLowStockAlerts,
            onClick = { showOnlyLowStockAlerts = true },
            selectedContainerColor = MaterialTheme.semanticColors.dangerContainer,
            selectedLabelColor = MaterialTheme.semanticColors.danger,
            modifier = Modifier.testTag("home_stock_filter_low"),
          )
          Spacer(modifier = Modifier.weight(1f))
          TextButton(
            onClick = if (products.isNotEmpty()) onNavigateToProducts else onAddProductClick,
            modifier = Modifier.testTag("home_stock_catalog_button"),
          ) {
            Text(if (products.isNotEmpty()) "Catalog" else "+ Product")
          }
        }

        if (unifiedStockAlerts.size > 4) {
          StandardCompactSearchBar(
            query = stockSearchQuery,
            onQueryChange = { stockSearchQuery = it },
            placeholder = "Quick search product, SKU, or category...",
            fieldTestTag = "home_stock_search_input",
            containerColor = MaterialTheme.colorScheme.surface,
          )
        }
      }
    }

    if (visibleStockAlerts.isEmpty()) {
      item(key = "home_stock_alerts_empty", contentType = "home_stock_empty") {
        Card(
          shape = RoundedCornerShape(16.dp),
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
              text = if (showOnlyLowStockAlerts) {
                "No low-stock alerts right now. All tracked products are above threshold."
              } else {
                "No matching products found."
              },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f),
            )
            if (showOnlyLowStockAlerts || stockSearchQuery.isNotBlank()) {
              TextButton(
                onClick = {
                  showOnlyLowStockAlerts = false
                  stockSearchQuery = ""
                },
              ) {
                Text("Show All")
              }
            }
          }
        }
      }
    } else {
      items(visibleStockAlerts, key = { it.key }, contentType = { "home_stock_item" }) { alert ->
        val isLow = alert.isLow
        val isInactive = alert.status == ProductStatus.INACTIVE
        val containerColor = when {
          isLow -> MaterialTheme.semanticColors.dangerContainer.copy(alpha = 0.48f)
          isInactive -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
          else -> MaterialTheme.colorScheme.surface
        }
        val borderColor = when {
          isLow -> MaterialTheme.semanticColors.danger.copy(alpha = 0.45f)
          else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        }
        val statusIconBg = when {
          isLow -> MaterialTheme.semanticColors.dangerContainer
          isInactive -> MaterialTheme.colorScheme.surfaceVariant
          else -> MaterialTheme.semanticColors.successContainer
        }
        val statusIconTint = when {
          isLow -> MaterialTheme.semanticColors.danger
          isInactive -> MaterialTheme.colorScheme.onSurfaceVariant
          else -> MaterialTheme.semanticColors.success
        }

        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = containerColor),
          border = BorderStroke(1.dp, borderColor),
          elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(statusIconBg),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = if (isLow) Icons.Rounded.WarningAmber else Icons.Rounded.Inventory,
                    contentDescription = null,
                    tint = statusIconTint,
                    modifier = Modifier.size(22.dp),
                  )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                  ) {
                    Text(
                      text = alert.code,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "• ${alert.packSize}",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (alert.isRecentlyAdded) {
                      Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(6.dp),
                      ) {
                        Text(
                          text = "NEW",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onTertiaryContainer,
                          fontWeight = FontWeight.Bold,
                          modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                      }
                    }
                  }
                  Text(
                    text = alert.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = when {
                      isInactive -> "Inactive • ${alert.quantity} ${alert.unitLabel} (Min ${alert.minThreshold})"
                      alert.isCritical && alert.quantity == 0 -> "Out of stock! (Min ${alert.minThreshold} ${alert.unitLabel})"
                      isLow -> "Low Stock: ${alert.quantity} ${alert.unitLabel} (Min ${alert.minThreshold})"
                      else -> "Healthy: ${alert.quantity} ${alert.unitLabel} (Min ${alert.minThreshold})"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (isLow) FontWeight.SemiBold else FontWeight.Normal,
                    color = statusIconTint,
                  )
                }
              }

              OutlinedButton(
                onClick = { editingAlert = alert },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("update_stock_${alert.code}"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Edit,
                  contentDescription = null,
                  modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Update", style = MaterialTheme.typography.labelLarge)
              }
            }

            // Read-only stock quantity (tap Update above to edit and confirm)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.Start,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                color = if (isLow) {
                  MaterialTheme.semanticColors.danger
                } else {
                  MaterialTheme.colorScheme.surfaceVariant
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("home_stock_qty_${alert.code}"),
              ) {
                Text(
                  text = "${alert.quantity} ${alert.unitLabel}",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = if (isLow) Color.White else MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
              }
            }
          }
        }
      }
    }
  }

  editingAlert?.let { targetAlert ->
    QuickStockAdjustDialog(
      productName = targetAlert.name,
      productCode = targetAlert.code,
      packSize = targetAlert.packSize,
      currentQuantity = targetAlert.quantity,
      minThreshold = targetAlert.minThreshold,
      unitLabel = targetAlert.unitLabel,
      onDismiss = { editingAlert = null },
      onConfirm = { newQty ->
        applyQuickStockChange(targetAlert, newQty)
        editingAlert = null
      },
    )
  }
}

private val homeIsoDateFormatLocal = ThreadLocal.withInitial {
  SimpleDateFormat("yyyy-MM-dd", Locale.US)
}
private val homeDisplayDateFormatLocal = ThreadLocal.withInitial {
  SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault())
}
private val homeDisplayTimeFormatLocal = ThreadLocal.withInitial {
  SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
}

@Composable
private fun HomeLiveClockStrip() {
  var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(Unit) {
    while (true) {
      delay(1000L)
      nowMillis = System.currentTimeMillis()
    }
  }
  val dateText = remember(nowMillis / 60_000L) {
    homeDisplayDateFormatLocal.get()!!.format(Date(nowMillis))
  }
  val timeText = remember(nowMillis / 1000L) {
    homeDisplayTimeFormatLocal.get()!!.format(Date(nowMillis))
  }

  Surface(
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Schedule,
          contentDescription = "Current date and time",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = dateText,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Text(
        text = timeText,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
      )
    }
  }
}

@Composable
private fun DashboardQuadGrid(
  period: ReportPeriod,
  metrics: PeriodDashboardMetrics,
  onCollectClick: () -> Unit = {},
  onSuppliersClick: () -> Unit = {},
) {
  Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      // Card 1: Total Sales in Rupees
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
        modifier = Modifier.weight(1f),
      ) {
        Column(
          modifier = Modifier.padding(11.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(
              modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.CurrencyRupee,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
            }
            Text(
              text = "Total Sales",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = formatInr(metrics.totalSales),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = period.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Card 2: Orders Breakdown (Total, Pending, Delivered, Rejected)
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
        modifier = Modifier.weight(1f),
      ) {
        Column(
          modifier = Modifier.padding(11.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Total Orders",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "${metrics.totalOrders}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            MiniOrderStat("Pend", metrics.pendingOrders, MaterialTheme.semanticColors.warning, MaterialTheme.semanticColors.warningContainer, Modifier.weight(1f))
            MiniOrderStat("Deliv", metrics.deliveredOrders, MaterialTheme.semanticColors.success, MaterialTheme.semanticColors.successContainer, Modifier.weight(1f))
            MiniOrderStat("Undel", metrics.rejectedOrders, MaterialTheme.semanticColors.danger, MaterialTheme.semanticColors.dangerContainer, Modifier.weight(1f))
          }
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      // Card 3: To Collect
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
        modifier = Modifier
          .weight(1f)
          .clip(RoundedCornerShape(18.dp))
          .clickable(onClick = onCollectClick)
          .testTag("home_to_collect_card"),
      ) {
        Column(
          modifier = Modifier.padding(11.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(
              modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.semanticColors.infoContainer),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.AccountBalanceWallet,
                contentDescription = null,
                tint = MaterialTheme.semanticColors.info,
                modifier = Modifier.size(16.dp),
              )
            }
            Text(
              text = "To Collect",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = formatInr(metrics.toCollectAmount),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "From ${metrics.toCollectShops} shops",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.semanticColors.info,
            fontWeight = FontWeight.Medium,
          )
        }
      }

      // Card 4: To Suppliers
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
        modifier = Modifier
          .weight(1f)
          .clip(RoundedCornerShape(18.dp))
          .clickable(onClick = onSuppliersClick)
          .testTag("home_to_suppliers_card"),
      ) {
        Column(
          modifier = Modifier.padding(11.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(
              modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.semanticColors.warningContainer),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.Factory,
                contentDescription = null,
                tint = MaterialTheme.semanticColors.warning,
                modifier = Modifier.size(16.dp),
              )
            }
            Text(
              text = "To Suppliers",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = formatInr(metrics.toSuppliersAmount),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${metrics.toSuppliersCount} suppliers due",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.semanticColors.warning,
            fontWeight = FontWeight.Medium,
          )
        }
      }
    }
  }
}

@Composable
private fun MiniOrderStat(
  label: String,
  count: Int,
  color: Color,
  containerColor: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = containerColor.copy(alpha = 0.6f),
    shape = RoundedCornerShape(10.dp),
    modifier = modifier,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
    ) {
      Text(
        text = "$count",
        style = MaterialTheme.typography.titleMedium,
        color = color,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = color,
      )
    }
  }
}

@Composable
private fun WorkMetricTile(
  icon: ImageVector,
  label: String,
  value: String,
  accent: Color,
  container: Color,
  onClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = container.copy(alpha = 0.78f),
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    modifier = modifier
      .clip(RoundedCornerShape(14.dp))
      .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
  ) {
    Row(
      modifier = Modifier.padding(10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        shape = CircleShape,
        modifier = Modifier.size(32.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp),
          )
        }
      }
      Column {
        Text(
          text = value,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = label,
          style = MaterialTheme.typography.bodySmall.copy(lineHeight = 15.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
        )
      }
    }
  }
}



private fun parseIsoDateCalendar(isoDate: String): Calendar? {
  val clean = isoDate.trim().take(10)
  if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(clean)) return null
  return try {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    val parsed = sdf.parse(clean) ?: return null
    Calendar.getInstance().apply {
      time = parsed
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
  } catch (_: Exception) {
    null
  }
}

internal fun computePeriodMetrics(
  period: ReportPeriod,
  orders: List<OrderRecord>,
  todayStr: String,
  yesterdayStr: String,
  liveToCollect: Pair<Double, Int> = 0.0 to 0,
  liveToSuppliers: Pair<Double, Int> = 0.0 to 0,
): PeriodDashboardMetrics {
  val cleanToday = todayStr.trim().take(10)
  val cleanYesterday = yesterdayStr.trim().take(10)
  val todayCal = parseIsoDateCalendar(cleanToday)
  val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

  val weekStartStr = todayCal?.let { cal ->
    val start = cal.clone() as Calendar
    val daysSinceMonday = (start.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
    start.add(Calendar.DAY_OF_YEAR, -daysSinceMonday)
    fmt.format(start.time)
  } ?: cleanToday

  val monthStartStr = todayCal?.let { cal ->
    val start = cal.clone() as Calendar
    start.set(Calendar.DAY_OF_MONTH, 1)
    fmt.format(start.time)
  } ?: cleanToday

  val filteredOrders = when (period) {
    ReportPeriod.TODAY -> orders.filter { it.orderDate.trim().take(10) == cleanToday }
    ReportPeriod.YESTERDAY -> orders.filter { it.orderDate.trim().take(10) == cleanYesterday }
    ReportPeriod.WEEK -> orders.filter { ord ->
      val d = ord.orderDate.trim().take(10)
      Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(d) && d >= weekStartStr && d <= cleanToday
    }
    ReportPeriod.MONTH -> orders.filter { ord ->
      val d = ord.orderDate.trim().take(10)
      Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(d) && d >= monthStartStr && d <= cleanToday
    }
  }

  return PeriodDashboardMetrics(
    totalSales = filteredOrders.filter { !OrderStatus.isUndelivered(it.status) }.sumOf { it.totalAmount },
    totalOrders = filteredOrders.size,
    pendingOrders = filteredOrders.count { OrderStatus.isActiveDispatch(it.status) },
    deliveredOrders = filteredOrders.count { OrderStatus.isDelivered(it.status) },
    rejectedOrders = filteredOrders.count { OrderStatus.isUndelivered(it.status) },
    toCollectAmount = liveToCollect.first,
    toCollectShops = liveToCollect.second,
    toSuppliersAmount = liveToSuppliers.first,
    toSuppliersCount = liveToSuppliers.second,
  )
}
