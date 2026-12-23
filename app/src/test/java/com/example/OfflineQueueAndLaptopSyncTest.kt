package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PendingShopEntity
import com.example.data.local.ServerConfigStore
import com.example.data.local.HomelyDatabase
import com.example.data.model.DeliveryRoute
import com.example.data.model.OrderRecord
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.RoutesCatalog
import com.example.data.model.Shop
import com.example.data.model.StockItem
import com.example.data.model.Supplier
import com.example.data.model.SupplierBill
import com.example.data.remote.LaptopServerClient
import com.example.data.repository.LocalTestRepository
import com.example.data.repository.RemoteCloudAdapter
import com.example.data.repository.SyncCoordinatorRepository
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineQueueAndLaptopSyncTest {

  private lateinit var context: Context
  private lateinit var roomDb: HomelyDatabase
  private lateinit var configStore: ServerConfigStore
  private lateinit var coordinator: SyncCoordinatorRepository
  private lateinit var mockLaptopServer: HttpServer
  private val laptopShopsStore = ConcurrentHashMap<String, JSONObject>()
  private val laptopProductsStore = ConcurrentHashMap<String, JSONObject>()
  private val laptopPaymentsStore = ConcurrentHashMap<String, JSONObject>()
  private val laptopBillsStore = ConcurrentHashMap<String, JSONObject>()
  private val laptopSuppliersStore = ConcurrentHashMap<String, JSONObject>()

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    roomDb = Room.inMemoryDatabaseBuilder(context, HomelyDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    configStore = ServerConfigStore(context)

    mockLaptopServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    mockLaptopServer.createContext("/api/health") { exchange ->
      val body = JSONObject(mapOf("ok" to true, "shopCount" to laptopShopsStore.size, "orderCount" to 0)).toString()
      val bytes = body.toByteArray()
      exchange.sendResponseHeaders(200, bytes.size.toLong())
      exchange.responseBody.use { it.write(bytes) }
    }
    mockLaptopServer.createContext("/api/shops") { exchange ->
      when (exchange.requestMethod) {
        "GET" -> {
          val arr = JSONArray(laptopShopsStore.values.toList())
          val bytes = arr.toString().toByteArray()
          exchange.sendResponseHeaders(200, bytes.size.toLong())
          exchange.responseBody.use { it.write(bytes) }
        }
        "POST" -> {
          val raw = exchange.requestBody.bufferedReader().readText()
          val obj = JSONObject(raw)
          laptopShopsStore[obj.getString("id")] = obj
          val bytes = """{"ok":true}""".toByteArray()
          exchange.sendResponseHeaders(200, bytes.size.toLong())
          exchange.responseBody.use { it.write(bytes) }
        }
        else -> exchange.sendResponseHeaders(405, -1)
      }
    }
    mockLaptopServer.createContext("/api/orders") { exchange ->
      val bytes = "[]".toByteArray()
      exchange.sendResponseHeaders(200, bytes.size.toLong())
      exchange.responseBody.use { it.write(bytes) }
    }
    mockLaptopServer.createContext("/api/routes") { exchange ->
      when (exchange.requestMethod) {
        "GET" -> {
          val bytes = "[]".toByteArray()
          exchange.sendResponseHeaders(200, bytes.size.toLong())
          exchange.responseBody.use { it.write(bytes) }
        }
        "POST" -> {
          val bytes = """{"ok":true}""".toByteArray()
          exchange.sendResponseHeaders(200, bytes.size.toLong())
          exchange.responseBody.use { it.write(bytes) }
        }
        else -> exchange.sendResponseHeaders(405, -1)
      }
    }
    fun registerEntityEndpoint(path: String, store: ConcurrentHashMap<String, JSONObject>) {
      mockLaptopServer.createContext(path) { exchange ->
        when (exchange.requestMethod) {
          "GET" -> {
            val bytes = JSONArray(store.values.toList()).toString().toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
          }
          "POST" -> {
            val raw = exchange.requestBody.bufferedReader().readText()
            val obj = JSONObject(raw)
            store[obj.getString("id")] = obj
            val bytes = """{"ok":true}""".toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
          }
          else -> exchange.sendResponseHeaders(405, -1)
        }
      }
    }
    registerEntityEndpoint("/api/products", laptopProductsStore)
    registerEntityEndpoint("/api/payments", laptopPaymentsStore)
    registerEntityEndpoint("/api/supplier_bills", laptopBillsStore)
    registerEntityEndpoint("/api/suppliers", laptopSuppliersStore)
    mockLaptopServer.start()

    coordinator = SyncCoordinatorRepository(
      appContext = context,
      primary = LocalTestRepository(),
      dao = roomDb.homelyDao(),
      configStore = configStore,
      laptopClient = LaptopServerClient(),
      currentUserId = LocalTestRepository.LOCAL_UID,
      isLocalTestMode = true,
    )
  }

  @After
  fun tearDown() {
    mockLaptopServer.stop(0)
    roomDb.close()
  }

  @Test
  fun saveManyShopsOffline_thenSyncToLaptop_andDeleteSyncedFromPhone() = runBlocking {
    // 1. Offline / Laptop disabled: save 3 shops into durable phone Room storage
    coordinator.updateServerSettings(
      globalSyncEnabled = false,
      laptopServerEnabled = false,
      laptopServerUrl = "",
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )

    repeat(3) { idx ->
      coordinator.saveShop(
        Shop(
          shopCode = "SHOP-OFF-${idx + 1}",
          name = "Offline Shop ${idx + 1}",
          ownerName = "Owner ${idx + 1}",
          phone = "984700000${idx + 1}",
          address = "Road ${idx + 1}, Kannur",
          pinCode = "670001",
          routeId = RoutesCatalog.R01_KANNUR_BANGALORE,
        )
      )
    }

    val queuedOffline = coordinator.observePendingShops().first()
    assertEquals(3, queuedOffline.size)

    // 2. Enable Laptop Local Server & run Sync Now
    val laptopUrl = "http://127.0.0.1:${mockLaptopServer.address.port}"
    coordinator.updateServerSettings(
      globalSyncEnabled = false,
      laptopServerEnabled = true,
      laptopServerUrl = laptopUrl,
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )

    val syncResult = coordinator.syncAllPending()
    assertEquals(3, syncResult.syncedCount)
    assertEquals(0, syncResult.remainingPendingCount)
    assertTrue(laptopShopsStore.size >= 3)

    // 3. Delete synced records from phone temporary queue
    val deleted = coordinator.deleteSyncedFromPhone()
    assertEquals(3, deleted)
    assertEquals(0, coordinator.observePendingShops().first().size)

    // 4. Add a shop directly on laptop server and pull it onto phone
    laptopShopsStore["laptop_created_1"] = JSONObject(
      mapOf(
        "id" to "laptop_created_1",
        "shopCode" to "SHOP-LAP-99",
        "name" to "Laptop Added Mart",
        "ownerName" to "Vikram",
        "phone" to "9895123456",
        "address" to "MG Road",
        "pinCode" to "670002",
        "routeId" to RoutesCatalog.R02_KANNUR_KOZHIKODE,
        "status" to "active",
        "inquiryStatus" to "pending_inquiry",
        "updatedAtMillis" to System.currentTimeMillis(),
      )
    )

    val pullResult = coordinator.pullFromLaptopServer()
    assertTrue(pullResult.shopsPulled >= 4)

    val allVisibleShops = coordinator.observeShops(LocalTestRepository.LOCAL_UID).first()
    assertTrue(allVisibleShops.any { it.shopCode == "SHOP-LAP-99" && it.name == "Laptop Added Mart" })
  }

  @Test
  fun updateExistingShopStatusAndRouteOffline_queuesAndSyncsToLaptop() = runBlocking {
    val laptopUrl = "http://127.0.0.1:${mockLaptopServer.address.port}"
    // Enable laptop server pointing to an unreachable port initially to simulate offline laptop edit
    coordinator.updateServerSettings(
      globalSyncEnabled = false,
      laptopServerEnabled = true,
      laptopServerUrl = "http://127.0.0.1:1",
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )

    // Edit an existing starter shop's route & inquiry status while laptop is unreachable
    coordinator.updateShopRoute("local_shop_1", RoutesCatalog.R03_BANGALORE_PUNE)
    coordinator.updateShopInquiryStatus("local_shop_1", "unattended", markCalledToday = true)

    val queuedAfterEdit = coordinator.observePendingShops().first()
    assertEquals(1, queuedAfterEdit.size)
    assertEquals(RoutesCatalog.R03_BANGALORE_PUNE, queuedAfterEdit.first().routeId)
    assertEquals("unattended", queuedAfterEdit.first().inquiryStatus)

    // Now point to live mock laptop server & sync
    coordinator.updateServerSettings(
      globalSyncEnabled = false,
      laptopServerEnabled = true,
      laptopServerUrl = laptopUrl,
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )

    val syncResult = coordinator.syncAllPending()
    assertEquals(1, syncResult.syncedCount)
    assertEquals(0, syncResult.remainingPendingCount)
    val syncedOnLaptop = laptopShopsStore["local_shop_1"]!!
    assertEquals(RoutesCatalog.R03_BANGALORE_PUNE, syncedOnLaptop.getString("routeId"))
    assertEquals("unattended", syncedOnLaptop.getString("inquiryStatus"))
  }

  @Test
  fun saveExtendedEntitiesOffline_andSignedInUidMigration_syncsAllToLaptop() = runBlocking {
    // 1. Offline authoring under LOCAL_UID before user signs in
    coordinator.updateServerSettings(
      globalSyncEnabled = false,
      laptopServerEnabled = false,
      laptopServerUrl = "",
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )

    coordinator.saveShop(
      Shop(
        id = "offline_guest_shop_1",
        shopCode = "SHOP-GUEST-1",
        name = "Guest Created Shop",
        ownerName = "Meera",
        phone = "9847123456",
        address = "Marine Drive, Kochi",
        pinCode = "682031",
        routeId = RoutesCatalog.R01_KANNUR_BANGALORE,
      )
    )
    coordinator.saveProduct(
      Product(
        id = "offline_prod_1",
        sku = "SKU-TST-1",
        name = "Homely Special Halwa",
        category = "Sweets",
        brand = "Homely Gold",
        wholesalePrice = 140.0,
        mrp = 175.0,
        stockQuantity = 45,
      )
    )
    coordinator.recordPayment(
      PaymentTransaction(
        id = "offline_pay_1",
        receiptCode = "RCP-001",
        partyId = "offline_guest_shop_1",
        partyName = "Guest Created Shop",
        amount = 1400.0,
        paymentMethod = "UPI",
      )
    )
    coordinator.saveSupplier(
      Supplier(
        id = "offline_sup_1",
        supplierCode = "SUP-01",
        name = "Kera Agro Mills",
        phone = "9845009988",
        category = "Raw Materials",
      )
    )
    coordinator.saveSupplierBill(
      SupplierBill(
        id = "offline_bill_1",
        supplierCode = "SUP-01",
        supplierName = "Kera Agro Mills",
        billNumber = "INV-778",
        totalBilled = 5000.0,
        paidAmount = 2000.0,
      )
    )

    assertEquals(1, coordinator.observePendingProducts().first().size)
    assertEquals(1, coordinator.observePendingPayments().first().size)
    assertEquals(1, coordinator.observePendingSuppliers().first().size)
    assertEquals(1, coordinator.observePendingSupplierBills().first().size)

    // 2. Simulate signing into Google account (different UID) with live laptop server
    val signedInCoordinator = SyncCoordinatorRepository(
      appContext = context,
      primary = LocalTestRepository(),
      dao = roomDb.homelyDao(),
      configStore = configStore,
      laptopClient = LaptopServerClient(),
      currentUserId = "google_uid_42",
      isLocalTestMode = true,
    )
    val laptopUrl = "http://127.0.0.1:${mockLaptopServer.address.port}"
    signedInCoordinator.updateServerSettings(
      globalSyncEnabled = false,
      laptopServerEnabled = true,
      laptopServerUrl = laptopUrl,
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )

    val syncResult = signedInCoordinator.syncAllPending()
    assertTrue(syncResult.syncedCount >= 5)
    assertEquals(0, syncResult.remainingPendingCount)
    assertTrue(laptopShopsStore.containsKey("offline_guest_shop_1"))
    assertTrue(laptopProductsStore.containsKey("offline_prod_1"))
    assertTrue(laptopPaymentsStore.containsKey("offline_pay_1"))
    assertTrue(laptopSuppliersStore.containsKey("offline_sup_1"))
    assertTrue(laptopBillsStore.containsKey("offline_bill_1"))
  }

  @Test
  fun fullBackupJsonSnapshot_andPullGuardPreserveUnsyncedEdits() = runBlocking {
    val laptopUrl = "http://127.0.0.1:${mockLaptopServer.address.port}"
    // Seed server with shop_guard_1 having original name
    laptopShopsStore["shop_guard_1"] = JSONObject(
      mapOf(
        "id" to "shop_guard_1",
        "shopCode" to "SHP-GRD",
        "name" to "Stale Server Name",
        "ownerName" to "Raju",
        "phone" to "9847001122",
        "address" to "Kannur",
        "pinCode" to "670001",
        "routeId" to RoutesCatalog.R01_KANNUR_BANGALORE,
        "status" to "active",
        "inquiryStatus" to "pending_inquiry",
        "updatedAtMillis" to 1000L,
      )
    )

    // Edit shop_guard_1 offline while laptop is unreachable so it stays unsynced on phone
    coordinator.updateServerSettings(
      globalSyncEnabled = false,
      laptopServerEnabled = true,
      laptopServerUrl = "http://127.0.0.1:1",
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )
    coordinator.saveShop(
      Shop(
        id = "shop_guard_1",
        shopCode = "SHP-GRD",
        name = "Updated On Phone Name",
        ownerName = "Raju",
        phone = "9847001122",
        address = "Kannur",
        pinCode = "670001",
        routeId = RoutesCatalog.R01_KANNUR_BANGALORE,
      )
    )

    // Now point to live laptop server and run Pull — unsynced phone edit must not be overwritten
    coordinator.updateServerSettings(
      globalSyncEnabled = false,
      laptopServerEnabled = true,
      laptopServerUrl = laptopUrl,
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )
    coordinator.pullFromLaptopServer()

    val shopsAfterPull = coordinator.observeShops(LocalTestRepository.LOCAL_UID).first()
    val guarded = shopsAfterPull.first { it.id == "shop_guard_1" }
    assertEquals("Updated On Phone Name", guarded.name)

    val backupJson = coordinator.buildFullBackupSnapshotJson()
    val parsed = JSONObject(backupJson)
    assertEquals("Homely by Homie", parsed.getString("app"))
    assertTrue(parsed.has("shops"))
    assertTrue(parsed.has("orders"))
    assertTrue(parsed.has("routes"))
    assertTrue(parsed.has("products"))
    assertTrue(parsed.has("payments"))
    assertTrue(parsed.has("suppliers"))
    assertTrue(parsed.has("supplierBills"))
    assertTrue(parsed.getJSONObject("pendingCounts").getInt("shops") >= 1)
  }

  @Test
  fun signedInCloudSync_canonicalizesStarterIdsAndRecoversMissingStockDoc() = runBlocking {
    // 1. Offline edits in Test Mode against starter IDs local_shop_1 & local_stk_1
    coordinator.updateServerSettings(
      globalSyncEnabled = true,
      laptopServerEnabled = false,
      laptopServerUrl = "",
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )
    coordinator.updateShopRoute("local_shop_1", RoutesCatalog.R02_KANNUR_KOZHIKODE)
    coordinator.updateStockQuantity("local_stk_1", 77)

    assertEquals(1, coordinator.observePendingShops().first().size)
    assertEquals(1, coordinator.observePendingStockUpdates().first().size)

    // 2. User signs in with Google -> signed-in coordinator with FakeRemoteCloudAdapter
    val upsertedShopIds = mutableListOf<String>()
    val updatedStockCalls = mutableListOf<Triple<String, Int, StockItem?>>()
    val fakeCloud = object : RemoteCloudAdapter {
      override suspend fun upsertShop(shop: Shop, isUpdate: Boolean): Result<String> {
        upsertedShopIds.add(shop.id)
        return Result.success(shop.id)
      }
      override suspend fun updateShopRoute(shopId: String, newRouteId: String) = Result.success(Unit)
      override suspend fun updateShopStatus(shopId: String, newStatus: String) = Result.success(Unit)
      override suspend fun updateShopInquiryStatus(shopId: String, inquiryStatus: String, markCalledToday: Boolean) = Result.success(Unit)
      override suspend fun placeRawOrder(
        orderDocId: String, orderCode: String, shopId: String, shopCode: String,
        shopName: String, routeId: String, status: String, totalAmount: Double,
        itemCount: Int, itemsSummary: String, orderDate: String, note: String,
      ) = Result.success(orderDocId)
      override suspend fun updateOrderStatus(orderId: String, newStatus: String, note: String?) = Result.success(Unit)
      override suspend fun updateOrderDetails(orderId: String, totalAmount: Double, itemCount: Int, itemsSummary: String, note: String) = Result.success(Unit)
      override suspend fun deleteOrder(orderId: String) = Result.success(Unit)
      override suspend fun updateStockQuantity(stockId: String, newQuantity: Int) =
        updateStockQuantity(stockId, newQuantity, null)
      override suspend fun updateStockQuantity(stockId: String, newQuantity: Int, fallbackStock: StockItem?): Result<Unit> {
        updatedStockCalls.add(Triple(stockId, newQuantity, fallbackStock))
        return Result.success(Unit)
      }
      override suspend fun upsertProduct(product: Product, isUpdate: Boolean) = Result.success(product.id)
      override suspend fun updateProductStatus(productId: String, newStatus: String) = Result.success(Unit)
      override suspend fun updateProductStock(productId: String, newQuantity: Int) = Result.success(Unit)
      override suspend fun fetchShopsOnce(userId: String) = Result.success(emptyList<Shop>())
      override suspend fun fetchOrdersOnce(userId: String) = Result.success(emptyList<OrderRecord>())
      override suspend fun fetchProductsOnce(userId: String) = Result.success(emptyList<Product>())
      override suspend fun upsertPayment(payment: PaymentTransaction, isUpdate: Boolean) = Result.success(payment.id)
      override suspend fun upsertSupplierBill(bill: SupplierBill, isUpdate: Boolean) = Result.success(bill.id)
      override suspend fun upsertSupplier(supplier: Supplier, isUpdate: Boolean) = Result.success(supplier.id)
      override suspend fun updateSupplierStatus(supplierId: String, newStatus: String) = Result.success(Unit)
      override suspend fun fetchPaymentsOnce(userId: String) = Result.success(emptyList<PaymentTransaction>())
      override suspend fun fetchSupplierBillsOnce(userId: String) = Result.success(emptyList<SupplierBill>())
      override suspend fun fetchSuppliersOnce(userId: String) = Result.success(emptyList<Supplier>())
      override suspend fun upsertRoute(route: DeliveryRoute, isUpdate: Boolean) = Result.success(route.id)
      override suspend fun fetchRoutesOnce(userId: String) = Result.success(emptyList<DeliveryRoute>())
      override suspend fun seedStarterDataIfNeeded() = Result.success(Unit)
    }

    val signedInCoordinator = SyncCoordinatorRepository(
      appContext = context,
      primary = LocalTestRepository(),
      dao = roomDb.homelyDao(),
      configStore = configStore,
      laptopClient = LaptopServerClient(),
      currentUserId = "google_uid_sync_test",
      isLocalTestMode = false,
      cloudAdapter = fakeCloud,
      isOnlineProvider = { true },
    )

    val result = signedInCoordinator.syncAllPending()
    assertEquals(0, result.remainingPendingCount)
    assertTrue("Expected seed_shop_1 in upsertedShopIds=$upsertedShopIds", upsertedShopIds.contains("seed_shop_1"))
    assertFalse("Did not expect local_shop_1 in upsertedShopIds", upsertedShopIds.contains("local_shop_1"))
    assertEquals(1, updatedStockCalls.size)
    assertEquals("seed_stock_1", updatedStockCalls.first().first)
    assertEquals(77, updatedStockCalls.first().second)
    assertNotNull(updatedStockCalls.first().third)
    assertEquals(0, signedInCoordinator.observePendingStockUpdates().first().size)
  }

  @Test
  fun syncAllPending_skipsOtherUsersPendingShop_andSyncsCurrentUserShop() = runBlocking {
    val dao = roomDb.homelyDao()
    val now = System.currentTimeMillis()
    val otherShop = PendingShopEntity.fromDomainShop(
      shop = Shop(
        id = "other_user_shop_1",
        shopCode = "SHOP-OTH-1",
        name = "Other User Mart",
        ownerName = "Arjun",
        phone = "9847001001",
        address = "Other Street",
        pinCode = "670001",
        routeId = RoutesCatalog.R01_KANNUR_BANGALORE,
      ),
      localId = "other_user_shop_1",
      userId = "other_user_uid",
      isUpdate = false,
    ).copy(
      globalSynced = false,
      localServerSynced = false,
      lastError = "Previous error",
      updatedAtMillis = now,
    )
    val activeShop = PendingShopEntity.fromDomainShop(
      shop = Shop(
        id = "active_user_shop_1",
        shopCode = "SHOP-ACT-1",
        name = "Active User Mart",
        ownerName = "Priya",
        phone = "9847002002",
        address = "Active Street",
        pinCode = "670002",
        routeId = RoutesCatalog.R01_KANNUR_BANGALORE,
      ),
      localId = "active_user_shop_1",
      userId = "active_user_uid",
      isUpdate = false,
    ).copy(
      globalSynced = false,
      localServerSynced = false,
      updatedAtMillis = now,
    )
    dao.upsertPendingShop(otherShop)
    dao.upsertPendingShop(activeShop)

    val upsertedShopIds = mutableListOf<String>()
    val fakeCloud = object : RemoteCloudAdapter {
      override suspend fun upsertShop(shop: Shop, isUpdate: Boolean): Result<String> {
        upsertedShopIds.add(shop.id)
        return Result.success(shop.id)
      }
      override suspend fun updateShopRoute(shopId: String, newRouteId: String) = Result.success(Unit)
      override suspend fun updateShopStatus(shopId: String, newStatus: String) = Result.success(Unit)
      override suspend fun updateShopInquiryStatus(shopId: String, inquiryStatus: String, markCalledToday: Boolean) = Result.success(Unit)
      override suspend fun placeRawOrder(
        orderDocId: String, orderCode: String, shopId: String, shopCode: String,
        shopName: String, routeId: String, status: String, totalAmount: Double,
        itemCount: Int, itemsSummary: String, orderDate: String, note: String,
      ) = Result.success(orderDocId)
      override suspend fun updateOrderStatus(orderId: String, newStatus: String, note: String?) = Result.success(Unit)
      override suspend fun updateOrderDetails(orderId: String, totalAmount: Double, itemCount: Int, itemsSummary: String, note: String) = Result.success(Unit)
      override suspend fun deleteOrder(orderId: String) = Result.success(Unit)
      override suspend fun updateStockQuantity(stockId: String, newQuantity: Int) = Result.success(Unit)
      override suspend fun upsertProduct(product: Product, isUpdate: Boolean) = Result.success(product.id)
      override suspend fun updateProductStatus(productId: String, newStatus: String) = Result.success(Unit)
      override suspend fun updateProductStock(productId: String, newQuantity: Int) = Result.success(Unit)
      override suspend fun fetchShopsOnce(userId: String) = Result.success(emptyList<Shop>())
      override suspend fun fetchOrdersOnce(userId: String) = Result.success(emptyList<OrderRecord>())
      override suspend fun fetchProductsOnce(userId: String) = Result.success(emptyList<Product>())
      override suspend fun upsertPayment(payment: PaymentTransaction, isUpdate: Boolean) = Result.success(payment.id)
      override suspend fun upsertSupplierBill(bill: SupplierBill, isUpdate: Boolean) = Result.success(bill.id)
      override suspend fun upsertSupplier(supplier: Supplier, isUpdate: Boolean) = Result.success(supplier.id)
      override suspend fun updateSupplierStatus(supplierId: String, newStatus: String) = Result.success(Unit)
      override suspend fun fetchPaymentsOnce(userId: String) = Result.success(emptyList<PaymentTransaction>())
      override suspend fun fetchSupplierBillsOnce(userId: String) = Result.success(emptyList<SupplierBill>())
      override suspend fun fetchSuppliersOnce(userId: String) = Result.success(emptyList<Supplier>())
      override suspend fun upsertRoute(route: DeliveryRoute, isUpdate: Boolean) = Result.success(route.id)
      override suspend fun fetchRoutesOnce(userId: String) = Result.success(emptyList<DeliveryRoute>())
      override suspend fun seedStarterDataIfNeeded() = Result.success(Unit)
    }

    val activeCoordinator = SyncCoordinatorRepository(
      appContext = context,
      primary = LocalTestRepository(),
      dao = dao,
      configStore = configStore,
      laptopClient = LaptopServerClient(),
      currentUserId = "active_user_uid",
      isLocalTestMode = false,
      cloudAdapter = fakeCloud,
      isOnlineProvider = { true },
    )
    activeCoordinator.updateServerSettings(
      globalSyncEnabled = true,
      laptopServerEnabled = false,
      laptopServerUrl = "",
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = true,
    )

    val result = activeCoordinator.syncAllPending()
    assertEquals(1, result.syncedCount)
    assertEquals(0, result.remainingPendingCount)
    assertEquals(setOf("active_user_shop_1"), upsertedShopIds.toSet())

    val remainingRows = dao.getPendingShopsOnce()
    assertEquals(1, remainingRows.size)
    val untouched = remainingRows.first()
    assertEquals("other_user_shop_1", untouched.localId)
    assertEquals("other_user_uid", untouched.userId)
    assertFalse(untouched.globalSynced)
    assertEquals("Previous error", untouched.lastError)
  }
}
