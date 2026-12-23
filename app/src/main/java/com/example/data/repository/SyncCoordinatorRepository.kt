package com.example.data.repository

import android.content.Context
import com.example.data.datamanagement.DmcBackupEngine
import com.example.data.datamanagement.DmcDatasetSnapshot
import com.example.data.datamanagement.DmcEntityType
import com.example.data.local.CachedMetaEntity
import com.example.data.local.CachedOrderEntity
import com.example.data.local.CachedPaymentEntity
import com.example.data.local.CachedProductEntity
import com.example.data.local.CachedShopEntity
import com.example.data.local.CachedStockEntity
import com.example.data.local.CachedSupplierBillEntity
import com.example.data.local.CachedSupplierEntity
import com.example.data.local.DeliveryRouteEntity
import com.example.data.local.PendingOrderEntity
import com.example.data.local.PendingPaymentEntity
import com.example.data.local.PendingProductEntity
import com.example.data.local.PendingRouteEntity
import com.example.data.local.PendingShopEntity
import com.example.data.local.PendingStockUpdateEntity
import com.example.data.local.PendingSupplierBillEntity
import com.example.data.local.PendingSupplierEntity
import com.example.data.local.ServerConfigStore
import com.example.data.local.ServerSettings
import com.example.data.local.HomelyDao
import com.example.data.model.CatalogProduct
import com.example.data.model.DeliveryRoute
import com.example.data.model.HubCatalog
import com.example.data.model.HubProfile
import com.example.data.model.InquiryStatus
import com.example.data.model.OperationsMeta
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatus
import com.example.data.model.OrderStockDeltaHelper
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentLedgerHelper
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.ProductStatus
import com.example.data.model.RoutesCatalog
import com.example.data.model.Shop
import com.example.data.model.ShopStatus
import com.example.data.model.StockItem
import com.example.data.model.Supplier
import com.example.data.model.SupplierBill
import com.example.data.model.SupplierBillStatus
import com.example.data.model.SupplierStatus
import com.example.data.remote.LaptopHealthInfo
import com.example.data.remote.LaptopServerClient
import com.example.ui.components.isNetworkAvailable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class SyncRunResult(
  val syncedCount: Int,
  val remainingPendingCount: Int,
  val autoDeletedCount: Int,
  val message: String,
)

data class PullRunResult(
  val shopsPulled: Int,
  val ordersPulled: Int,
  val pushedToGlobal: Int,
  val message: String,
  val hubsPulled: Int = 0,
  val routesPulled: Int = 0,
  val stocksPulled: Int = 0,
  val productsPulled: Int = 0,
  val paymentsPulled: Int = 0,
  val supplierBillsPulled: Int = 0,
  val suppliersPulled: Int = 0,
  val failedTypes: List<String> = emptyList(),
)

interface RemoteCloudAdapter {
  suspend fun upsertShop(shop: Shop, isUpdate: Boolean): Result<String>
  suspend fun updateShopRoute(shopId: String, newRouteId: String): Result<Unit>
  suspend fun updateShopStatus(shopId: String, newStatus: String): Result<Unit>
  suspend fun updateShopInquiryStatus(
    shopId: String,
    inquiryStatus: String,
    markCalledToday: Boolean,
  ): Result<Unit>
  suspend fun placeRawOrder(
    orderDocId: String,
    orderCode: String,
    shopId: String,
    shopCode: String,
    shopName: String,
    routeId: String,
    status: String,
    totalAmount: Double,
    itemCount: Int,
    itemsSummary: String,
    orderDate: String,
    note: String,
  ): Result<String>
  suspend fun placeRawOrderWithHub(
    orderDocId: String,
    orderCode: String,
    shopId: String,
    shopCode: String,
    shopName: String,
    routeId: String,
    status: String,
    totalAmount: Double,
    itemCount: Int,
    itemsSummary: String,
    orderDate: String,
    note: String,
    hubId: String = HubCatalog.DEFAULT_HUB_ID,
  ): Result<String> = placeRawOrder(
    orderDocId = orderDocId,
    orderCode = orderCode,
    shopId = shopId,
    shopCode = shopCode,
    shopName = shopName,
    routeId = routeId,
    status = status,
    totalAmount = totalAmount,
    itemCount = itemCount,
    itemsSummary = itemsSummary,
    orderDate = orderDate,
    note = note,
  )
  suspend fun updateOrderStatus(orderId: String, newStatus: String, note: String?): Result<Unit>
  suspend fun updateOrderDetails(
    orderId: String,
    totalAmount: Double,
    itemCount: Int,
    itemsSummary: String,
    note: String,
  ): Result<Unit>
  suspend fun deleteOrder(orderId: String): Result<Unit>
  suspend fun updateStockQuantity(stockId: String, newQuantity: Int): Result<Unit>
  suspend fun updateStockQuantity(
    stockId: String,
    newQuantity: Int,
    fallbackStock: StockItem?,
  ): Result<Unit> = updateStockQuantity(stockId, newQuantity)
  suspend fun upsertStock(stock: StockItem, isUpdate: Boolean): Result<Unit> =
    updateStockQuantity(stock.id.ifBlank { stock.productCode }, stock.quantity, stock)
  suspend fun fetchStocksOnce(userId: String): Result<List<StockItem>> =
    Result.success(emptyList())
  suspend fun upsertProduct(product: Product, isUpdate: Boolean): Result<String>
  suspend fun updateProductStatus(productId: String, newStatus: String): Result<Unit>
  suspend fun updateProductStock(productId: String, newQuantity: Int): Result<Unit>
  suspend fun fetchShopsOnce(userId: String): Result<List<Shop>>
  suspend fun fetchOrdersOnce(userId: String): Result<List<OrderRecord>>
  suspend fun fetchProductsOnce(userId: String): Result<List<Product>>
  suspend fun upsertPayment(payment: PaymentTransaction, isUpdate: Boolean): Result<String>
  suspend fun upsertSupplierBill(bill: SupplierBill, isUpdate: Boolean): Result<String>
  suspend fun upsertSupplier(supplier: Supplier, isUpdate: Boolean): Result<String>
  suspend fun updateSupplierStatus(supplierId: String, newStatus: String): Result<Unit>
  suspend fun fetchPaymentsOnce(userId: String): Result<List<PaymentTransaction>>
  suspend fun fetchSupplierBillsOnce(userId: String): Result<List<SupplierBill>>
  suspend fun fetchSuppliersOnce(userId: String): Result<List<Supplier>>
  suspend fun upsertRoute(route: DeliveryRoute, isUpdate: Boolean): Result<String>
  suspend fun fetchRoutesOnce(userId: String): Result<List<DeliveryRoute>>
  suspend fun seedStarterDataIfNeeded(): Result<Unit>
}

private class FirestoreCloudAdapter(
  private val repo: HomelyRepository,
) : RemoteCloudAdapter {
  override suspend fun upsertShop(shop: Shop, isUpdate: Boolean): Result<String> =
    repo.saveShopWithId(shop, isUpdate = isUpdate, awaitServerAck = true)

  override suspend fun updateShopRoute(shopId: String, newRouteId: String): Result<Unit> =
    repo.updateShopRouteWithAck(shopId, newRouteId, awaitServerAck = true)

  override suspend fun updateShopStatus(shopId: String, newStatus: String): Result<Unit> =
    repo.updateShopStatusWithAck(shopId, newStatus, awaitServerAck = true)

  override suspend fun updateShopInquiryStatus(
    shopId: String,
    inquiryStatus: String,
    markCalledToday: Boolean,
  ): Result<Unit> =
    repo.updateShopInquiryStatusWithAck(shopId, inquiryStatus, markCalledToday, awaitServerAck = true)

  override suspend fun placeRawOrder(
    orderDocId: String,
    orderCode: String,
    shopId: String,
    shopCode: String,
    shopName: String,
    routeId: String,
    status: String,
    totalAmount: Double,
    itemCount: Int,
    itemsSummary: String,
    orderDate: String,
    note: String,
  ): Result<String> = placeRawOrderWithHub(
    orderDocId = orderDocId,
    orderCode = orderCode,
    shopId = shopId,
    shopCode = shopCode,
    shopName = shopName,
    routeId = routeId,
    status = status,
    totalAmount = totalAmount,
    itemCount = itemCount,
    itemsSummary = itemsSummary,
    orderDate = orderDate,
    note = note,
    hubId = HubCatalog.DEFAULT_HUB_ID,
  )

  override suspend fun placeRawOrderWithHub(
    orderDocId: String,
    orderCode: String,
    shopId: String,
    shopCode: String,
    shopName: String,
    routeId: String,
    status: String,
    totalAmount: Double,
    itemCount: Int,
    itemsSummary: String,
    orderDate: String,
    note: String,
    hubId: String,
  ): Result<String> = repo.placeRawOrder(
    orderDocId = orderDocId,
    orderCode = orderCode,
    shopId = shopId,
    shopCode = shopCode,
    shopName = shopName,
    routeId = routeId,
    status = status,
    totalAmount = totalAmount,
    itemCount = itemCount,
    itemsSummary = itemsSummary,
    orderDate = orderDate,
    note = note,
    awaitServerAck = true,
    hubId = hubId,
  )

  override suspend fun updateOrderStatus(
    orderId: String,
    newStatus: String,
    note: String?,
  ): Result<Unit> = repo.updateOrderStatusWithAck(orderId, newStatus, note, awaitServerAck = true)

  override suspend fun updateOrderDetails(
    orderId: String,
    totalAmount: Double,
    itemCount: Int,
    itemsSummary: String,
    note: String,
  ): Result<Unit> = repo.updateOrderDetailsWithAck(
    orderId = orderId,
    totalAmount = totalAmount,
    itemCount = itemCount,
    itemsSummary = itemsSummary,
    note = note,
    awaitServerAck = true,
  )

  override suspend fun deleteOrder(orderId: String): Result<Unit> =
    repo.deleteOrderWithAck(orderId, awaitServerAck = true)

  override suspend fun updateStockQuantity(stockId: String, newQuantity: Int): Result<Unit> =
    repo.updateStockQuantityWithAck(stockId, newQuantity, awaitServerAck = true)

  override suspend fun updateStockQuantity(
    stockId: String,
    newQuantity: Int,
    fallbackStock: StockItem?,
  ): Result<Unit> =
    repo.updateStockQuantityWithAck(
      stockId = stockId,
      newQuantity = newQuantity,
      awaitServerAck = true,
      fallbackStock = fallbackStock,
    )

  override suspend fun upsertStock(stock: StockItem, isUpdate: Boolean): Result<Unit> =
    repo.upsertStockWithAck(stock = stock, isUpdate = isUpdate, awaitServerAck = true)

  override suspend fun fetchStocksOnce(userId: String): Result<List<StockItem>> =
    repo.getStocksOnce(userId)

  override suspend fun upsertProduct(product: Product, isUpdate: Boolean): Result<String> =
    repo.saveProductWithId(product, isUpdate = isUpdate, awaitServerAck = true)

  override suspend fun updateProductStatus(productId: String, newStatus: String): Result<Unit> =
    repo.updateProductStatusWithAck(productId, newStatus, awaitServerAck = true)

  override suspend fun updateProductStock(productId: String, newQuantity: Int): Result<Unit> =
    repo.updateProductStockWithAck(productId, newQuantity, awaitServerAck = true)

  override suspend fun fetchShopsOnce(userId: String): Result<List<Shop>> =
    repo.getShopsOnce(userId)

  override suspend fun fetchOrdersOnce(userId: String): Result<List<OrderRecord>> =
    repo.getOrdersOnce(userId)

  override suspend fun fetchProductsOnce(userId: String): Result<List<Product>> =
    repo.getProductsOnce(userId)

  override suspend fun upsertPayment(payment: PaymentTransaction, isUpdate: Boolean): Result<String> =
    repo.savePaymentWithId(payment, isUpdate = isUpdate, awaitServerAck = true)

  override suspend fun upsertSupplierBill(bill: SupplierBill, isUpdate: Boolean): Result<String> =
    repo.saveSupplierBillWithId(bill, isUpdate = isUpdate, awaitServerAck = true)

  override suspend fun upsertSupplier(supplier: Supplier, isUpdate: Boolean): Result<String> =
    repo.saveSupplierWithId(supplier, isUpdate = isUpdate, awaitServerAck = true)

  override suspend fun updateSupplierStatus(supplierId: String, newStatus: String): Result<Unit> =
    repo.updateSupplierStatusWithAck(supplierId, newStatus, awaitServerAck = true)

  override suspend fun fetchPaymentsOnce(userId: String): Result<List<PaymentTransaction>> =
    repo.getPaymentsOnce(userId)

  override suspend fun fetchSupplierBillsOnce(userId: String): Result<List<SupplierBill>> =
    repo.getSupplierBillsOnce(userId)

  override suspend fun fetchSuppliersOnce(userId: String): Result<List<Supplier>> =
    repo.getSuppliersOnce(userId)

  override suspend fun upsertRoute(route: DeliveryRoute, isUpdate: Boolean): Result<String> =
    repo.saveRouteWithId(route, isUpdate = isUpdate, awaitServerAck = true)

  override suspend fun fetchRoutesOnce(userId: String): Result<List<DeliveryRoute>> =
    repo.getRoutesOnce(userId)

  override suspend fun seedStarterDataIfNeeded(): Result<Unit> =
    repo.seedStarterDataIfNeeded()
}

class SyncCoordinatorRepository(
  private val appContext: Context,
  private val primary: HomelyDataSource,
  private val dao: HomelyDao,
  private val configStore: ServerConfigStore,
  private val laptopClient: LaptopServerClient,
  private val currentUserId: String,
  private val isLocalTestMode: Boolean,
  private val cloudAdapter: RemoteCloudAdapter? =
    (primary as? HomelyRepository)?.let(::FirestoreCloudAdapter),
  private val isOnlineProvider: () -> Boolean = { isNetworkAvailable(appContext) },
) : HomelyDataSource {

  private val syncMutex = Mutex()
  private val _cloudError = MutableStateFlow<String?>(null)
  val cloudErrorFlow: StateFlow<String?> = _cloudError.asStateFlow()

  fun recordCloudFailure(error: Throwable?) {
    if (isLocalTestMode || !isOnlineProvider()) return
    _cloudError.value = formatCloudErrorReason(error)
  }

  private fun clearCloudError() {
    if (_cloudError.value != null) {
      _cloudError.value = null
    }
  }

  fun observeServerSettings(): Flow<ServerSettings> = configStore.settingsFlow

  fun observeHubs(): Flow<List<HubProfile>> = configStore.hubsFlow

  fun observeActiveHub(): Flow<HubProfile> = configStore.activeHubFlow

  fun observeActiveHubId(): Flow<String> = configStore.activeHubIdFlow

  suspend fun selectHub(hubId: String) {
    configStore.setActiveHub(hubId)
  }

  suspend fun saveHub(hub: HubProfile): HubProfile = configStore.upsertHub(hub)

  suspend fun deleteHub(hubId: String): Boolean = configStore.deleteHub(hubId)

  private fun resolveCreateHubId(incomingHubId: String, activeHubId: String): String {
    val normalizedIncoming = HubCatalog.normalizeHubId(incomingHubId)
    return if (incomingHubId.isNotBlank() && normalizedIncoming != HubCatalog.DEFAULT_HUB_ID) {
      normalizedIncoming
    } else {
      HubCatalog.normalizeHubId(activeHubId)
    }
  }

  fun observePackedOrderOverrides(): Flow<Map<String, Boolean>> = configStore.packedOrderOverridesFlow

  fun observeStockPendingReasons(): Flow<Map<String, String>> = configStore.stockPendingReasonsFlow

  suspend fun setOrderPacked(orderId: String, isPacked: Boolean) {
    configStore.setOrderPacked(orderId, isPacked)
  }

  suspend fun setOrdersPacked(orderIds: List<String>, isPacked: Boolean) {
    configStore.setOrdersPacked(orderIds, isPacked)
  }

  suspend fun markOrderStockPending(orderId: String, reason: String) {
    configStore.markOrderStockPending(orderId, reason)
  }

  suspend fun clearOrderStockPending(orderId: String) {
    configStore.clearOrderStockPending(orderId)
  }

  fun observePendingShops(): Flow<List<PendingShopEntity>> = dao.observePendingShops()

  fun observePendingOrders(): Flow<List<PendingOrderEntity>> = dao.observePendingOrders()

  fun observePendingStockUpdates(): Flow<List<PendingStockUpdateEntity>> =
    dao.observePendingStockUpdates()

  fun observePendingProducts(): Flow<List<PendingProductEntity>> = dao.observePendingProducts()

  fun observePendingPayments(): Flow<List<PendingPaymentEntity>> = dao.observePendingPayments()

  fun observePendingSupplierBills(): Flow<List<PendingSupplierBillEntity>> = dao.observePendingSupplierBills()

  fun observePendingSuppliers(): Flow<List<PendingSupplierEntity>> = dao.observePendingSuppliers()

  fun observePendingRoutes(): Flow<List<PendingRouteEntity>> = dao.observePendingRoutes()

  suspend fun isShopPending(shopId: String): Boolean {
    val settings = configStore.getCurrentSettings()
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()
    val pending = dao.getPendingShopsOnce().firstOrNull { it.localId == shopId || it.remoteShopId == shopId }
      ?: return false
    return !pending.isFullySynced(requireGlobal, requireLaptop)
  }

  suspend fun getPendingShopError(shopId: String): String {
    val pending = dao.getPendingShopsOnce().firstOrNull { it.localId == shopId || it.remoteShopId == shopId }
      ?: return ""
    return pending.lastError.trim()
  }

  suspend fun isProductPending(productId: String): Boolean {
    val settings = configStore.getCurrentSettings()
    val requireGlobal = settings.globalSyncEnabled
    val pending = dao.getPendingProductsOnce().firstOrNull {
      it.localId == productId || it.remoteProductId == productId
    } ?: return false
    return !pending.isFullySynced(requireGlobal)
  }

  suspend fun getPendingProductError(productId: String): String {
    val pending = dao.getPendingProductsOnce().firstOrNull {
      it.localId == productId || it.remoteProductId == productId
    } ?: return ""
    return pending.lastError.trim()
  }

  suspend fun isPaymentPending(paymentId: String): Boolean {
    val settings = configStore.getCurrentSettings()
    val requireGlobal = settings.globalSyncEnabled
    val pending = dao.getPendingPaymentsOnce().firstOrNull {
      it.localId == paymentId || it.remotePaymentId == paymentId
    } ?: return false
    return !pending.isFullySynced(requireGlobal)
  }

  suspend fun getPendingPaymentError(paymentId: String): String {
    val pending = dao.getPendingPaymentsOnce().firstOrNull {
      it.localId == paymentId || it.remotePaymentId == paymentId
    } ?: return ""
    return pending.lastError.trim()
  }

  suspend fun isSupplierPending(supplierId: String): Boolean {
    val settings = configStore.getCurrentSettings()
    val requireGlobal = settings.globalSyncEnabled
    val pending = dao.getPendingSuppliersOnce().firstOrNull {
      it.localId == supplierId || it.remoteSupplierId == supplierId
    } ?: return false
    return !pending.isFullySynced(requireGlobal)
  }

  suspend fun getPendingSupplierError(supplierId: String): String {
    val pending = dao.getPendingSuppliersOnce().firstOrNull {
      it.localId == supplierId || it.remoteSupplierId == supplierId
    } ?: return ""
    return pending.lastError.trim()
  }

  override fun observeShops(userId: String): Flow<List<Shop>> {
    val primaryFlow = primary.observeShops(userId)
      .onEach { remoteShops ->
        if (!isLocalTestMode && isOnlineProvider()) clearCloudError()
        if (remoteShops.isNotEmpty() && !isLocalTestMode) {
          val confirmedRemote = remoteShops.filter { !it.isPendingSync }
          val entities = confirmedRemote.map {
            CachedShopEntity.fromDomainShop(
              it.copy(userId = it.userId.ifBlank { userId }),
              source = "global",
            )
          }
          if (entities.isNotEmpty()) {
            dao.upsertCachedShops(entities)
            val confirmedIds = confirmedRemote.map { it.id }.toSet()
            val settings = configStore.getCurrentSettings()
            val requireGlobal = settings.globalSyncEnabled && !isLocalTestMode
            val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()
            dao.getPendingShopsOnce()
              .filter {
                !it.isUpdate &&
                  !it.globalSynced &&
                  (canonicalCloudId(it.remoteShopId) in confirmedIds || canonicalCloudId(it.localId) in confirmedIds)
              }
              .forEach { pending ->
                val reconciled = pending.copy(
                  globalSynced = true,
                  lastError = if (requireLaptop && !pending.localServerSynced) pending.lastError else "",
                )
                if (reconciled.isFullySynced(requireGlobal, requireLaptop) && settings.autoDeleteSyncedFromPhone) {
                  dao.deletePendingShop(reconciled.localId)
                } else {
                  dao.upsertPendingShop(reconciled)
                }
              }
          }
        }
      }
      .catch { error ->
        if (isPureCancellation(error)) throw error
        recordCloudFailure(error)
        emit(emptyList())
      }
      .onStart { emit(emptyList()) }

    return combine(
      primaryFlow,
      dao.observeCachedShops(),
      dao.observePendingShops(),
      configStore.settingsFlow,
      configStore.activeHubIdFlow,
    ) { remoteShops, cachedEntities, pendingEntities, settings, activeHubId ->
      val requireGlobal = settings.globalSyncEnabled
      val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()

      val byId = LinkedHashMap<String, Shop>()

      // 1. Cached shops from Room (global snapshots, laptop-pulled, and offline-saved)
      cachedEntities
        .filter { belongsToActiveUser(it.userId, userId) }
        .forEach { entity ->
          val rawShop = entity.toDomainShop()
          val mappedId = canonicalCloudId(rawShop.id)
          val shop = if (mappedId != rawShop.id) rawShop.copy(id = mappedId) else rawShop
          val key = shop.id.ifBlank { shop.shopCode }
          byId[key] = shop
        }

      // 2. Live primary (Firestore or Test Mode in-memory) — overwrite cache if primary is newer or equal
      remoteShops.forEach { rawShop ->
        val mappedId = canonicalCloudId(rawShop.id)
        val shop = if (mappedId != rawShop.id) rawShop.copy(id = mappedId) else rawShop
        val key = shop.id.ifBlank { shop.shopCode }
        val existing = byId[key]
        if (existing == null || shop.updatedAtMillis() >= existing.updatedAtMillis()) {
          byId[key] = shop
        }
      }

      // 3. Highest priority: local Room phone queue (unsynced or pending cleanup edits)
      pendingEntities
        .filter { belongsToActiveUser(it.userId, userId) }
        .forEach { pending ->
          val stillPending = !pending.isFullySynced(requireGlobal, requireLaptop)
          val rawDomain = pending.toDomainShop(pendingSync = stillPending)
          val mappedId = canonicalCloudId(rawDomain.id)
          val domainShop = if (mappedId != rawDomain.id) rawDomain.copy(id = mappedId) else rawDomain
          val key = domainShop.id.ifBlank { domainShop.shopCode }
          val existing = byId[key]
          if (existing == null || stillPending || pending.updatedAtMillis >= existing.updatedAtMillis()) {
            byId[key] = domainShop
          }
        }

      byId.values
        .filter { HubCatalog.belongsToHub(it.hubId, activeHubId) }
        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
    }
  }

  override fun observeOrders(userId: String): Flow<List<OrderRecord>> {
    val primaryFlow = primary.observeOrders(userId)
      .onEach { remoteOrders ->
        if (!isLocalTestMode && isOnlineProvider()) clearCloudError()
        if (remoteOrders.isNotEmpty() && !isLocalTestMode) {
          val pendingDeleteKeys = dao.getPendingOrdersOnce()
            .filter { it.pendingDelete }
            .flatMap { listOfNotNull(it.localId.takeIf { id -> id.isNotBlank() }, it.orderCode.takeIf { c -> c.isNotBlank() }) }
            .toSet()
          val entities = remoteOrders
            .filter { !it.isPendingSync && it.id !in pendingDeleteKeys && it.orderCode !in pendingDeleteKeys }
            .map {
              CachedOrderEntity.fromDomainOrder(
                it.copy(userId = it.userId.ifBlank { userId }),
                source = "global",
              )
            }
          if (entities.isNotEmpty()) {
            dao.upsertCachedOrders(entities)
          }
        }
      }
      .catch { error ->
        if (isPureCancellation(error)) throw error
        recordCloudFailure(error)
        emit(emptyList())
      }
      .onStart { emit(emptyList()) }

    return combine(
      primaryFlow,
      dao.observeCachedOrders(),
      dao.observePendingOrders(),
      configStore.settingsFlow,
      configStore.activeHubIdFlow,
    ) { remoteOrders, cachedOrders, pendingOrders, settings, activeHubId ->
      val requireGlobal = settings.globalSyncEnabled
      val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()

      val pendingDeleteKeys = pendingOrders
        .filter { belongsToActiveUser(it.userId, userId) && it.pendingDelete }
        .flatMap {
          listOfNotNull(
            it.localId.takeIf { id -> id.isNotBlank() },
            canonicalCloudId(it.localId).takeIf { id -> id.isNotBlank() },
            it.orderCode.takeIf { c -> c.isNotBlank() },
          )
        }
        .toSet()

      val byId = LinkedHashMap<String, OrderRecord>()
      cachedOrders
        .filter { belongsToActiveUser(it.userId, userId) }
        .filter { it.id !in pendingDeleteKeys && canonicalCloudId(it.id) !in pendingDeleteKeys && it.orderCode !in pendingDeleteKeys }
        .forEach { entity ->
          val rawOrd = entity.toDomainOrder()
          val mappedId = canonicalCloudId(rawOrd.id)
          val mappedShopId = canonicalCloudId(rawOrd.shopId)
          val ord = rawOrd.copy(id = mappedId, shopId = mappedShopId)
          byId[ord.id.ifBlank { ord.orderCode }] = ord
        }
      remoteOrders
        .filter { it.id !in pendingDeleteKeys && canonicalCloudId(it.id) !in pendingDeleteKeys && it.orderCode !in pendingDeleteKeys }
        .forEach { rawOrd ->
          val mappedId = canonicalCloudId(rawOrd.id)
          val ord = rawOrd.copy(id = mappedId, shopId = canonicalCloudId(rawOrd.shopId))
          val key = ord.id.ifBlank { ord.orderCode }
          val existing = byId[key]
          if (existing == null || ord.updatedAtMillis() >= existing.updatedAtMillis()) {
            byId[key] = ord
          }
        }
      pendingOrders
        .filter { belongsToActiveUser(it.userId, userId) && !it.pendingDelete }
        .forEach { pending ->
          val stillPending = !pending.isFullySynced(requireGlobal, requireLaptop)
          val rawOrd = pending.toDomainOrder(pendingSync = stillPending)
          val ord = rawOrd.copy(id = canonicalCloudId(rawOrd.id), shopId = canonicalCloudId(rawOrd.shopId))
          val key = ord.id.ifBlank { ord.orderCode }
          val existing = byId[key]
          if (existing == null || stillPending || pending.createdAtMillis >= existing.updatedAtMillis()) {
            byId[key] = ord
          }
        }

      byId.values
        .filter { HubCatalog.belongsToHub(it.hubId, activeHubId) }
        .sortedByDescending { it.createdAt?.seconds ?: 0L }
    }
  }

  override fun observeStocks(userId: String): Flow<List<StockItem>> {
    val primaryFlow = primary.observeStocks(userId)
      .onEach { remoteStocks ->
        if (!isLocalTestMode && isOnlineProvider()) clearCloudError()
        if (remoteStocks.isNotEmpty() && !isLocalTestMode) {
          dao.upsertCachedStocks(
            remoteStocks.map { CachedStockEntity.fromDomainStock(it, fallbackUserId = userId) }
          )
        }
      }
      .catch { error ->
        if (isPureCancellation(error)) throw error
        recordCloudFailure(error)
        emit(emptyList())
      }
      .onStart { emit(emptyList()) }

    return combine(
      primaryFlow,
      dao.observeCachedStocks(userId),
      dao.observePendingStockUpdates(),
      configStore.activeHubIdFlow,
    ) { remoteStocks, cachedEntities, pendingUpdates, activeHubId ->
      val pendingById = pendingUpdates
        .filter { belongsToActiveUser(it.userId, userId) && HubCatalog.belongsToHub(it.hubId, activeHubId) }
        .associateBy { canonicalCloudId(it.stockId) }

      val byId = LinkedHashMap<String, StockItem>()
      cachedEntities
        .filter { HubCatalog.belongsToHub(it.hubId, activeHubId) }
        .forEach { entity ->
          val rawItem = entity.toDomainStock()
          val mappedId = canonicalCloudId(rawItem.id)
          val item = if (mappedId != rawItem.id) rawItem.copy(id = mappedId) else rawItem
          byId[item.id.ifBlank { item.productCode }] = item
        }
      remoteStocks
        .filter { HubCatalog.belongsToHub(it.hubId, activeHubId) }
        .forEach { rawStock ->
          val mappedId = canonicalCloudId(rawStock.id)
          val stock = if (mappedId != rawStock.id) rawStock.copy(id = mappedId) else rawStock
          val key = stock.id.ifBlank { stock.productCode }
          val existing = byId[key]
          if (existing == null || stock.updatedAtMillis() >= existing.updatedAtMillis()) {
            byId[key] = stock
          }
        }
      pendingById.forEach { (stockId, pending) ->
        val existing = byId[stockId]
        if (existing != null && (!pending.globalSynced || pending.updatedAtMillis >= existing.updatedAtMillis())) {
          byId[stockId] = existing.copy(
            quantity = pending.newQuantity,
            updatedAt = Timestamp(Date(pending.updatedAtMillis)),
          )
        }
      }

      byId.values.sortedBy { it.quantity - it.minThreshold }
    }
  }

  override fun observeProducts(userId: String): Flow<List<Product>> {
    val primaryFlow = primary.observeProducts(userId)
      .onEach { remoteProducts ->
        if (!isLocalTestMode && isOnlineProvider()) clearCloudError()
        if (remoteProducts.isNotEmpty() && !isLocalTestMode) {
          val entities = remoteProducts
            .filter { !it.isPendingSync }
            .map {
              CachedProductEntity.fromDomainProduct(it, fallbackUserId = userId)
            }
          if (entities.isNotEmpty()) {
            dao.upsertCachedProducts(entities)
          }
        }
      }
      .catch { error ->
        if (isPureCancellation(error)) throw error
        recordCloudFailure(error)
        emit(emptyList())
      }
      .onStart { emit(emptyList()) }

    return combine(
      primaryFlow,
      dao.observeCachedProducts(),
      dao.observePendingProducts(),
      configStore.settingsFlow,
      configStore.activeHubIdFlow,
    ) { remoteProducts, cachedEntities, pendingEntities, settings, activeHubId ->
      val requireGlobal = settings.globalSyncEnabled
      val byId = LinkedHashMap<String, Product>()

      cachedEntities
        .filter { belongsToActiveUser(it.userId, userId) }
        .forEach { entity ->
          val prod = entity.toDomainProduct()
          byId[prod.id.ifBlank { prod.productCode }] = prod
        }

      remoteProducts.forEach { prod ->
        val key = prod.id.ifBlank { prod.productCode }
        val existing = byId[key]
        if (existing == null || prod.updatedAtMillis() >= existing.updatedAtMillis()) {
          byId[key] = prod
        }
      }

      pendingEntities
        .filter { belongsToActiveUser(it.userId, userId) }
        .forEach { pending ->
          val stillPending = !pending.isFullySynced(requireGlobal)
          val domainProduct = pending.toDomainProduct(pendingSync = stillPending)
          val key = domainProduct.id.ifBlank { domainProduct.productCode }
          val existing = byId[key]
          if (existing == null || stillPending || pending.updatedAtMillis >= existing.updatedAtMillis()) {
            byId[key] = domainProduct
          }
        }

      byId.values
        .filter { HubCatalog.belongsToHub(it.hubId, activeHubId) }
        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
    }
  }

  override fun observePayments(userId: String): Flow<List<PaymentTransaction>> {
    val primaryFlow = primary.observePayments(userId)
      .onEach { remotePayments ->
        if (!isLocalTestMode && isOnlineProvider()) clearCloudError()
        if (remotePayments.isNotEmpty() && !isLocalTestMode) {
          val entities = remotePayments
            .filter { !it.isPendingSync }
            .map { CachedPaymentEntity.fromDomainPayment(it, fallbackUserId = userId) }
          if (entities.isNotEmpty()) {
            dao.upsertCachedPayments(entities)
          }
        }
      }
      .catch { error ->
        if (isPureCancellation(error)) throw error
        recordCloudFailure(error)
        emit(emptyList())
      }
      .onStart { emit(emptyList()) }

    return combine(
      primaryFlow,
      dao.observeCachedPayments(),
      dao.observePendingPayments(),
      configStore.settingsFlow,
      configStore.activeHubIdFlow,
    ) { remotePayments, cachedEntities, pendingEntities, settings, activeHubId ->
      val requireGlobal = settings.globalSyncEnabled
      val byId = LinkedHashMap<String, PaymentTransaction>()

      cachedEntities
        .filter { belongsToActiveUser(it.userId, userId) }
        .forEach { entity ->
          val payment = entity.toDomainPayment()
          byId[payment.id.ifBlank { payment.receiptCode }] = payment
        }

      remotePayments.forEach { payment ->
        val key = payment.id.ifBlank { payment.receiptCode }
        val existing = byId[key]
        if (existing == null || payment.updatedAtMillis() >= existing.updatedAtMillis()) {
          byId[key] = payment
        }
      }

      pendingEntities
        .filter { belongsToActiveUser(it.userId, userId) }
        .forEach { pending ->
          val stillPending = !pending.isFullySynced(requireGlobal)
          val domainPayment = pending.toDomainPayment(pendingSync = stillPending)
          val key = domainPayment.id.ifBlank { domainPayment.receiptCode }
          val existing = byId[key]
          if (existing == null || stillPending || pending.updatedAtMillis >= existing.updatedAtMillis()) {
            byId[key] = domainPayment
          }
        }

      byId.values
        .filter { HubCatalog.belongsToHub(it.hubId, activeHubId) }
        .sortedWith(
          compareByDescending<PaymentTransaction> { it.paymentDate }
            .thenByDescending { it.createdAt?.seconds ?: 0L }
        )
    }
  }

  override fun observeSupplierBills(userId: String): Flow<List<SupplierBill>> {
    val primaryFlow = primary.observeSupplierBills(userId)
      .onEach { remoteBills ->
        if (!isLocalTestMode && isOnlineProvider()) clearCloudError()
        if (remoteBills.isNotEmpty() && !isLocalTestMode) {
          val entities = remoteBills
            .filter { !it.isPendingSync }
            .map { CachedSupplierBillEntity.fromDomainBill(it, fallbackUserId = userId) }
          if (entities.isNotEmpty()) {
            dao.upsertCachedSupplierBills(entities)
          }
        }
      }
      .catch { error ->
        if (isPureCancellation(error)) throw error
        recordCloudFailure(error)
        emit(emptyList())
      }
      .onStart { emit(emptyList()) }

    return combine(
      primaryFlow,
      dao.observeCachedSupplierBills(),
      dao.observePendingSupplierBills(),
      configStore.settingsFlow,
      configStore.activeHubIdFlow,
    ) { remoteBills, cachedEntities, pendingEntities, settings, activeHubId ->
      val requireGlobal = settings.globalSyncEnabled
      val byId = LinkedHashMap<String, SupplierBill>()

      cachedEntities
        .filter { belongsToActiveUser(it.userId, userId) }
        .forEach { entity ->
          val bill = entity.toDomainBill()
          byId[bill.id.ifBlank { bill.billNumber }] = bill
        }

      remoteBills.forEach { bill ->
        val key = bill.id.ifBlank { bill.billNumber }
        val existing = byId[key]
        if (existing == null || bill.updatedAtMillis() >= existing.updatedAtMillis()) {
          byId[key] = bill
        }
      }

      pendingEntities
        .filter { belongsToActiveUser(it.userId, userId) }
        .forEach { pending ->
          val stillPending = !pending.isFullySynced(requireGlobal)
          val domainBill = pending.toDomainBill(pendingSync = stillPending)
          val key = domainBill.id.ifBlank { domainBill.billNumber }
          val existing = byId[key]
          if (existing == null || stillPending || pending.updatedAtMillis >= existing.updatedAtMillis()) {
            byId[key] = domainBill
          }
        }

      byId.values
        .filter { HubCatalog.belongsToHub(it.hubId, activeHubId) }
        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
    }
  }

  override fun observeSuppliers(userId: String): Flow<List<Supplier>> {
    val primaryFlow = primary.observeSuppliers(userId)
      .onEach { remoteSuppliers ->
        if (!isLocalTestMode && isOnlineProvider()) clearCloudError()
        if (remoteSuppliers.isNotEmpty() && !isLocalTestMode) {
          val entities = remoteSuppliers
            .filter { !it.isPendingSync }
            .map { CachedSupplierEntity.fromDomainSupplier(it, fallbackUserId = userId) }
          if (entities.isNotEmpty()) {
            dao.upsertCachedSuppliers(entities)
          }
        }
      }
      .catch { error ->
        if (isPureCancellation(error)) throw error
        recordCloudFailure(error)
        emit(emptyList())
      }
      .onStart { emit(emptyList()) }

    return combine(
      primaryFlow,
      dao.observeCachedSuppliers(),
      dao.observePendingSuppliers(),
      configStore.settingsFlow,
      configStore.activeHubIdFlow,
    ) { remoteSuppliers, cachedEntities, pendingEntities, settings, activeHubId ->
      val requireGlobal = settings.globalSyncEnabled
      val byId = LinkedHashMap<String, Supplier>()

      cachedEntities
        .filter { belongsToActiveUser(it.userId, userId) }
        .forEach { entity ->
          val sup = entity.toDomainSupplier()
          byId[sup.id.ifBlank { sup.supplierCode }] = sup
        }

      remoteSuppliers.forEach { sup ->
        val key = sup.id.ifBlank { sup.supplierCode }
        val existing = byId[key]
        if (existing == null || sup.updatedAtMillis() >= existing.updatedAtMillis()) {
          byId[key] = sup
        }
      }

      pendingEntities
        .filter { belongsToActiveUser(it.userId, userId) }
        .forEach { pending ->
          val stillPending = !pending.isFullySynced(requireGlobal)
          val domainSup = pending.toDomainSupplier(pendingSync = stillPending)
          val key = domainSup.id.ifBlank { domainSup.supplierCode }
          val existing = byId[key]
          if (existing == null || stillPending || pending.updatedAtMillis >= existing.updatedAtMillis()) {
            byId[key] = domainSup
          }
        }

      byId.values
        .filter { HubCatalog.belongsToHub(it.hubId, activeHubId) }
        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeMeta(userId: String): Flow<OperationsMeta?> {
    return configStore.activeHubIdFlow.flatMapLatest { rawActiveHubId ->
      val activeHubId = HubCatalog.normalizeHubId(rawActiveHubId)
      val primaryFlow = primary.observeMetaForHub(userId, activeHubId)
        .onEach { remoteMeta ->
          if (!isLocalTestMode && isOnlineProvider()) clearCloudError()
          if (remoteMeta != null && !isLocalTestMode) {
            dao.upsertCachedMeta(
              CachedMetaEntity.fromDomainMeta(
                remoteMeta.copy(hubId = activeHubId),
                fallbackUserId = userId,
                fallbackHubId = activeHubId,
              )
            )
          }
        }
        .catch { error ->
          if (isPureCancellation(error)) throw error
          recordCloudFailure(error)
          emit(null)
        }
        .onStart { emit(null) }

      combine(
        primaryFlow,
        dao.observeCachedMetaByKey(CachedMetaEntity.keyFor(userId, activeHubId)),
      ) { remoteMeta, cachedMeta ->
        remoteMeta ?: cachedMeta?.toDomainMeta()
      }
    }
  }

  override fun observeRoutes(): Flow<List<DeliveryRoute>> {
    val primaryFlow = primary.observeRoutes()
      .onEach { remoteRoutes ->
        if (!isLocalTestMode && isOnlineProvider()) clearCloudError()
        if (remoteRoutes.isNotEmpty() && !isLocalTestMode) {
          val settings = configStore.getCurrentSettings()
          val requireGlobal = settings.globalSyncEnabled && !isLocalTestMode
          val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()
          val pendingList = dao.getPendingRoutesOnce()
          val unsyncedIds = pendingList
            .filter { !it.isFullySynced(requireGlobal, requireLaptop) }
            .map { it.routeId }
            .toSet()

          val toCache = remoteRoutes
            .filter { it.id !in unsyncedIds }
            .map { DeliveryRouteEntity.fromDomainRoute(it) }
          if (toCache.isNotEmpty()) {
            dao.upsertRoutes(toCache)
          }

          val confirmedIds = remoteRoutes.map { it.id }.toSet()
          pendingList
            .filter { !it.globalSynced && it.routeId in confirmedIds }
            .forEach { pending ->
              val reconciled = pending.copy(
                globalSynced = true,
                lastError = if (requireLaptop && !pending.localServerSynced) pending.lastError else "",
              )
              if (reconciled.isFullySynced(requireGlobal, requireLaptop) && settings.autoDeleteSyncedFromPhone) {
                dao.deletePendingRoute(reconciled.routeId)
              } else {
                dao.upsertPendingRoute(reconciled)
              }
            }
        }
      }
      .catch { error ->
        if (isPureCancellation(error)) throw error
        recordCloudFailure(error)
        emit(emptyList())
      }
      .onStart { emit(emptyList()) }

    return combine(
      primaryFlow,
      dao.observeRoutes(),
      dao.observePendingRoutes(),
      configStore.settingsFlow,
      configStore.activeHubIdFlow,
    ) { remoteRoutes, roomRoutes, pendingRoutes, settings, activeHubId ->
      val requireGlobal = settings.globalSyncEnabled
      val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()

      val byId = LinkedHashMap<String, DeliveryRoute>()
      roomRoutes.forEach { entity ->
        byId[entity.id] = entity.toDomainRoute()
      }

      if (!isLocalTestMode) {
        remoteRoutes.forEach { route ->
          byId[route.id] = route
        }
      } else if (byId.none { HubCatalog.belongsToHub(it.value.hubId, activeHubId) }) {
        remoteRoutes
          .filter { HubCatalog.belongsToHub(it.hubId, activeHubId) }
          .forEach { route ->
            byId[route.id] = route
          }
      }

      pendingRoutes
        .filter { belongsToActiveUser(it.userId, currentUserId) }
        .forEach { pending ->
          val stillPending = !pending.isFullySynced(requireGlobal, requireLaptop)
          if (stillPending || !byId.containsKey(pending.routeId)) {
            byId[pending.routeId] = pending.toDomainRoute()
          }
        }

      val hubRoutes = byId.values.filter { HubCatalog.belongsToHub(it.hubId, activeHubId) }
      if (hubRoutes.isEmpty() && HubCatalog.normalizeHubId(activeHubId) == HubCatalog.DEFAULT_HUB_ID) {
        RoutesCatalog.starterRoutes
      } else {
        hubRoutes.sortedWith(compareBy<DeliveryRoute> { it.colorIndex }.thenBy { it.id })
      }
    }
  }

  override suspend fun seedStarterDataIfNeeded(): Result<Unit> {
    val routesRes = seedRoutesIfNeeded()
    if (!isLocalTestMode && !isOnlineProvider()) {
      return Result.success(Unit)
    }
    if (configStore.getCurrentActiveHubId() != HubCatalog.DEFAULT_HUB_ID) {
      return Result.success(Unit)
    }
    val res = cloudAdapter?.seedStarterDataIfNeeded() ?: primary.seedStarterDataIfNeeded()
    if (res.isFailure) {
      recordCloudFailure(res.exceptionOrNull())
    } else if (routesRes.isSuccess) {
      clearCloudError()
    }
    return res
  }

  override suspend fun seedRoutesIfNeeded(): Result<Unit> {
    val activeHubId = configStore.getCurrentActiveHubId()
    val hasDefaultRoutes = dao.getRoutesOnce().any { HubCatalog.belongsToHub(it.hubId, HubCatalog.DEFAULT_HUB_ID) }
    if (activeHubId == HubCatalog.DEFAULT_HUB_ID && !hasDefaultRoutes) {
      dao.upsertRoutes(RoutesCatalog.starterRoutes.map { DeliveryRouteEntity.fromDomainRoute(it) })
    }
    if (activeHubId == HubCatalog.DEFAULT_HUB_ID && !isLocalTestMode && isOnlineProvider()) {
      val res = primary.seedRoutesIfNeeded()
      if (res.isFailure) {
        recordCloudFailure(res.exceptionOrNull())
        return res
      } else {
        clearCloudError()
      }
    }
    return Result.success(Unit)
  }

  override suspend fun saveRoute(route: DeliveryRoute): Result<Unit> {
    val now = System.currentTimeMillis()
    val activeHubId = configStore.getCurrentActiveHubId()
    if (activeHubId == HubCatalog.DEFAULT_HUB_ID &&
      dao.getRoutesOnce().none { HubCatalog.belongsToHub(it.hubId, HubCatalog.DEFAULT_HUB_ID) }
    ) {
      dao.upsertRoutes(RoutesCatalog.starterRoutes.map { DeliveryRouteEntity.fromDomainRoute(it) })
    }
    val existingPending = dao.getPendingRoutesOnce().firstOrNull { it.routeId == route.id }
    val isUpdate = existingPending?.isUpdate
      ?: dao.getRoutesOnce().any { it.id == route.id }
    val resolvedHubId = if (isUpdate) {
      HubCatalog.normalizeHubId(route.hubId)
    } else {
      resolveCreateHubId(route.hubId, activeHubId)
    }
    val cleanRoute = normalizeRouteForFirestore(route.copy(hubId = resolvedHubId))

    dao.upsertRoute(DeliveryRouteEntity.fromDomainRoute(cleanRoute).copy(updatedAtMillis = now))
    val initialPending = PendingRouteEntity.fromDomainRoute(
      route = cleanRoute,
      userId = currentUserId,
      isUpdate = isUpdate,
    ).copy(
      createdAtMillis = existingPending?.createdAtMillis ?: now,
      updatedAtMillis = now,
    )
    dao.upsertPendingRoute(initialPending)

    if (isLocalTestMode) {
      primary.saveRoute(cleanRoute)
    }

    val settings = configStore.getCurrentSettings()
    val afterSync = pushPendingRouteToServers(initialPending, settings)
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()
    val fullySynced = afterSync.isFullySynced(requireGlobal, requireLaptop)

    if (fullySynced && settings.autoDeleteSyncedFromPhone) {
      dao.deletePendingRoute(afterSync.routeId)
    } else {
      dao.upsertPendingRoute(afterSync)
    }
    return Result.success(Unit)
  }

  suspend fun restoreRouteFromBackup(route: DeliveryRoute): Result<Unit> {
    val now = System.currentTimeMillis()
    val existingPending = dao.getPendingRoutesOnce().firstOrNull { it.routeId == route.id }
    val isUpdate = existingPending?.isUpdate
      ?: dao.getRoutesOnce().any { it.id == route.id }
    val cleanRoute = normalizeRouteForFirestore(
      route.copy(hubId = HubCatalog.normalizeHubId(route.hubId))
    )

    dao.upsertRoute(DeliveryRouteEntity.fromDomainRoute(cleanRoute).copy(updatedAtMillis = now))
    val initialPending = PendingRouteEntity.fromDomainRoute(
      route = cleanRoute,
      userId = currentUserId,
      isUpdate = isUpdate,
    ).copy(
      createdAtMillis = existingPending?.createdAtMillis ?: now,
      updatedAtMillis = now,
    )
    dao.upsertPendingRoute(initialPending)

    if (isLocalTestMode) {
      primary.saveRoute(cleanRoute)
    }

    val settings = configStore.getCurrentSettings()
    val afterSync = pushPendingRouteToServers(initialPending, settings)
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()
    val fullySynced = afterSync.isFullySynced(requireGlobal, requireLaptop)

    if (fullySynced && settings.autoDeleteSyncedFromPhone) {
      dao.deletePendingRoute(afterSync.routeId)
    } else {
      dao.upsertPendingRoute(afterSync)
    }
    return Result.success(Unit)
  }

  private suspend fun pushPendingRouteToServers(
    entity: PendingRouteEntity,
    settings: ServerSettings,
  ): PendingRouteEntity {
    var globalOk = entity.globalSynced
    var localOk = entity.localServerSynced
    val errors = mutableListOf<String>()
    val domainRoute = normalizeRouteForFirestore(entity.toDomainRoute())

    val cloud = cloudAdapter
    if (settings.globalSyncEnabled && isLocalTestMode && !globalOk) {
      errors += "Cloud: Sign in with Google to sync"
    } else if (settings.globalSyncEnabled && !isLocalTestMode && cloud != null && !globalOk) {
      if (isOnlineProvider()) {
        val res = cloud.upsertRoute(domainRoute, isUpdate = entity.isUpdate)
        if (res.isSuccess) {
          globalOk = true
        } else {
          errors += "Cloud: ${res.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      } else {
        errors += "Cloud: No internet"
      }
    }

    if (settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank() && !localOk) {
      val res = laptopClient.pushRoute(settings.laptopServerUrl, settings.laptopApiToken, domainRoute)
      if (res.isSuccess) {
        localOk = true
      } else {
        errors += "Laptop: ${res.exceptionOrNull()?.localizedMessage ?: "unreachable"}"
      }
    }

    return entity.copy(
      userId = currentUserId,
      globalSynced = globalOk,
      localServerSynced = localOk,
      lastError = errors.joinToString(" | "),
      updatedAtMillis = System.currentTimeMillis(),
    )
  }

  override suspend fun saveShop(shop: Shop): Result<String> {
    val now = System.currentTimeMillis()
    val isUpdate = shop.id.isNotBlank()
    val targetId = if (isUpdate) {
      shop.id
    } else {
      "shop_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    }
    val today = todayString()
    val activeHubId = configStore.getCurrentActiveHubId()
    val resolvedHubId = if (isUpdate) {
      HubCatalog.normalizeHubId(shop.hubId)
    } else {
      resolveCreateHubId(shop.hubId, activeHubId)
    }
    val normalizedShop = normalizeForFirestore(
      shop.copy(
        id = targetId,
        userId = currentUserId,
        hubId = resolvedHubId,
        enquiryDate = shop.enquiryDate.ifBlank { today },
        callDate = shop.callDate.ifBlank { today },
        lastCallDate = shop.lastCallDate.ifBlank { today },
        updatedAt = Timestamp(Date(now)),
      )
    )

    // 1. Always save durably to the phone's Room database first so zero data is ever lost.
    val initialPending = PendingShopEntity.fromDomainShop(
      shop = normalizedShop,
      localId = targetId,
      userId = currentUserId,
      isUpdate = isUpdate,
    ).copy(updatedAtMillis = now)
    dao.upsertPendingShop(initialPending)
    dao.upsertCachedShops(
      listOf(CachedShopEntity.fromDomainShop(normalizedShop, source = "local").copy(updatedAtMillis = now))
    )

    if (isLocalTestMode) {
      primary.saveShop(normalizedShop)
    }

    // 2. Attempt immediate sync to active servers (Global + Laptop).
    val settings = configStore.getCurrentSettings()
    val afterSync = pushPendingShopToServers(initialPending, settings)

    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()
    val fullySynced = afterSync.isFullySynced(requireGlobal, requireLaptop)

    if (fullySynced) {
      dao.upsertCachedShops(
        listOf(
          CachedShopEntity.fromDomainShop(afterSync.toDomainShop(pendingSync = false), source = "synced")
            .copy(updatedAtMillis = now)
        )
      )
      if (settings.autoDeleteSyncedFromPhone) {
        dao.deletePendingShop(afterSync.localId)
      } else {
        dao.upsertPendingShop(afterSync)
      }
    } else {
      dao.upsertPendingShop(afterSync)
    }

    return Result.success(targetId)
  }

  override suspend fun updateShopRoute(shopId: String, newRouteId: String): Result<Unit> {
    return applyShopMutation(
      shopId = shopId,
      mutateShop = { shop, now ->
        shop.copy(
          routeId = newRouteId,
          updatedAt = Timestamp(Date(now)),
        )
      },
      pushPrimaryInTestMode = {
        primary.updateShopRoute(shopId, newRouteId)
      },
      pushGlobalDirect = { cloud ->
        cloud.updateShopRoute(shopId, newRouteId)
      },
    )
  }

  override suspend fun updateShopStatus(shopId: String, newStatus: String): Result<Unit> {
    return applyShopMutation(
      shopId = shopId,
      mutateShop = { shop, now ->
        shop.copy(
          status = newStatus,
          updatedAt = Timestamp(Date(now)),
        )
      },
      pushPrimaryInTestMode = {
        primary.updateShopStatus(shopId, newStatus)
      },
      pushGlobalDirect = { cloud ->
        cloud.updateShopStatus(shopId, newStatus)
      },
    )
  }

  override suspend fun updateShopInquiryStatus(
    shopId: String,
    inquiryStatus: String,
    markCalledToday: Boolean,
  ): Result<Unit> {
    val today = todayString()
    return applyShopMutation(
      shopId = shopId,
      mutateShop = { shop, now ->
        shop.copy(
          inquiryStatus = inquiryStatus,
          lastCallDate = if (markCalledToday) today else shop.lastCallDate,
          updatedAt = Timestamp(Date(now)),
        )
      },
      pushPrimaryInTestMode = {
        primary.updateShopInquiryStatus(shopId, inquiryStatus, markCalledToday)
      },
      pushGlobalDirect = { cloud ->
        cloud.updateShopInquiryStatus(
          shopId = shopId,
          inquiryStatus = inquiryStatus,
          markCalledToday = markCalledToday,
        )
      },
    )
  }

  private suspend fun applyShopMutation(
    shopId: String,
    mutateShop: (Shop, Long) -> Shop,
    pushPrimaryInTestMode: suspend () -> Result<Unit>,
    pushGlobalDirect: suspend (RemoteCloudAdapter) -> Result<Unit>,
  ): Result<Unit> {
    val now = System.currentTimeMillis()
    val settings = configStore.getCurrentSettings()
    val pushGlobal = settings.globalSyncEnabled && !isLocalTestMode
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()

    // 1. Update in-memory test repository if active
    if (isLocalTestMode) {
      pushPrimaryInTestMode()
    }

    // 2. Find latest snapshot of the shop across pending_shops, cached_shops, and primary
    val pending = dao.getPendingShopsOnce().firstOrNull { it.localId == shopId || it.remoteShopId == shopId }
    val cached = dao.observeCachedShops().first().firstOrNull { it.id == shopId }
    val baseShop = pending?.toDomainShop(pendingSync = true)
      ?: cached?.toDomainShop()
      ?: runCatching {
        withTimeoutOrNull(800L) {
          primary.observeShops(currentUserId).first().firstOrNull { it.id == shopId }
        }
      }.getOrNull()

    if (baseShop == null) {
      val cloud = cloudAdapter
      return if (!isLocalTestMode && cloud != null && isOnlineProvider()) {
        pushGlobalDirect(cloud)
      } else if (isLocalTestMode) {
        pushPrimaryInTestMode()
      } else {
        Result.failure(IllegalStateException("Shop not cached locally yet"))
      }
    }

    val updatedShop = mutateShop(baseShop, now)
      .copy(userId = currentUserId, updatedAt = Timestamp(Date(now)))

    // 3. Persist locally in cached_shops immediately so UI & offline state stay accurate
    dao.upsertCachedShops(
      listOf(CachedShopEntity.fromDomainShop(updatedShop, source = cached?.source ?: "local").copy(updatedAtMillis = now))
    )

    // 4. Push to Global Cloud if enabled & authenticated
    var globalOk = pending?.globalSynced ?: false
    val errors = mutableListOf<String>()
    val cloud = cloudAdapter
    if (requireGlobal && isLocalTestMode) {
      globalOk = false
      errors += "Cloud: Sign in with Google to sync"
    } else if (pushGlobal && cloud != null) {
      globalOk = false
      if (isOnlineProvider()) {
        val directRes = pushGlobalDirect(cloud)
        if (directRes.isSuccess) {
          globalOk = true
        } else {
          val err = directRes.exceptionOrNull()
          val isNotFound = err is FirebaseFirestoreException && err.code == FirebaseFirestoreException.Code.NOT_FOUND
          if (isNotFound) {
            val createRes = cloud.upsertShop(
              normalizeForFirestore(updatedShop),
              isUpdate = false,
            )
            if (createRes.isSuccess) {
              globalOk = true
            } else {
              errors += "Cloud: ${createRes.exceptionOrNull()?.localizedMessage ?: "failed"}"
            }
          } else {
            errors += "Cloud: ${err?.localizedMessage ?: "failed"}"
          }
        }
      } else {
        errors += "Cloud: No internet"
      }
    }

    // 5. Push to Laptop Local Server if enabled
    var localOk = false
    if (requireLaptop) {
      val push = laptopClient.pushShop(
        settings.laptopServerUrl,
        settings.laptopApiToken,
        updatedShop.copy(isPendingSync = false),
      )
      if (push.isSuccess) {
        localOk = true
      } else {
        errors += "Laptop: ${push.exceptionOrNull()?.localizedMessage ?: "unreachable"}"
      }
    }

    // 6. Queue into pending_shops whenever any active target is not yet synced (or preserve existing queue entry)
    val needsRetryQueue = (requireGlobal && !globalOk) || (requireLaptop && !localOk)
    if (needsRetryQueue || pending != null) {
      val entity = PendingShopEntity.fromDomainShop(
        shop = updatedShop,
        localId = pending?.localId ?: shopId,
        userId = currentUserId,
        isUpdate = pending?.isUpdate ?: true,
      ).copy(
        remoteShopId = pending?.remoteShopId?.ifBlank { shopId } ?: shopId,
        globalSynced = globalOk,
        localServerSynced = localOk,
        lastError = errors.joinToString(" | "),
        createdAtMillis = pending?.createdAtMillis ?: now,
        updatedAtMillis = now,
      )
      val done = entity.isFullySynced(requireGlobal, requireLaptop)
      if (done && settings.autoDeleteSyncedFromPhone && pending != null) {
        dao.deletePendingShop(entity.localId)
      } else if (!done || pending != null) {
        dao.upsertPendingShop(entity)
      }
    }

    return Result.success(Unit)
  }

  override suspend fun placeOrder(
    shop: Shop,
    items: List<Pair<CatalogProduct, Int>>,
    note: String,
  ): Result<String> {
    val validItems = items.filter { it.second > 0 }
    if (validItems.isEmpty()) {
      return Result.failure(IllegalArgumentException("Select at least one product to place an order."))
    }

    val orderId = "ord_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    val orderCode = "ORD-${(System.currentTimeMillis() % 9000 + 1000)}"
    val today = todayString()
    val totalAmount = validItems.sumOf { (prod, qty) -> prod.defaultPrice * qty }
    val itemCount = validItems.sumOf { it.second }
    val itemsSummary = validItems.joinToString(", ") { (prod, qty) -> "${prod.code} x$qty" }.take(780)
    val orderHubId = resolveCreateHubId(shop.hubId, configStore.getCurrentActiveHubId())

    val entity = PendingOrderEntity(
      localId = orderId,
      orderCode = orderCode,
      userId = currentUserId,
      hubId = orderHubId,
      shopId = shop.id,
      shopCode = shop.shopCode,
      shopName = shop.name,
      routeId = shop.routeId,
      status = OrderStatus.CONFIRMED,
      totalAmount = totalAmount,
      itemCount = itemCount,
      itemsSummary = itemsSummary,
      orderDate = today,
      note = note.trim(),
    )

    // Save durably to Room first
    dao.upsertPendingOrder(entity)
    // Also update cached shop metadata immediately so offline UI reflects latest call/order date
    val cachedShop = dao.observeCachedShops().first().firstOrNull { it.id == shop.id }
    if (cachedShop != null) {
      dao.upsertCachedShops(
        listOf(
          cachedShop.copy(
            inquiryStatus = "confirmed",
            lastOrderDate = today,
            lastCallDate = today,
            updatedAtMillis = System.currentTimeMillis(),
          )
        )
      )
    }

    if (isLocalTestMode) {
      val localRepo = primary as? LocalTestRepository
      if (localRepo != null) {
        localRepo.upsertOrderExact(entity.toDomainOrder(pendingSync = true), markShopConfirmed = true)
      } else {
        primary.placeOrder(shop, items, note)
      }
    }

    val settings = configStore.getCurrentSettings()
    val afterSync = pushPendingOrderToServers(entity, settings)

    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()
    val fullySynced = afterSync.isFullySynced(requireGlobal, requireLaptop)

    if (isLocalTestMode) {
      (primary as? LocalTestRepository)?.upsertOrderExact(
        afterSync.toDomainOrder(pendingSync = !fullySynced),
        markShopConfirmed = false,
      )
    }

    if (fullySynced) {
      dao.upsertCachedOrders(
        listOf(CachedOrderEntity.fromDomainOrder(afterSync.toDomainOrder(pendingSync = false), source = "synced"))
      )
      if (settings.autoDeleteSyncedFromPhone) {
        dao.deletePendingOrder(afterSync.localId)
      } else {
        dao.upsertPendingOrder(afterSync)
      }
    } else {
      dao.upsertPendingOrder(afterSync)
    }

    // Automatically deduct ordered quantities from inventory & product catalog
    val deductDeltas = OrderStockDeltaHelper.fromCartItems(validItems).mapValues { -it.value }
    applyOrderStockDelta(deductDeltas, orderHubId)

    return Result.success(orderId)
  }

  override suspend fun updateOrderStatus(
    orderId: String,
    newStatus: String,
    note: String?,
  ): Result<Unit> {
    val now = System.currentTimeMillis()
    val settings = configStore.getCurrentSettings()
    val pushGlobal = settings.globalSyncEnabled && !isLocalTestMode
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()

    val pending = dao.getPendingOrdersOnce().firstOrNull { it.localId == orderId || it.orderCode == orderId }
    if (pending?.pendingDelete == true) {
      return Result.success(Unit)
    }
    val cached = dao.observeCachedOrders().first().firstOrNull { it.id == orderId || it.orderCode == orderId }
    val baseOrder = pending?.toDomainOrder(pendingSync = true)
      ?: cached?.toDomainOrder()
      ?: runCatching {
        withTimeoutOrNull(800L) {
          primary.observeOrders(currentUserId).first().firstOrNull { it.id == orderId || it.orderCode == orderId }
        }
      }.getOrNull()

    val resolvedOrderId = baseOrder?.id?.takeIf { it.isNotBlank() } ?: orderId
    val normalizedNote = note?.trim()
    if (
      baseOrder != null &&
      baseOrder.status == newStatus &&
      (normalizedNote == null || baseOrder.note == normalizedNote)
    ) {
      return Result.success(Unit)
    }

    val shouldRestoreStock = baseOrder != null &&
      OrderStatus.isUndelivered(newStatus) &&
      !OrderStatus.isTerminal(baseOrder.status)
    val shouldDeductAgain = baseOrder != null &&
      OrderStatus.isUndelivered(baseOrder.status) &&
      OrderStatus.isActiveDispatch(newStatus)

    if (isLocalTestMode) {
      primary.updateOrderStatus(resolvedOrderId, newStatus, note)
    }

    if (OrderStatus.isTerminal(newStatus)) {
      configStore.setOrderPacked(resolvedOrderId, false)
      configStore.clearOrderStockPending(resolvedOrderId)
    }

    val updatedOrder = baseOrder?.copy(
      status = newStatus,
      note = normalizedNote ?: baseOrder.note,
      updatedAt = Timestamp(Date(now)),
    )

    if (updatedOrder != null) {
      dao.upsertCachedOrders(
        listOf(
          CachedOrderEntity.fromDomainOrder(updatedOrder, source = cached?.source ?: "local")
            .copy(updatedAtMillis = now)
        )
      )
    }

    var globalOk = false
    val errors = mutableListOf<String>()
    val cloud = cloudAdapter
    if (requireGlobal && isLocalTestMode) {
      errors += "Cloud: Sign in with Google to sync"
    } else if (pushGlobal && cloud != null) {
      if (isOnlineProvider()) {
        val res = cloud.updateOrderStatus(resolvedOrderId, newStatus, note)
        if (res.isSuccess) {
          globalOk = true
        } else {
          val err = res.exceptionOrNull()
          val isNotFound = err is FirebaseFirestoreException && err.code == FirebaseFirestoreException.Code.NOT_FOUND
          if (isNotFound && updatedOrder != null) {
            val createRes = cloud.placeRawOrderWithHub(
              orderDocId = updatedOrder.id.ifBlank { resolvedOrderId },
              orderCode = updatedOrder.orderCode.ifBlank { "ORD-${now % 9000 + 1000}" },
              shopId = updatedOrder.shopId.ifBlank { "shop_unknown" },
              shopCode = updatedOrder.shopCode.ifBlank { "SHP-000" },
              shopName = updatedOrder.shopName.ifBlank { "Retail Shop" },
              routeId = updatedOrder.routeId.ifBlank { RoutesCatalog.UNALLOCATED },
              status = newStatus,
              totalAmount = updatedOrder.totalAmount.coerceAtLeast(0.0),
              itemCount = updatedOrder.itemCount.coerceAtLeast(1),
              itemsSummary = updatedOrder.itemsSummary.ifBlank { "Order items" },
              orderDate = updatedOrder.orderDate.ifBlank { todayString() },
              note = updatedOrder.note,
              hubId = HubCatalog.normalizeHubId(updatedOrder.hubId),
            )
            if (createRes.isSuccess) {
              globalOk = true
            } else {
              errors += "Cloud: ${createRes.exceptionOrNull()?.localizedMessage ?: "failed"}"
            }
          } else {
            errors += "Cloud: ${err?.localizedMessage ?: "failed"}"
          }
        }
      } else {
        errors += "Cloud: No internet"
      }
    }

    var localOk = false
    if (requireLaptop && updatedOrder != null) {
      val push = laptopClient.pushOrder(
        settings.laptopServerUrl,
        settings.laptopApiToken,
        updatedOrder.copy(userId = currentUserId, isPendingSync = false),
      )
      if (push.isSuccess) {
        localOk = true
      } else {
        errors += "Laptop: ${push.exceptionOrNull()?.localizedMessage ?: "unreachable"}"
      }
    }

    val errorMsg = errors.joinToString(" | ")
    if (pending != null) {
      val updatedPending = pending.copy(
        userId = currentUserId,
        status = newStatus,
        note = normalizedNote ?: pending.note,
        globalSynced = if (requireGlobal) globalOk else pending.globalSynced,
        localServerSynced = if (requireLaptop) localOk else pending.localServerSynced,
        lastError = if ((!requireGlobal || globalOk) && (!requireLaptop || localOk)) "" else errorMsg,
      )
      if (updatedPending.isFullySynced(requireGlobal, requireLaptop) && settings.autoDeleteSyncedFromPhone) {
        dao.deletePendingOrder(updatedPending.localId)
      } else {
        dao.upsertPendingOrder(updatedPending)
      }
    } else if (updatedOrder != null && ((requireGlobal && !globalOk) || (requireLaptop && !localOk))) {
      dao.upsertPendingOrder(
        PendingOrderEntity(
          localId = updatedOrder.id.ifBlank { resolvedOrderId },
          orderCode = updatedOrder.orderCode,
          userId = currentUserId,
          hubId = HubCatalog.normalizeHubId(updatedOrder.hubId),
          shopId = updatedOrder.shopId,
          shopCode = updatedOrder.shopCode,
          shopName = updatedOrder.shopName,
          routeId = updatedOrder.routeId,
          status = newStatus,
          totalAmount = updatedOrder.totalAmount,
          itemCount = updatedOrder.itemCount,
          itemsSummary = updatedOrder.itemsSummary,
          orderDate = updatedOrder.orderDate,
          note = updatedOrder.note,
          isUpdate = true,
          globalSynced = globalOk,
          localServerSynced = localOk,
          lastError = errorMsg,
          createdAtMillis = now,
        )
      )
    }

    if (shouldRestoreStock && baseOrder != null) {
      applyOrderStockDelta(
        OrderStockDeltaHelper.parseQuantitiesByCode(baseOrder.itemsSummary),
        HubCatalog.normalizeHubId(baseOrder.hubId),
      )
    } else if (shouldDeductAgain && baseOrder != null) {
      applyOrderStockDelta(
        OrderStockDeltaHelper.parseQuantitiesByCode(baseOrder.itemsSummary).mapValues { -it.value },
        HubCatalog.normalizeHubId(baseOrder.hubId),
      )
    }

    return Result.success(Unit)
  }

  override suspend fun updateOrderDetails(
    orderId: String,
    items: List<Pair<CatalogProduct, Int>>,
    note: String,
  ): Result<Unit> {
    val validItems = items.filter { it.second > 0 }
    if (validItems.isEmpty()) {
      return Result.failure(IllegalArgumentException("Select at least one product to update the order."))
    }

    val now = System.currentTimeMillis()
    val settings = configStore.getCurrentSettings()
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()

    val pending = dao.getPendingOrdersOnce().firstOrNull { it.localId == orderId || it.orderCode == orderId }
    val cached = dao.observeCachedOrders().first().firstOrNull { it.id == orderId || it.orderCode == orderId }
    val baseOrder = pending?.toDomainOrder(pendingSync = true)
      ?: cached?.toDomainOrder()
      ?: runCatching {
        withTimeoutOrNull(800L) {
          primary.observeOrders(currentUserId).first().firstOrNull { it.id == orderId || it.orderCode == orderId }
        }
      }.getOrNull()
      ?: return Result.failure(IllegalStateException("Order not found"))

    if (OrderStatus.isTerminal(baseOrder.status)) {
      return Result.failure(IllegalStateException("Delivered or undelivered orders cannot be edited."))
    }

    val deltas = OrderStockDeltaHelper.computeDeltaBetweenOrders(baseOrder.itemsSummary, validItems)

    val resolvedOrderId = baseOrder.id.ifBlank { orderId }
    val totalAmount = validItems.sumOf { (prod, qty) -> prod.defaultPrice * qty }
    val itemCount = validItems.sumOf { it.second }.coerceIn(1, 100000)
    val itemsSummary = validItems.joinToString(", ") { (prod, qty) -> "${prod.code} x$qty" }.take(780)
    val cleanNote = note.trim().take(500)

    val updatedOrder = baseOrder.copy(
      totalAmount = totalAmount,
      itemCount = itemCount,
      itemsSummary = itemsSummary,
      note = cleanNote,
      updatedAt = Timestamp(Date(now)),
    )

    if (isLocalTestMode) {
      primary.updateOrderDetails(resolvedOrderId, validItems, cleanNote)
    }

    dao.upsertCachedOrders(
      listOf(
        CachedOrderEntity.fromDomainOrder(updatedOrder, source = cached?.source ?: "local")
          .copy(updatedAtMillis = now)
      )
    )

    val pendingEntity = PendingOrderEntity(
      localId = resolvedOrderId,
      orderCode = updatedOrder.orderCode,
      userId = currentUserId,
      hubId = HubCatalog.normalizeHubId(updatedOrder.hubId),
      shopId = updatedOrder.shopId,
      shopCode = updatedOrder.shopCode,
      shopName = updatedOrder.shopName,
      routeId = updatedOrder.routeId,
      status = updatedOrder.status,
      totalAmount = totalAmount,
      itemCount = itemCount,
      itemsSummary = itemsSummary,
      orderDate = updatedOrder.orderDate,
      note = cleanNote,
      isUpdate = pending?.isUpdate ?: true,
      pendingDelete = false,
      createdAtMillis = pending?.createdAtMillis ?: now,
    )
    dao.upsertPendingOrder(pendingEntity)

    val afterSync = pushPendingOrderToServers(pendingEntity, settings)
    val fullySynced = afterSync.isFullySynced(requireGlobal, requireLaptop)

    if (fullySynced) {
      dao.upsertCachedOrders(
        listOf(CachedOrderEntity.fromDomainOrder(afterSync.toDomainOrder(pendingSync = false), source = "synced"))
      )
      if (settings.autoDeleteSyncedFromPhone) {
        dao.deletePendingOrder(afterSync.localId)
      } else {
        dao.upsertPendingOrder(afterSync)
      }
    } else {
      dao.upsertPendingOrder(afterSync)
    }

    if (deltas.isNotEmpty()) {
      applyOrderStockDelta(deltas, HubCatalog.normalizeHubId(baseOrder.hubId))
    }

    return Result.success(Unit)
  }

  override suspend fun deleteOrder(orderId: String): Result<Unit> {
    val now = System.currentTimeMillis()
    val settings = configStore.getCurrentSettings()
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()

    val pending = dao.getPendingOrdersOnce().firstOrNull { it.localId == orderId || it.orderCode == orderId }
    if (pending?.pendingDelete == true) {
      return Result.success(Unit)
    }
    val cached = dao.observeCachedOrders().first().firstOrNull { it.id == orderId || it.orderCode == orderId }
    val baseOrder = pending?.toDomainOrder(pendingSync = true)
      ?: cached?.toDomainOrder()
      ?: runCatching {
        withTimeoutOrNull(800L) {
          primary.observeOrders(currentUserId).first().firstOrNull { it.id == orderId || it.orderCode == orderId }
        }
      }.getOrNull()

    val shouldRestoreStock = baseOrder != null &&
      OrderStatus.isActiveDispatch(baseOrder.status)

    val targetId = baseOrder?.id?.takeIf { it.isNotBlank() } ?: orderId
    val targetCode = baseOrder?.orderCode.orEmpty().ifBlank { targetId }

    dao.deleteCachedOrderByIdOrCode(targetId, targetCode)

    if (isLocalTestMode) {
      primary.deleteOrder(targetId)
      if (targetCode != targetId) {
        primary.deleteOrder(targetCode)
      }
    }

    val orderHubId = HubCatalog.normalizeHubId(baseOrder?.hubId ?: configStore.getCurrentActiveHubId())

    // If this order was created locally offline and never pushed anywhere yet, simply drop it locally
    if (pending != null && !pending.isUpdate && !pending.globalSynced && !pending.localServerSynced) {
      dao.deletePendingOrder(pending.localId)
      if (shouldRestoreStock && baseOrder != null) {
        applyOrderStockDelta(OrderStockDeltaHelper.parseQuantitiesByCode(baseOrder.itemsSummary), orderHubId)
      }
      return Result.success(Unit)
    }

    val deleteEntity = PendingOrderEntity(
      localId = targetId,
      orderCode = targetCode,
      userId = currentUserId,
      hubId = orderHubId,
      shopId = baseOrder?.shopId.orEmpty(),
      shopCode = baseOrder?.shopCode.orEmpty(),
      shopName = baseOrder?.shopName.orEmpty(),
      routeId = baseOrder?.routeId.orEmpty(),
      status = baseOrder?.status ?: OrderStatus.CONFIRMED,
      totalAmount = baseOrder?.totalAmount ?: 0.0,
      itemCount = baseOrder?.itemCount ?: 0,
      itemsSummary = baseOrder?.itemsSummary.orEmpty(),
      orderDate = baseOrder?.orderDate.orEmpty(),
      note = baseOrder?.note.orEmpty(),
      isUpdate = true,
      pendingDelete = true,
      createdAtMillis = pending?.createdAtMillis ?: now,
    )

    val afterSync = pushPendingOrderToServers(deleteEntity, settings)
    val needsRetry = (requireGlobal && !afterSync.globalSynced) || (requireLaptop && !afterSync.localServerSynced)
    if (needsRetry) {
      dao.upsertPendingOrder(afterSync)
    } else {
      dao.deletePendingOrder(targetId)
      if (pending != null && pending.localId != targetId) {
        dao.deletePendingOrder(pending.localId)
      }
    }

    if (shouldRestoreStock && baseOrder != null) {
      applyOrderStockDelta(OrderStockDeltaHelper.parseQuantitiesByCode(baseOrder.itemsSummary), orderHubId)
    }

    return Result.success(Unit)
  }

  private suspend fun applyOrderStockDelta(
    qtyDeltaByCode: Map<String, Int>,
    hubId: String? = null,
  ) {
    if (qtyDeltaByCode.isEmpty()) return
    val cleanHubId = HubCatalog.normalizeHubId(hubId ?: configStore.getCurrentActiveHubId())

    val stockById = LinkedHashMap<String, StockItem>()
    dao.getCachedStocksOnce(currentUserId)
      .filter { HubCatalog.belongsToHub(it.hubId, cleanHubId) }
      .forEach { entity ->
        val s = entity.toDomainStock()
        stockById[s.id.ifBlank { s.productCode }] = s
      }
    runCatching {
      withTimeoutOrNull(800L) { primary.observeStocks(currentUserId).first() }
    }.getOrNull().orEmpty()
      .filter { HubCatalog.belongsToHub(it.hubId, cleanHubId) }
      .forEach { s ->
        val key = s.id.ifBlank { s.productCode }
        val existing = stockById[key]
        if (existing == null || s.updatedAtMillis() >= existing.updatedAtMillis()) {
          stockById[key] = s
        }
      }
    dao.getPendingStockUpdatesOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) && HubCatalog.belongsToHub(it.hubId, cleanHubId) }
      .forEach { pending ->
        val existing = stockById[pending.stockId]
        if (existing != null && (!pending.globalSynced || pending.updatedAtMillis >= existing.updatedAtMillis())) {
          stockById[pending.stockId] = existing.copy(
            quantity = pending.newQuantity,
            updatedAt = Timestamp(Date(pending.updatedAtMillis)),
          )
        }
      }
    OrderStockDeltaHelper.computeStockItemTargets(stockById.values.toList(), qtyDeltaByCode)
      .forEach { (stockId, newQty) ->
        updateStockQuantity(stockId, newQty)
      }

    val prodById = LinkedHashMap<String, Product>()
    dao.getCachedProductsOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) && HubCatalog.belongsToHub(it.hubId, cleanHubId) }
      .forEach { entity ->
        val p = entity.toDomainProduct()
        prodById[p.id.ifBlank { p.productCode }] = p
      }
    runCatching {
      withTimeoutOrNull(800L) { primary.observeProducts(currentUserId).first() }
    }.getOrNull().orEmpty()
      .filter { HubCatalog.belongsToHub(it.hubId, cleanHubId) }
      .forEach { p ->
        val key = p.id.ifBlank { p.productCode }
        val existing = prodById[key]
        if (existing == null || p.updatedAtMillis() >= existing.updatedAtMillis()) {
          prodById[key] = p
        }
      }
    dao.getPendingProductsOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) && HubCatalog.belongsToHub(it.hubId, cleanHubId) }
      .forEach { pending ->
        val p = pending.toDomainProduct(pendingSync = true)
        val key = p.id.ifBlank { p.productCode }
        val existing = prodById[key]
        if (existing == null || !pending.globalSynced || pending.updatedAtMillis >= existing.updatedAtMillis()) {
          prodById[key] = p
        }
      }
    OrderStockDeltaHelper.computeProductStockTargets(prodById.values.toList(), qtyDeltaByCode)
      .forEach { (productId, newQty) ->
        updateProductStock(productId, newQty)
      }
  }

  override suspend fun updateStockQuantity(stockId: String, newQuantity: Int): Result<Unit> {
    val safeQty = newQuantity.coerceAtLeast(0)
    val now = System.currentTimeMillis()
    val activeHubId = configStore.getCurrentActiveHubId()

    // 1. Update Room cached_stocks immediately so offline UI & restarts stay accurate
    val cachedStock = dao.getCachedStocksOnce(currentUserId).firstOrNull { it.id == stockId }
    var productName = cachedStock?.productName.orEmpty()
    var resolvedHubId = HubCatalog.normalizeHubId(cachedStock?.hubId ?: activeHubId)
    if (cachedStock != null) {
      dao.updateCachedStockQuantity(stockId, safeQty, now)
    } else {
      val fromPrimary = runCatching {
        withTimeoutOrNull(800L) {
          primary.observeStocks(currentUserId).first().firstOrNull { it.id == stockId }
        }
      }.getOrNull()
      if (fromPrimary != null) {
        productName = fromPrimary.productName
        resolvedHubId = HubCatalog.normalizeHubId(fromPrimary.hubId)
        dao.upsertCachedStocks(
          listOf(
            CachedStockEntity.fromDomainStock(
              fromPrimary.copy(quantity = safeQty, updatedAt = Timestamp(Date(now))),
              fallbackUserId = currentUserId,
            )
          )
        )
      }
    }

    val settings = configStore.getCurrentSettings()
    if (isLocalTestMode) {
      primary.updateStockQuantity(stockId, safeQty)
      if (settings.globalSyncEnabled) {
        dao.upsertPendingStockUpdate(
          PendingStockUpdateEntity(
            stockId = stockId,
            userId = currentUserId,
            hubId = resolvedHubId,
            productName = productName.ifBlank { stockId },
            newQuantity = safeQty,
            globalSynced = false,
            lastError = "Sign in with Google for Cloud sync",
            updatedAtMillis = now,
          )
        )
      }
      return Result.success(Unit)
    }

    val cloud = cloudAdapter
    val shouldPushCloud = settings.globalSyncEnabled && cloud != null
    if (shouldPushCloud && isOnlineProvider()) {
      val targetCloudId = canonicalCloudId(stockId)
      val fallbackStockItem = cachedStock?.toDomainStock()?.copy(id = targetCloudId, quantity = safeQty)
        ?: dao.getCachedStocksOnce(currentUserId)
          .firstOrNull { canonicalCloudId(it.id) == targetCloudId }
          ?.toDomainStock()
          ?.copy(id = targetCloudId, quantity = safeQty)
        ?: runCatching {
          withTimeoutOrNull(800L) {
            primary.observeStocks(currentUserId).first()
              .firstOrNull { it.id == stockId || canonicalCloudId(it.id) == targetCloudId }
              ?.copy(id = targetCloudId, quantity = safeQty)
          }
        }.getOrNull()
        ?: StockItem(
          id = targetCloudId,
          userId = currentUserId,
          hubId = resolvedHubId,
          productCode = "STK-${targetCloudId.takeLast(4).uppercase()}",
          productName = productName.ifBlank { "Stock Item" },
          quantity = safeQty,
        )
      val res = cloud!!.updateStockQuantity(
        stockId = targetCloudId,
        newQuantity = safeQty,
        fallbackStock = fallbackStockItem,
      )
      if (res.isSuccess) {
        dao.deletePendingStockUpdate(stockId)
        if (targetCloudId != stockId) {
          dao.deletePendingStockUpdate(targetCloudId)
        }
        return Result.success(Unit)
      }
      dao.upsertPendingStockUpdate(
        PendingStockUpdateEntity(
          stockId = stockId,
          userId = currentUserId,
          hubId = resolvedHubId,
          productName = productName.ifBlank { stockId },
          newQuantity = safeQty,
          globalSynced = false,
          lastError = "Cloud: ${res.exceptionOrNull()?.localizedMessage ?: "failed"}",
          updatedAtMillis = now,
        )
      )
      return Result.success(Unit)
    }

    // Queue stock change durably in Room so it syncs automatically when connectivity returns
    dao.upsertPendingStockUpdate(
      PendingStockUpdateEntity(
        stockId = stockId,
        userId = currentUserId,
        hubId = resolvedHubId,
        productName = productName.ifBlank { stockId },
        newQuantity = safeQty,
        globalSynced = false,
        lastError = if (settings.globalSyncEnabled) "Cloud: No internet" else "Cloud sync paused",
        updatedAtMillis = now,
      )
    )
    return Result.success(Unit)
  }

  suspend fun restoreStock(stock: StockItem): Result<Unit> {
    val now = System.currentTimeMillis()
    val rawId = stock.id.ifBlank { stock.productCode.ifBlank { "stk_${UUID.randomUUID().toString().replace("-", "").take(12)}" } }
    val targetId = canonicalCloudId(rawId)
    val resolvedHubId = HubCatalog.normalizeHubId(stock.hubId)
    val cleanStock = stock.copy(
      id = targetId,
      userId = currentUserId,
      hubId = resolvedHubId,
      productCode = stock.productCode.trim().ifBlank { "STK-${targetId.takeLast(4).uppercase()}" }.take(32),
      productName = stock.productName.trim().ifBlank { "Stock Item" }.take(100),
      packSize = stock.packSize.trim().ifBlank { "100g" }.take(32),
      category = stock.category.trim().ifBlank { "Snacks" }.take(64),
      quantity = stock.quantity.coerceIn(0, 1000000),
      minThreshold = stock.minThreshold.coerceIn(0, 100000),
      unitPrice = stock.unitPrice.coerceAtLeast(0.0),
      updatedAt = Timestamp(Date(now)),
    )

    dao.upsertCachedStocks(
      listOf(
        CachedStockEntity.fromDomainStock(cleanStock, fallbackUserId = currentUserId)
          .copy(updatedAtMillis = now)
      )
    )

    val settings = configStore.getCurrentSettings()
    if (isLocalTestMode) {
      (primary as? LocalTestRepository)?.upsertStockExact(cleanStock)
      if (settings.globalSyncEnabled) {
        dao.upsertPendingStockUpdate(
          PendingStockUpdateEntity(
            stockId = targetId,
            userId = currentUserId,
            hubId = resolvedHubId,
            productName = cleanStock.productName,
            newQuantity = cleanStock.quantity,
            globalSynced = false,
            lastError = "Sign in with Google for Cloud sync",
            updatedAtMillis = now,
          )
        )
      }
      return Result.success(Unit)
    }

    val cloud = cloudAdapter
    val shouldPushCloud = settings.globalSyncEnabled && cloud != null
    if (shouldPushCloud && isOnlineProvider()) {
      val res = cloud!!.upsertStock(cleanStock, isUpdate = true)
      if (res.isSuccess) {
        dao.deletePendingStockUpdate(targetId)
        if (targetId != rawId) dao.deletePendingStockUpdate(rawId)
        return Result.success(Unit)
      }
      dao.upsertPendingStockUpdate(
        PendingStockUpdateEntity(
          stockId = targetId,
          userId = currentUserId,
          hubId = resolvedHubId,
          productName = cleanStock.productName,
          newQuantity = cleanStock.quantity,
          globalSynced = false,
          lastError = "Cloud: ${res.exceptionOrNull()?.localizedMessage ?: "failed"}",
          updatedAtMillis = now,
        )
      )
      return Result.success(Unit)
    }

    dao.upsertPendingStockUpdate(
      PendingStockUpdateEntity(
        stockId = targetId,
        userId = currentUserId,
        hubId = resolvedHubId,
        productName = cleanStock.productName,
        newQuantity = cleanStock.quantity,
        globalSynced = false,
        lastError = if (settings.globalSyncEnabled) "Cloud: No internet" else "Cloud sync paused",
        updatedAtMillis = now,
      )
    )
    return Result.success(Unit)
  }

  override suspend fun saveProduct(product: Product): Result<String> {
    val isUpdate = product.id.isNotBlank()
    val targetId = if (isUpdate) {
      product.id
    } else {
      "prd_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    }
    val today = todayString()
    val resolvedHubId = if (isUpdate) {
      HubCatalog.normalizeHubId(product.hubId)
    } else {
      resolveCreateHubId(product.hubId, configStore.getCurrentActiveHubId())
    }
    val normalizedProduct = normalizeProductForFirestore(
      product.copy(
        id = targetId,
        userId = currentUserId,
        hubId = resolvedHubId,
        addedDate = product.addedDate.ifBlank { today },
      )
    )

    val initialPending = PendingProductEntity.fromDomainProduct(
      product = normalizedProduct,
      localId = targetId,
      userId = currentUserId,
      isUpdate = isUpdate,
    )
    dao.upsertPendingProduct(initialPending)
    dao.upsertCachedProducts(
      listOf(CachedProductEntity.fromDomainProduct(normalizedProduct, fallbackUserId = currentUserId))
    )

    if (isLocalTestMode) {
      primary.saveProduct(normalizedProduct)
    }

    val settings = configStore.getCurrentSettings()
    val afterSync = pushPendingProductToServer(initialPending, settings)
    val requireGlobal = settings.globalSyncEnabled
    if (afterSync.isFullySynced(requireGlobal)) {
      dao.upsertCachedProducts(
        listOf(CachedProductEntity.fromDomainProduct(afterSync.toDomainProduct(pendingSync = false), fallbackUserId = currentUserId))
      )
      if (settings.autoDeleteSyncedFromPhone) {
        dao.deletePendingProduct(afterSync.localId)
      } else {
        dao.upsertPendingProduct(afterSync)
      }
    } else {
      dao.upsertPendingProduct(afterSync)
    }
    return Result.success(targetId)
  }

  override suspend fun updateProductStatus(productId: String, newStatus: String): Result<Unit> {
    return applyProductMutation(
      productId = productId,
      mutateProduct = { prod, now ->
        prod.copy(status = newStatus, updatedAt = Timestamp(Date(now)))
      },
      pushPrimaryInTestMode = { primary.updateProductStatus(productId, newStatus) },
      pushGlobalDirect = { cloud -> cloud.updateProductStatus(productId, newStatus) },
    )
  }

  override suspend fun updateProductStock(productId: String, newQuantity: Int): Result<Unit> {
    val safeQty = newQuantity.coerceAtLeast(0)
    return applyProductMutation(
      productId = productId,
      mutateProduct = { prod, now ->
        prod.copy(stockQuantity = safeQty, updatedAt = Timestamp(Date(now)))
      },
      pushPrimaryInTestMode = { primary.updateProductStock(productId, safeQty) },
      pushGlobalDirect = { cloud -> cloud.updateProductStock(productId, safeQty) },
    )
  }

  private suspend fun applyProductMutation(
    productId: String,
    mutateProduct: (Product, Long) -> Product,
    pushPrimaryInTestMode: suspend () -> Result<Unit>,
    pushGlobalDirect: suspend (RemoteCloudAdapter) -> Result<Unit>,
  ): Result<Unit> {
    val now = System.currentTimeMillis()
    val settings = configStore.getCurrentSettings()
    val pushGlobal = settings.globalSyncEnabled && !isLocalTestMode
    val requireGlobal = settings.globalSyncEnabled

    if (isLocalTestMode) {
      pushPrimaryInTestMode()
    }

    val pending = dao.getPendingProductsOnce().firstOrNull {
      it.localId == productId || it.remoteProductId == productId
    }
    val cached = dao.getCachedProductsOnce().firstOrNull { it.id == productId }
    val baseProduct = pending?.toDomainProduct(pendingSync = true)
      ?: cached?.toDomainProduct()
      ?: runCatching {
        withTimeoutOrNull(800L) {
          primary.observeProducts(currentUserId).first().firstOrNull { it.id == productId }
        }
      }.getOrNull()

    if (baseProduct == null) {
      val cloud = cloudAdapter
      return if (pushGlobal && cloud != null && isOnlineProvider()) {
        pushGlobalDirect(cloud)
      } else if (isLocalTestMode) {
        pushPrimaryInTestMode()
      } else {
        Result.failure(IllegalStateException("Product not cached locally yet"))
      }
    }

    val updatedProduct = normalizeProductForFirestore(
      mutateProduct(baseProduct, now).copy(
        userId = currentUserId,
        updatedAt = Timestamp(Date(now)),
      )
    )

    dao.upsertCachedProducts(
      listOf(CachedProductEntity.fromDomainProduct(updatedProduct, fallbackUserId = currentUserId).copy(updatedAtMillis = now))
    )

    var globalOk = pending?.globalSynced ?: false
    var errorMsg = ""
    val cloud = cloudAdapter
    if (requireGlobal && isLocalTestMode) {
      globalOk = false
      errorMsg = "Cloud: Sign in with Google to sync"
    } else if (pushGlobal && cloud != null) {
      globalOk = false
      if (isOnlineProvider()) {
        val directRes = pushGlobalDirect(cloud)
        if (directRes.isSuccess) {
          globalOk = true
        } else {
          val err = directRes.exceptionOrNull()
          val isNotFound = err is FirebaseFirestoreException && err.code == FirebaseFirestoreException.Code.NOT_FOUND
          if (isNotFound) {
            val createRes = cloud.upsertProduct(updatedProduct, isUpdate = false)
            if (createRes.isSuccess) {
              globalOk = true
            } else {
              errorMsg = "Cloud: ${createRes.exceptionOrNull()?.localizedMessage ?: "failed"}"
            }
          } else {
            errorMsg = "Cloud: ${err?.localizedMessage ?: "failed"}"
          }
        }
      } else {
        errorMsg = "Cloud: No internet"
      }
    }

    val needsRetryQueue = requireGlobal && !globalOk
    if (needsRetryQueue || pending != null) {
      val entity = PendingProductEntity.fromDomainProduct(
        product = updatedProduct,
        localId = pending?.localId ?: productId,
        userId = currentUserId,
        isUpdate = pending?.isUpdate ?: true,
      ).copy(
        remoteProductId = pending?.remoteProductId?.ifBlank { productId } ?: productId,
        globalSynced = globalOk,
        lastError = errorMsg,
        createdAtMillis = pending?.createdAtMillis ?: now,
        updatedAtMillis = now,
      )
      val done = entity.isFullySynced(requireGlobal)
      if (done && settings.autoDeleteSyncedFromPhone && pending != null) {
        dao.deletePendingProduct(entity.localId)
      } else if (!done || pending != null) {
        dao.upsertPendingProduct(entity)
      }
    }

    return Result.success(Unit)
  }

  suspend fun updateServerSettings(
    globalSyncEnabled: Boolean,
    laptopServerEnabled: Boolean,
    laptopServerUrl: String,
    laptopApiToken: String,
    autoDeleteSyncedFromPhone: Boolean,
  ) {
    configStore.updateServerConfig(
      globalSyncEnabled = globalSyncEnabled,
      laptopServerEnabled = laptopServerEnabled,
      laptopServerUrl = laptopServerUrl,
      laptopApiToken = laptopApiToken,
      autoDeleteSyncedFromPhone = autoDeleteSyncedFromPhone,
    )
  }

  suspend fun testLaptopConnection(url: String, token: String): LaptopHealthInfo {
    return laptopClient.checkHealth(url, token)
  }

  suspend fun syncAllPending(): SyncRunResult = syncMutex.withLock {
    val settings = configStore.getCurrentSettings()
    val pushGlobal = settings.globalSyncEnabled && !isLocalTestMode
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()

    if (!pushGlobal && !requireLaptop) {
      val remaining = dao.getPendingShopsOnce().count {
        belongsToActiveUser(it.userId, currentUserId) && !it.isFullySynced(requireGlobal, requireLocalServer = false)
      } +
        dao.getPendingOrdersOnce().count {
          belongsToActiveUser(it.userId, currentUserId) && !it.isFullySynced(requireGlobal, requireLocalServer = false)
        } +
        dao.getPendingRoutesOnce().count {
          belongsToActiveUser(it.userId, currentUserId) && !it.isFullySynced(requireGlobal, requireLocalServer = false)
        } +
        dao.getPendingStockUpdatesOnce().count {
          belongsToActiveUser(it.userId, currentUserId) && requireGlobal && !it.globalSynced
        } +
        dao.getPendingProductsOnce().count {
          belongsToActiveUser(it.userId, currentUserId) && !it.isFullySynced(requireGlobal)
        } +
        dao.getPendingPaymentsOnce().count {
          belongsToActiveUser(it.userId, currentUserId) && !it.isFullySynced(requireGlobal)
        } +
        dao.getPendingSupplierBillsOnce().count {
          belongsToActiveUser(it.userId, currentUserId) && !it.isFullySynced(requireGlobal)
        } +
        dao.getPendingSuppliersOnce().count {
          belongsToActiveUser(it.userId, currentUserId) && !it.isFullySynced(requireGlobal)
        }
      val msg = when {
        isLocalTestMode && remaining > 0 ->
          "$remaining record(s) queued on phone • Sign in with Google for Cloud sync or enable Laptop Server"
        isLocalTestMode ->
          "Enable Laptop Server or Sign in with Google for Cloud sync"
        else ->
          "Enable Global Cloud or Laptop Local Server to sync"
      }
      configStore.recordSyncOutcome(msg)
      return@withLock SyncRunResult(0, remaining, 0, msg)
    }

    val cloud = cloudAdapter
    var seedCloudError: String? = null
    if (pushGlobal && cloud != null && isOnlineProvider()) {
      val seedRes = cloud.seedStarterDataIfNeeded()
      if (seedRes.isFailure) {
        val err = seedRes.exceptionOrNull()
        seedCloudError = formatCloudErrorReason(err)
        recordCloudFailure(err)
      } else {
        clearCloudError()
      }
    }

    var syncedItems = 0
    var autoDeleted = 0

    // 1. Sync pending shops
    val pendingShops = dao.getPendingShopsOnce().filter { belongsToActiveUser(it.userId, currentUserId) }
    for (shopEntity in pendingShops) {
      val needsSync = (pushGlobal && !shopEntity.globalSynced) ||
        (requireLaptop && !shopEntity.localServerSynced)
      if (!needsSync && shopEntity.isFullySynced(requireGlobal, requireLaptop)) {
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingShop(shopEntity.localId)
          autoDeleted++
        }
        continue
      }
      val updated = pushPendingShopToServers(shopEntity, settings)
      val done = updated.isFullySynced(requireGlobal, requireLaptop)
      val newlySynced = (!shopEntity.globalSynced && updated.globalSynced) ||
        (!shopEntity.localServerSynced && updated.localServerSynced)
      if (done) {
        syncedItems++
        dao.upsertCachedShops(
          listOf(CachedShopEntity.fromDomainShop(updated.toDomainShop(pendingSync = false), source = "synced"))
        )
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingShop(updated.localId)
          autoDeleted++
        } else {
          dao.upsertPendingShop(updated)
        }
      } else {
        if (newlySynced) syncedItems++
        dao.upsertPendingShop(updated)
      }
    }

    // 1b. Sync pending route edits & additions
    val pendingRoutes = dao.getPendingRoutesOnce().filter { belongsToActiveUser(it.userId, currentUserId) }
    for (routeEntity in pendingRoutes) {
      val needsSync = (pushGlobal && !routeEntity.globalSynced) ||
        (requireLaptop && !routeEntity.localServerSynced)
      if (!needsSync && routeEntity.isFullySynced(requireGlobal, requireLaptop)) {
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingRoute(routeEntity.routeId)
          autoDeleted++
        }
        continue
      }
      val updated = pushPendingRouteToServers(routeEntity, settings)
      val done = updated.isFullySynced(requireGlobal, requireLaptop)
      val newlySynced = (!routeEntity.globalSynced && updated.globalSynced) ||
        (!routeEntity.localServerSynced && updated.localServerSynced)
      if (done) {
        syncedItems++
        dao.upsertRoute(DeliveryRouteEntity.fromDomainRoute(updated.toDomainRoute()))
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingRoute(updated.routeId)
          autoDeleted++
        } else {
          dao.upsertPendingRoute(updated)
        }
      } else {
        if (newlySynced) syncedItems++
        dao.upsertPendingRoute(updated)
      }
    }

    // 2. Sync pending orders
    val pendingOrders = dao.getPendingOrdersOnce().filter { belongsToActiveUser(it.userId, currentUserId) }
    for (orderEntity in pendingOrders) {
      val needsSync = (pushGlobal && !orderEntity.globalSynced) ||
        (requireLaptop && !orderEntity.localServerSynced)
      if (!needsSync && orderEntity.isFullySynced(requireGlobal, requireLaptop)) {
        if (orderEntity.pendingDelete) {
          dao.deleteCachedOrderByIdOrCode(orderEntity.localId, orderEntity.orderCode)
          dao.deletePendingOrder(orderEntity.localId)
          autoDeleted++
        } else if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingOrder(orderEntity.localId)
          autoDeleted++
        }
        continue
      }
      val updated = pushPendingOrderToServers(orderEntity, settings)
      val done = updated.isFullySynced(requireGlobal, requireLaptop)
      val newlySynced = (!orderEntity.globalSynced && updated.globalSynced) ||
        (!orderEntity.localServerSynced && updated.localServerSynced)
      if (done) {
        syncedItems++
        if (updated.pendingDelete) {
          dao.deleteCachedOrderByIdOrCode(updated.localId, updated.orderCode)
          dao.deletePendingOrder(updated.localId)
        } else {
          dao.upsertCachedOrders(
            listOf(CachedOrderEntity.fromDomainOrder(updated.toDomainOrder(pendingSync = false), source = "synced"))
          )
          if (settings.autoDeleteSyncedFromPhone) {
            dao.deletePendingOrder(updated.localId)
            autoDeleted++
          } else {
            dao.upsertPendingOrder(updated)
          }
        }
      } else {
        if (newlySynced) syncedItems++
        dao.upsertPendingOrder(updated)
      }
    }

    // 3. Sync pending stock updates to Cloud Firestore
    val pendingStocks = dao.getPendingStockUpdatesOnce().filter { belongsToActiveUser(it.userId, currentUserId) }
    if (pushGlobal && cloud != null && pendingStocks.isNotEmpty()) {
      if (isOnlineProvider()) {
        val cachedStocksList = dao.getCachedStocksOnce(currentUserId)
        for (stockEntity in pendingStocks) {
          val targetCloudId = canonicalCloudId(stockEntity.stockId)
          val fallbackStock = cachedStocksList
            .firstOrNull { it.id == stockEntity.stockId || canonicalCloudId(it.id) == targetCloudId }
            ?.toDomainStock()
            ?.copy(id = targetCloudId, quantity = stockEntity.newQuantity)
            ?: StockItem(
              id = targetCloudId,
              userId = currentUserId,
              hubId = HubCatalog.normalizeHubId(stockEntity.hubId),
              productCode = "STK-${targetCloudId.takeLast(4).uppercase()}",
              productName = stockEntity.productName.ifBlank { "Stock Item" },
              quantity = stockEntity.newQuantity,
            )
          val res = cloud.updateStockQuantity(
            stockId = targetCloudId,
            newQuantity = stockEntity.newQuantity,
            fallbackStock = fallbackStock,
          )
          if (res.isSuccess) {
            dao.deletePendingStockUpdate(stockEntity.stockId)
            if (targetCloudId != stockEntity.stockId) {
              dao.deletePendingStockUpdate(targetCloudId)
            }
            syncedItems++
          } else {
            dao.upsertPendingStockUpdate(
              stockEntity.copy(
                lastError = "Cloud: ${res.exceptionOrNull()?.localizedMessage ?: "failed"}",
                updatedAtMillis = System.currentTimeMillis(),
              )
            )
          }
        }
      } else {
        for (stockEntity in pendingStocks) {
          dao.upsertPendingStockUpdate(stockEntity.copy(lastError = "Cloud: No internet"))
        }
      }
    } else if (requireGlobal && isLocalTestMode && pendingStocks.isNotEmpty()) {
      for (stockEntity in pendingStocks) {
        if (stockEntity.lastError.isBlank()) {
          dao.upsertPendingStockUpdate(stockEntity.copy(lastError = "Cloud: Sign in with Google to sync"))
        }
      }
    }

    // 3b. Sync pending catalog products to Cloud Firestore & Laptop Server
    val pendingProducts = dao.getPendingProductsOnce().filter { belongsToActiveUser(it.userId, currentUserId) }
    for (prodEntity in pendingProducts) {
      val needsSync = (pushGlobal && !prodEntity.globalSynced) || requireLaptop
      if (!needsSync && prodEntity.isFullySynced(requireGlobal)) {
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingProduct(prodEntity.localId)
          autoDeleted++
        }
        continue
      }
      val updated = pushPendingProductToServer(prodEntity, settings)
      val laptopOk = !requireLaptop || !updated.lastError.contains("Laptop:")
      val done = updated.isFullySynced(requireGlobal) && laptopOk
      if (done) {
        syncedItems++
        dao.upsertCachedProducts(
          listOf(CachedProductEntity.fromDomainProduct(updated.toDomainProduct(pendingSync = false), fallbackUserId = currentUserId))
        )
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingProduct(updated.localId)
          autoDeleted++
        } else {
          dao.upsertPendingProduct(updated)
        }
      } else {
        if (requireLaptop && laptopOk) syncedItems++
        dao.upsertPendingProduct(updated)
      }
    }

    // 3c. Sync pending supplier bills to Cloud Firestore & Laptop Server
    val pendingSupplierBills = dao.getPendingSupplierBillsOnce().filter { belongsToActiveUser(it.userId, currentUserId) }
    for (billEntity in pendingSupplierBills) {
      val needsSync = (pushGlobal && !billEntity.globalSynced) || requireLaptop
      if (!needsSync && billEntity.isFullySynced(requireGlobal)) {
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingSupplierBill(billEntity.localId)
          autoDeleted++
        }
        continue
      }
      val updated = pushPendingSupplierBillToServer(billEntity, settings)
      val laptopOk = !requireLaptop || !updated.lastError.contains("Laptop:")
      val done = updated.isFullySynced(requireGlobal) && laptopOk
      if (done) {
        syncedItems++
        dao.upsertCachedSupplierBills(
          listOf(CachedSupplierBillEntity.fromDomainBill(updated.toDomainBill(pendingSync = false), fallbackUserId = currentUserId))
        )
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingSupplierBill(updated.localId)
          autoDeleted++
        } else {
          dao.upsertPendingSupplierBill(updated)
        }
      } else {
        if (requireLaptop && laptopOk) syncedItems++
        dao.upsertPendingSupplierBill(updated)
      }
    }

    // 3d. Sync pending payment records to Cloud Firestore & Laptop Server
    val pendingPayments = dao.getPendingPaymentsOnce().filter { belongsToActiveUser(it.userId, currentUserId) }
    for (payEntity in pendingPayments) {
      val needsSync = (pushGlobal && !payEntity.globalSynced) || requireLaptop
      if (!needsSync && payEntity.isFullySynced(requireGlobal)) {
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingPayment(payEntity.localId)
          autoDeleted++
        }
        continue
      }
      val updated = pushPendingPaymentToServer(payEntity, settings)
      val laptopOk = !requireLaptop || !updated.lastError.contains("Laptop:")
      val done = updated.isFullySynced(requireGlobal) && laptopOk
      if (done) {
        syncedItems++
        dao.upsertCachedPayments(
          listOf(CachedPaymentEntity.fromDomainPayment(updated.toDomainPayment(pendingSync = false), fallbackUserId = currentUserId))
        )
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingPayment(updated.localId)
          autoDeleted++
        } else {
          dao.upsertPendingPayment(updated)
        }
      } else {
        if (requireLaptop && laptopOk) syncedItems++
        dao.upsertPendingPayment(updated)
      }
    }

    // 3e. Sync pending suppliers directory to Cloud Firestore & Laptop Server
    val pendingSuppliers = dao.getPendingSuppliersOnce().filter { belongsToActiveUser(it.userId, currentUserId) }
    for (supEntity in pendingSuppliers) {
      val needsSync = (pushGlobal && !supEntity.globalSynced) || requireLaptop
      if (!needsSync && supEntity.isFullySynced(requireGlobal)) {
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingSupplier(supEntity.localId)
          autoDeleted++
        }
        continue
      }
      val updated = pushPendingSupplierToServer(supEntity, settings)
      val laptopOk = !requireLaptop || !updated.lastError.contains("Laptop:")
      val done = updated.isFullySynced(requireGlobal) && laptopOk
      if (done) {
        syncedItems++
        dao.upsertCachedSuppliers(
          listOf(CachedSupplierEntity.fromDomainSupplier(updated.toDomainSupplier(pendingSync = false), fallbackUserId = currentUserId))
        )
        if (settings.autoDeleteSyncedFromPhone) {
          dao.deletePendingSupplier(updated.localId)
          autoDeleted++
        } else {
          dao.upsertPendingSupplier(updated)
        }
      } else {
        if (requireLaptop && laptopOk) syncedItems++
        dao.upsertPendingSupplier(updated)
      }
    }

    // 4. Mirror existing primary & cached records across Laptop Server and Global Cloud
    val (laptopMirrorCount, laptopMirrorError) = if (requireLaptop) {
      mirrorToLaptopServer(settings)
    } else {
      0 to null
    }

    val (globalMirrorCount, globalMirrorError) = if (pushGlobal && cloud != null) {
      mirrorToGlobalCloud(cloud, seedCloudError)
    } else {
      0 to null
    }
    val effectiveCloudError = when {
      globalMirrorError == "No internet" -> null
      globalMirrorError != null -> globalMirrorError
      else -> seedCloudError
    }

    val remainingPending = dao.getPendingShopsOnce().count {
      belongsToActiveUser(it.userId, currentUserId) && !it.isFullySynced(requireGlobal, requireLaptop)
    } + dao.getPendingRoutesOnce().count {
      belongsToActiveUser(it.userId, currentUserId) && !it.isFullySynced(requireGlobal, requireLaptop)
    } + dao.getPendingOrdersOnce().count {
      belongsToActiveUser(it.userId, currentUserId) && !it.isFullySynced(requireGlobal, requireLaptop)
    } + dao.getPendingStockUpdatesOnce().count {
      belongsToActiveUser(it.userId, currentUserId) && requireGlobal && !it.globalSynced
    } + dao.getPendingProductsOnce().count {
      belongsToActiveUser(it.userId, currentUserId) &&
        (!it.isFullySynced(requireGlobal) || (requireLaptop && it.lastError.contains("Laptop:")))
    } + dao.getPendingPaymentsOnce().count {
      belongsToActiveUser(it.userId, currentUserId) &&
        (!it.isFullySynced(requireGlobal) || (requireLaptop && it.lastError.contains("Laptop:")))
    } + dao.getPendingSupplierBillsOnce().count {
      belongsToActiveUser(it.userId, currentUserId) &&
        (!it.isFullySynced(requireGlobal) || (requireLaptop && it.lastError.contains("Laptop:")))
    } + dao.getPendingSuppliersOnce().count {
      belongsToActiveUser(it.userId, currentUserId) &&
        (!it.isFullySynced(requireGlobal) || (requireLaptop && it.lastError.contains("Laptop:")))
    }

    val totalSynced = syncedItems + laptopMirrorCount + globalMirrorCount
    val summary = when {
      syncedItems > 0 && autoDeleted > 0 ->
        "Synced $syncedItems queued & deleted $autoDeleted from phone"
      syncedItems > 0 && remainingPending == 0 ->
        "Synced $syncedItems queued + $laptopMirrorCount laptop / $globalMirrorCount cloud updates"
      syncedItems > 0 && isLocalTestMode && requireGlobal ->
        "Synced $syncedItems to Laptop • $remainingPending waiting Google Sign-In for Cloud"
      syncedItems > 0 ->
        "Synced $syncedItems records • Remaining pending: $remainingPending"
      laptopMirrorError != null && remainingPending > 0 ->
        "Pending: $remainingPending • Laptop error: $laptopMirrorError"
      laptopMirrorError != null ->
        "Laptop sync error: $laptopMirrorError"
      effectiveCloudError != null && remainingPending > 0 ->
        "Pending: $remainingPending • Cloud error: $effectiveCloudError"
      effectiveCloudError != null ->
        "Cloud error: $effectiveCloudError"
      isLocalTestMode && requireGlobal && remainingPending > 0 ->
        "$remainingPending pending on phone • Sign in with Google for Cloud sync"
      remainingPending > 0 ->
        "Waiting for server • $remainingPending pending on phone"
      totalSynced > 0 ->
        "Synced $totalSynced record(s) across active servers"
      else ->
        "All records are up to date"
    }
    configStore.recordSyncOutcome(summary)

    SyncRunResult(
      syncedCount = syncedItems,
      remainingPendingCount = remainingPending,
      autoDeletedCount = autoDeleted,
      message = summary,
    )
  }

  private suspend fun mirrorToLaptopServer(settings: ServerSettings): Pair<Int, String?> {
    var laptopMirrorCount = 0
    var laptopMirrorError: String? = null

    val allShops = LinkedHashMap<String, Shop>()
    dao.observeCachedShops().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { entity ->
        val s = entity.toDomainShop().copy(userId = currentUserId)
        allShops[s.id.ifBlank { s.shopCode }] = s
      }
    runCatching {
      withTimeoutOrNull(1200L) { primary.observeShops(currentUserId).first() }
    }.getOrNull().orEmpty().forEach { s ->
      val key = s.id.ifBlank { s.shopCode }
      val existing = allShops[key]
      if (existing == null || s.updatedAtMillis() >= existing.updatedAtMillis()) {
        allShops[key] = s
      }
    }
    for (s in allShops.values) {
      val pushRes = laptopClient.pushShop(settings.laptopServerUrl, settings.laptopApiToken, s)
      if (pushRes.isSuccess) {
        laptopMirrorCount++
      } else if (laptopMirrorError == null) {
        laptopMirrorError = pushRes.exceptionOrNull()?.localizedMessage ?: "Laptop unreachable"
      }
    }

    val pendingDeleteKeys = dao.getPendingOrdersOnce()
      .filter { it.pendingDelete }
      .flatMap { listOfNotNull(it.localId.takeIf { id -> id.isNotBlank() }, it.orderCode.takeIf { c -> c.isNotBlank() }) }
      .toSet()
    val allOrders = LinkedHashMap<String, OrderRecord>()
    dao.observeCachedOrders().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) && it.id !in pendingDeleteKeys && it.orderCode !in pendingDeleteKeys }
      .forEach { entity ->
        val o = entity.toDomainOrder().copy(userId = currentUserId)
        allOrders[o.id.ifBlank { o.orderCode }] = o
      }
    runCatching {
      withTimeoutOrNull(1200L) { primary.observeOrders(currentUserId).first() }
    }.getOrNull().orEmpty()
      .filter { it.id !in pendingDeleteKeys && it.orderCode !in pendingDeleteKeys }
      .forEach { o ->
        val key = o.id.ifBlank { o.orderCode }
        val existing = allOrders[key]
        if (existing == null || o.updatedAtMillis() >= existing.updatedAtMillis()) {
          allOrders[key] = o
        }
      }
    for (o in allOrders.values) {
      val pushRes = laptopClient.pushOrder(settings.laptopServerUrl, settings.laptopApiToken, o)
      if (pushRes.isSuccess) {
        laptopMirrorCount++
      } else if (laptopMirrorError == null) {
        laptopMirrorError = pushRes.exceptionOrNull()?.localizedMessage ?: "Laptop unreachable"
      }
    }

    val routesToPush = dao.getRoutesOnce().ifEmpty {
      RoutesCatalog.starterRoutes.map { DeliveryRouteEntity.fromDomainRoute(it) }
    }
    for (routeEntity in routesToPush) {
      val routeRes = laptopClient.pushRoute(
        settings.laptopServerUrl,
        settings.laptopApiToken,
        routeEntity.toDomainRoute(),
      )
      if (routeRes.isSuccess) {
        laptopMirrorCount++
      } else if (laptopMirrorError == null) {
        laptopMirrorError = routeRes.exceptionOrNull()?.localizedMessage ?: "Laptop route push failed"
      }
    }

    // Mirror Products, Payments, SupplierBills & Suppliers to Laptop Server
    val allProducts = LinkedHashMap<String, Product>()
    dao.observeCachedProducts().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val p = e.toDomainProduct().copy(userId = currentUserId)
        allProducts[p.id.ifBlank { p.productCode }] = p
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observeProducts(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { p ->
        val key = p.id.ifBlank { p.productCode }
        val existing = allProducts[key]
        if (existing == null || p.updatedAtMillis() >= existing.updatedAtMillis()) allProducts[key] = p
      }
    for (p in allProducts.values) {
      val pushRes = laptopClient.pushProduct(settings.laptopServerUrl, settings.laptopApiToken, p)
      if (pushRes.isSuccess) laptopMirrorCount++ else if (laptopMirrorError == null) {
        laptopMirrorError = pushRes.exceptionOrNull()?.localizedMessage
      }
    }

    val allPayments = LinkedHashMap<String, PaymentTransaction>()
    dao.observeCachedPayments().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val pay = e.toDomainPayment().copy(userId = currentUserId)
        allPayments[pay.id.ifBlank { pay.receiptCode }] = pay
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observePayments(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { pay ->
        val key = pay.id.ifBlank { pay.receiptCode }
        val existing = allPayments[key]
        if (existing == null || pay.updatedAtMillis() >= existing.updatedAtMillis()) allPayments[key] = pay
      }
    for (pay in allPayments.values) {
      val pushRes = laptopClient.pushPayment(settings.laptopServerUrl, settings.laptopApiToken, pay)
      if (pushRes.isSuccess) laptopMirrorCount++ else if (laptopMirrorError == null) {
        laptopMirrorError = pushRes.exceptionOrNull()?.localizedMessage
      }
    }

    val allBills = LinkedHashMap<String, SupplierBill>()
    dao.observeCachedSupplierBills().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val b = e.toDomainBill().copy(userId = currentUserId)
        allBills[b.id.ifBlank { b.billNumber }] = b
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observeSupplierBills(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { b ->
        val key = b.id.ifBlank { b.billNumber }
        val existing = allBills[key]
        if (existing == null || b.updatedAtMillis() >= existing.updatedAtMillis()) allBills[key] = b
      }
    for (b in allBills.values) {
      val pushRes = laptopClient.pushSupplierBill(settings.laptopServerUrl, settings.laptopApiToken, b)
      if (pushRes.isSuccess) laptopMirrorCount++ else if (laptopMirrorError == null) {
        laptopMirrorError = pushRes.exceptionOrNull()?.localizedMessage
      }
    }

    val allSuppliers = LinkedHashMap<String, Supplier>()
    dao.observeCachedSuppliers().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val s = e.toDomainSupplier().copy(userId = currentUserId)
        allSuppliers[s.id.ifBlank { s.supplierCode }] = s
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observeSuppliers(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { s ->
        val key = s.id.ifBlank { s.supplierCode }
        val existing = allSuppliers[key]
        if (existing == null || s.updatedAtMillis() >= existing.updatedAtMillis()) allSuppliers[key] = s
      }
    for (s in allSuppliers.values) {
      val pushRes = laptopClient.pushSupplier(settings.laptopServerUrl, settings.laptopApiToken, s)
      if (pushRes.isSuccess) laptopMirrorCount++ else if (laptopMirrorError == null) {
        laptopMirrorError = pushRes.exceptionOrNull()?.localizedMessage
      }
    }

    val allStocks = LinkedHashMap<String, StockItem>()
    dao.getCachedStocksOnce(currentUserId)
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val st = e.toDomainStock().copy(userId = currentUserId)
        allStocks[st.id.ifBlank { st.productCode }] = st
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observeStocks(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { st ->
        val key = st.id.ifBlank { st.productCode }
        val existing = allStocks[key]
        if (existing == null || st.updatedAtMillis() >= existing.updatedAtMillis()) allStocks[key] = st
      }
    for (st in allStocks.values) {
      val pushRes = laptopClient.pushStock(settings.laptopServerUrl, settings.laptopApiToken, st)
      if (pushRes.isSuccess) laptopMirrorCount++ else if (laptopMirrorError == null) {
        laptopMirrorError = pushRes.exceptionOrNull()?.localizedMessage
      }
    }

    for (hub in configStore.getCurrentHubs()) {
      val pushRes = laptopClient.pushHub(settings.laptopServerUrl, settings.laptopApiToken, hub)
      if (pushRes.isSuccess) laptopMirrorCount++ else if (laptopMirrorError == null) {
        laptopMirrorError = pushRes.exceptionOrNull()?.localizedMessage
      }
    }

    return laptopMirrorCount to laptopMirrorError
  }

  private suspend fun mirrorToGlobalCloud(
    cloud: RemoteCloudAdapter,
    seedCloudError: String?,
  ): Pair<Int, String?> {
    if (!isOnlineProvider()) {
      return 0 to "No internet"
    }

    var globalMirrorCount = 0
    var globalMirrorError: String? = null

    val globalPendingDeleteKeys = dao.getPendingOrdersOnce()
      .filter { it.pendingDelete }
      .flatMap {
        listOfNotNull(
          it.localId.takeIf { id -> id.isNotBlank() },
          canonicalCloudId(it.localId).takeIf { id -> id.isNotBlank() },
          it.orderCode.takeIf { c -> c.isNotBlank() },
        )
      }
      .toSet()

    val existingGlobalShopsRes = cloud.fetchShopsOnce(currentUserId)
    if (existingGlobalShopsRes.isFailure && globalMirrorError == null) {
      val err = existingGlobalShopsRes.exceptionOrNull()
      globalMirrorError = formatCloudErrorReason(err)
      recordCloudFailure(err)
    }
    val existingGlobalShops = existingGlobalShopsRes.getOrNull().orEmpty()
      .associateBy { it.id }
    val cachedShops = dao.observeCachedShops().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
    for (entity in cachedShops) {
      val shop = normalizeForFirestore(entity.toDomainShop().copy(userId = currentUserId))
      val targetId = canonicalCloudId(shop.id.ifBlank { shop.shopCode })
      val remote = existingGlobalShops[targetId]
      if (remote == null || entity.updatedAtMillis > remote.updatedAtMillis()) {
        val res = cloud.upsertShop(
          shop.copy(id = targetId),
          isUpdate = remote != null,
        )
        if (res.isSuccess) {
          globalMirrorCount++
        } else if (globalMirrorError == null) {
          val err = res.exceptionOrNull()
          globalMirrorError = formatCloudErrorReason(err)
          recordCloudFailure(err)
        }
      }
    }

    val existingGlobalOrdersRes = cloud.fetchOrdersOnce(currentUserId)
    if (existingGlobalOrdersRes.isFailure && globalMirrorError == null) {
      val err = existingGlobalOrdersRes.exceptionOrNull()
      globalMirrorError = formatCloudErrorReason(err)
      recordCloudFailure(err)
    }
    val existingGlobalOrderIds = existingGlobalOrdersRes.getOrNull().orEmpty()
      .map { it.id }.toSet()
    val cachedOrders = dao.observeCachedOrders().first()
      .filter {
        belongsToActiveUser(it.userId, currentUserId) &&
          it.id !in globalPendingDeleteKeys &&
          canonicalCloudId(it.id) !in globalPendingDeleteKeys &&
          it.orderCode !in globalPendingDeleteKeys
      }
    for (entity in cachedOrders) {
      val orderId = canonicalCloudId(entity.id.ifBlank { entity.orderCode })
      if (!existingGlobalOrderIds.contains(orderId)) {
        val res = cloud.placeRawOrderWithHub(
          orderDocId = orderId,
          orderCode = entity.orderCode.ifBlank { "ORD-${System.currentTimeMillis() % 9000 + 1000}" },
          shopId = canonicalCloudId(entity.shopId.ifBlank { entity.shopCode.ifBlank { "shop_unknown" } }),
          shopCode = entity.shopCode.ifBlank { "SHP-000" },
          shopName = entity.shopName.ifBlank { "Retail Shop" },
          routeId = entity.routeId.ifBlank { RoutesCatalog.UNALLOCATED },
          status = entity.status.ifBlank { OrderStatus.CONFIRMED },
          totalAmount = entity.totalAmount.coerceAtLeast(0.0),
          itemCount = entity.itemCount.coerceAtLeast(1),
          itemsSummary = entity.itemsSummary.ifBlank { "Order items" },
          orderDate = entity.orderDate.ifBlank { todayString() },
          note = entity.note,
          hubId = HubCatalog.normalizeHubId(entity.hubId),
        )
        if (res.isSuccess) {
          globalMirrorCount++
        } else if (globalMirrorError == null) {
          val err = res.exceptionOrNull()
          globalMirrorError = formatCloudErrorReason(err)
          recordCloudFailure(err)
        }
      }
    }

    val existingGlobalProductsRes = cloud.fetchProductsOnce(currentUserId)
    if (existingGlobalProductsRes.isFailure && globalMirrorError == null) {
      val err = existingGlobalProductsRes.exceptionOrNull()
      globalMirrorError = formatCloudErrorReason(err)
      recordCloudFailure(err)
    }
    val existingGlobalProducts = existingGlobalProductsRes.getOrNull().orEmpty()
      .associateBy { it.id }
    val cachedProducts = dao.observeCachedProducts().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
    for (entity in cachedProducts) {
      val prod = normalizeProductForFirestore(entity.toDomainProduct().copy(userId = currentUserId))
      val targetId = prod.id.ifBlank { prod.productCode }
      val remote = existingGlobalProducts[targetId]
      if (remote == null || entity.updatedAtMillis > remote.updatedAtMillis()) {
        val res = cloud.upsertProduct(prod.copy(id = targetId), isUpdate = remote != null)
        if (res.isSuccess) globalMirrorCount++ else if (globalMirrorError == null) {
          val err = res.exceptionOrNull()
          globalMirrorError = formatCloudErrorReason(err)
          recordCloudFailure(err)
        }
      }
    }

    val existingGlobalPaymentsRes = cloud.fetchPaymentsOnce(currentUserId)
    if (existingGlobalPaymentsRes.isFailure && globalMirrorError == null) {
      val err = existingGlobalPaymentsRes.exceptionOrNull()
      globalMirrorError = formatCloudErrorReason(err)
      recordCloudFailure(err)
    }
    val existingGlobalPaymentIds = existingGlobalPaymentsRes.getOrNull().orEmpty()
      .map { it.id }.toSet()
    val cachedPayments = dao.observeCachedPayments().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
    for (entity in cachedPayments) {
      val pay = normalizePaymentForFirestore(entity.toDomainPayment().copy(userId = currentUserId))
      val targetId = pay.id.ifBlank { pay.receiptCode }
      if (!existingGlobalPaymentIds.contains(targetId)) {
        val res = cloud.upsertPayment(pay.copy(id = targetId), isUpdate = false)
        if (res.isSuccess) globalMirrorCount++ else if (globalMirrorError == null) {
          val err = res.exceptionOrNull()
          globalMirrorError = formatCloudErrorReason(err)
          recordCloudFailure(err)
        }
      }
    }

    val existingGlobalBillsRes = cloud.fetchSupplierBillsOnce(currentUserId)
    if (existingGlobalBillsRes.isFailure && globalMirrorError == null) {
      val err = existingGlobalBillsRes.exceptionOrNull()
      globalMirrorError = formatCloudErrorReason(err)
      recordCloudFailure(err)
    }
    val existingGlobalBills = existingGlobalBillsRes.getOrNull().orEmpty()
      .associateBy { it.id }
    val cachedBills = dao.observeCachedSupplierBills().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
    for (entity in cachedBills) {
      val bill = normalizeSupplierBillForFirestore(entity.toDomainBill().copy(userId = currentUserId))
      val targetId = bill.id.ifBlank { bill.billNumber }
      val remote = existingGlobalBills[targetId]
      if (remote == null || entity.updatedAtMillis > remote.updatedAtMillis()) {
        val res = cloud.upsertSupplierBill(bill.copy(id = targetId), isUpdate = remote != null)
        if (res.isSuccess) globalMirrorCount++ else if (globalMirrorError == null) {
          val err = res.exceptionOrNull()
          globalMirrorError = formatCloudErrorReason(err)
          recordCloudFailure(err)
        }
      }
    }

    val existingGlobalSuppliersRes = cloud.fetchSuppliersOnce(currentUserId)
    if (existingGlobalSuppliersRes.isFailure && globalMirrorError == null) {
      val err = existingGlobalSuppliersRes.exceptionOrNull()
      globalMirrorError = formatCloudErrorReason(err)
      recordCloudFailure(err)
    }
    val existingGlobalSuppliers = existingGlobalSuppliersRes.getOrNull().orEmpty()
      .associateBy { it.id }
    val cachedSuppliers = dao.observeCachedSuppliers().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
    for (entity in cachedSuppliers) {
      val sup = normalizeSupplierForFirestore(entity.toDomainSupplier().copy(userId = currentUserId))
      val targetId = sup.id.ifBlank { sup.supplierCode }
      val remote = existingGlobalSuppliers[targetId]
      if (remote == null || entity.updatedAtMillis > remote.updatedAtMillis()) {
        val res = cloud.upsertSupplier(sup.copy(id = targetId), isUpdate = remote != null)
        if (res.isSuccess) globalMirrorCount++ else if (globalMirrorError == null) {
          val err = res.exceptionOrNull()
          globalMirrorError = formatCloudErrorReason(err)
          recordCloudFailure(err)
        }
      }
    }

    val existingGlobalRoutesRes = cloud.fetchRoutesOnce(currentUserId)
    if (existingGlobalRoutesRes.isFailure && globalMirrorError == null) {
      val err = existingGlobalRoutesRes.exceptionOrNull()
      globalMirrorError = formatCloudErrorReason(err)
      recordCloudFailure(err)
    }
    val existingGlobalRouteIds = existingGlobalRoutesRes.getOrNull().orEmpty()
      .map { it.id }.toSet()
    val roomRoutes = dao.getRoutesOnce()
    for (entity in roomRoutes) {
      val route = normalizeRouteForFirestore(entity.toDomainRoute())
      if (!existingGlobalRouteIds.contains(route.id)) {
        val res = cloud.upsertRoute(route, isUpdate = false)
        if (res.isSuccess) globalMirrorCount++ else if (globalMirrorError == null) {
          val err = res.exceptionOrNull()
          globalMirrorError = formatCloudErrorReason(err)
          recordCloudFailure(err)
        }
      }
    }

    if (globalMirrorError == null && seedCloudError == null) {
      clearCloudError()
    }
    return globalMirrorCount to globalMirrorError
  }

  suspend fun pullFromLaptopServer(): PullRunResult = syncMutex.withLock {
    val settings = configStore.getCurrentSettings()
    if (!settings.laptopServerEnabled || settings.laptopServerUrl.isBlank()) {
      return@withLock PullRunResult(0, 0, 0, "Enable Laptop Local Server first")
    }

    val requireGlobalForGuard = settings.globalSyncEnabled && !isLocalTestMode
    val failedTypes = mutableListOf<String>()

    fun <T> recordPullResult(label: String, res: Result<List<T>>): List<T> {
      return res.getOrElse { err ->
        val reason = err.localizedMessage?.take(80)?.ifBlank { "error" } ?: "error"
        failedTypes += "$label ($reason)"
        emptyList()
      }
    }

    // 1. Pull hubs first and add any missing hubs without overwriting existing or changing active hub
    val hubsRes = laptopClient.fetchHubs(settings.laptopServerUrl, settings.laptopApiToken)
    val laptopHubs = recordPullResult("hubs", hubsRes)
    if (laptopHubs.isNotEmpty()) {
      configStore.addMissingHubs(laptopHubs)
    }

    // 2. Pull all remaining record types independently so failures are never hidden
    val shopsRes = laptopClient.fetchShops(settings.laptopServerUrl, settings.laptopApiToken)
    val laptopShops = recordPullResult("shops", shopsRes)
    val unsyncedShopIds = dao.getPendingShopsOnce()
      .filter { !it.isFullySynced(requireGlobalForGuard, requireLocalServer = true) }
      .flatMap { listOfNotNull(it.localId, it.remoteShopId.takeIf { r -> r.isNotBlank() }) }
      .toSet()
    val safeLaptopShops = laptopShops.filter { it.id !in unsyncedShopIds }
    if (safeLaptopShops.isNotEmpty()) {
      dao.upsertCachedShops(
        safeLaptopShops.map {
          CachedShopEntity.fromDomainShop(it.copy(userId = currentUserId), source = "laptop")
        }
      )
    }

    val allPendingOrders = dao.getPendingOrdersOnce()
    val pendingDeleteKeys = allPendingOrders
      .filter { it.pendingDelete }
      .flatMap { listOfNotNull(it.localId.takeIf { id -> id.isNotBlank() }, it.orderCode.takeIf { c -> c.isNotBlank() }) }
      .toSet()
    val unsyncedOrderIds = allPendingOrders
      .filter { !it.isFullySynced(requireGlobalForGuard, requireLocalServer = true) }
      .flatMap { listOfNotNull(it.localId, it.orderCode.takeIf { c -> c.isNotBlank() }) }
      .toSet()
    val laptopOrders = recordPullResult(
      "orders",
      laptopClient.fetchOrders(settings.laptopServerUrl, settings.laptopApiToken),
    ).filter { it.id !in pendingDeleteKeys && it.orderCode !in pendingDeleteKeys }
    val safeLaptopOrders = laptopOrders.filter { it.id !in unsyncedOrderIds && it.orderCode !in unsyncedOrderIds }
    if (safeLaptopOrders.isNotEmpty()) {
      dao.upsertCachedOrders(
        safeLaptopOrders.map {
          CachedOrderEntity.fromDomainOrder(it.copy(userId = currentUserId), source = "laptop")
        }
      )
    }

    val laptopRoutes = recordPullResult(
      "routes",
      laptopClient.fetchRoutes(settings.laptopServerUrl, settings.laptopApiToken),
    )
    if (laptopRoutes.isNotEmpty()) {
      val unsyncedRouteIds = dao.getPendingRoutesOnce()
        .filter { !it.isFullySynced(requireGlobalForGuard, requireLocalServer = true) }
        .map { it.routeId }
        .toSet()
      val safeLaptopRoutes = laptopRoutes.filter { it.id !in unsyncedRouteIds }
      if (safeLaptopRoutes.isNotEmpty()) {
        dao.upsertRoutes(safeLaptopRoutes.map { DeliveryRouteEntity.fromDomainRoute(it) })
        if (isLocalTestMode) {
          safeLaptopRoutes.forEach { primary.saveRoute(it) }
        }
      }
    }

    val unsyncedStockIds = dao.getPendingStockUpdatesOnce()
      .filter { requireGlobalForGuard && !it.globalSynced }
      .flatMap { listOf(it.stockId, canonicalCloudId(it.stockId)) }
      .toSet()
    val laptopStocks = recordPullResult(
      "stocks",
      laptopClient.fetchStocks(settings.laptopServerUrl, settings.laptopApiToken),
    )
    val safeLaptopStocks = laptopStocks.filter { st ->
      val key = st.id.ifBlank { st.productCode }
      key !in unsyncedStockIds && canonicalCloudId(key) !in unsyncedStockIds
    }
    if (safeLaptopStocks.isNotEmpty()) {
      dao.upsertCachedStocks(
        safeLaptopStocks.map { CachedStockEntity.fromDomainStock(it, fallbackUserId = currentUserId) }
      )
      if (isLocalTestMode) {
        safeLaptopStocks.forEach { (primary as? LocalTestRepository)?.upsertStockExact(it) }
      }
    }

    val unsyncedProductIds = dao.getPendingProductsOnce()
      .filter { !it.isFullySynced(requireGlobalForGuard) }
      .flatMap { listOfNotNull(it.localId, it.remoteProductId.takeIf { r -> r.isNotBlank() }) }
      .toSet()
    val laptopProducts = recordPullResult(
      "products",
      laptopClient.fetchProducts(settings.laptopServerUrl, settings.laptopApiToken),
    )
    val safeLaptopProducts = laptopProducts.filter { it.id !in unsyncedProductIds }
    if (safeLaptopProducts.isNotEmpty()) {
      dao.upsertCachedProducts(
        safeLaptopProducts.map { CachedProductEntity.fromDomainProduct(it, fallbackUserId = currentUserId) }
      )
    }

    val unsyncedPaymentIds = dao.getPendingPaymentsOnce()
      .filter { !it.isFullySynced(requireGlobalForGuard) }
      .flatMap { listOfNotNull(it.localId, it.remotePaymentId.takeIf { r -> r.isNotBlank() }) }
      .toSet()
    val laptopPayments = recordPullResult(
      "payments",
      laptopClient.fetchPayments(settings.laptopServerUrl, settings.laptopApiToken),
    )
    val safeLaptopPayments = laptopPayments.filter { it.id !in unsyncedPaymentIds }
    if (safeLaptopPayments.isNotEmpty()) {
      dao.upsertCachedPayments(
        safeLaptopPayments.map { CachedPaymentEntity.fromDomainPayment(it, fallbackUserId = currentUserId) }
      )
    }

    val unsyncedBillIds = dao.getPendingSupplierBillsOnce()
      .filter { !it.isFullySynced(requireGlobalForGuard) }
      .flatMap { listOfNotNull(it.localId, it.remoteBillId.takeIf { r -> r.isNotBlank() }) }
      .toSet()
    val laptopSupplierBills = recordPullResult(
      "supplier bills",
      laptopClient.fetchSupplierBills(settings.laptopServerUrl, settings.laptopApiToken),
    )
    val safeLaptopBills = laptopSupplierBills.filter { it.id !in unsyncedBillIds }
    if (safeLaptopBills.isNotEmpty()) {
      dao.upsertCachedSupplierBills(
        safeLaptopBills.map { CachedSupplierBillEntity.fromDomainBill(it, fallbackUserId = currentUserId) }
      )
    }

    val unsyncedSupplierIds = dao.getPendingSuppliersOnce()
      .filter { !it.isFullySynced(requireGlobalForGuard) }
      .flatMap { listOfNotNull(it.localId, it.remoteSupplierId.takeIf { r -> r.isNotBlank() }) }
      .toSet()
    val laptopSuppliers = recordPullResult(
      "suppliers",
      laptopClient.fetchSuppliers(settings.laptopServerUrl, settings.laptopApiToken),
    )
    val safeLaptopSuppliers = laptopSuppliers.filter { it.id !in unsyncedSupplierIds }
    if (safeLaptopSuppliers.isNotEmpty()) {
      dao.upsertCachedSuppliers(
        safeLaptopSuppliers.map { CachedSupplierEntity.fromDomainSupplier(it, fallbackUserId = currentUserId) }
      )
    }

    // 3. Mirror pulled laptop data up to Global Server if authenticated & online
    var pushedToGlobal = 0
    val cloud = cloudAdapter
    if (settings.globalSyncEnabled && !isLocalTestMode && cloud != null && isOnlineProvider()) {
      val existingGlobalIds = cloud.fetchShopsOnce(currentUserId).getOrNull()
        ?.map { it.id }?.toSet().orEmpty()
      for (shop in safeLaptopShops) {
        val targetId = canonicalCloudId(shop.id.ifBlank { shop.shopCode })
        val isUpdate = existingGlobalIds.contains(targetId)
        val normalized = normalizeForFirestore(shop.copy(id = targetId, userId = currentUserId))
        val res = cloud.upsertShop(normalized, isUpdate = isUpdate)
        if (res.isSuccess) pushedToGlobal++
      }

      val existingOrderIds = cloud.fetchOrdersOnce(currentUserId).getOrNull()
        ?.map { it.id }?.toSet().orEmpty()
      for (order in safeLaptopOrders) {
        val targetOrderId = canonicalCloudId(order.id.ifBlank { order.orderCode })
        if (!existingOrderIds.contains(targetOrderId)) {
          val res = cloud.placeRawOrderWithHub(
            orderDocId = targetOrderId,
            orderCode = order.orderCode.ifBlank { "ORD-${System.currentTimeMillis() % 9000 + 1000}" },
            shopId = canonicalCloudId(order.shopId.ifBlank { order.shopCode.ifBlank { "shop_unknown" } }),
            shopCode = order.shopCode.ifBlank { "SHP-000" },
            shopName = order.shopName.ifBlank { "Retail Shop" },
            routeId = order.routeId.ifBlank { RoutesCatalog.UNALLOCATED },
            status = order.status.ifBlank { OrderStatus.CONFIRMED },
            totalAmount = order.totalAmount.coerceAtLeast(0.0),
            itemCount = order.itemCount.coerceAtLeast(1),
            itemsSummary = order.itemsSummary.ifBlank { "Order items" },
            orderDate = order.orderDate.ifBlank { todayString() },
            note = order.note,
            hubId = HubCatalog.normalizeHubId(order.hubId),
          )
          if (res.isSuccess) pushedToGlobal++
        }
      }

      val existingStockIds = cloud.fetchStocksOnce(currentUserId).getOrNull()
        ?.map { canonicalCloudId(it.id.ifBlank { it.productCode }) }?.toSet().orEmpty()
      for (stock in safeLaptopStocks) {
        val targetStockId = canonicalCloudId(stock.id.ifBlank { stock.productCode })
        if (!existingStockIds.contains(targetStockId)) {
          val res = cloud.upsertStock(
            stock.copy(
              id = targetStockId,
              userId = currentUserId,
              hubId = HubCatalog.normalizeHubId(stock.hubId),
            ),
            isUpdate = false,
          )
          if (res.isSuccess) pushedToGlobal++
        }
      }

      val existingProdIds = cloud.fetchProductsOnce(currentUserId).getOrNull()?.map { it.id }?.toSet().orEmpty()
      for (prod in safeLaptopProducts) {
        val targetId = prod.id.ifBlank { prod.productCode }
        val normalized = normalizeProductForFirestore(prod.copy(id = targetId, userId = currentUserId))
        val res = cloud.upsertProduct(normalized, isUpdate = existingProdIds.contains(targetId))
        if (res.isSuccess) pushedToGlobal++
      }

      val existingPayIds = cloud.fetchPaymentsOnce(currentUserId).getOrNull()?.map { it.id }?.toSet().orEmpty()
      for (pay in safeLaptopPayments) {
        val targetId = pay.id.ifBlank { pay.receiptCode }
        if (!existingPayIds.contains(targetId)) {
          val normalized = normalizePaymentForFirestore(pay.copy(id = targetId, userId = currentUserId))
          val res = cloud.upsertPayment(normalized, isUpdate = false)
          if (res.isSuccess) pushedToGlobal++
        }
      }

      val existingBillIds = cloud.fetchSupplierBillsOnce(currentUserId).getOrNull()?.map { it.id }?.toSet().orEmpty()
      for (bill in safeLaptopBills) {
        val targetId = bill.id.ifBlank { bill.billNumber }
        val normalized = normalizeSupplierBillForFirestore(bill.copy(id = targetId, userId = currentUserId))
        val res = cloud.upsertSupplierBill(normalized, isUpdate = existingBillIds.contains(targetId))
        if (res.isSuccess) pushedToGlobal++
      }

      val existingSupIds = cloud.fetchSuppliersOnce(currentUserId).getOrNull()?.map { it.id }?.toSet().orEmpty()
      for (sup in safeLaptopSuppliers) {
        val targetId = sup.id.ifBlank { sup.supplierCode }
        val normalized = normalizeSupplierForFirestore(sup.copy(id = targetId, userId = currentUserId))
        val res = cloud.upsertSupplier(normalized, isUpdate = existingSupIds.contains(targetId))
        if (res.isSuccess) pushedToGlobal++
      }

      val existingRouteIds = cloud.fetchRoutesOnce(currentUserId).getOrNull()?.map { it.id }?.toSet().orEmpty()
      for (route in laptopRoutes) {
        val normalized = normalizeRouteForFirestore(route)
        val res = cloud.upsertRoute(normalized, isUpdate = existingRouteIds.contains(normalized.id))
        if (res.isSuccess) pushedToGlobal++
      }
    }

    val countsSummary =
      "${laptopHubs.size} hubs, ${laptopShops.size} shops, ${laptopOrders.size} orders, " +
        "${laptopRoutes.size} routes, ${laptopStocks.size} stocks, ${laptopProducts.size} products, " +
        "${laptopPayments.size} payments, ${laptopSupplierBills.size} supplier bills, ${laptopSuppliers.size} suppliers"
    val msg = buildString {
      if (failedTypes.isNotEmpty()) {
        append("Pull incomplete — failed: ${failedTypes.joinToString(", ")} • ")
      }
      append("Pulled $countsSummary from laptop")
      if (pushedToGlobal > 0) append(" • Synced $pushedToGlobal to Global Cloud")
    }
    configStore.recordSyncOutcome(msg)

    PullRunResult(
      shopsPulled = laptopShops.size,
      ordersPulled = laptopOrders.size,
      pushedToGlobal = pushedToGlobal,
      message = msg,
      hubsPulled = laptopHubs.size,
      routesPulled = laptopRoutes.size,
      stocksPulled = laptopStocks.size,
      productsPulled = laptopProducts.size,
      paymentsPulled = laptopPayments.size,
      supplierBillsPulled = laptopSupplierBills.size,
      suppliersPulled = laptopSuppliers.size,
      failedTypes = failedTypes.toList(),
    )
  }

  suspend fun deleteSyncedFromPhone(): Int {
    val settings = configStore.getCurrentSettings()
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()

    var removed = 0
    for (shop in dao.getPendingShopsOnce()) {
      if (shop.isFullySynced(requireGlobal, requireLaptop)) {
        dao.deletePendingShop(shop.localId)
        removed++
      }
    }
    for (order in dao.getPendingOrdersOnce()) {
      if (order.isFullySynced(requireGlobal, requireLaptop)) {
        dao.deletePendingOrder(order.localId)
        removed++
      }
    }
    for (stock in dao.getPendingStockUpdatesOnce()) {
      if (stock.globalSynced || !requireGlobal) {
        dao.deletePendingStockUpdate(stock.stockId)
        removed++
      }
    }
    for (product in dao.getPendingProductsOnce()) {
      if (product.isFullySynced(requireGlobal)) {
        dao.deletePendingProduct(product.localId)
        removed++
      }
    }
    for (payment in dao.getPendingPaymentsOnce()) {
      if (payment.isFullySynced(requireGlobal)) {
        dao.deletePendingPayment(payment.localId)
        removed++
      }
    }
    for (bill in dao.getPendingSupplierBillsOnce()) {
      if (bill.isFullySynced(requireGlobal)) {
        dao.deletePendingSupplierBill(bill.localId)
        removed++
      }
    }
    for (sup in dao.getPendingSuppliersOnce()) {
      if (sup.isFullySynced(requireGlobal)) {
        dao.deletePendingSupplier(sup.localId)
        removed++
      }
    }
    for (route in dao.getPendingRoutesOnce()) {
      if (route.isFullySynced(requireGlobal, requireLaptop)) {
        dao.deletePendingRoute(route.routeId)
        removed++
      }
    }
    return removed
  }

  suspend fun deletePendingShopById(localId: String) {
    dao.deletePendingShop(localId)
  }

  suspend fun deletePendingOrderById(localId: String) {
    dao.deletePendingOrder(localId)
  }

  suspend fun deletePendingProductById(localId: String) {
    dao.deletePendingProduct(localId)
  }

  suspend fun deletePendingPaymentById(localId: String) {
    dao.deletePendingPayment(localId)
  }

  suspend fun deletePendingSupplierBillById(localId: String) {
    dao.deletePendingSupplierBill(localId)
  }

  suspend fun deletePendingSupplierById(localId: String) {
    dao.deletePendingSupplier(localId)
  }

  suspend fun deletePendingRouteById(routeId: String) {
    dao.deletePendingRoute(routeId)
  }

  override suspend fun recordPayment(payment: PaymentTransaction): Result<String> {
    if (payment.amount <= 0.0) {
      return Result.failure(IllegalArgumentException("Payment amount must be greater than zero."))
    }
    val isUpdate = payment.id.isNotBlank()
    val targetId = if (isUpdate) {
      payment.id
    } else {
      "pay_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    }
    val today = todayString()
    val prefix = if (payment.direction == PaymentDirection.PAY_SUPPLIER) "PAYOUT" else "RCPT"
    val resolvedHubId = if (isUpdate) {
      HubCatalog.normalizeHubId(payment.hubId)
    } else {
      resolveCreateHubId(payment.hubId, configStore.getCurrentActiveHubId())
    }
    val normalizedPayment = normalizePaymentForFirestore(
      payment.copy(
        id = targetId,
        userId = currentUserId,
        hubId = resolvedHubId,
        receiptCode = payment.receiptCode.ifBlank {
          "$prefix-2026-${(System.currentTimeMillis() % 9000 + 1000)}"
        },
        paymentDate = payment.paymentDate.ifBlank { today },
      )
    )

    val initialPending = PendingPaymentEntity.fromDomainPayment(
      payment = normalizedPayment,
      localId = targetId,
      userId = currentUserId,
      isUpdate = isUpdate,
    )
    dao.upsertPendingPayment(initialPending)
    dao.upsertCachedPayments(
      listOf(CachedPaymentEntity.fromDomainPayment(normalizedPayment, fallbackUserId = currentUserId))
    )

    if (isLocalTestMode) {
      primary.recordPayment(normalizedPayment)
    }

    // If paying a supplier bill, update the matching SupplierBill's paidAmount & status as well
    if (!isUpdate && normalizedPayment.direction == PaymentDirection.PAY_SUPPLIER) {
      val existingBill = findSupplierBillForPayment(normalizedPayment)
      if (existingBill != null) {
        val newPaid = (existingBill.paidAmount + normalizedPayment.amount).coerceAtMost(existingBill.totalBilled)
        val updatedBill = existingBill.copy(
          paidAmount = newPaid,
          status = if (newPaid >= existingBill.totalBilled - 0.5) {
            SupplierBillStatus.SETTLED
          } else {
            PaymentLedgerHelper.effectiveSupplierStatus(existingBill.copy(paidAmount = newPaid))
          },
          updatedAt = Timestamp.now(),
        )
        saveSupplierBill(updatedBill)
      }
    }

    val settings = configStore.getCurrentSettings()
    val afterSync = pushPendingPaymentToServer(initialPending, settings)
    val requireGlobal = settings.globalSyncEnabled
    if (afterSync.isFullySynced(requireGlobal)) {
      dao.upsertCachedPayments(
        listOf(CachedPaymentEntity.fromDomainPayment(afterSync.toDomainPayment(pendingSync = false), fallbackUserId = currentUserId))
      )
      if (settings.autoDeleteSyncedFromPhone) {
        dao.deletePendingPayment(afterSync.localId)
      } else {
        dao.upsertPendingPayment(afterSync)
      }
    } else {
      dao.upsertPendingPayment(afterSync)
    }
    return Result.success(targetId)
  }

  private suspend fun findSupplierBillForPayment(payment: PaymentTransaction): SupplierBill? {
    val fromPending = dao.getPendingSupplierBillsOnce().firstOrNull {
      HubCatalog.belongsToHub(it.hubId, payment.hubId) &&
        (it.localId == payment.partyId || it.remoteBillId == payment.partyId)
    }?.toDomainBill(pendingSync = true)
    if (fromPending != null) return fromPending
    val fromCached = dao.getCachedSupplierBillsOnce().firstOrNull {
      HubCatalog.belongsToHub(it.hubId, payment.hubId) &&
        (it.id == payment.partyId || (payment.partyCode.isNotBlank() && it.supplierCode == payment.partyCode && it.billNumber == payment.invoiceRef))
    }?.toDomainBill()
    if (fromCached != null) return fromCached
    return runCatching {
      withTimeoutOrNull(800L) {
        primary.observeSupplierBills(currentUserId).first().firstOrNull {
          HubCatalog.belongsToHub(it.hubId, payment.hubId) &&
            (it.id == payment.partyId || (payment.partyCode.isNotBlank() && it.supplierCode == payment.partyCode))
        }
      }
    }.getOrNull()
  }

  override suspend fun saveSupplierBill(bill: SupplierBill): Result<String> {
    val isUpdate = bill.id.isNotBlank()
    val targetId = if (isUpdate) {
      bill.id
    } else {
      "sup_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    }
    val today = todayString()
    val computedStatus = PaymentLedgerHelper.effectiveSupplierStatus(bill)
    val resolvedHubId = if (isUpdate) {
      HubCatalog.normalizeHubId(bill.hubId)
    } else {
      resolveCreateHubId(bill.hubId, configStore.getCurrentActiveHubId())
    }
    val normalizedBill = normalizeSupplierBillForFirestore(
      bill.copy(
        id = targetId,
        userId = currentUserId,
        hubId = resolvedHubId,
        billDate = bill.billDate.ifBlank { today },
        dueDate = bill.dueDate.ifBlank { today },
        status = computedStatus,
      )
    )

    val initialPending = PendingSupplierBillEntity.fromDomainBill(
      bill = normalizedBill,
      localId = targetId,
      userId = currentUserId,
      isUpdate = isUpdate,
    )
    dao.upsertPendingSupplierBill(initialPending)
    dao.upsertCachedSupplierBills(
      listOf(CachedSupplierBillEntity.fromDomainBill(normalizedBill, fallbackUserId = currentUserId))
    )

    if (isLocalTestMode) {
      primary.saveSupplierBill(normalizedBill)
    }

    val settings = configStore.getCurrentSettings()
    val afterSync = pushPendingSupplierBillToServer(initialPending, settings)
    val requireGlobal = settings.globalSyncEnabled
    if (afterSync.isFullySynced(requireGlobal)) {
      dao.upsertCachedSupplierBills(
        listOf(CachedSupplierBillEntity.fromDomainBill(afterSync.toDomainBill(pendingSync = false), fallbackUserId = currentUserId))
      )
      if (settings.autoDeleteSyncedFromPhone) {
        dao.deletePendingSupplierBill(afterSync.localId)
      } else {
        dao.upsertPendingSupplierBill(afterSync)
      }
    } else {
      dao.upsertPendingSupplierBill(afterSync)
    }
    return Result.success(targetId)
  }

  private suspend fun pushPendingPaymentToServer(
    entity: PendingPaymentEntity,
    settings: ServerSettings,
  ): PendingPaymentEntity {
    var globalOk = entity.globalSynced
    val errors = mutableListOf<String>()
    val domainPayment = entity.toDomainPayment(pendingSync = false).copy(userId = currentUserId)
    val cloud = cloudAdapter
    if (settings.globalSyncEnabled && !isLocalTestMode && cloud != null && !globalOk) {
      if (isOnlineProvider()) {
        val res = cloud.upsertPayment(
          normalizePaymentForFirestore(domainPayment),
          isUpdate = entity.isUpdate,
        )
        if (res.isSuccess) {
          globalOk = true
        } else {
          errors += "Cloud: ${res.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      } else {
        errors += "Cloud: No internet"
      }
    } else if (settings.globalSyncEnabled && isLocalTestMode && !globalOk) {
      errors += "Cloud: Sign in with Google to sync"
    }
    if (settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()) {
      val laptopRes = laptopClient.pushPayment(settings.laptopServerUrl, settings.laptopApiToken, domainPayment)
      if (laptopRes.isFailure) {
        errors += "Laptop: ${laptopRes.exceptionOrNull()?.localizedMessage ?: "unreachable"}"
      }
    }
    return entity.copy(
      userId = currentUserId,
      globalSynced = globalOk,
      lastError = errors.joinToString(" | "),
      updatedAtMillis = System.currentTimeMillis(),
    )
  }

  private suspend fun pushPendingSupplierBillToServer(
    entity: PendingSupplierBillEntity,
    settings: ServerSettings,
  ): PendingSupplierBillEntity {
    var globalOk = entity.globalSynced
    val errors = mutableListOf<String>()
    val domainBill = entity.toDomainBill(pendingSync = false).copy(userId = currentUserId)
    val cloud = cloudAdapter
    if (settings.globalSyncEnabled && !isLocalTestMode && cloud != null && !globalOk) {
      if (isOnlineProvider()) {
        val res = cloud.upsertSupplierBill(
          normalizeSupplierBillForFirestore(domainBill),
          isUpdate = entity.isUpdate,
        )
        if (res.isSuccess) {
          globalOk = true
        } else {
          errors += "Cloud: ${res.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      } else {
        errors += "Cloud: No internet"
      }
    } else if (settings.globalSyncEnabled && isLocalTestMode && !globalOk) {
      errors += "Cloud: Sign in with Google to sync"
    }
    if (settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()) {
      val laptopRes = laptopClient.pushSupplierBill(settings.laptopServerUrl, settings.laptopApiToken, domainBill)
      if (laptopRes.isFailure) {
        errors += "Laptop: ${laptopRes.exceptionOrNull()?.localizedMessage ?: "unreachable"}"
      }
    }
    return entity.copy(
      userId = currentUserId,
      globalSynced = globalOk,
      lastError = errors.joinToString(" | "),
      updatedAtMillis = System.currentTimeMillis(),
    )
  }

  private suspend fun pushPendingProductToServer(
    entity: PendingProductEntity,
    settings: ServerSettings,
  ): PendingProductEntity {
    var globalOk = entity.globalSynced
    val errors = mutableListOf<String>()
    val domainProduct = entity.toDomainProduct(pendingSync = false).copy(userId = currentUserId)
    val cloud = cloudAdapter
    if (settings.globalSyncEnabled && !isLocalTestMode && cloud != null && !globalOk) {
      if (isOnlineProvider()) {
        val res = cloud.upsertProduct(
          normalizeProductForFirestore(domainProduct),
          isUpdate = entity.isUpdate,
        )
        if (res.isSuccess) {
          globalOk = true
        } else {
          errors += "Cloud: ${res.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      } else {
        errors += "Cloud: No internet"
      }
    } else if (settings.globalSyncEnabled && isLocalTestMode && !globalOk) {
      errors += "Cloud: Sign in with Google to sync"
    }
    if (settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()) {
      val laptopRes = laptopClient.pushProduct(settings.laptopServerUrl, settings.laptopApiToken, domainProduct)
      if (laptopRes.isFailure) {
        errors += "Laptop: ${laptopRes.exceptionOrNull()?.localizedMessage ?: "unreachable"}"
      }
    }
    return entity.copy(
      userId = currentUserId,
      globalSynced = globalOk,
      lastError = errors.joinToString(" | "),
      updatedAtMillis = System.currentTimeMillis(),
    )
  }

  private suspend fun pushPendingShopToServers(
    entity: PendingShopEntity,
    settings: ServerSettings,
  ): PendingShopEntity {
    var globalOk = entity.globalSynced
    var localOk = entity.localServerSynced
    val errors = mutableListOf<String>()
    val domainShop = entity.toDomainShop(pendingSync = false).copy(userId = currentUserId)

    val cloud = cloudAdapter
    if (settings.globalSyncEnabled && !isLocalTestMode && cloud != null && !globalOk) {
      if (isOnlineProvider()) {
        val cloudShopId = canonicalCloudId(domainShop.id)
        val cloudShop = if (cloudShopId != domainShop.id) domainShop.copy(id = cloudShopId) else domainShop
        val res = cloud.upsertShop(
          normalizeForFirestore(cloudShop),
          isUpdate = entity.isUpdate,
        )
        if (res.isSuccess) {
          globalOk = true
        } else {
          errors += "Cloud: ${res.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      } else {
        errors += "Cloud: No internet"
      }
    } else if (settings.globalSyncEnabled && isLocalTestMode && !globalOk) {
      errors += "Cloud: Sign in with Google to sync"
    }

    if (settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank() && !localOk) {
      val res = laptopClient.pushShop(settings.laptopServerUrl, settings.laptopApiToken, domainShop)
      if (res.isSuccess) {
        localOk = true
      } else {
        errors += "Laptop: ${res.exceptionOrNull()?.localizedMessage ?: "unreachable"}"
      }
    }

    return entity.copy(
      userId = currentUserId,
      globalSynced = globalOk,
      localServerSynced = localOk,
      lastError = errors.joinToString(" | "),
      updatedAtMillis = System.currentTimeMillis(),
    )
  }

  private suspend fun pushPendingOrderToServers(
    entity: PendingOrderEntity,
    settings: ServerSettings,
  ): PendingOrderEntity {
    var globalOk = entity.globalSynced
    var localOk = entity.localServerSynced
    val errors = mutableListOf<String>()

    val cloud = cloudAdapter
    if (settings.globalSyncEnabled && !isLocalTestMode && cloud != null && !globalOk) {
      if (isOnlineProvider()) {
        val targetOrderId = canonicalCloudId(entity.localId)
        val targetShopId = canonicalCloudId(entity.shopId)
        val res: Result<Any> = when {
          entity.pendingDelete -> cloud.deleteOrder(targetOrderId)
          entity.isUpdate && OrderStatus.isTerminal(entity.status) ->
            cloud.updateOrderStatus(targetOrderId, entity.status, entity.note)
          entity.isUpdate ->
            cloud.updateOrderDetails(
              orderId = targetOrderId,
              totalAmount = entity.totalAmount,
              itemCount = entity.itemCount,
              itemsSummary = entity.itemsSummary,
              note = entity.note,
            )
          else ->
            cloud.placeRawOrderWithHub(
              orderDocId = targetOrderId,
              orderCode = entity.orderCode,
              shopId = targetShopId,
              shopCode = entity.shopCode,
              shopName = entity.shopName,
              routeId = entity.routeId,
              status = entity.status,
              totalAmount = entity.totalAmount,
              itemCount = entity.itemCount,
              itemsSummary = entity.itemsSummary,
              orderDate = entity.orderDate,
              note = entity.note,
              hubId = HubCatalog.normalizeHubId(entity.hubId),
            )
        }
        if (res.isSuccess) {
          globalOk = true
        } else {
          val err = res.exceptionOrNull()
          val code = (err as? FirebaseFirestoreException)?.code
          var recovered = false
          if (entity.isUpdate && !entity.pendingDelete && code == FirebaseFirestoreException.Code.NOT_FOUND) {
            val createRes = cloud.placeRawOrderWithHub(
              orderDocId = targetOrderId,
              orderCode = entity.orderCode,
              shopId = targetShopId.ifBlank { entity.shopCode.ifBlank { "shop_unknown" } },
              shopCode = entity.shopCode.ifBlank { "SHP-000" },
              shopName = entity.shopName.ifBlank { "Retail Shop" },
              routeId = entity.routeId.ifBlank { RoutesCatalog.UNALLOCATED },
              status = entity.status.ifBlank { OrderStatus.CONFIRMED },
              totalAmount = entity.totalAmount.coerceAtLeast(0.0),
              itemCount = entity.itemCount.coerceAtLeast(1),
              itemsSummary = entity.itemsSummary.ifBlank { "Order items" },
              orderDate = entity.orderDate.ifBlank { todayString() },
              note = entity.note,
              hubId = HubCatalog.normalizeHubId(entity.hubId),
            )
            if (createRes.isSuccess) {
              globalOk = true
              recovered = true
            }
          } else if (!entity.pendingDelete && code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            val existing = cloud.fetchOrdersOnce(currentUserId).getOrNull()
              ?.firstOrNull { it.id == targetOrderId || it.orderCode == entity.orderCode }
            if (existing != null) {
              if (OrderStatus.isTerminal(existing.status) || !entity.isUpdate) {
                globalOk = true
                recovered = true
              }
            }
          }
          if (!recovered) {
            errors += "Cloud: ${err?.localizedMessage ?: "failed"}"
          }
        }
      } else {
        errors += "Cloud: No internet"
      }
    } else if (settings.globalSyncEnabled && isLocalTestMode && !globalOk) {
      errors += "Cloud: Sign in with Google to sync"
    }

    if (settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank() && !localOk) {
      val res = if (entity.pendingDelete) {
        laptopClient.deleteOrder(
          settings.laptopServerUrl,
          settings.laptopApiToken,
          entity.localId,
        )
      } else {
        laptopClient.pushOrder(
          settings.laptopServerUrl,
          settings.laptopApiToken,
          entity.toDomainOrder(pendingSync = false).copy(userId = currentUserId),
        )
      }
      if (res.isSuccess) {
        localOk = true
      } else {
        errors += "Laptop: ${res.exceptionOrNull()?.localizedMessage ?: "unreachable"}"
      }
    }

    return entity.copy(
      userId = currentUserId,
      globalSynced = globalOk,
      localServerSynced = localOk,
      lastError = errors.joinToString(" | "),
    )
  }

  private fun normalizeForFirestore(shop: Shop): Shop {
    val cleanCode = shop.shopCode.trim().let { if (it.length >= 2) it else "SHP-000" }.take(32)
    val cleanStatus = if (shop.status in listOf(ShopStatus.ACTIVE, ShopStatus.INACTIVE, ShopStatus.DELETED)) {
      shop.status
    } else {
      ShopStatus.ACTIVE
    }
    val cleanInquiryStatus = if (shop.inquiryStatus in listOf(
        InquiryStatus.PENDING_INQUIRY,
        InquiryStatus.CONFIRMED,
        InquiryStatus.UNATTENDED,
        InquiryStatus.NO_ORDER,
      )
    ) {
      shop.inquiryStatus
    } else {
      InquiryStatus.PENDING_INQUIRY
    }
    return shop.copy(
      hubId = HubCatalog.normalizeHubId(shop.hubId),
      shopCode = cleanCode,
      name = shop.name.trim().ifBlank { "Unnamed Shop" }.take(120),
      ownerName = shop.ownerName.trim().ifBlank { "Owner" }.take(100),
      phone = shop.phone.trim().let { if (it.length >= 5) it else "00000" }.take(24),
      secondaryPhone = shop.secondaryPhone.trim().take(24),
      address = shop.address.trim().ifBlank { "Address pending" }.take(300),
      pinCode = shop.pinCode.trim().let { if (it.length >= 3) it else "000000" }.take(16),
      routeId = shop.routeId.trim().let { if (it.length >= 2) it else RoutesCatalog.UNALLOCATED }.take(64),
      photoUri = shop.photoUri.trim().take(600),
      latitude = if (shop.latitude.isFinite()) shop.latitude else 0.0,
      longitude = if (shop.longitude.isFinite()) shop.longitude else 0.0,
      note = shop.note.trim().take(500),
      status = cleanStatus,
      inquiryStatus = cleanInquiryStatus,
      enquiryDate = shop.enquiryDate.trim().take(32),
      callDate = shop.callDate.trim().take(32),
      lastOrderDate = shop.lastOrderDate.trim().take(32),
      lastCallDate = shop.lastCallDate.trim().take(32),
      confirmedPriceNotes = shop.confirmedPriceNotes.trim().take(600),
      mapsLink = shop.mapsLink.trim().take(600),
      addedBy = shop.addedBy.trim().take(120),
    )
  }

  private fun normalizeRouteForFirestore(route: DeliveryRoute): DeliveryRoute {
    val cleanId = route.id.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "-").trim('-').take(128)
      .ifBlank { "R-${UUID.randomUUID().toString().take(8)}" }
    return route.copy(
      id = cleanId,
      hubId = HubCatalog.normalizeHubId(route.hubId),
      name = route.name.trim().ifBlank { cleanId }.take(120),
      vehicle = route.vehicle.trim().take(120),
      maxCrates = route.maxCrates.coerceIn(1, 500),
      driverName = route.driverName.trim().take(100),
      driverPhone = route.driverPhone.trim().take(32),
      dispatchWindow = route.dispatchWindow.trim().take(80),
      stagingBay = route.stagingBay.trim().take(80),
      colorIndex = route.colorIndex.coerceIn(0, 50),
      stopOrderIds = route.stopOrderIds.map { it.trim() }.filter { it.isNotEmpty() }.take(500),
    )
  }

  private fun normalizeProductForFirestore(product: Product): Product {
    return product.copy(
      productCode = product.productCode.trim().ifBlank { "PRD-00100" }.take(32),
      sku = product.sku.trim().ifBlank { "SKU-001" }.take(40),
      name = product.name.trim().ifBlank { "Unnamed Product" }.take(140),
      category = product.category.trim().ifBlank { "Biscuits & Snacks" }.take(80),
      wholesalePrice = product.wholesalePrice.coerceAtLeast(0.0),
      mrp = product.mrp.coerceAtLeast(0.0),
      stockQuantity = product.stockQuantity.coerceIn(0, 1000000),
      minThreshold = product.minThreshold.coerceIn(0, 100000),
      status = if (product.status in listOf(ProductStatus.ACTIVE, ProductStatus.INACTIVE, ProductStatus.DRAFT)) {
        product.status
      } else {
        ProductStatus.ACTIVE
      },
      variantsJson = product.variantsJson.take(4000),
    )
  }

  private fun normalizePaymentForFirestore(payment: PaymentTransaction): PaymentTransaction {
    return payment.copy(
      receiptCode = payment.receiptCode.trim().ifBlank { "RCPT-2026-0001" }.take(40),
      direction = if (payment.direction in listOf(PaymentDirection.COLLECT, PaymentDirection.PAY_SUPPLIER)) {
        payment.direction
      } else {
        PaymentDirection.COLLECT
      },
      partyId = payment.partyId.trim().ifBlank { "party_unknown" }.take(128),
      partyName = payment.partyName.trim().ifBlank { "Party" }.take(140),
      amount = payment.amount.coerceAtLeast(0.01),
      paymentMethod = if (payment.paymentMethod in PaymentMethod.allMethods) payment.paymentMethod else PaymentMethod.UPI,
      paymentDate = payment.paymentDate.trim().ifBlank { todayString() }.take(32),
      note = payment.note.trim().take(500),
    )
  }

  private fun normalizeSupplierBillForFirestore(bill: SupplierBill): SupplierBill {
    return bill.copy(
      supplierCode = bill.supplierCode.trim().ifBlank { "SUP-001" }.take(32),
      supplierName = bill.supplierName.trim().ifBlank { "Supplier" }.take(140),
      billNumber = bill.billNumber.trim().ifBlank { "BILL-001" }.take(40),
      totalBilled = bill.totalBilled.coerceAtLeast(0.0),
      paidAmount = bill.paidAmount.coerceAtLeast(0.0),
      dueDate = bill.dueDate.trim().ifBlank { todayString() }.take(32),
      status = if (bill.status in listOf(SupplierBillStatus.PENDING, SupplierBillStatus.OVERDUE, SupplierBillStatus.SETTLED)) {
        bill.status
      } else {
        SupplierBillStatus.PENDING
      },
      notes = bill.notes.trim().take(500),
    )
  }

  override suspend fun saveSupplier(supplier: Supplier): Result<String> {
    val isUpdate = supplier.id.isNotBlank()
    val targetId = if (isUpdate) {
      supplier.id
    } else {
      "supdir_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    }
    val today = todayString()
    val resolvedHubId = if (isUpdate) {
      HubCatalog.normalizeHubId(supplier.hubId)
    } else {
      resolveCreateHubId(supplier.hubId, configStore.getCurrentActiveHubId())
    }
    val normalizedSupplier = normalizeSupplierForFirestore(
      supplier.copy(
        id = targetId,
        userId = currentUserId,
        hubId = resolvedHubId,
        addedDate = supplier.addedDate.ifBlank { today },
      )
    )

    val initialPending = PendingSupplierEntity.fromDomainSupplier(
      supplier = normalizedSupplier,
      localId = targetId,
      userId = currentUserId,
      isUpdate = isUpdate,
    )
    dao.upsertPendingSupplier(initialPending)
    dao.upsertCachedSuppliers(
      listOf(CachedSupplierEntity.fromDomainSupplier(normalizedSupplier, fallbackUserId = currentUserId))
    )

    if (isLocalTestMode) {
      primary.saveSupplier(normalizedSupplier)
    }

    val settings = configStore.getCurrentSettings()
    val afterSync = pushPendingSupplierToServer(initialPending, settings)
    val requireGlobal = settings.globalSyncEnabled
    if (afterSync.isFullySynced(requireGlobal)) {
      dao.upsertCachedSuppliers(
        listOf(CachedSupplierEntity.fromDomainSupplier(afterSync.toDomainSupplier(pendingSync = false), fallbackUserId = currentUserId))
      )
      if (settings.autoDeleteSyncedFromPhone) {
        dao.deletePendingSupplier(afterSync.localId)
      } else {
        dao.upsertPendingSupplier(afterSync)
      }
    } else {
      dao.upsertPendingSupplier(afterSync)
    }
    return Result.success(targetId)
  }

  override suspend fun updateSupplierStatus(supplierId: String, newStatus: String): Result<Unit> {
    val now = System.currentTimeMillis()
    val settings = configStore.getCurrentSettings()
    val pushGlobal = settings.globalSyncEnabled && !isLocalTestMode
    val requireGlobal = settings.globalSyncEnabled

    if (isLocalTestMode) {
      primary.updateSupplierStatus(supplierId, newStatus)
    }

    val pending = dao.getPendingSuppliersOnce().firstOrNull {
      it.localId == supplierId || it.remoteSupplierId == supplierId
    }
    val cached = dao.getCachedSuppliersOnce().firstOrNull { it.id == supplierId }
    val baseSupplier = pending?.toDomainSupplier(pendingSync = true)
      ?: cached?.toDomainSupplier()
      ?: runCatching {
        withTimeoutOrNull(800L) {
          primary.observeSuppliers(currentUserId).first().firstOrNull { it.id == supplierId }
        }
      }.getOrNull()

    if (baseSupplier == null) {
      val cloud = cloudAdapter
      return if (pushGlobal && cloud != null && isOnlineProvider()) {
        cloud.updateSupplierStatus(supplierId, newStatus)
      } else if (isLocalTestMode) {
        primary.updateSupplierStatus(supplierId, newStatus)
      } else {
        Result.failure(IllegalStateException("Supplier not cached locally yet"))
      }
    }

    val updatedSupplier = normalizeSupplierForFirestore(
      baseSupplier.copy(
        userId = currentUserId,
        status = newStatus,
        updatedAt = Timestamp(Date(now)),
      )
    )

    dao.upsertCachedSuppliers(
      listOf(CachedSupplierEntity.fromDomainSupplier(updatedSupplier, fallbackUserId = currentUserId).copy(updatedAtMillis = now))
    )

    var globalOk = pending?.globalSynced ?: false
    var errorMsg = ""
    val cloud = cloudAdapter
    if (requireGlobal && isLocalTestMode) {
      globalOk = false
      errorMsg = "Cloud: Sign in with Google to sync"
    } else if (pushGlobal && cloud != null) {
      globalOk = false
      if (isOnlineProvider()) {
        val directRes = cloud.updateSupplierStatus(supplierId, newStatus)
        if (directRes.isSuccess) {
          globalOk = true
        } else {
          val err = directRes.exceptionOrNull()
          val isNotFound = err is FirebaseFirestoreException && err.code == FirebaseFirestoreException.Code.NOT_FOUND
          if (isNotFound) {
            val createRes = cloud.upsertSupplier(updatedSupplier, isUpdate = false)
            if (createRes.isSuccess) {
              globalOk = true
            } else {
              errorMsg = "Cloud: ${createRes.exceptionOrNull()?.localizedMessage ?: "failed"}"
            }
          } else {
            errorMsg = "Cloud: ${err?.localizedMessage ?: "failed"}"
          }
        }
      } else {
        errorMsg = "Cloud: No internet"
      }
    }

    val needsRetryQueue = requireGlobal && !globalOk
    if (needsRetryQueue || pending != null) {
      val entity = PendingSupplierEntity.fromDomainSupplier(
        supplier = updatedSupplier,
        localId = pending?.localId ?: supplierId,
        userId = currentUserId,
        isUpdate = pending?.isUpdate ?: true,
      ).copy(
        remoteSupplierId = pending?.remoteSupplierId?.ifBlank { supplierId } ?: supplierId,
        globalSynced = globalOk,
        lastError = errorMsg,
        createdAtMillis = pending?.createdAtMillis ?: now,
        updatedAtMillis = now,
      )
      val done = entity.isFullySynced(requireGlobal)
      if (done && settings.autoDeleteSyncedFromPhone && pending != null) {
        dao.deletePendingSupplier(entity.localId)
      } else if (!done || pending != null) {
        dao.upsertPendingSupplier(entity)
      }
    }
    return Result.success(Unit)
  }

  private suspend fun pushPendingSupplierToServer(
    entity: PendingSupplierEntity,
    settings: ServerSettings,
  ): PendingSupplierEntity {
    var globalOk = entity.globalSynced
    val errors = mutableListOf<String>()
    val domainSupplier = entity.toDomainSupplier(pendingSync = false).copy(userId = currentUserId)
    val cloud = cloudAdapter
    if (settings.globalSyncEnabled && !isLocalTestMode && cloud != null && !globalOk) {
      if (isOnlineProvider()) {
        val res = cloud.upsertSupplier(
          normalizeSupplierForFirestore(domainSupplier),
          isUpdate = entity.isUpdate,
        )
        if (res.isSuccess) {
          globalOk = true
        } else {
          errors += "Cloud: ${res.exceptionOrNull()?.localizedMessage ?: "failed"}"
        }
      } else {
        errors += "Cloud: No internet"
      }
    } else if (settings.globalSyncEnabled && isLocalTestMode && !globalOk) {
      errors += "Cloud: Sign in with Google to sync"
    }
    if (settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()) {
      val laptopRes = laptopClient.pushSupplier(settings.laptopServerUrl, settings.laptopApiToken, domainSupplier)
      if (laptopRes.isFailure) {
        errors += "Laptop: ${laptopRes.exceptionOrNull()?.localizedMessage ?: "unreachable"}"
      }
    }
    return entity.copy(
      userId = currentUserId,
      globalSynced = globalOk,
      lastError = errors.joinToString(" | "),
      updatedAtMillis = System.currentTimeMillis(),
    )
  }

  private fun normalizeSupplierForFirestore(supplier: Supplier): Supplier {
    return supplier.copy(
      supplierCode = supplier.supplierCode.trim().ifBlank { "SUP-000001" }.take(32),
      name = supplier.name.trim().ifBlank { "Unnamed Supplier" }.take(140),
      category = supplier.category.trim().ifBlank { "Wholesale Staples & Grains" }.take(80),
      contactPerson = supplier.contactPerson.trim().ifBlank { "Contact Person" }.take(100),
      contactRole = supplier.contactRole.trim().take(64),
      altContactPerson = supplier.altContactPerson.trim().take(100),
      phone = supplier.phone.trim().let { if (it.length >= 5) it else "00000" }.take(24),
      altPhone = supplier.altPhone.trim().take(24),
      email = supplier.email.trim().take(120),
      address = supplier.address.trim().ifBlank { "Address pending" }.take(300),
      pinCode = supplier.pinCode.trim().let { if (it.length >= 3) it else "000000" }.take(16),
      mapsLink = supplier.mapsLink.trim().take(600),
      photoUri = supplier.photoUri.take(600),
      gstin = supplier.gstin.trim().take(32),
      creditTerms = supplier.creditTerms.trim().take(64),
      confirmedPriceNotes = supplier.confirmedPriceNotes.trim().take(600),
      notes = supplier.notes.trim().take(600),
      status = if (supplier.status in listOf(SupplierStatus.ACTIVE, SupplierStatus.INACTIVE, SupplierStatus.DELETED)) {
        supplier.status
      } else {
        SupplierStatus.ACTIVE
      },
      addedDate = supplier.addedDate.trim().ifBlank { todayString() }.take(32),
      addedBy = supplier.addedBy.trim().take(120),
    )
  }

  suspend fun captureAllHubsSnapshot(): DmcDatasetSnapshot {
    val hubs = configStore.getCurrentHubs()
    val settings = configStore.getCurrentSettings()
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()

    val routesById = LinkedHashMap<String, DeliveryRoute>()
    dao.getRoutesOnce().forEach { r -> routesById[r.id] = r.toDomainRoute() }
    runCatching { withTimeoutOrNull(1200L) { primary.observeRoutes().first() } }
      .getOrNull().orEmpty().forEach { r ->
        if (r.id !in routesById) routesById[r.id] = r
      }
    dao.getPendingRoutesOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { p ->
        if (p.routeId !in routesById || !p.isFullySynced(requireGlobal, requireLaptop)) {
          routesById[p.routeId] = p.toDomainRoute()
        }
      }

    val shopsById = LinkedHashMap<String, Shop>()
    dao.observeCachedShops().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val s = e.toDomainShop()
        shopsById[s.id.ifBlank { s.shopCode }] = s
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observeShops(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { s ->
        val key = s.id.ifBlank { s.shopCode }
        val existing = shopsById[key]
        if (existing == null || s.updatedAtMillis() >= existing.updatedAtMillis()) shopsById[key] = s
      }
    dao.getPendingShopsOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { p ->
        val d = p.toDomainShop(pendingSync = !p.isFullySynced(requireGlobal, requireLaptop))
        val key = d.id.ifBlank { d.shopCode }
        val existing = shopsById[key]
        if (existing == null || !p.isFullySynced(requireGlobal, requireLaptop) || p.updatedAtMillis >= existing.updatedAtMillis()) {
          shopsById[key] = d
        }
      }

    val pendingDeleteOrderKeys = dao.getPendingOrdersOnce()
      .filter { it.pendingDelete }
      .flatMap { listOfNotNull(it.localId.takeIf { id -> id.isNotBlank() }, it.orderCode.takeIf { c -> c.isNotBlank() }) }
      .toSet()
    val ordersById = LinkedHashMap<String, OrderRecord>()
    dao.observeCachedOrders().first()
      .filter { belongsToActiveUser(it.userId, currentUserId) && it.id !in pendingDeleteOrderKeys && it.orderCode !in pendingDeleteOrderKeys }
      .forEach { e ->
        val o = e.toDomainOrder()
        ordersById[o.id.ifBlank { o.orderCode }] = o
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observeOrders(currentUserId).first() } }
      .getOrNull().orEmpty()
      .filter { it.id !in pendingDeleteOrderKeys && it.orderCode !in pendingDeleteOrderKeys }
      .forEach { o ->
        val key = o.id.ifBlank { o.orderCode }
        val existing = ordersById[key]
        if (existing == null || o.updatedAtMillis() >= existing.updatedAtMillis()) ordersById[key] = o
      }
    dao.getPendingOrdersOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) && !it.pendingDelete }
      .forEach { p ->
        val d = p.toDomainOrder(pendingSync = !p.isFullySynced(requireGlobal, requireLaptop))
        val key = d.id.ifBlank { d.orderCode }
        val existing = ordersById[key]
        if (existing == null || !p.isFullySynced(requireGlobal, requireLaptop) || p.createdAtMillis >= existing.updatedAtMillis()) {
          ordersById[key] = d
        }
      }

    val stocksById = LinkedHashMap<String, StockItem>()
    dao.getCachedStocksOnce(currentUserId)
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val st = e.toDomainStock()
        stocksById[st.id.ifBlank { st.productCode }] = st
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observeStocks(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { st ->
        val key = st.id.ifBlank { st.productCode }
        val existing = stocksById[key]
        if (existing == null || st.updatedAtMillis() >= existing.updatedAtMillis()) stocksById[key] = st
      }

    val productsById = LinkedHashMap<String, Product>()
    dao.getCachedProductsOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val p = e.toDomainProduct()
        productsById[p.id.ifBlank { p.productCode }] = p
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observeProducts(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { p ->
        val key = p.id.ifBlank { p.productCode }
        val existing = productsById[key]
        if (existing == null || p.updatedAtMillis() >= existing.updatedAtMillis()) productsById[key] = p
      }
    dao.getPendingProductsOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { p ->
        val d = p.toDomainProduct(pendingSync = !p.isFullySynced(requireGlobal))
        val key = d.id.ifBlank { d.productCode }
        val existing = productsById[key]
        if (existing == null || !p.isFullySynced(requireGlobal) || p.updatedAtMillis >= existing.updatedAtMillis()) {
          productsById[key] = d
        }
      }

    val paymentsById = LinkedHashMap<String, PaymentTransaction>()
    dao.getCachedPaymentsOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val pay = e.toDomainPayment()
        paymentsById[pay.id.ifBlank { pay.receiptCode }] = pay
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observePayments(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { pay ->
        val key = pay.id.ifBlank { pay.receiptCode }
        val existing = paymentsById[key]
        if (existing == null || pay.updatedAtMillis() >= existing.updatedAtMillis()) paymentsById[key] = pay
      }
    dao.getPendingPaymentsOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { p ->
        val d = p.toDomainPayment(pendingSync = !p.isFullySynced(requireGlobal))
        val key = d.id.ifBlank { d.receiptCode }
        val existing = paymentsById[key]
        if (existing == null || !p.isFullySynced(requireGlobal) || p.updatedAtMillis >= existing.updatedAtMillis()) {
          paymentsById[key] = d
        }
      }

    val billsById = LinkedHashMap<String, SupplierBill>()
    dao.getCachedSupplierBillsOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val b = e.toDomainBill()
        billsById[b.id.ifBlank { b.billNumber }] = b
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observeSupplierBills(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { b ->
        val key = b.id.ifBlank { b.billNumber }
        val existing = billsById[key]
        if (existing == null || b.updatedAtMillis() >= existing.updatedAtMillis()) billsById[key] = b
      }
    dao.getPendingSupplierBillsOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { p ->
        val d = p.toDomainBill(pendingSync = !p.isFullySynced(requireGlobal))
        val key = d.id.ifBlank { d.billNumber }
        val existing = billsById[key]
        if (existing == null || !p.isFullySynced(requireGlobal) || p.updatedAtMillis >= existing.updatedAtMillis()) {
          billsById[key] = d
        }
      }

    val suppliersById = LinkedHashMap<String, Supplier>()
    dao.getCachedSuppliersOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { e ->
        val s = e.toDomainSupplier()
        suppliersById[s.id.ifBlank { s.supplierCode }] = s
      }
    runCatching { withTimeoutOrNull(1200L) { primary.observeSuppliers(currentUserId).first() } }
      .getOrNull().orEmpty().forEach { s ->
        val key = s.id.ifBlank { s.supplierCode }
        val existing = suppliersById[key]
        if (existing == null || s.updatedAtMillis() >= existing.updatedAtMillis()) suppliersById[key] = s
      }
    dao.getPendingSuppliersOnce()
      .filter { belongsToActiveUser(it.userId, currentUserId) }
      .forEach { p ->
        val d = p.toDomainSupplier(pendingSync = !p.isFullySynced(requireGlobal))
        val key = d.id.ifBlank { d.supplierCode }
        val existing = suppliersById[key]
        if (existing == null || !p.isFullySynced(requireGlobal) || p.updatedAtMillis >= existing.updatedAtMillis()) {
          suppliersById[key] = d
        }
      }

    val tsMap = mutableMapOf<String, Long>()
    shopsById.forEach { (k, v) -> tsMap["${DmcEntityType.SHOPS.jsonKey}:$k"] = v.updatedAtMillis() }
    ordersById.forEach { (k, v) -> tsMap["${DmcEntityType.ORDERS.jsonKey}:$k"] = v.updatedAtMillis() }
    stocksById.forEach { (k, v) -> tsMap["${DmcEntityType.STOCKS.jsonKey}:$k"] = v.updatedAtMillis() }
    productsById.forEach { (k, v) -> tsMap["${DmcEntityType.PRODUCTS.jsonKey}:$k"] = v.updatedAtMillis() }
    paymentsById.forEach { (k, v) -> tsMap["${DmcEntityType.PAYMENTS.jsonKey}:$k"] = v.updatedAtMillis() }
    billsById.forEach { (k, v) -> tsMap["${DmcEntityType.SUPPLIER_BILLS.jsonKey}:$k"] = v.updatedAtMillis() }
    suppliersById.forEach { (k, v) -> tsMap["${DmcEntityType.SUPPLIERS.jsonKey}:$k"] = v.updatedAtMillis() }

    val now = System.currentTimeMillis()
    return DmcDatasetSnapshot(
      exportedAtMillis = now,
      exportedAtIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date(now)),
      userId = currentUserId,
      sourceLabel = "Live Application & Server Cache (All Hubs)",
      routes = routesById.values.toList(),
      shops = shopsById.values.toList(),
      orders = ordersById.values.toList(),
      stocks = stocksById.values.toList(),
      products = productsById.values.toList(),
      payments = paymentsById.values.toList(),
      supplierBills = billsById.values.toList(),
      suppliers = suppliersById.values.toList(),
      updatedAtMillisByKey = tsMap,
      hubs = hubs,
    )
  }

  suspend fun countPendingCloudForTargets(targets: List<Pair<DmcEntityType, String>>): Int {
    if (targets.isEmpty()) return 0
    val settings = configStore.getCurrentSettings()
    if (!settings.globalSyncEnabled) return 0
    val pendingRoutes = dao.getPendingRoutesOnce().filter { !it.globalSynced }.map { it.routeId }.toSet()
    val pendingShops = dao.getPendingShopsOnce().filter { !it.globalSynced }
      .flatMap { listOfNotNull(it.localId, it.remoteShopId.takeIf { r -> r.isNotBlank() }) }.toSet()
    val pendingOrders = dao.getPendingOrdersOnce().filter { !it.globalSynced }
      .flatMap { listOfNotNull(it.localId, it.orderCode.takeIf { c -> c.isNotBlank() }) }.toSet()
    val pendingStocks = dao.getPendingStockUpdatesOnce().filter { !it.globalSynced }
      .flatMap { listOf(it.stockId, canonicalCloudId(it.stockId)) }.toSet()
    val pendingProducts = dao.getPendingProductsOnce().filter { !it.globalSynced }
      .flatMap { listOfNotNull(it.localId, it.remoteProductId.takeIf { r -> r.isNotBlank() }) }.toSet()
    val pendingPayments = dao.getPendingPaymentsOnce().filter { !it.globalSynced }
      .flatMap { listOfNotNull(it.localId, it.remotePaymentId.takeIf { r -> r.isNotBlank() }) }.toSet()
    val pendingBills = dao.getPendingSupplierBillsOnce().filter { !it.globalSynced }
      .flatMap { listOfNotNull(it.localId, it.remoteBillId.takeIf { r -> r.isNotBlank() }) }.toSet()
    val pendingSuppliers = dao.getPendingSuppliersOnce().filter { !it.globalSynced }
      .flatMap { listOfNotNull(it.localId, it.remoteSupplierId.takeIf { r -> r.isNotBlank() }) }.toSet()

    return targets.count { (type, id) ->
      val canonical = canonicalCloudId(id)
      when (type) {
        DmcEntityType.ROUTES -> id in pendingRoutes
        DmcEntityType.SHOPS -> id in pendingShops || canonical in pendingShops
        DmcEntityType.ORDERS -> id in pendingOrders || canonical in pendingOrders
        DmcEntityType.STOCKS -> id in pendingStocks || canonical in pendingStocks
        DmcEntityType.PRODUCTS -> id in pendingProducts || canonical in pendingProducts
        DmcEntityType.PAYMENTS -> id in pendingPayments || canonical in pendingPayments
        DmcEntityType.SUPPLIER_BILLS -> id in pendingBills || canonical in pendingBills
        DmcEntityType.SUPPLIERS -> id in pendingSuppliers || canonical in pendingSuppliers
      }
    }
  }

  suspend fun buildFullBackupSnapshotJson(): String {
    val snapshot = captureAllHubsSnapshot()
    val shops = snapshot.shops
    val orders = snapshot.orders
    val routes = snapshot.routes
    val stocks = snapshot.stocks
    val products = snapshot.products
    val payments = snapshot.payments
    val supplierBills = snapshot.supplierBills
    val suppliers = snapshot.suppliers

    val root = JSONObject()
    root.put("app", "Homely by Homie")
    root.put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
    root.put("exportedAtMillis", System.currentTimeMillis())
    root.put("userId", currentUserId)
    root.put("activeHubId", configStore.getCurrentActiveHubId())
    root.put("mode", if (isLocalTestMode) "local_test" else "google_cloud")
    root.put("hubs", DmcBackupEngine.encodeHubsJson(snapshot.hubs))

    root.put(
      "pendingCounts",
      JSONObject().apply {
        put("shops", dao.getPendingShopsOnce().size)
        put("orders", dao.getPendingOrdersOnce().size)
        put("routes", dao.getPendingRoutesOnce().size)
        put("stocks", dao.getPendingStockUpdatesOnce().size)
        put("products", dao.getPendingProductsOnce().size)
        put("payments", dao.getPendingPaymentsOnce().size)
        put("supplierBills", dao.getPendingSupplierBillsOnce().size)
        put("suppliers", dao.getPendingSuppliersOnce().size)
      },
    )

    root.put(
      "counts",
      JSONObject().apply {
        put("routes", routes.size)
        put("shops", shops.size)
        put("orders", orders.size)
        put("stocks", stocks.size)
        put("products", products.size)
        put("payments", payments.size)
        put("supplierBills", supplierBills.size)
        put("suppliers", suppliers.size)
      },
    )

    root.put(
      "routes",
      JSONArray().apply {
        routes.forEach { r ->
          put(
            JSONObject().apply {
              put("id", r.id)
              put("hubId", HubCatalog.normalizeHubId(r.hubId))
              put("name", r.name)
              put("vehicle", r.vehicle)
              put("maxCrates", r.maxCrates)
              put("driverName", r.driverName)
              put("driverPhone", r.driverPhone)
              put("dispatchWindow", r.dispatchWindow)
              put("stagingBay", r.stagingBay)
              put("colorIndex", r.colorIndex)
              put("isActive", r.isActive)
              put("stopOrderIds", JSONArray(r.stopOrderIds))
            }
          )
        }
      },
    )

    root.put(
      "shops",
      JSONArray().apply {
        shops.forEach { s ->
          put(
            JSONObject().apply {
              put("id", s.id)
              put("userId", s.userId)
              put("hubId", HubCatalog.normalizeHubId(s.hubId))
              put("shopCode", s.shopCode)
              put("name", s.name)
              put("ownerName", s.ownerName)
              put("phone", s.phone)
              put("secondaryPhone", s.secondaryPhone)
              put("address", s.address)
              put("pinCode", s.pinCode)
              put("routeId", s.routeId)
              put("latitude", s.latitude)
              put("longitude", s.longitude)
              put("note", s.note)
              put("status", s.status)
              put("inquiryStatus", s.inquiryStatus)
              put("enquiryDate", s.enquiryDate)
              put("callDate", s.callDate)
              put("lastOrderDate", s.lastOrderDate)
              put("lastCallDate", s.lastCallDate)
              put("confirmedPriceNotes", s.confirmedPriceNotes)
              put("mapsLink", s.mapsLink)
              put("addedBy", s.addedBy)
              put("isPendingSync", s.isPendingSync)
              put("updatedAtMillis", s.updatedAtMillis())
            }
          )
        }
      },
    )

    root.put(
      "orders",
      JSONArray().apply {
        orders.forEach { o ->
          put(
            JSONObject().apply {
              put("id", o.id)
              put("userId", o.userId)
              put("hubId", HubCatalog.normalizeHubId(o.hubId))
              put("orderCode", o.orderCode)
              put("shopId", o.shopId)
              put("shopCode", o.shopCode)
              put("shopName", o.shopName)
              put("routeId", o.routeId)
              put("status", o.status)
              put("totalAmount", o.totalAmount)
              put("itemCount", o.itemCount)
              put("itemsSummary", o.itemsSummary)
              put("orderDate", o.orderDate)
              put("note", o.note)
              put("isPendingSync", o.isPendingSync)
              put("updatedAtMillis", o.updatedAtMillis())
            }
          )
        }
      },
    )

    root.put(
      "stocks",
      JSONArray().apply {
        stocks.forEach { st ->
          put(
            JSONObject().apply {
              put("id", st.id)
              put("userId", st.userId)
              put("hubId", HubCatalog.normalizeHubId(st.hubId))
              put("productCode", st.productCode)
              put("productName", st.productName)
              put("packSize", st.packSize)
              put("category", st.category)
              put("quantity", st.quantity)
              put("minThreshold", st.minThreshold)
              put("unitPrice", st.unitPrice)
              put("updatedAtMillis", st.updatedAtMillis())
            }
          )
        }
      },
    )

    root.put(
      "products",
      JSONArray().apply {
        products.forEach { p ->
          put(
            JSONObject().apply {
              put("id", p.id)
              put("userId", p.userId)
              put("hubId", HubCatalog.normalizeHubId(p.hubId))
              put("productCode", p.productCode)
              put("sku", p.sku)
              put("barcode", p.barcode)
              put("name", p.name)
              put("category", p.category)
              put("brand", p.brand)
              put("baseUnit", p.baseUnit)
              put("sellingUnit", p.sellingUnit)
              put("casePack", p.casePack)
              put("packSize", p.packSize)
              put("wholesalePrice", p.wholesalePrice)
              put("mrp", p.mrp)
              put("stockQuantity", p.stockQuantity)
              put("minThreshold", p.minThreshold)
              put("status", p.status)
              put("salesVelocity", p.salesVelocity)
              put("hasVariants", p.hasVariants)
              put("variantsJson", p.variantsJson)
              put("addedDate", p.addedDate)
              put("isPendingSync", p.isPendingSync)
              put("updatedAtMillis", p.updatedAtMillis())
            }
          )
        }
      },
    )

    root.put(
      "payments",
      JSONArray().apply {
        payments.forEach { pay ->
          put(
            JSONObject().apply {
              put("id", pay.id)
              put("userId", pay.userId)
              put("hubId", HubCatalog.normalizeHubId(pay.hubId))
              put("receiptCode", pay.receiptCode)
              put("direction", pay.direction)
              put("partyId", pay.partyId)
              put("partyCode", pay.partyCode)
              put("partyName", pay.partyName)
              put("invoiceRef", pay.invoiceRef)
              put("amount", pay.amount)
              put("paymentMethod", pay.paymentMethod)
              put("paymentDate", pay.paymentDate)
              put("referenceNumber", pay.referenceNumber)
              put("note", pay.note)
              put("isPendingSync", pay.isPendingSync)
              put("updatedAtMillis", pay.updatedAtMillis())
            }
          )
        }
      },
    )

    root.put(
      "supplierBills",
      JSONArray().apply {
        supplierBills.forEach { b ->
          put(
            JSONObject().apply {
              put("id", b.id)
              put("userId", b.userId)
              put("hubId", HubCatalog.normalizeHubId(b.hubId))
              put("supplierCode", b.supplierCode)
              put("supplierName", b.supplierName)
              put("contactPerson", b.contactPerson)
              put("phone", b.phone)
              put("location", b.location)
              put("category", b.category)
              put("billNumber", b.billNumber)
              put("totalBilled", b.totalBilled)
              put("paidAmount", b.paidAmount)
              put("billDate", b.billDate)
              put("dueDate", b.dueDate)
              put("status", b.status)
              put("notes", b.notes)
              put("isPendingSync", b.isPendingSync)
              put("updatedAtMillis", b.updatedAtMillis())
            }
          )
        }
      },
    )

    root.put(
      "suppliers",
      JSONArray().apply {
        suppliers.forEach { sup ->
          put(
            JSONObject().apply {
              put("id", sup.id)
              put("userId", sup.userId)
              put("hubId", HubCatalog.normalizeHubId(sup.hubId))
              put("supplierCode", sup.supplierCode)
              put("name", sup.name)
              put("category", sup.category)
              put("contactPerson", sup.contactPerson)
              put("contactRole", sup.contactRole)
              put("altContactPerson", sup.altContactPerson)
              put("phone", sup.phone)
              put("altPhone", sup.altPhone)
              put("email", sup.email)
              put("address", sup.address)
              put("pinCode", sup.pinCode)
              put("mapsLink", sup.mapsLink)
              put("gstin", sup.gstin)
              put("creditTerms", sup.creditTerms)
              put("confirmedPriceNotes", sup.confirmedPriceNotes)
              put("notes", sup.notes)
              put("status", sup.status)
              put("addedDate", sup.addedDate)
              put("addedBy", sup.addedBy)
              put("isPendingSync", sup.isPendingSync)
              put("updatedAtMillis", sup.updatedAtMillis())
            }
          )
        }
      },
    )

    return root.toString(2)
  }

  suspend fun restoreOrderFromBackup(order: OrderRecord): Result<String> {
    val now = System.currentTimeMillis()
    val rawId = order.id.ifBlank { order.orderCode.ifBlank { "ord_${UUID.randomUUID().toString().replace("-", "").take(16)}" } }
    val targetOrderId = canonicalCloudId(rawId)
    val existingPending = dao.getPendingOrdersOnce().firstOrNull {
      it.localId == targetOrderId || it.localId == rawId || (order.orderCode.isNotBlank() && it.orderCode == order.orderCode)
    }
    val existingCached = dao.observeCachedOrders().first().firstOrNull {
      it.id == targetOrderId || it.id == rawId || (order.orderCode.isNotBlank() && it.orderCode == order.orderCode)
    }
    val resolvedShopId = canonicalCloudId(order.shopId.ifBlank { order.shopCode })
    val targetHubId = HubCatalog.normalizeHubId(order.hubId)
    val cleanOrder = order.copy(
      id = targetOrderId,
      userId = currentUserId,
      hubId = targetHubId,
      shopId = resolvedShopId,
      orderCode = order.orderCode.ifBlank { "ORD-${(now % 9000 + 1000)}" },
      routeId = order.routeId.ifBlank { RoutesCatalog.UNALLOCATED },
      status = order.status.ifBlank { OrderStatus.CONFIRMED },
      updatedAt = Timestamp(Date(now)),
    )

    dao.upsertCachedOrders(
      listOf(CachedOrderEntity.fromDomainOrder(cleanOrder, source = "local").copy(updatedAtMillis = now))
    )

    val pendingEntity = PendingOrderEntity(
      localId = targetOrderId,
      orderCode = cleanOrder.orderCode,
      userId = currentUserId,
      hubId = targetHubId,
      shopId = resolvedShopId,
      shopCode = cleanOrder.shopCode.ifBlank { "SHP-000" },
      shopName = cleanOrder.shopName.ifBlank { "Retail Shop" },
      routeId = cleanOrder.routeId,
      status = cleanOrder.status,
      totalAmount = cleanOrder.totalAmount,
      itemCount = cleanOrder.itemCount.coerceAtLeast(1),
      itemsSummary = cleanOrder.itemsSummary.ifBlank { "Restored order items" },
      orderDate = cleanOrder.orderDate.ifBlank { todayString() },
      note = cleanOrder.note,
      isUpdate = existingCached != null || existingPending != null,
      pendingDelete = false,
      createdAtMillis = existingPending?.createdAtMillis ?: now,
    )
    dao.upsertPendingOrder(pendingEntity)

    if (isLocalTestMode) {
      (primary as? LocalTestRepository)?.upsertOrderExact(
        cleanOrder.copy(isPendingSync = true),
        markShopConfirmed = false,
      )
    }

    val settings = configStore.getCurrentSettings()
    val afterSync = pushPendingOrderToServers(pendingEntity, settings)
    val requireGlobal = settings.globalSyncEnabled
    val requireLaptop = settings.laptopServerEnabled && settings.laptopServerUrl.isNotBlank()
    val fullySynced = afterSync.isFullySynced(requireGlobal, requireLaptop)

    if (isLocalTestMode) {
      (primary as? LocalTestRepository)?.upsertOrderExact(
        afterSync.toDomainOrder(pendingSync = !fullySynced),
        markShopConfirmed = false,
      )
    }

    if (fullySynced) {
      dao.upsertCachedOrders(
        listOf(CachedOrderEntity.fromDomainOrder(afterSync.toDomainOrder(pendingSync = false), source = "synced"))
      )
      if (settings.autoDeleteSyncedFromPhone) {
        dao.deletePendingOrder(afterSync.localId)
      } else {
        dao.upsertPendingOrder(afterSync)
      }
    } else {
      dao.upsertPendingOrder(afterSync)
    }

    return Result.success(targetOrderId)
  }

  private fun canonicalCloudId(rawId: String): String {
    if (isLocalTestMode) return rawId
    return when (rawId) {
      "local_shop_1" -> "seed_shop_1"
      "local_shop_2" -> "seed_shop_2"
      "local_shop_3" -> "seed_shop_3"
      "local_shop_4" -> "seed_shop_4"
      "local_shop_5" -> "seed_shop_5"
      "local_shop_6" -> "seed_shop_6"
      "local_ord_1" -> "seed_order_1"
      "local_ord_2" -> "seed_order_2"
      "local_ord_3" -> "seed_order_3"
      "local_ord_4" -> "seed_order_4"
      "local_ord_5" -> "seed_order_5"
      "local_stk_1" -> "seed_stock_1"
      "local_stk_2" -> "seed_stock_2"
      "local_stk_3" -> "seed_stock_3"
      "local_stk_4" -> "seed_stock_4"
      else -> rawId
    }
  }

  private fun belongsToActiveUser(recordUserId: String, targetUserId: String): Boolean {
    return recordUserId == targetUserId ||
      recordUserId.isBlank() ||
      recordUserId == LocalTestRepository.LOCAL_UID
  }

  private fun isPureCancellation(error: Throwable): Boolean {
    val hasFirestore = generateSequence(error) { it.cause }
      .any { it is FirebaseFirestoreException }
    return error is CancellationException && !hasFirestore
  }

  private fun Shop.updatedAtMillis(): Long = updatedAt?.toDate()?.time ?: 0L

  private fun OrderRecord.updatedAtMillis(): Long = updatedAt?.toDate()?.time ?: createdAt?.toDate()?.time ?: 0L

  private fun StockItem.updatedAtMillis(): Long = updatedAt?.toDate()?.time ?: createdAt?.toDate()?.time ?: 0L

  private fun Product.updatedAtMillis(): Long = updatedAt?.toDate()?.time ?: createdAt?.toDate()?.time ?: 0L

  private fun PaymentTransaction.updatedAtMillis(): Long = updatedAt?.toDate()?.time ?: createdAt?.toDate()?.time ?: 0L

  private fun SupplierBill.updatedAtMillis(): Long = updatedAt?.toDate()?.time ?: createdAt?.toDate()?.time ?: 0L

  private fun Supplier.updatedAtMillis(): Long = updatedAt?.toDate()?.time ?: createdAt?.toDate()?.time ?: 0L

  private fun todayString(): String {
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
  }
}
