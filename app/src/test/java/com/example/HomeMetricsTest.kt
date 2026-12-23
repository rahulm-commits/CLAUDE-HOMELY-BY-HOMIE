package com.example

import com.example.data.model.OperationsMeta
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatus
import com.example.ui.screens.ReportPeriod
import com.example.ui.screens.computePeriodMetrics
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeMetricsTest {

  private fun order(
    id: String,
    date: String,
    amount: Double,
    status: String = OrderStatus.DELIVERED,
  ) = OrderRecord(
    id = id,
    orderCode = "ORD-$id",
    shopId = "shop_1",
    shopCode = "SHP-101",
    shopName = "Test Shop",
    routeId = "R01-KANNUR-BANGALORE",
    status = status,
    totalAmount = amount,
    itemCount = 1,
    itemsSummary = "BC100 x1",
    orderDate = date,
  )

  @Test
  fun emptyRecords_giveAllZerosInEveryPeriod() {
    for (period in ReportPeriod.entries) {
      val metrics = computePeriodMetrics(
        period = period,
        orders = emptyList(),
        todayStr = "2026-12-16",
        yesterdayStr = "2026-12-15",
      )
      assertEquals("sales for $period", 0.0, metrics.totalSales, 0.001)
      assertEquals("totalOrders for $period", 0, metrics.totalOrders)
      assertEquals("pendingOrders for $period", 0, metrics.pendingOrders)
      assertEquals("deliveredOrders for $period", 0, metrics.deliveredOrders)
      assertEquals("rejectedOrders for $period", 0, metrics.rejectedOrders)
      assertEquals("toCollectAmount for $period", 0.0, metrics.toCollectAmount, 0.001)
      assertEquals("toCollectShops for $period", 0, metrics.toCollectShops)
      assertEquals("toSuppliersAmount for $period", 0.0, metrics.toSuppliersAmount, 0.001)
      assertEquals("toSuppliersCount for $period", 0, metrics.toSuppliersCount)
    }
  }

  @Test
  fun orderFromLastMonth_isExcludedFromWeekAndMonth() {
    val orders = listOf(
      order("1", "2026-11-28", 5000.0, OrderStatus.DELIVERED),
      order("2", "2026-12-15", 1200.0, OrderStatus.CONFIRMED),
    )

    val week = computePeriodMetrics(
      period = ReportPeriod.WEEK,
      orders = orders,
      todayStr = "2026-12-16", // Wednesday
      yesterdayStr = "2026-12-15",
    )
    assertEquals(1, week.totalOrders)
    assertEquals(1200.0, week.totalSales, 0.001)

    val month = computePeriodMetrics(
      period = ReportPeriod.MONTH,
      orders = orders,
      todayStr = "2026-12-16",
      yesterdayStr = "2026-12-15",
    )
    assertEquals(1, month.totalOrders)
    assertEquals(1200.0, month.totalSales, 0.001)
  }

  @Test
  fun thisMonth_sumsOnlyThisMonthsOrders_andExcludesUndeliveredFromSales() {
    val orders = listOf(
      order("1", "2026-11-30", 9000.0, OrderStatus.DELIVERED), // previous month
      order("2", "2026-12-01", 1000.0, OrderStatus.DELIVERED), // 1st of month
      order("3", "2026-12-10", 2500.0, OrderStatus.PENDING),   // active dispatch counts in sales
      order("4", "2026-12-12", 4000.0, OrderStatus.REJECTED),  // undelivered excluded from sales
      order("5", "2026-12-20", 7000.0, OrderStatus.DELIVERED), // future date excluded
    )

    val month = computePeriodMetrics(
      period = ReportPeriod.MONTH,
      orders = orders,
      todayStr = "2026-12-16",
      yesterdayStr = "2026-12-15",
    )
    assertEquals(3, month.totalOrders)
    assertEquals(3500.0, month.totalSales, 0.001)
    assertEquals(1, month.deliveredOrders)
    assertEquals(1, month.pendingOrders)
    assertEquals(1, month.rejectedOrders)
  }

  @Test
  fun weekBoundaries_mondayAndSundayAreAccurate() {
    val orders = listOf(
      order("sun_prev", "2026-12-20", 800.0), // Sunday of previous week
      order("mon_cur", "2026-12-21", 1000.0), // Monday of current week
      order("wed_cur", "2026-12-23", 1500.0), // Wednesday of current week
      order("sun_cur", "2026-12-27", 2000.0), // Sunday of current week
      order("mon_next", "2026-12-28", 3000.0), // Next Monday
    )

    // Today is Monday 2026-12-21: only Monday counts
    val onMonday = computePeriodMetrics(
      period = ReportPeriod.WEEK,
      orders = orders,
      todayStr = "2026-12-21",
      yesterdayStr = "2026-12-20",
    )
    assertEquals(1, onMonday.totalOrders)
    assertEquals(1000.0, onMonday.totalSales, 0.001)

    // Today is Sunday 2026-12-27: Monday Dec 21 through Sunday Dec 27 count
    val onSunday = computePeriodMetrics(
      period = ReportPeriod.WEEK,
      orders = orders,
      todayStr = "2026-12-27",
      yesterdayStr = "2026-12-26",
    )
    assertEquals(3, onSunday.totalOrders)
    assertEquals(4500.0, onSunday.totalSales, 0.001)
  }

  @Test
  fun liveBalances_areIdenticalAcrossAllPeriods_andOperationsMetaDefaultsAreZero() {
    val meta = OperationsMeta()
    assertEquals(10, meta.shopRegTarget)
    assertEquals(0, meta.vehiclesToDispatch)
    assertEquals(0, meta.vehiclesOnRoad)
    assertEquals(0, meta.returnsCollected)
    assertEquals(0.0, meta.toCollectAmount, 0.001)
    assertEquals(0, meta.toCollectShops)
    assertEquals(0.0, meta.toSuppliersAmount, 0.001)
    assertEquals(0, meta.toSuppliersCount)

    for (period in ReportPeriod.entries) {
      val metrics = computePeriodMetrics(
        period = period,
        orders = emptyList(),
        todayStr = "2026-12-16",
        yesterdayStr = "2026-12-15",
        liveToCollect = 7500.0 to 2,
        liveToSuppliers = 3200.0 to 1,
      )
      assertEquals(7500.0, metrics.toCollectAmount, 0.001)
      assertEquals(2, metrics.toCollectShops)
      assertEquals(3200.0, metrics.toSuppliersAmount, 0.001)
      assertEquals(1, metrics.toSuppliersCount)
    }
  }
}
