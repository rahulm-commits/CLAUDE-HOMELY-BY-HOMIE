package com.example.data.datamanagement

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class DmcSecurityManager(private val context: Context) {

  private val dataStore: DataStore<Preferences> by lazy {
    getOrCreateDataStore(context.applicationContext)
  }

  val scheduleConfigFlow: Flow<DmcScheduleConfig> = dataStore.data.map { prefs ->
    val emailsRaw = prefs[KEY_ADMIN_EMAILS]
    val emails = if (emailsRaw.isNullOrBlank()) {
      DmcScheduleConfig.DEFAULT_ADMIN_EMAILS
    } else {
      emailsRaw.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
    }
    DmcScheduleConfig(
      autoBackupEnabled = prefs[KEY_AUTO_BACKUP_ENABLED] ?: false,
      intervalHours = (prefs[KEY_AUTO_BACKUP_INTERVAL_HOURS] ?: 24).coerceAtLeast(1),
      lastAutoBackupAtMillis = prefs[KEY_LAST_AUTO_BACKUP_AT] ?: 0L,
      safTreeUri = prefs[KEY_SAF_TREE_URI] ?: "",
      safTreeLabel = prefs[KEY_SAF_TREE_LABEL] ?: "",
      authorizedAdminEmails = emails,
    )
  }

  val hasPinConfiguredFlow: Flow<Boolean> = dataStore.data.map { prefs ->
    !prefs[KEY_PIN_HASH].isNullOrBlank() && !prefs[KEY_PIN_SALT].isNullOrBlank()
  }

  suspend fun getScheduleConfig(): DmcScheduleConfig = scheduleConfigFlow.first()

  suspend fun hasPinConfigured(): Boolean = hasPinConfiguredFlow.first()

  suspend fun isEmailAuthorized(email: String, isLocalTestMode: Boolean): Boolean {
    if (isLocalTestMode) return true
    val clean = email.trim().lowercase()
    if (clean.isEmpty()) return false
    val allowed = getScheduleConfig().authorizedAdminEmails
    return allowed.isEmpty() || allowed.any { it.equals(clean, ignoreCase = true) }
  }

  suspend fun configureAdminPin(pin: String): Result<Unit> {
    val clean = pin.trim()
    if (clean.length < 4 || !clean.all { it.isDigit() || it.isLetterOrDigit() }) {
      return Result.failure(IllegalArgumentException("Admin PIN must be at least 4 alphanumeric characters."))
    }
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val hash = derivePbkdf2Hash(clean, salt)
    dataStore.edit { prefs ->
      prefs[KEY_PIN_SALT] = salt.toHex()
      prefs[KEY_PIN_HASH] = hash.toHex()
    }
    return Result.success(Unit)
  }

  suspend fun verifyAdminPin(pin: String): Boolean {
    val prefs = dataStore.data.first()
    val storedSaltHex = prefs[KEY_PIN_SALT] ?: return false
    val storedHashHex = prefs[KEY_PIN_HASH] ?: return false
    val salt = hexToBytes(storedSaltHex) ?: return false
    val expectedHash = hexToBytes(storedHashHex) ?: return false
    val actualHash = derivePbkdf2Hash(pin.trim(), salt)
    return MessageDigest.isEqual(actualHash, expectedHash)
  }

  suspend fun addAuthorizedAdminEmail(email: String): Result<Unit> {
    val clean = email.trim().lowercase()
    if (!clean.contains("@") || clean.length < 5) {
      return Result.failure(IllegalArgumentException("Enter a valid administrator email address."))
    }
    dataStore.edit { prefs ->
      val current = (prefs[KEY_ADMIN_EMAILS]
        ?.split(",")
        ?.map { it.trim().lowercase() }
        ?.filter { it.isNotEmpty() }
        ?: DmcScheduleConfig.DEFAULT_ADMIN_EMAILS).toMutableSet()
      current.add(clean)
      prefs[KEY_ADMIN_EMAILS] = current.joinToString(",")
    }
    return Result.success(Unit)
  }

  suspend fun updateAutoBackupSchedule(enabled: Boolean, intervalHours: Int) {
    dataStore.edit { prefs ->
      prefs[KEY_AUTO_BACKUP_ENABLED] = enabled
      prefs[KEY_AUTO_BACKUP_INTERVAL_HOURS] = intervalHours.coerceIn(1, 168)
    }
  }

  suspend fun markAutoBackupRun(timestampMillis: Long = System.currentTimeMillis()) {
    dataStore.edit { prefs ->
      prefs[KEY_LAST_AUTO_BACKUP_AT] = timestampMillis
    }
  }

  suspend fun setSafFolderBinding(treeUri: String, displayLabel: String) {
    dataStore.edit { prefs ->
      prefs[KEY_SAF_TREE_URI] = treeUri.trim()
      prefs[KEY_SAF_TREE_LABEL] = displayLabel.trim()
    }
  }

  suspend fun clearSafFolderBinding() {
    dataStore.edit { prefs ->
      prefs.remove(KEY_SAF_TREE_URI)
      prefs.remove(KEY_SAF_TREE_LABEL)
    }
  }

  companion object {
    private val KEY_PIN_SALT = stringPreferencesKey("dmc_admin_pin_salt")
    private val KEY_PIN_HASH = stringPreferencesKey("dmc_admin_pin_hash")
    private val KEY_ADMIN_EMAILS = stringPreferencesKey("dmc_admin_emails_csv")
    private val KEY_AUTO_BACKUP_ENABLED = booleanPreferencesKey("dmc_auto_backup_enabled")
    private val KEY_AUTO_BACKUP_INTERVAL_HOURS = intPreferencesKey("dmc_auto_backup_interval_hours")
    private val KEY_LAST_AUTO_BACKUP_AT = longPreferencesKey("dmc_last_auto_backup_at")
    private val KEY_SAF_TREE_URI = stringPreferencesKey("dmc_saf_tree_uri")
    private val KEY_SAF_TREE_LABEL = stringPreferencesKey("dmc_saf_tree_label")

    private const val PBKDF2_ITERATIONS = 12_000
    private const val KEY_LENGTH_BITS = 256

    private val dataStores = ConcurrentHashMap<String, DataStore<Preferences>>()

    private fun getOrCreateDataStore(appContext: Context): DataStore<Preferences> {
      val file = appContext.preferencesDataStoreFile("dmc_settings")
      return dataStores.getOrPut(file.canonicalPath) {
        PreferenceDataStoreFactory.create { file }
      }
    }

    private fun derivePbkdf2Hash(pin: String, salt: ByteArray): ByteArray {
      val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
      val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
      return factory.generateSecret(spec).encoded
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun hexToBytes(hex: String): ByteArray? {
      if (hex.length % 2 != 0) return null
      return runCatching {
        ByteArray(hex.length / 2) { i ->
          hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
      }.getOrNull()
    }
  }
}
