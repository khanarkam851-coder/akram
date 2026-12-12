package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.snagProDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "snagpro_settings")

data class AppSettings(
  val autoBackupEnabled: Boolean = true,
  val autoUploadPdfEnabled: Boolean = false,
  val wifiOnlySync: Boolean = false,
  val defaultTechnician: String = SnagProDefaults.DEFAULT_TECHNICIAN,
  val lastBackupTimestamp: Long = 0L,
  val lastBackupStatus: String = "Not backed up yet",
  val customWebClientId: String = "",
)

class AppPreferencesStore(private val context: Context) {

  private object Keys {
    val AUTO_BACKUP = booleanPreferencesKey("auto_backup_enabled")
    val AUTO_UPLOAD_PDF = booleanPreferencesKey("auto_upload_pdf_enabled")
    val WIFI_ONLY = booleanPreferencesKey("wifi_only_sync")
    val DEFAULT_TECH = stringPreferencesKey("default_technician")
    val LAST_BACKUP_TS = longPreferencesKey("last_backup_timestamp")
    val LAST_BACKUP_STATUS = stringPreferencesKey("last_backup_status")
    val CUSTOM_WEB_CLIENT_ID = stringPreferencesKey("custom_web_client_id")
  }

  val settingsFlow: Flow<AppSettings> =
    context.snagProDataStore.data.map { prefs ->
      AppSettings(
        autoBackupEnabled = prefs[Keys.AUTO_BACKUP] ?: true,
        autoUploadPdfEnabled = prefs[Keys.AUTO_UPLOAD_PDF] ?: false,
        wifiOnlySync = prefs[Keys.WIFI_ONLY] ?: false,
        defaultTechnician =
          prefs[Keys.DEFAULT_TECH]?.takeIf { it.isNotBlank() } ?: SnagProDefaults.DEFAULT_TECHNICIAN,
        lastBackupTimestamp = prefs[Keys.LAST_BACKUP_TS] ?: 0L,
        lastBackupStatus = prefs[Keys.LAST_BACKUP_STATUS] ?: "Not backed up yet",
        customWebClientId = prefs[Keys.CUSTOM_WEB_CLIENT_ID] ?: "",
      )
    }

  suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

  suspend fun setAutoBackupEnabled(enabled: Boolean) {
    context.snagProDataStore.edit { it[Keys.AUTO_BACKUP] = enabled }
  }

  suspend fun setAutoUploadPdfEnabled(enabled: Boolean) {
    context.snagProDataStore.edit { it[Keys.AUTO_UPLOAD_PDF] = enabled }
  }

  suspend fun setWifiOnlySync(wifiOnly: Boolean) {
    context.snagProDataStore.edit { it[Keys.WIFI_ONLY] = wifiOnly }
  }

  suspend fun setDefaultTechnician(name: String) {
    context.snagProDataStore.edit {
      it[Keys.DEFAULT_TECH] = name.trim().ifBlank { SnagProDefaults.DEFAULT_TECHNICIAN }
    }
  }

  suspend fun recordBackupResult(timestamp: Long, statusMessage: String) {
    context.snagProDataStore.edit {
      if (timestamp > 0L) it[Keys.LAST_BACKUP_TS] = timestamp
      it[Keys.LAST_BACKUP_STATUS] = statusMessage
    }
  }

  suspend fun setCustomWebClientId(clientId: String) {
    context.snagProDataStore.edit { it[Keys.CUSTOM_WEB_CLIENT_ID] = clientId.trim() }
  }
}
