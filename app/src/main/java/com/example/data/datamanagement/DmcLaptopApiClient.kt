package com.example.data.datamanagement

import com.example.data.local.ServerConfigStore
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class DmcLaptopOverviewResponse(
  val reachable: Boolean,
  val backupsRootDir: String = "",
  val totalRecords: Int = 0,
  val totalCustomers: Int = 0,
  val totalOrders: Int = 0,
  val totalBookings: Int = 0,
  val totalDrivers: Int = 0,
  val totalVehicles: Int = 0,
  val availableRecoveryPoints: Int = 0,
  val latestBackupName: String = "",
  val scheduleEnabled: Boolean = false,
  val message: String = "",
)

class DmcLaptopApiClient(
  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(5, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .writeTimeout(10, TimeUnit.SECONDS)
    .build(),
) {

  private fun Request.Builder.withToken(token: String): Request.Builder {
    val clean = token.trim()
    if (clean.isNotEmpty()) {
      header("X-Homely-Token", clean)
    }
    return this
  }

  suspend fun fetchOverview(baseUrl: String, token: String): Result<DmcLaptopOverviewResponse> =
    withContext(Dispatchers.IO) {
      val cleanUrl = ServerConfigStore.normalizeServerUrl(baseUrl)
      if (cleanUrl.isBlank()) {
        return@withContext Result.success(
          DmcLaptopOverviewResponse(reachable = false, message = "Laptop Server URL not set")
        )
      }
      runCatching {
        val req = Request.Builder()
          .url("$cleanUrl/api/dmc/overview")
          .withToken(token)
          .get()
          .build()
        httpClient.newCall(req).execute().use { res ->
          val body = res.body?.string().orEmpty()
          if (!res.isSuccessful) throw IOException("HTTP ${res.code}: $body")
          val obj = JSONObject(body)
          val latest = obj.optJSONObject("latestBackup")
          val sched = obj.optJSONObject("schedule")
          DmcLaptopOverviewResponse(
            reachable = true,
            backupsRootDir = obj.optString("backupsRootDir", ""),
            totalRecords = obj.optInt("totalRecords", 0),
            totalCustomers = obj.optInt("totalCustomers", 0),
            totalOrders = obj.optInt("totalOrders", 0),
            totalBookings = obj.optInt("totalBookings", 0),
            totalDrivers = obj.optInt("totalDrivers", 0),
            totalVehicles = obj.optInt("totalVehicles", 0),
            availableRecoveryPoints = obj.optInt("availableRecoveryPoints", 0),
            latestBackupName = latest?.optString("fileName", "").orEmpty(),
            scheduleEnabled = sched?.optInt("enabled", 0) == 1,
            message = "Laptop DMC Connected",
          )
        }
      }
    }

  suspend fun triggerLaptopBackup(
    baseUrl: String,
    token: String,
    backupType: String,
    format: String,
    entities: List<String>,
    adminIdentity: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    val cleanUrl = ServerConfigStore.normalizeServerUrl(baseUrl)
    if (cleanUrl.isBlank()) return@withContext Result.failure(IllegalStateException("Laptop URL blank"))
    runCatching {
      val payload = JSONObject().apply {
        put("backupType", backupType)
        put("format", format)
        put("entities", org.json.JSONArray(entities))
        put("createdBy", adminIdentity)
      }.toString()
      val req = Request.Builder()
        .url("$cleanUrl/api/dmc/backups")
        .withToken(token)
        .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()
      httpClient.newCall(req).execute().use { res ->
        val body = res.body?.string().orEmpty()
        if (!res.isSuccessful) throw IOException("HTTP ${res.code}: $body")
        val obj = JSONObject(body)
        obj.optJSONObject("backup")?.optString("relativePath", "Saved on laptop")
          ?: "Saved backup on laptop"
      }
    }
  }

  suspend fun fetchLaptopServerExportJson(baseUrl: String, token: String): Result<String> =
    withContext(Dispatchers.IO) {
      val cleanUrl = ServerConfigStore.normalizeServerUrl(baseUrl)
      if (cleanUrl.isBlank()) return@withContext Result.failure(IllegalStateException("Laptop URL blank"))
      runCatching {
        val req = Request.Builder()
          .url("$cleanUrl/api/export.json")
          .withToken(token)
          .get()
          .build()
        httpClient.newCall(req).execute().use { res ->
          val body = res.body?.string().orEmpty()
          if (!res.isSuccessful) throw IOException("HTTP ${res.code}: $body")
          body
        }
      }
    }

  suspend fun postAuditEvent(
    baseUrl: String,
    token: String,
    adminIdentity: String,
    operationType: String,
    targetEntity: String,
    summary: String,
    status: String,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    val cleanUrl = ServerConfigStore.normalizeServerUrl(baseUrl)
    if (cleanUrl.isBlank()) return@withContext Result.failure(IllegalStateException("Laptop URL blank"))
    runCatching {
      val payload = JSONObject().apply {
        put("adminIdentity", adminIdentity)
        put("operationType", operationType)
        put("targetEntity", targetEntity)
        put("summary", summary)
        put("status", status)
      }.toString()
      val req = Request.Builder()
        .url("$cleanUrl/api/dmc/audit")
        .withToken(token)
        .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()
      httpClient.newCall(req).execute().use { res ->
        if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
      }
    }
  }
}
