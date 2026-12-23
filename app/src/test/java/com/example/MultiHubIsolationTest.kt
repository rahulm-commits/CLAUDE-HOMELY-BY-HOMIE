package com.example

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedStockEntity
import com.example.data.local.HomelyDatabase
import com.example.data.local.ServerConfigStore
import com.example.data.model.CatalogProduct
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
import com.example.data.repository.LocalTestRepository
import com.example.data.repository.SyncCoordinatorRepository
import com.example.ui.screens.buildTransportRoutePlanState
import com.example.ui.screens.orderShopsByShortestPath
import com.example.ui.viewmodel.HomelyViewModel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiHubIsolationTest {

  private lateinit var context: Context
  private lateinit var roomDb: HomelyDatabase
  private lateinit var configStore: ServerConfigStore
  private lateinit var localRepo: LocalTestRepository
  private lateinit var coordinator: SyncCoordinatorRepository

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    File(context.filesDir, "datastore/server_settings.preferences_pb").delete()

    roomDb = Room.inMemoryDatabaseBuilder(context, HomelyDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    configStore = ServerConfigStore(context)
    localRepo = LocalTestRepository()
    coordinator = SyncCoordinatorRepository(
      appContext = context,
      primary = localRepo,
      dao = roomDb.homelyDao(),
      configStore = configStore,
      laptopClient = LaptopServerClient(),
      currentUserId = LocalTestRepository.LOCAL_UID,
      isLocalTestMode = true,
      cloudAdapter = null,
      isOnlineProvider = { false },
    )
    runBlocking {
      configStore.updateServerConfig(
        globalSyncEnabled = false,
        laptopServerEnabled = false,
        laptopServerUrl = "",
        laptopApiToken = "",
        autoDeleteSyncedFromPhone = false,
      )
      configStore.setActiveHub(HubCatalog.DEFAULT_HUB_ID)
    }
  }

  @After
  fun tearDown() {
    roomDb.close()
  }

  @Test
  fun serverConfigStore_hubCrud_selection_andDefaultProtection() = runBlocking {
    val initialHubs = configStore.getCurrentHubs()
    assertEquals(1, initialHubs.size)
    assertEquals(HubCatalog.DEFAULT_HUB_ID, initialHubs.first().id)
    assertEquals(HubCatalog.DEFAULT_HUB_ID, configStore.getCurrentActiveHubId())

    val blr = HubProfile(
      id = "hub_bengaluru_test",
      name = "Bengaluru Hub",
      code = "HUB-BLR",
      city = "Bengaluru",
      state = "Karnataka",
      address = "Yeshwanthpur, Bengaluru",
      latitude = 12.9716,
      longitude = 77.5946,
    )
    configStore.upsertHub(blr)
    assertEquals(2, configStore.getCurrentHubs().size)

    configStore.upsertHub(blr.copy(name = "Bengaluru North Hub"))
    assertEquals("Bengaluru North Hub", configStore.getCurrentHubs().first { it.id == blr.id }.name)

    configStore.setActiveHub(blr.id)
    assertEquals(blr.id, configStore.getCurrentActiveHubId())
    assertEquals("Bengaluru", configStore.getCurrentActiveHub().city)

    assertFalse(configStore.deleteHub(HubCatalog.DEFAULT_HUB_ID))

    assertTrue(configStore.deleteHub(blr.id))
    assertEquals(1, configStore.getCurrentHubs().size)
    assertEquals(HubCatalog.DEFAULT_HUB_ID, configStore.getCurrentActiveHubId())
  }

  @Test
  fun syncCoordinator_isolatesAllEntitiesAndStockDeltasAcrossHubs() = runBlocking {
    val kochiId = HubCatalog.DEFAULT_HUB_ID
    val blrHub = HubProfile(
      id = "hub_bengaluru_iso",
      name = "Bengaluru Hub",
      code = "HUB-BLR",
      city = "Bengaluru",
      state = "Karnataka",
      latitude = 12.9716,
      longitude = 77.5946,
    )
    coordinator.saveHub(blrHub)

    // Seed Kochi stock item with the same productCode as Bengaluru to verify hub-isolated deductions
    roomDb.homelyDao().upsertCachedStocks(
      listOf(
        CachedStockEntity.fromDomainStock(
          StockItem(
            id = "stk_koc_bc100",
            userId = LocalTestRepository.LOCAL_UID,
            hubId = kochiId,
            productCode = "BC100",
            productName = "Banana Chips",
            packSize = "100g",
            quantity = 100,
          ),
          fallbackUserId = LocalTestRepository.LOCAL_UID,
        ),
        CachedStockEntity.fromDomainStock(
          StockItem(
            id = "stk_blr_bc100",
            userId = LocalTestRepository.LOCAL_UID,
            hubId = blrHub.id,
            productCode = "BC100",
            productName = "Banana Chips",
            packSize = "100g",
            quantity = 100,
          ),
          fallbackUserId = LocalTestRepository.LOCAL_UID,
        ),
      )
    )

    val kochiInitialShops = coordinator.observeShops(LocalTestRepository.LOCAL_UID).first()
    val kochiInitialRoutes = coordinator.observeRoutes().first()
    assertTrue(kochiInitialShops.isNotEmpty())
    assertTrue(kochiInitialRoutes.isNotEmpty())

    // Switch to Bengaluru Hub -> must be isolated and free of Kochi starter records
    coordinator.selectHub(blrHub.id)
    assertTrue(coordinator.observeRoutes().first().isEmpty())
    assertTrue(coordinator.observeShops(LocalTestRepository.LOCAL_UID).first().isEmpty())
    assertTrue(coordinator.observeOrders(LocalTestRepository.LOCAL_UID).first().isEmpty())
    assertTrue(coordinator.observeProducts(LocalTestRepository.LOCAL_UID).first().isEmpty())
    assertTrue(coordinator.observeSuppliers(LocalTestRepository.LOCAL_UID).first().isEmpty())
    assertTrue(coordinator.observeSupplierBills(LocalTestRepository.LOCAL_UID).first().isEmpty())
    assertTrue(coordinator.observePayments(LocalTestRepository.LOCAL_UID).first().isEmpty())

    // Create Bengaluru-specific entities across all collections
    val blrRoute = DeliveryRoute(
      id = "${blrHub.id}_R01",
      name = "BLR Route 1: Yeshwanthpur - Whitefield",
      hubId = blrHub.id,
    )
    coordinator.saveRoute(blrRoute)

    val blrShopId = coordinator.saveShop(
      Shop(
        shopCode = "BLR-101",
        name = "Indiranagar Bakes",
        ownerName = "Karthik",
        phone = "9880011223",
        address = "100ft Road, Indiranagar, Bengaluru",
        routeId = blrRoute.id,
        latitude = 12.9784,
        longitude = 77.6408,
        status = ShopStatus.ACTIVE,
      )
    ).getOrThrow()

    coordinator.saveProduct(
      Product(
        productCode = "BC100",
        sku = "BC100",
        name = "Banana Chips",
        packSize = "100g",
        wholesalePrice = 45.0,
        mrp = 55.0,
        stockQuantity = 100,
        status = ProductStatus.ACTIVE,
      )
    )

    coordinator.saveSupplier(
      Supplier(
        supplierCode = "SUP-BLR-01",
        name = "Kolar Spice Mills",
        phone = "9900112233",
        status = SupplierStatus.ACTIVE,
      )
    )

    val blrBillId = coordinator.saveSupplierBill(
      SupplierBill(
        supplierCode = "SUP-BLR-01",
        supplierName = "Kolar Spice Mills",
        billNumber = "BILL-BLR-01",
        totalBilled = 5000.0,
        paidAmount = 0.0,
        status = SupplierBillStatus.PENDING,
      )
    ).getOrThrow()

    coordinator.recordPayment(
      PaymentTransaction(
        direction = PaymentDirection.PAY_SUPPLIER,
        partyId = blrBillId,
        partyCode = "SUP-BLR-01",
        partyName = "Kolar Spice Mills",
        invoiceRef = "BILL-BLR-01",
        amount = 5000.0,
        paymentMethod = PaymentMethod.UPI,
      )
    )

    val blrShop = coordinator.observeShops(LocalTestRepository.LOCAL_UID).first().first { it.id == blrShopId }
    coordinator.placeOrder(
      shop = blrShop,
      items = listOf(CatalogProduct("BC100", "Banana Chips", "100g", "Banana Chips", 45.0) to 10),
      note = "BLR morning trip",
    )

    // Assert Bengaluru view sees everything and stock deducted ONLY on Bengaluru
    assertEquals(1, coordinator.observeRoutes().first().size)
    assertEquals(1, coordinator.observeShops(LocalTestRepository.LOCAL_UID).first().size)
    assertEquals(1, coordinator.observeOrders(LocalTestRepository.LOCAL_UID).first().size)
    assertEquals(1, coordinator.observeProducts(LocalTestRepository.LOCAL_UID).first().size)
    assertEquals(1, coordinator.observeSuppliers(LocalTestRepository.LOCAL_UID).first().size)
    assertEquals(1, coordinator.observePayments(LocalTestRepository.LOCAL_UID).first().size)
    val blrBillAfter = coordinator.observeSupplierBills(LocalTestRepository.LOCAL_UID).first().single()
    assertEquals(SupplierBillStatus.SETTLED, blrBillAfter.status)
    assertEquals(90, coordinator.observeStocks(LocalTestRepository.LOCAL_UID).first().single().quantity)
    assertEquals(90, coordinator.observeProducts(LocalTestRepository.LOCAL_UID).first().single().stockQuantity)

    // Switch back to Kochi Central Hub -> Bengaluru data must NOT appear and Kochi stock stays 100
    coordinator.selectHub(kochiId)
    assertFalse(coordinator.observeRoutes().first().any { it.id == blrRoute.id })
    assertFalse(coordinator.observeShops(LocalTestRepository.LOCAL_UID).first().any { it.id == blrShopId })
    assertFalse(coordinator.observeOrders(LocalTestRepository.LOCAL_UID).first().any { it.shopId == blrShopId })
    assertFalse(coordinator.observeProducts(LocalTestRepository.LOCAL_UID).first().any { it.hubId == blrHub.id })
    assertFalse(coordinator.observeSuppliers(LocalTestRepository.LOCAL_UID).first().any { it.hubId == blrHub.id })
    assertFalse(coordinator.observeSupplierBills(LocalTestRepository.LOCAL_UID).first().any { it.id == blrBillId })
    assertFalse(coordinator.observePayments(LocalTestRepository.LOCAL_UID).first().any { it.hubId == blrHub.id })
    assertEquals(100, coordinator.observeStocks(LocalTestRepository.LOCAL_UID).first().first { it.id == "stk_koc_bc100" }.quantity)

    // Verify ViewModel hub flows & selection (subscribe so SharingStarted.WhileSubscribed activates)
    val vm = HomelyViewModel(coordinator, LocalTestRepository.LOCAL_UID)
    val collectorScope = CoroutineScope(Dispatchers.Default)
    val activeJob = collectorScope.launch { vm.activeHub.collect {} }
    val hubsJob = collectorScope.launch { vm.hubsState.collect {} }
    try {
      vm.selectHub(blrHub.id)
      val deadline = System.currentTimeMillis() + 5_000L
      while (System.currentTimeMillis() < deadline && vm.activeHub.value.id != blrHub.id) {
        Thread.sleep(25)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
      }
      assertEquals(blrHub.id, vm.activeHub.value.id)
      assertTrue(vm.hubsState.value.any { it.id == blrHub.id })
    } finally {
      activeJob.cancel()
      hubsJob.cancel()
    }
  }

  @Test
  fun transportStateBuilder_ordersStopsByShortestPathFromActiveHubCoordinates() {
    val noidaShop = Shop(
      id = "s_noida",
      shopCode = "NCR-01",
      name = "Noida Mart",
      routeId = "R1",
      latitude = 28.5355,
      longitude = 77.3910,
    )
    val puneShop = Shop(
      id = "s_pune",
      shopCode = "PNQ-01",
      name = "Pune Mart",
      routeId = "R1",
      latitude = 18.5204,
      longitude = 73.8567,
    )
    val mumbaiShop = Shop(
      id = "s_mumbai",
      shopCode = "BOM-01",
      name = "Mumbai Mart",
      routeId = "R1",
      latitude = 19.0760,
      longitude = 72.8777,
    )

    // When active hub is Delhi NCR (no device GPS), Noida must be ordered first
    val orderedFromDelhi = orderShopsByShortestPath(
      routeShops = listOf(puneShop, noidaShop, mumbaiShop),
      userLatitude = null,
      userLongitude = null,
      defaultHubLatitude = 28.6139,
      defaultHubLongitude = 77.2090,
    )
    assertEquals(listOf("s_noida", "s_mumbai", "s_pune"), orderedFromDelhi.map { it.id })

    // When active hub is Mumbai (no device GPS), Mumbai must be ordered first via buildTransportRoutePlanState
    val route = DeliveryRoute(id = "R1", name = "West Route", hubId = "hub_mumbai")
    val orders = listOf(
      OrderRecord(
        id = "o1",
        hubId = "hub_mumbai",
        shopId = noidaShop.id,
        routeId = "R1",
        status = OrderStatus.CONFIRMED,
        totalAmount = 500.0,
        itemCount = 5,
      ),
      OrderRecord(
        id = "o2",
        hubId = "hub_mumbai",
        shopId = mumbaiShop.id,
        routeId = "R1",
        status = OrderStatus.CONFIRMED,
        totalAmount = 700.0,
        itemCount = 7,
      ),
    )
    val planState = buildTransportRoutePlanState(
      route = route,
      allShops = listOf(noidaShop, mumbaiShop),
      allOrders = orders,
      defaultHubLatitude = 19.0760,
      defaultHubLongitude = 72.8777,
    )
    assertEquals("s_mumbai", planState.stops.first().shop.id)
    assertEquals("s_mumbai", planState.activeTargetStop?.shop?.id)
  }
}
