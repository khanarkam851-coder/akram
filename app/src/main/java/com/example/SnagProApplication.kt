package com.example

import android.app.Application
import com.example.cloud.BackupArchiveManager
import com.example.cloud.GoogleAuthManager
import com.example.cloud.GoogleDriveApiClient
import com.example.cloud.SecureTokenStore
import com.example.data.local.AppPreferencesStore
import com.example.data.local.ImageStorageManager
import com.example.data.local.InspectionRepository
import com.example.data.local.SnagProDatabase
import com.example.pdf.InspectionPdfGenerator
import com.example.sync.SyncCoordinator

class SnagProApplication : Application() {
  val database: SnagProDatabase by lazy { SnagProDatabase.getInstance(this) }
  val imageStorage: ImageStorageManager by lazy { ImageStorageManager(this) }
  val preferencesStore: AppPreferencesStore by lazy { AppPreferencesStore(this) }
  val tokenStore: SecureTokenStore by lazy { SecureTokenStore(this) }
  val authManager: GoogleAuthManager by lazy {
    GoogleAuthManager(this, tokenStore, preferencesStore)
  }
  val driveClient: GoogleDriveApiClient by lazy { GoogleDriveApiClient() }
  val pdfGenerator: InspectionPdfGenerator by lazy { InspectionPdfGenerator(this) }
  val backupManager: BackupArchiveManager by lazy { BackupArchiveManager() }
  val repository: InspectionRepository by lazy {
    InspectionRepository(
      database = database,
      dao = database.inspectionDao(),
      imageStorage = imageStorage,
      preferences = preferencesStore,
    )
  }
  val syncCoordinator: SyncCoordinator by lazy {
    SyncCoordinator(this, repository, preferencesStore)
  }
}
