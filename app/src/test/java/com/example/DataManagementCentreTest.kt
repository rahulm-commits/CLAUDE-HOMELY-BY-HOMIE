package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.datamanagement.DmcAuditStatus
import com.example.data.datamanagement.DmcBackupEngine
import com.example.data.datamanagement.DmcBackupType
import com.example.data.datamanagement.DmcDatabase
import com.example.data.datamanagement.DmcDiffCategory
import com.example.data.datamanagement.DmcEntityType
import com.example.data.datamanagement.DmcFolderCategory
import com.example.data.datamanagement.DmcRecordSortOption
import com.example.data.datamanagement.DmcRepository
import com.example.data.datamanagement.DmcSecurityManager
import com.example.data.datamanagement.DmcVerificationStatus
import com.example.data.local.HomelyDatabase
import com.example.data.local.ServerConfigStore
import com.example.data.model.OrderStatus
import com.example.data.model.Shop
import com.example.data.remote.LaptopServerClient
import com.example.data.repository.LocalTestRepository
import com.example.data.repository.SyncCoordinatorRepository
import com.example.ui.datamanagement.DmcViewModel
import com.google.firebase.Timestamp
import java.io.File
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class DataManagementCentreTest {

  private lateinit var context: Context
  private lateinit var homelyDb: HomelyDatabase
  private lateinit var dmcDb: DmcDatabase
  private lateinit var configStore: ServerConfigStore
  private lateinit var securityManager: DmcSecurityManager
  private lateinit var localRepo: LocalTestRepository
  private lateinit var coordinator: SyncCoordinatorRepository
  private lateinit var dmcRepository: DmcRepository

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
    localRepo = LocalTestRepository()
    coordinator = SyncCoordinatorRepository(
      appContext = context,
      primary = localRepo,
      dao = homelyDb.homelyDao(),
      configStore = configStore,
      laptopClient = LaptopServerClient(),
      currentUserId = LocalTestRepository.LOCAL_UID,
      isLocalTestMode = true,
      isOnlineProvider = { false },
    )
    dmcRepository = DmcRepository(
      context = context,
      dataSource = coordinator,
      homelyDao = homelyDb.homelyDao(),
      serverConfigStore = configStore,
      dmcDao = dmcDb.dmcDao(),
      securityManager = securityManager,
      currentUserId = LocalTestRepository.LOCAL_UID,
      isLocalTestMode = true,
      isOnlineProvider = { false },
      orderRestoreHandler = { ord -> coordinator.restoreOrderFromBackup(ord) },
    )
  }

  @After
  fun tearDown() {
    File(context.filesDir, DmcFolderCategory.ROOT).deleteRecursively()
    homelyDb.close()
    dmcDb.close()
  }

  @Test
  fun securityGate_pinHashing_emailAuth_andWrongPinRejected() = runBlocking {
    val authAllowed = securityManager.isEmailAuthorized("rahul.mathumal123@gmail.com", isLocalTestMode = false)
    val authDenied = securityManager.isEmailAuthorized("ordinary.driver@gmail.com", isLocalTestMode = false)
    val testModeAllowed = securityManager.isEmailAuthorized("", isLocalTestMode = true)
    assertTrue(authAllowed)
    assertFalse(authDenied)
    assertTrue(testModeAllowed)

    val shortPinRes = securityManager.configureAdminPin("12")
    assertTrue(shortPinRes.isFailure)

    val setupRes = securityManager.configureAdminPin("4829")
    assertTrue(setupRes.isSuccess)
    assertTrue(securityManager.hasPinConfigured())
    assertTrue(securityManager.verifyAdminPin("4829"))
    assertFalse(securityManager.verifyAdminPin("0000"))
  }

  @Test
  fun dashboardMetrics_and_readOnlyViewer_searchFilterSortPaginate() = runBlocking {
    val snapshot = dmcRepository.captureLiveSnapshot()
    val metrics = dmcRepository.buildDashboardMetrics(snapshot, emptyList(), emptyList(), null)

    assertEquals(snapshot.shops.size, metrics.totalCustomers)
    assertEquals(snapshot.orders.size, metrics.totalOrders)
    assertEquals(
      snapshot.orders.count { it.status == OrderStatus.PENDING || it.status == OrderStatus.CONFIRMED },
      metrics.totalBookings,
    )
    assertEquals(snapshot.routes.mapNotNull { it.driverName.takeIf { d -> d.isNotBlank() } }.distinct().size, metrics.totalDrivers)
    assertEquals(snapshot.routes.mapNotNull { it.vehicle.takeIf { v -> v.isNotBlank() } }.distinct().size, metrics.totalVehicles)
    assertEquals(snapshot.totalRecords(), metrics.totalRecords)

    val allRecords = dmcRepository.toUnifiedReadOnlyRecords(snapshot)
    assertTrue(allRecords.isNotEmpty())

    val vm = DmcViewModel(
      dmcRepository = dmcRepository,
      serverConfigStore = configStore,
      currentUserEmail = "rahul.mathumal123@gmail.com",
      currentDisplayName = "Rahul Admin",
      isLocalTestMode = true,
    )
    val shopMatches = vm.filterAndSortRecords(
      records = allRecords,
      selectedEntity = DmcEntityType.SHOPS,
      searchQuery = "Malabar",
      categoryFilter = "ALL",
      dateFrom = "",
      dateTo = "",
      sortOption = DmcRecordSortOption.TITLE_ASC,
    )
    assertTrue(shopMatches.isNotEmpty())
    assertTrue(shopMatches.all { it.entityType == DmcEntityType.SHOPS })
    assertTrue(shopMatches.first().rawJsonPretty.isNotBlank())
  }

  @Test
  fun backupCreation_folderStructure_integrityAndTamperDetection_andCsvExport() = runBlocking {
    val fullRes = dmcRepository.createBackup(
      backupType = DmcBackupType.FULL,
      selectedEntities = DmcEntityType.entries.toSet(),
      format = "JSON",
      adminIdentity = "rahul.mathumal123@gmail.com",
      notes = "Phase 4 full backup test",
      alsoSaveOnLaptopIfReachable = false,
    )
    assertTrue(fullRes.isSuccess)
    val manifest = fullRes.getOrThrow()
    val backupFile = File(manifest.localFilePath)
    assertTrue(backupFile.exists())
    assertTrue(manifest.localFilePath.contains("${DmcFolderCategory.ROOT}/${DmcFolderCategory.FULL_BACKUPS}"))

    val verifyOk = dmcRepository.verifyBackup(manifest, "rahul.mathumal123@gmail.com")
    assertTrue(verifyOk.isValid)
    assertEquals(DmcVerificationStatus.VERIFIED, verifyOk.status)

    // Verify all 4 structured folders exist and report was written
    val root = File(context.filesDir, DmcFolderCategory.ROOT)
    assertTrue(File(root, DmcFolderCategory.FULL_BACKUPS).exists())
    assertTrue(File(root, DmcFolderCategory.SELECTIVE_EXPORTS).exists())
    assertTrue(File(root, DmcFolderCategory.RECOVERY_POINTS).exists())
    val reportsDir = File(root, DmcFolderCategory.BACKUP_REPORTS)
    assertTrue(reportsDir.exists())
    assertTrue(reportsDir.listFiles().orEmpty().isNotEmpty())

    // Corrupt a character in the JSON payload and assert checksum failure
    val originalText = backupFile.readText(Charsets.UTF_8)
    val tampered = originalText.replace("Malabar", "Tampered")
    backupFile.writeText(tampered, Charsets.UTF_8)
    val verifyTampered = dmcRepository.verifyBackup(manifest, "rahul.mathumal123@gmail.com")
    assertFalse(verifyTampered.isValid)
    assertEquals(DmcVerificationStatus.FAILED, verifyTampered.status)

    // Selective CSV export
    val csvRes = dmcRepository.createBackup(
      backupType = DmcBackupType.SELECTIVE,
      selectedEntities = setOf(DmcEntityType.SHOPS, DmcEntityType.ORDERS),
      format = "CSV",
      adminIdentity = "rahul.mathumal123@gmail.com",
      alsoSaveOnLaptopIfReachable = false,
    )
    assertTrue(csvRes.isSuccess)
    val csvManifest = csvRes.getOrThrow()
    assertTrue(csvManifest.localFilePath.contains(DmcFolderCategory.SELECTIVE_EXPORTS))
    assertTrue(File(csvManifest.localFilePath).readText().startsWith("entityType,id,code,nameOrTitle"))
  }

  @Test
  fun manualSync_identifiesAllDiffCategories_andProtectsNewerServerRecord() = runBlocking {
    val tOlder = 1_700_000_000_000L
    val tNewer = 1_750_000_000_000L

    val liveBase = dmcRepository.captureLiveSnapshot()
    val shop1 = liveBase.shops.first()
    val shop2 = liveBase.shops[1]

    // Mutate server shop1 to be NEWER than local snapshot
    val newerServerShop1 = shop1.copy(
      name = "${shop1.name} (Server Latest)",
      updatedAt = Timestamp(Date(tNewer)),
    )
    localRepo.saveShop(newerServerShop1)

    // Local snapshot has:
    // - shop1 older ("Older Local")
    // - shop2 modified newer local ("Local Latest")
    // - brand-new missing-on-server shop ("extra_local_shop_99")
    // - drops remaining shops so server has MISSING_LOCALLY
    val staleLocalShop1 = shop1.copy(
      name = "${shop1.name} (Older Local)",
      updatedAt = Timestamp(Date(tOlder)),
    )
    val newerLocalShop2 = shop2.copy(
      name = "${shop2.name} (Local Latest)",
      updatedAt = Timestamp(Date(tNewer + 10_000L)),
    )
    val extraLocalShop = Shop(
      id = "extra_local_shop_99",
      userId = LocalTestRepository.LOCAL_UID,
      shopCode = "SHP-999",
      name = "Restored New Wayanad Mart",
      ownerName = "Kiran",
      phone = "9895011122",
      address = "Kalpetta",
      updatedAt = Timestamp(Date(tNewer)),
    )
    val backupSnap = liveBase.copy(
      shops = listOf(staleLocalShop1, newerLocalShop2, extraLocalShop),
      updatedAtMillisByKey = liveBase.updatedAtMillisByKey.toMutableMap().apply {
        put("shops:${shop1.id}", tOlder)
        put("shops:${shop2.id}", tNewer + 10_000L)
        put("shops:${extraLocalShop.id}", tNewer)
      },
    )

    val backupEngine = DmcBackupEngine(context)
    val rawBackupJson = backupEngine.createAndStoreBackup(
      snapshot = backupSnap,
      backupType = DmcBackupType.SELECTIVE,
      selectedEntities = setOf(DmcEntityType.SHOPS),
      format = "JSON",
      adminIdentity = "rahul.mathumal123@gmail.com",
    ).rawContent

    val compareRes = dmcRepository.compareWithExternalJson(
      rawJson = rawBackupJson,
      sourceLabel = "Test Local Backup",
      adminIdentity = "rahul.mathumal123@gmail.com",
    )
    assertTrue(compareRes.isSuccess)
    val (parsed, comp) = compareRes.getOrThrow()

    assertTrue(comp.differences.any { it.recordId == extraLocalShop.id && it.category == DmcDiffCategory.MISSING_ON_SERVER })
    assertTrue(comp.differences.any { it.category == DmcDiffCategory.MISSING_LOCALLY })
    assertTrue(comp.differences.any { it.recordId == shop1.id && it.category == DmcDiffCategory.MODIFIED_NEWER_SERVER })
    assertTrue(comp.differences.any { it.recordId == shop2.id && it.category == DmcDiffCategory.MODIFIED_NEWER_LOCAL })
    assertTrue(comp.reportFilePath.isNotBlank())
    assertTrue(File(comp.reportFilePath).exists())

    // Confirm unconfirmed restore is blocked
    val blocked = dmcRepository.executeConfirmedRestore(
      backupSnapshot = parsed.snapshot,
      selectedEntities = setOf(DmcEntityType.SHOPS),
      confirmedByAdmin = false,
      adminIdentity = "rahul.mathumal123@gmail.com",
    )
    assertFalse(blocked.success)

    // Confirmed restore without overwrite-conflicts flag:
    // - MUST restore extraLocalShop + newerLocalShop2
    // - MUST NOT overwrite newerServerShop1!
    // - MUST create a PRE_RESTORE checkpoint
    val applied = dmcRepository.executeConfirmedRestore(
      backupSnapshot = parsed.snapshot,
      selectedEntities = setOf(DmcEntityType.SHOPS),
      allowOverwriteConflictsOrNewerServer = false,
      confirmedByAdmin = true,
      adminIdentity = "rahul.mathumal123@gmail.com",
    )
    assertTrue(applied.success)
    assertTrue(applied.preRestoreBackupFileName.contains("pre_restore"))
    assertTrue(applied.skippedNewerServerCount >= 1)

    val liveAfter = dmcRepository.captureLiveSnapshot()
    val postShop1 = liveAfter.shops.firstOrNull { it.id == shop1.id }
    val postShop2 = liveAfter.shops.firstOrNull { it.id == shop2.id }
    val postExtra = liveAfter.shops.firstOrNull { it.id == extraLocalShop.id }

    assertNotNull(postShop1)
    assertEquals("${shop1.name} (Server Latest)", postShop1!!.name) // Protected!
    assertEquals("${shop2.name} (Local Latest)", postShop2?.name) // Updated safely!
    assertEquals("Restored New Wayanad Mart", postExtra?.name) // Inserted missing!

    // Check hash-chained audit logs exist for comparison, blocked attempt, backup, and restore
    val audits = dmcDb.dmcDao().observeAuditLogs().first()
    assertTrue(audits.any { it.operationType == "SYNC_COMPARE" && it.status == DmcAuditStatus.SUCCESS })
    assertTrue(audits.any { it.operationType == "RESTORE" && it.status == DmcAuditStatus.BLOCKED })
    assertTrue(audits.any { it.operationType == "RESTORE" && it.status == DmcAuditStatus.SUCCESS })
    assertTrue(audits.all { it.entryHash.length == 64 && it.previousEntryHash.isNotBlank() })
  }
}
