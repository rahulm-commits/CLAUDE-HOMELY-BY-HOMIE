package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.datamanagement.DmcBackupEngine
import com.example.data.datamanagement.DmcBackupType
import com.example.data.datamanagement.DmcDatabase
import com.example.data.datamanagement.DmcDatasetSnapshot
import com.example.data.datamanagement.DmcEntityType
import com.example.data.datamanagement.DmcFolderCategory
import com.example.data.datamanagement.DmcRepository
import com.example.data.datamanagement.DmcSecurityManager
import com.example.data.datamanagement.DmcSyncAndRecoveryEngine
import com.example.data.datamanagement.DmcVerificationStatus
import com.example.data.local.HomelyDatabase
import com.example.data.local.ServerConfigStore
import com.example.data.model.DeliveryRoute
import com.example.data.model.HubCatalog
import com.example.data.model.HubProfile
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatus
import com.example.data.model.PaymentDirection
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentTransaction
import com.example.data.model.Product
import com.example.data.model.ProductStatus
import com.example.data.model.Shop
import com.example.data.model.ShopStatus
import com.example.data.model.StockItem
import com.example.data.model.Supplier
import com.example.data.model.SupplierBill
import com.example.data.model.SupplierBillStatus
import com.example.data.model.SupplierStatus
import com.example.data.remote.LaptopServerClient
import com.example.data.repository.HomelyDataSource
import com.example.data.repository.RemoteCloudAdapter
import com.example.data.repository.SyncCoordinatorRepository
import com.google.firebase.Timestamp
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
class BackupRestoreAndPullTest {

  private lateinit var context: Context
  private lateinit var homelyDb: HomelyDatabase
  private lateinit var dmcDb: DmcDatabase
  private lateinit var configStore: ServerConfigStore
  private lateinit var securityManager: DmcSecurityManager
  private lateinit var fakeCloud: InMemoryCloudAdapter
  private lateinit var mockServer: HttpServer
  private val serverResponses = ConcurrentHashMap<String, Pair<Int, String>>()

  private val activeUserId = "uid_backup_test"
  private val altHubId = "hub_calicut_north"
  private val altHub = HubProfile(
    id = altHubId,
    name = "Calicut North Depot",
    code = "CCJ",
    city = "Kozhikode",
    state = "Kerala",
    address = "NH 66 Bypass, Calicut",
    latitude = 11.2588,
    longitude = 75.7804,
    isDefault = false,
    updatedAtMillis = 1700000000000L,
  )

  private class InMemoryCloudAdapter : RemoteCloudAdapter {
    val shops = ConcurrentHashMap<String, Shop>()
    val orders = ConcurrentHashMap<String, OrderRecord>()
    val routes = ConcurrentHashMap<String, DeliveryRoute>()
    val stocks = ConcurrentHashMap<String, StockItem>()
    val products = ConcurrentHashMap<String, Product>()
    val payments = ConcurrentHashMap<String, PaymentTransaction>()
    val bills = ConcurrentHashMap<String, SupplierBill>()
    val suppliers = ConcurrentHashMap<String, Supplier>()
    val failStockIds = mutableSetOf<String>()

    fun clearAll() {
      shops.clear(); orders.clear(); routes.clear(); stocks.clear()
      products.clear(); payments.clear(); bills.clear(); suppliers.clear()
    }

    override suspend fun upsertShop(shop: Shop, isUpdate: Boolean): Result<String> {
      shops[shop.id] = shop; return Result.success(shop.id)
    }
    override suspend fun updateShopRoute(shopId: String, newRouteId: String) = Result.success(Unit)
    override suspend fun updateShopStatus(shopId: String, newStatus: String) = Result.success(Unit)
    override suspend fun updateShopInquiryStatus(shopId: String, inquiryStatus: String, markCalledToday: Boolean) = Result.success(Unit)
    override suspend fun placeRawOrder(
      orderDocId: String, orderCode: String, shopId: String, shopCode: String,
      shopName: String, routeId: String, status: String, totalAmount: Double,
      itemCount: Int, itemsSummary: String, orderDate: String, note: String,
    ) = placeRawOrderWithHub(orderDocId, orderCode, shopId, shopCode, shopName, routeId, status, totalAmount, itemCount, itemsSummary, orderDate, note, HubCatalog.DEFAULT_HUB_ID)
    override suspend fun placeRawOrderWithHub(
      orderDocId: String, orderCode: String, shopId: String, shopCode: String,
      shopName: String, routeId: String, status: String, totalAmount: Double,
      itemCount: Int, itemsSummary: String, orderDate: String, note: String, hubId: String,
    ): Result<String> {
      orders[orderDocId] = OrderRecord(
        id = orderDocId, orderCode = orderCode, shopId = shopId, shopCode = shopCode,
        shopName = shopName, routeId = routeId, status = status, totalAmount = totalAmount,
        itemCount = itemCount, itemsSummary = itemsSummary, orderDate = orderDate,
        note = note, hubId = hubId,
      )
      return Result.success(orderDocId)
    }
    override suspend fun updateOrderStatus(orderId: String, newStatus: String, note: String?) = Result.success(Unit)
    override suspend fun updateOrderDetails(orderId: String, totalAmount: Double, itemCount: Int, itemsSummary: String, note: String) = Result.success(Unit)
    override suspend fun deleteOrder(orderId: String): Result<Unit> {
      orders.remove(orderId); return Result.success(Unit)
    }
    override suspend fun updateStockQuantity(stockId: String, newQuantity: Int) = Result.success(Unit)
    override suspend fun upsertStock(stock: StockItem, isUpdate: Boolean): Result<Unit> {
      if (stock.id in failStockIds) return Result.failure(IllegalStateException("Simulated stock cloud failure"))
      stocks[stock.id] = stock; return Result.success(Unit)
    }
    override suspend fun fetchStocksOnce(userId: String) = Result.success(stocks.values.toList())
    override suspend fun upsertProduct(product: Product, isUpdate: Boolean): Result<String> {
      products[product.id] = product; return Result.success(product.id)
    }
    override suspend fun updateProductStatus(productId: String, newStatus: String) = Result.success(Unit)
    override suspend fun updateProductStock(productId: String, newQuantity: Int) = Result.success(Unit)
    override suspend fun fetchShopsOnce(userId: String) = Result.success(shops.values.toList())
    override suspend fun fetchOrdersOnce(userId: String) = Result.success(orders.values.toList())
    override suspend fun fetchProductsOnce(userId: String) = Result.success(products.values.toList())
    override suspend fun upsertPayment(payment: PaymentTransaction, isUpdate: Boolean): Result<String> {
      payments[payment.id] = payment; return Result.success(payment.id)
    }
    override suspend fun upsertSupplierBill(bill: SupplierBill, isUpdate: Boolean): Result<String> {
      bills[bill.id] = bill; return Result.success(bill.id)
    }
    override suspend fun upsertSupplier(supplier: Supplier, isUpdate: Boolean): Result<String> {
      suppliers[supplier.id] = supplier; return Result.success(supplier.id)
    }
    override suspend fun updateSupplierStatus(supplierId: String, newStatus: String) = Result.success(Unit)
    override suspend fun fetchPaymentsOnce(userId: String) = Result.success(payments.values.toList())
    override suspend fun fetchSupplierBillsOnce(userId: String) = Result.success(bills.values.toList())
    override suspend fun fetchSuppliersOnce(userId: String) = Result.success(suppliers.values.toList())
    override suspend fun upsertRoute(route: DeliveryRoute, isUpdate: Boolean): Result<String> {
      routes[route.id] = route; return Result.success(route.id)
    }
    override suspend fun fetchRoutesOnce(userId: String) = Result.success(routes.values.toList())
    override suspend fun seedStarterDataIfNeeded() = Result.success(Unit)
  }

  private class EmptyPrimaryDataSource : HomelyDataSource {
    override fun observeShops(userId: String): Flow<List<Shop>> = MutableStateFlow(emptyList())
    override fun observeOrders(userId: String): Flow<List<OrderRecord>> = MutableStateFlow(emptyList())
    override fun observeStocks(userId: String): Flow<List<StockItem>> = MutableStateFlow(emptyList())
    override fun observeMeta(userId: String) = MutableStateFlow(null)
    override fun observeRoutes(): Flow<List<DeliveryRoute>> = MutableStateFlow(emptyList())
    override suspend fun seedStarterDataIfNeeded() = Result.success(Unit)
    override suspend fun seedRoutesIfNeeded() = Result.success(Unit)
    override suspend fun saveRoute(route: DeliveryRoute) = Result.success(Unit)
    override suspend fun saveShop(shop: Shop) = Result.success(shop.id)
    override suspend fun updateShopRoute(shopId: String, newRouteId: String) = Result.success(Unit)
    override suspend fun updateShopStatus(shopId: String, newStatus: String) = Result.success(Unit)
    override suspend fun updateShopInquiryStatus(shopId: String, inquiryStatus: String, markCalledToday: Boolean) = Result.success(Unit)
    override suspend fun placeOrder(shop: Shop, items: List<Pair<com.example.data.model.CatalogProduct, Int>>, note: String) = Result.success("")
    override suspend fun updateOrderStatus(orderId: String, newStatus: String, note: String?) = Result.success(Unit)
    override suspend fun updateOrderDetails(orderId: String, items: List<Pair<com.example.data.model.CatalogProduct, Int>>, note: String) = Result.success(Unit)
    override suspend fun deleteOrder(orderId: String) = Result.success(Unit)
    override suspend fun updateStockQuantity(stockId: String, newQuantity: Int) = Result.success(Unit)
    override fun observeProducts(userId: String): Flow<List<Product>> = MutableStateFlow(emptyList())
    override suspend fun saveProduct(product: Product) = Result.success(product.id)
    override suspend fun updateProductStatus(productId: String, newStatus: String) = Result.success(Unit)
    override suspend fun updateProductStock(productId: String, newQuantity: Int) = Result.success(Unit)
    override fun observePayments(userId: String): Flow<List<PaymentTransaction>> = MutableStateFlow(emptyList())
    override fun observeSupplierBills(userId: String): Flow<List<SupplierBill>> = MutableStateFlow(emptyList())
    override suspend fun recordPayment(payment: PaymentTransaction) = Result.success(payment.id)
    override suspend fun saveSupplierBill(bill: SupplierBill) = Result.success(bill.id)
    override fun observeSuppliers(userId: String): Flow<List<Supplier>> = MutableStateFlow(emptyList())
    override suspend fun saveSupplier(supplier: Supplier) = Result.success(supplier.id)
    override suspend fun updateSupplierStatus(supplierId: String, newStatus: String) = Result.success(Unit)
  }

  private fun buildCoordinatorAndDmc(
    online: Boolean,
  ): Pair<SyncCoordinatorRepository, DmcRepository> {
    val coord = SyncCoordinatorRepository(
      appContext = context,
      primary = EmptyPrimaryDataSource(),
      dao = homelyDb.homelyDao(),
      configStore = configStore,
      laptopClient = LaptopServerClient(),
      currentUserId = activeUserId,
      isLocalTestMode = false,
      cloudAdapter = fakeCloud,
      isOnlineProvider = { online },
    )
    val dmc = DmcRepository(
      context = context,
      dataSource = coord,
      homelyDao = homelyDb.homelyDao(),
      serverConfigStore = configStore,
      dmcDao = dmcDb.dmcDao(),
      securityManager = securityManager,
      currentUserId = activeUserId,
      isLocalTestMode = false,
      isOnlineProvider = { online },
      orderRestoreHandler = { coord.restoreOrderFromBackup(it) },
      routeRestoreHandler = { coord.restoreRouteFromBackup(it) },
      stockRestoreHandler = { coord.restoreStock(it) },
      allHubsSnapshotProvider = { coord.captureAllHubsSnapshot() },
      pendingCloudCounter = { targets -> coord.countPendingCloudForTargets(targets) },
    )
    return coord to dmc
  }

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    File(context.filesDir, DmcFolderCategory.ROOT).deleteRecursively()
    homelyDb = Room.inMemoryDatabaseBuilder(context, HomelyDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    dmcDb = Room.inMemoryDatabaseBuilder(context, DmcDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    configStore = ServerConfigStore(context)
    securityManager = DmcSecurityManager(context)
    fakeCloud = InMemoryCloudAdapter()

    mockServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    listOf(
      "/api/hubs", "/api/shops", "/api/orders", "/api/routes", "/api/stocks",
      "/api/products", "/api/payments", "/api/supplier_bills", "/api/suppliers",
    ).forEach { path ->
      mockServer.createContext(path) { exchange ->
        val (code, body) = serverResponses[path] ?: (200 to "[]")
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
      }
    }
    mockServer.start()
  }

  @After
  fun tearDown() {
    mockServer.stop(0)
    File(context.filesDir, DmcFolderCategory.ROOT).deleteRecursively()
    homelyDb.close()
    dmcDb.close()
  }

  private fun sampleRecords(): DmcDatasetSnapshot {
    val ts = Timestamp(Date(1700000500000L))
    return DmcDatasetSnapshot(
      userId = activeUserId,
      hubs = listOf(HubCatalog.DEFAULT_HUB, altHub),
      routes = listOf(
        DeliveryRoute(
          id = "route_ccj_01",
          name = "Calicut Beach Run",
          vehicle = "KL-11-AB-1234",
          maxCrates = 40,
          driverName = "Suresh Nair",
          driverPhone = "9847111222",
          dispatchWindow = "07:00 AM – 11:00 AM",
          stagingBay = "Bay C1",
          colorIndex = 2,
          isActive = true,
          stopOrderIds = listOf("ord_ccj_01"),
          hubId = altHubId,
        )
      ),
      shops = listOf(
        Shop(
          id = "shop_ccj_01",
          userId = activeUserId,
          hubId = altHubId,
          shopCode = "SHP-CCJ-01",
          name = "Beachside Mart",
          ownerName = "Hakeem",
          phone = "9847000111",
          address = "SM Street, Calicut",
          pinCode = "673001",
          routeId = "route_ccj_01",
          latitude = 11.2500,
          longitude = 75.7700,
          status = ShopStatus.ACTIVE,
          updatedAt = ts,
        )
      ),
      orders = listOf(
        OrderRecord(
          id = "ord_ccj_01",
          userId = activeUserId,
          hubId = altHubId,
          orderCode = "ORD-CCJ-01",
          shopId = "shop_ccj_01",
          shopCode = "SHP-CCJ-01",
          shopName = "Beachside Mart",
          routeId = "route_ccj_01",
          status = OrderStatus.CONFIRMED,
          totalAmount = 2450.5,
          itemCount = 12,
          itemsSummary = "Chips x12",
          orderDate = "2026-12-20",
          note = "Deliver before noon",
          updatedAt = ts,
        ),
        OrderRecord(
          id = "ord_def_01",
          userId = activeUserId,
          hubId = HubCatalog.DEFAULT_HUB_ID,
          orderCode = "ORD-DEF-01",
          shopId = "shop_def_01",
          shopCode = "SHP-DEF-01",
          shopName = "Kochi Corner",
          routeId = "unallocated",
          status = OrderStatus.CONFIRMED,
          totalAmount = 900.0,
          itemCount = 4,
          itemsSummary = "Murukku x4",
          orderDate = "2026-12-21",
          note = "Keep in default hub",
          updatedAt = ts,
        ),
      ),
      stocks = listOf(
        StockItem(
          id = "stk_ccj_01",
          userId = activeUserId,
          hubId = altHubId,
          productCode = "CCJ-CHIPS-100",
          productName = "Calicut Banana Chips",
          packSize = "250g",
          category = "Chips",
          quantity = 64,
          minThreshold = 20,
          unitPrice = 95.5,
          updatedAt = ts,
        )
      ),
      products = listOf(
        Product(
          id = "prd_ccj_01",
          userId = activeUserId,
          hubId = altHubId,
          productCode = "PRD-CCJ-01",
          sku = "SKU-CCJ-01",
          barcode = "8901234567890",
          name = "Kozhikodan Halwa Pack",
          category = "Sweets",
          brand = "Homely",
          packSize = "500g",
          wholesalePrice = 180.0,
          mrp = 240.0,
          stockQuantity = 35,
          minThreshold = 10,
          status = ProductStatus.ACTIVE,
          hasVariants = true,
          variantsJson = """[{"name":"Black","price":180}]""",
          addedDate = "2026-12-01",
          updatedAt = ts,
        )
      ),
      payments = listOf(
        PaymentTransaction(
          id = "pay_ccj_01",
          userId = activeUserId,
          hubId = altHubId,
          receiptCode = "RCPT-CCJ-01",
          direction = PaymentDirection.COLLECT,
          partyId = "shop_ccj_01",
          partyCode = "SHP-CCJ-01",
          partyName = "Beachside Mart",
          contactName = "Hakeem Manager",
          phone = "9847000111",
          invoiceRef = "ORD-CCJ-01",
          amount = 1500.0,
          paymentMethod = PaymentMethod.UPI,
          referenceNumber = "UPI998877",
          paymentDate = "2026-12-20",
          recordedBy = "Rahul Admin",
          note = "Part settlement",
          updatedAt = ts,
        )
      ),
      supplierBills = listOf(
        SupplierBill(
          id = "bill_ccj_01",
          userId = activeUserId,
          hubId = altHubId,
          supplierCode = "SUP-CCJ-01",
          supplierName = "Malabar Oil Mills",
          contactPerson = "Vinod",
          phone = "9847999000",
          location = "Calicut",
          category = "Raw Material",
          billNumber = "INV-CCJ-99",
          totalBilled = 8000.0,
          paidAmount = 3000.0,
          billDate = "2026-12-10",
          dueDate = "2026-12-30",
          status = SupplierBillStatus.PENDING,
          notes = "Coconut oil drums",
          updatedAt = ts,
        )
      ),
      suppliers = listOf(
        Supplier(
          id = "sup_ccj_01",
          userId = activeUserId,
          hubId = altHubId,
          supplierCode = "SUP-CCJ-01",
          name = "Malabar Oil Mills",
          category = "Raw Material",
          contactPerson = "Vinod",
          phone = "9847999000",
          address = "West Hill, Calicut",
          pinCode = "673005",
          latitude = 11.2810,
          longitude = 75.7690,
          gstin = "32AABCM1234F1Z5",
          kycVerified = false,
          creditTerms = "Net 20",
          status = SupplierStatus.ACTIVE,
          addedDate = "2026-12-01",
          addedBy = "Rahul",
          updatedAt = ts,
        )
      ),
    )
  }

  private suspend fun seedAndExportBackup(coord: SyncCoordinatorRepository, dmc: DmcRepository): File {
    configStore.upsertHub(altHub)
    configStore.setActiveHub(altHubId)
    val seed = sampleRecords()
    seed.routes.forEach { coord.restoreRouteFromBackup(it) }
    seed.shops.forEach { coord.saveShop(it) }
    seed.orders.forEach { coord.restoreOrderFromBackup(it) }
    seed.stocks.forEach { coord.restoreStock(it) }
    seed.products.forEach { coord.saveProduct(it) }
    seed.payments.forEach { coord.recordPayment(it) }
    seed.supplierBills.forEach { coord.saveSupplierBill(it) }
    seed.suppliers.forEach { coord.saveSupplier(it) }

    val snapshotJson = coord.buildFullBackupSnapshotJson()
    assertTrue("buildFullBackupSnapshotJson must include hubs array", JSONObject(snapshotJson).has("hubs"))

    val manifest = dmc.createBackup(
      backupType = DmcBackupType.FULL,
      selectedEntities = DmcEntityType.entries.toSet(),
      format = "JSON",
      adminIdentity = "rahul.mathumal211@gmail.com",
      alsoSaveOnLaptopIfReachable = false,
    ).getOrThrow()

    return File(manifest.localFilePath)
  }

  private suspend fun wipeAllStores() {
    homelyDb.clearAllTables()
    fakeCloud.clearAll()
    configStore.deleteHub(altHubId)
    configStore.setActiveHub(HubCatalog.DEFAULT_HUB_ID)
  }

  @Test
  fun fullBackupAndRestore_online_preservesAllFieldsAndHubIdsIncludingDefaultOrder() = runBlocking {
    val (coord, dmc) = buildCoordinatorAndDmc(online = true)
    configStore.updateServerConfig(
      globalSyncEnabled = true,
      laptopServerEnabled = false,
      laptopServerUrl = "",
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )
    val backupFile = seedAndExportBackup(coord, dmc)
    val raw = backupFile.readText(Charsets.UTF_8)
    val parsedRoot = JSONObject(raw)
    assertTrue("Top-level hubs array must be present", parsedRoot.has("hubs"))
    assertFalse("hubs must sit outside data payload", parsedRoot.getJSONObject("data").has("hubs"))

    wipeAllStores()
    // Keep active hub set to a THIRD hub during restore to prove exact hubId preservation
    val thirdHub = altHub.copy(id = "hub_trivandrum", name = "Trivandrum Hub", code = "TRV")
    configStore.upsertHub(thirdHub)
    configStore.setActiveHub("hub_trivandrum")

    val parsed = dmc.backupEngine.parseAndVerifyBackupJson(raw).getOrThrow()
    assertTrue(parsed.integrity.isValid)

    val result = dmc.executeConfirmedRestore(
      backupSnapshot = parsed.snapshot,
      selectedEntities = DmcEntityType.entries.toSet(),
      confirmedByAdmin = true,
      adminIdentity = "rahul.mathumal211@gmail.com",
    )

    assertTrue("Restore should succeed: ${result.message}", result.success)
    assertEquals(0, result.failedCount)
    assertEquals(0, result.pendingCloudCount)
    assertEquals("hub_trivandrum", configStore.getCurrentActiveHubId())
    assertTrue(configStore.getCurrentHubs().any { it.id == altHubId && it.name == "Calicut North Depot" })

    val after = coord.captureAllHubsSnapshot()
    val r = after.routes.first { it.id == "route_ccj_01" }
    assertEquals(altHubId, r.hubId)
    assertEquals("Calicut Beach Run", r.name)

    val s = after.shops.first { it.id == "shop_ccj_01" }
    assertEquals(altHubId, s.hubId)
    assertEquals("Beachside Mart", s.name)

    val ordAlt = after.orders.first { it.id == "ord_ccj_01" }
    assertEquals(altHubId, ordAlt.hubId)
    assertEquals(2450.5, ordAlt.totalAmount, 0.01)

    val ordDef = after.orders.first { it.id == "ord_def_01" }
    assertEquals(HubCatalog.DEFAULT_HUB_ID, ordDef.hubId)

    val stk = after.stocks.first { it.id == "stk_ccj_01" }
    assertEquals(altHubId, stk.hubId)
    assertEquals("CCJ-CHIPS-100", stk.productCode)
    assertEquals("Calicut Banana Chips", stk.productName)
    assertEquals("250g", stk.packSize)
    assertEquals("Chips", stk.category)
    assertEquals(64, stk.quantity)
    assertEquals(20, stk.minThreshold)
    assertEquals(95.5, stk.unitPrice, 0.01)
    assertNotNull("Stock must also be recreated in cloud", fakeCloud.stocks["stk_ccj_01"])
    assertEquals("Calicut Banana Chips", fakeCloud.stocks["stk_ccj_01"]!!.productName)

    val prd = after.products.first { it.id == "prd_ccj_01" }
    assertEquals(altHubId, prd.hubId)
    assertTrue(prd.hasVariants)

    val pay = after.payments.first { it.id == "pay_ccj_01" }
    assertEquals(altHubId, pay.hubId)
    assertEquals("Hakeem Manager", pay.contactName)
    assertEquals("9847000111", pay.phone)
    assertEquals("Rahul Admin", pay.recordedBy)

    val bill = after.supplierBills.first { it.id == "bill_ccj_01" }
    assertEquals(altHubId, bill.hubId)
    assertEquals("INV-CCJ-99", bill.billNumber)

    val sup = after.suppliers.first { it.id == "sup_ccj_01" }
    assertEquals(altHubId, sup.hubId)
    assertEquals(11.2810, sup.latitude, 0.0001)
    assertEquals(75.7690, sup.longitude, 0.0001)
    assertFalse(sup.kycVerified)

    configStore.deleteHub("hub_trivandrum")
    Unit
  }

  @Test
  fun fullBackupAndRestore_offline_rebuildsLocallyAndReportsWaitingForCloud() = runBlocking {
    val (coord, dmc) = buildCoordinatorAndDmc(online = false)
    configStore.updateServerConfig(
      globalSyncEnabled = true,
      laptopServerEnabled = false,
      laptopServerUrl = "",
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )
    val backupFile = seedAndExportBackup(coord, dmc)
    wipeAllStores()

    val parsed = dmc.backupEngine.parseAndVerifyBackupJson(backupFile.readText(Charsets.UTF_8)).getOrThrow()
    val result = dmc.executeConfirmedRestore(
      backupSnapshot = parsed.snapshot,
      selectedEntities = DmcEntityType.entries.toSet(),
      confirmedByAdmin = true,
      adminIdentity = "rahul.mathumal211@gmail.com",
    )

    assertTrue(result.success)
    assertEquals(9, result.appliedCount)
    assertEquals(9, result.verifiedCount)
    assertEquals(9, result.pendingCloudCount)
    assertTrue("Message must report waiting for cloud upload: ${result.message}", result.message.contains("waiting for cloud upload"))

    val after = coord.captureAllHubsSnapshot()
    val stk = after.stocks.first { it.id == "stk_ccj_01" }
    assertEquals(altHubId, stk.hubId)
    assertEquals("Calicut Banana Chips", stk.productName)
    assertEquals(64, stk.quantity)
    assertEquals(HubCatalog.DEFAULT_HUB_ID, after.orders.first { it.id == "ord_def_01" }.hubId)
    assertEquals(altHubId, after.orders.first { it.id == "ord_ccj_01" }.hubId)
  }

  @Test
  fun applyRestore_reportsFailureWhenAnyRecordFails() = runBlocking {
    val backupEngine = DmcBackupEngine(context)
    val engine = DmcSyncAndRecoveryEngine(backupEngine)
    val snapshot = sampleRecords()
    val failingRestorer = DmcSyncAndRecoveryEngine.RecordRestorer.fromDataSource(
      dataSource = EmptyPrimaryDataSource(),
      orderRestoreHandler = { Result.failure(IllegalStateException("Order write denied")) },
    )
    val result = engine.applyRestore(
      backupSnapshot = snapshot,
      currentServerSnapshot = DmcDatasetSnapshot(),
      selectedEntities = setOf(DmcEntityType.ORDERS),
      confirmedByAdmin = true,
      restorer = failingRestorer,
      createPreRestoreCheckpoint = {
        val art = backupEngine.createAndStoreBackup(
          DmcDatasetSnapshot(), DmcBackupType.PRE_RESTORE, DmcEntityType.entries.toSet(), "JSON", "admin",
        )
        art.manifest
      },
      readPostRestoreSnapshot = { DmcDatasetSnapshot() },
    )
    assertFalse("Must NOT report success when a record fails", result.success)
    assertEquals(2, result.failedCount)
    assertTrue(result.failedDetails.any { it.contains("ord_ccj_01") && it.contains("Order write denied") })
  }

  @Test
  fun legacyBackupWithoutHubIdOrHubs_verifiesAndRestoresToDefaultHub() = runBlocking {
    val dataObj = JSONObject().apply {
      put("routes", JSONArray())
      put("shops", JSONArray().put(JSONObject().apply {
        put("id", "old_shop_1")
        put("shopCode", "OLD-01")
        put("name", "Legacy Store")
        put("phone", "9847000999")
      }))
      put("orders", JSONArray().put(JSONObject().apply {
        put("id", "old_ord_1")
        put("orderCode", "OLD-ORD-01")
        put("shopId", "old_shop_1")
        put("shopName", "Legacy Store")
        put("totalAmount", 500.0)
        put("itemCount", 2)
      }))
      put("stocks", JSONArray())
      put("products", JSONArray())
      put("payments", JSONArray())
      put("supplierBills", JSONArray())
      put("suppliers", JSONArray())
    }
    val checksum = DmcBackupEngine.computeDataChecksumSha256(dataObj)
    val legacyJson = JSONObject().apply {
      put("schemaVersion", 1)
      put("checksumSha256", checksum)
      put("data", dataObj)
    }.toString(2)

    val (coord, dmc) = buildCoordinatorAndDmc(online = true)
    configStore.upsertHub(altHub)
    configStore.setActiveHub(altHubId)

    val parsed = dmc.backupEngine.parseAndVerifyBackupJson(legacyJson).getOrThrow()
    assertTrue(parsed.integrity.isValid)
    assertEquals(DmcVerificationStatus.VERIFIED, parsed.integrity.status)
    assertTrue(parsed.snapshot.hubs.isEmpty())

    val result = dmc.executeConfirmedRestore(
      backupSnapshot = parsed.snapshot,
      selectedEntities = setOf(DmcEntityType.SHOPS, DmcEntityType.ORDERS),
      confirmedByAdmin = true,
      adminIdentity = "rahul.mathumal211@gmail.com",
    )
    assertTrue(result.success)
    val after = coord.captureAllHubsSnapshot()
    assertEquals(HubCatalog.DEFAULT_HUB_ID, after.shops.first { it.id == "old_shop_1" }.hubId)
    assertEquals(HubCatalog.DEFAULT_HUB_ID, after.orders.first { it.id == "old_ord_1" }.hubId)
  }

  @Test
  fun tamperedBackupFile_isRefused() = runBlocking {
    val (coord, dmc) = buildCoordinatorAndDmc(online = false)
    val manifest = dmc.createBackup(
      backupType = DmcBackupType.FULL,
      selectedEntities = setOf(DmcEntityType.SHOPS),
      format = "JSON",
      adminIdentity = "admin",
      alsoSaveOnLaptopIfReachable = false,
    ).getOrThrow()
    val file = File(manifest.localFilePath)
    val tampered = JSONObject(file.readText(Charsets.UTF_8)).apply {
      getJSONObject("data").put(
        "shops",
        JSONArray().put(JSONObject().apply {
          put("id", "injected_shop")
          put("name", "Tampered")
        }),
      )
    }.toString(2)
    file.writeText(tampered, Charsets.UTF_8)

    val parsed = dmc.backupEngine.parseAndVerifyBackupJson(tampered).getOrThrow()
    assertFalse(parsed.integrity.isValid)
    assertEquals(DmcVerificationStatus.FAILED, parsed.integrity.status)

    val previewRes = dmc.buildRecoveryPreviewFromFile(manifest, DmcEntityType.entries.toSet(), "admin")
    assertTrue("Tampered file must be refused by recovery preview", previewRes.isFailure)

    val compareRes = dmc.compareWithExternalJson(tampered, "tampered.json", "admin")
    assertTrue("Tampered file must be refused by compare", compareRes.isFailure)
  }

  @Test
  fun pullFromLaptopServer_returnsAllNineTypesWithAllFields_andCopiesMissingStockToCloud() = runBlocking {
    val (coord, _) = buildCoordinatorAndDmc(online = true)
    configStore.setActiveHub(HubCatalog.DEFAULT_HUB_ID)
    val url = "http://127.0.0.1:${mockServer.address.port}"
    configStore.updateServerConfig(
      globalSyncEnabled = true,
      laptopServerEnabled = true,
      laptopServerUrl = url,
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )

    serverResponses["/api/hubs"] = 200 to JSONArray().put(JSONObject().apply {
      put("id", "hub_palakkad"); put("name", "Palakkad Hub"); put("code", "PKD")
      put("city", "Palakkad"); put("state", "Kerala"); put("address", "Bypass Road")
      put("latitude", 10.7867); put("longitude", 76.6548); put("isDefault", 0); put("updatedAtMillis", 100L)
    }).toString()
    serverResponses["/api/shops"] = 200 to JSONArray().put(JSONObject().apply {
      put("id", "shp_l1"); put("hubId", "hub_palakkad"); put("shopCode", "PKD-S1"); put("name", "PKD Mart")
    }).toString()
    serverResponses["/api/orders"] = 200 to JSONArray().put(JSONObject().apply {
      put("id", "ord_l1"); put("hubId", "hub_palakkad"); put("orderCode", "PKD-O1"); put("shopId", "shp_l1"); put("shopName", "PKD Mart")
      put("totalAmount", 1200.0); put("itemCount", 5)
    }).toString()
    serverResponses["/api/routes"] = 200 to JSONArray().put(JSONObject().apply {
      put("id", "rte_l1"); put("hubId", "hub_palakkad"); put("name", "Palakkad East"); put("isActive", 1)
    }).toString()
    serverResponses["/api/stocks"] = 200 to JSONArray().put(JSONObject().apply {
      put("id", "stk_l1"); put("userId", activeUserId); put("hubId", "hub_palakkad")
      put("productCode", "PKD-STK-1"); put("productName", "Jackfruit Chips"); put("packSize", "200g")
      put("category", "Chips"); put("quantity", 45); put("minThreshold", 15); put("unitPrice", 80.0)
    }).toString()
    serverResponses["/api/products"] = 200 to JSONArray().put(JSONObject().apply {
      put("id", "prd_l1"); put("hubId", "hub_palakkad"); put("productCode", "PKD-P1"); put("name", "Mixture")
      put("hasVariants", 1); put("wholesalePrice", 110.0)
    }).toString()
    serverResponses["/api/payments"] = 200 to JSONArray().put(JSONObject().apply {
      put("id", "pay_l1"); put("hubId", "hub_palakkad"); put("receiptCode", "PKD-R1"); put("partyName", "PKD Mart")
      put("contactName", "Anil Contact"); put("phone", "9847555666"); put("recordedBy", "Ops Lead"); put("amount", 750.0)
    }).toString()
    serverResponses["/api/supplier_bills"] = 200 to JSONArray().put(JSONObject().apply {
      put("id", "bill_l1"); put("hubId", "hub_palakkad"); put("billNumber", "PKD-B1"); put("supplierName", "Kovai Oil")
      put("totalBilled", 5000.0); put("paidAmount", 1000.0)
    }).toString()
    serverResponses["/api/suppliers"] = 200 to JSONArray().put(JSONObject().apply {
      put("id", "sup_l1"); put("hubId", "hub_palakkad"); put("supplierCode", "PKD-SUP1"); put("name", "Kovai Oil")
      put("latitude", 10.99); put("longitude", 76.96); put("kycVerified", 0)
    }).toString()

    val res = coord.pullFromLaptopServer()
    assertTrue("No types should fail: ${res.failedTypes}", res.failedTypes.isEmpty())
    assertEquals(1, res.hubsPulled)
    assertEquals(1, res.shopsPulled)
    assertEquals(1, res.ordersPulled)
    assertEquals(1, res.routesPulled)
    assertEquals(1, res.stocksPulled)
    assertEquals(1, res.productsPulled)
    assertEquals(1, res.paymentsPulled)
    assertEquals(1, res.supplierBillsPulled)
    assertEquals(1, res.suppliersPulled)
    assertEquals(HubCatalog.DEFAULT_HUB_ID, configStore.getCurrentActiveHubId())
    assertTrue(configStore.getCurrentHubs().any { it.id == "hub_palakkad" })

    val snap = coord.captureAllHubsSnapshot()
    val pay = snap.payments.first { it.id == "pay_l1" }
    assertEquals("Anil Contact", pay.contactName)
    assertEquals("9847555666", pay.phone)
    assertEquals("Ops Lead", pay.recordedBy)

    val sup = snap.suppliers.first { it.id == "sup_l1" }
    assertEquals(10.99, sup.latitude, 0.001)
    assertEquals(76.96, sup.longitude, 0.001)
    assertFalse(sup.kycVerified)

    val prd = snap.products.first { it.id == "prd_l1" }
    assertTrue(prd.hasVariants)

    val stk = snap.stocks.first { it.id == "stk_l1" }
    assertEquals("Jackfruit Chips", stk.productName)
    assertEquals("hub_palakkad", stk.hubId)
    assertNotNull("Pulled stock missing from cloud must be copied to cloud", fakeCloud.stocks["stk_l1"])

    configStore.deleteHub("hub_palakkad")
    Unit
  }

  @Test
  fun pullFromLaptopServer_reportsFailedTypeInsteadOfSuccess() = runBlocking {
    val (coord, _) = buildCoordinatorAndDmc(online = false)
    val url = "http://127.0.0.1:${mockServer.address.port}"
    configStore.updateServerConfig(
      globalSyncEnabled = false,
      laptopServerEnabled = true,
      laptopServerUrl = url,
      laptopApiToken = "",
      autoDeleteSyncedFromPhone = false,
    )
    serverResponses["/api/shops"] = 200 to JSONArray().put(JSONObject().apply {
      put("id", "shp_ok"); put("name", "Healthy Shop")
    }).toString()
    serverResponses["/api/payments"] = 500 to """{"error":"db locked"}"""
    serverResponses["/api/stocks"] = 500 to """{"error":"boom"}"""

    val res = coord.pullFromLaptopServer()
    assertEquals(1, res.shopsPulled)
    assertEquals(2, res.failedTypes.size)
    assertTrue(res.failedTypes.any { it.contains("payments", ignoreCase = true) })
    assertTrue(res.failedTypes.any { it.contains("stocks", ignoreCase = true) })
    assertTrue("Message must report failed types: ${res.message}", res.message.contains("failed", ignoreCase = true))
    assertTrue(res.message.contains("payments", ignoreCase = true))
    assertTrue(res.message.contains("stocks", ignoreCase = true))
  }
}
