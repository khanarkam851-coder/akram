package com.example.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SnagProApplication
import com.example.cloud.AuthSession
import com.example.cloud.DriveAuthOutcome
import com.example.cloud.DriveBackupItem
import com.example.data.local.AppSettings
import com.example.data.local.PendingSyncTaskEntity
import com.example.data.local.ReportWithDetails
import com.example.data.local.RestoreSummary
import com.example.data.local.SyncStatus
import com.example.pdf.GeneratedPdfResult
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface PdfPreviewUiState {
  data object Idle : PdfPreviewUiState
  data object Loading : PdfPreviewUiState
  data class Ready(
    val pdfResult: GeneratedPdfResult,
    val pageBitmaps: List<Bitmap>,
    val isUploadingToDrive: Boolean = false,
    val driveMessage: String? = null,
    val driveWebLink: String? = null,
  ) : PdfPreviewUiState
  data class Error(val message: String) : PdfPreviewUiState
}

data class DriveBackupsUiState(
  val backups: List<DriveBackupItem> = emptyList(),
  val isLoadingBackups: Boolean = false,
  val isBackingUpNow: Boolean = false,
  val isRestoring: Boolean = false,
  val restoreSummary: RestoreSummary? = null,
  val folderReady: Boolean = false,
  val statusMessage: String? = null,
  val pendingConsentIntent: android.app.PendingIntent? = null,
  val showMissingClientIdDialog: Boolean = false,
)

class SnagProViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as SnagProApplication
  private val repository = app.repository
  private val preferencesStore = app.preferencesStore
  private val authManager = app.authManager
  private val driveClient = app.driveClient
  private val pdfGenerator = app.pdfGenerator
  private val backupManager = app.backupManager
  private val syncCoordinator = app.syncCoordinator

  val reports: StateFlow<List<ReportWithDetails>> =
    repository.allReports.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val settings: StateFlow<AppSettings> =
    preferencesStore.settingsFlow.stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5000),
      AppSettings(),
    )

  val authSession: StateFlow<AuthSession> =
    authManager.sessionFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AuthSession())

  val syncTasks: StateFlow<List<PendingSyncTaskEntity>> =
    repository.syncTasks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val isOnline: StateFlow<Boolean> =
    syncCoordinator.isOnlineFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

  private val _isSaving = MutableStateFlow(false)
  val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

  private val _toastMessage = MutableStateFlow<String?>(null)
  val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

  private val _pdfPreviewState = MutableStateFlow<PdfPreviewUiState>(PdfPreviewUiState.Idle)
  val pdfPreviewState: StateFlow<PdfPreviewUiState> = _pdfPreviewState.asStateFlow()

  private val _driveUiState = MutableStateFlow(DriveBackupsUiState())
  val driveUiState: StateFlow<DriveBackupsUiState> = _driveUiState.asStateFlow()

  private var autoBackupDebounceJob: Job? = null

  fun observeReport(reportId: String) = repository.observeReport(reportId)

  fun showToast(msg: String) {
    _toastMessage.value = msg
  }

  fun clearToast() {
    _toastMessage.value = null
  }

  suspend fun createNewReport(): String {
    val newId = repository.createNewReport()
    showToast("New inspection started")
    return newId
  }

  fun updateReportFields(
    reportId: String,
    siteName: String,
    unitType: String,
    unitNo: String,
    inspectionDate: String,
    inspectorName: String,
    partsRequiredText: String,
  ) {
    _isSaving.value = true
    viewModelScope.launch {
      repository.updateReportDetails(
        reportId = reportId,
        siteName = siteName,
        unitType = unitType,
        unitNo = unitNo,
        inspectionDate = inspectionDate,
        inspectorName = inspectorName,
        partsRequiredText = partsRequiredText,
      )
      _isSaving.value = false
      scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun addObservation(reportId: String) {
    viewModelScope.launch {
      repository.addObservation(reportId)
      scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun updateObservationDescription(reportId: String, observationId: String, description: String) {
    _isSaving.value = true
    viewModelScope.launch {
      repository.updateObservationDescription(reportId, observationId, description)
      _isSaving.value = false
      scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun moveObservation(reportId: String, observationId: String, delta: Int) {
    viewModelScope.launch {
      repository.moveObservation(reportId, observationId, delta)
      scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun deleteObservation(reportId: String, observationId: String) {
    viewModelScope.launch {
      repository.deleteObservation(reportId, observationId)
      showToast("Observation removed")
      scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun attachNameplateFromUri(reportId: String, uri: Uri) {
    viewModelScope.launch {
      val ok = repository.attachNameplateFromUri(reportId, uri)
      showToast(if (ok) "Nameplate attached" else "Could not process nameplate image")
      if (ok) scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun attachNameplateFromFile(reportId: String, file: File) {
    viewModelScope.launch {
      val ok = repository.attachNameplateFromFile(reportId, file)
      showToast(if (ok) "Nameplate captured" else "Could not process captured photo")
      if (ok) scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun removeNameplate(reportId: String) {
    viewModelScope.launch {
      repository.removeNameplate(reportId)
      showToast("Nameplate removed")
      scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun attachParameterHistoryUris(reportId: String, uris: List<Uri>) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      val added = repository.attachParameterHistoryUris(reportId, uris)
      showToast(if (added > 0) "Saved $added parameter photo(s)" else "Could not process photo")
      if (added > 0) scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun attachParameterHistoryFile(reportId: String, file: File) {
    viewModelScope.launch {
      val ok = repository.attachParameterHistoryFile(reportId, file)
      showToast(if (ok) "Parameter photo captured" else "Could not process photo")
      if (ok) scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun attachObservationUris(reportId: String, observationId: String, uris: List<Uri>) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      val added = repository.attachObservationUris(reportId, observationId, uris)
      showToast(if (added > 0) "Saved $added observation photo(s)" else "Could not process photo")
      if (added > 0) scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun attachObservationFile(reportId: String, observationId: String, file: File) {
    viewModelScope.launch {
      val ok = repository.attachObservationFile(reportId, observationId, file)
      showToast(if (ok) "Observation photo captured" else "Could not process photo")
      if (ok) scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun removeImage(reportId: String, imageId: String) {
    viewModelScope.launch {
      repository.removeImage(reportId, imageId)
      showToast("Photo deleted")
      scheduleAutoBackupIfEnabled(reportId)
    }
  }

  fun deleteReport(reportId: String) {
    viewModelScope.launch {
      repository.deleteReport(reportId)
      showToast("Report deleted")
    }
  }

  // =========================================================================
  // PDF GENERATION & PREVIEW & DRIVE UPLOAD
  // =========================================================================

  fun generatePdfForPreview(reportId: String) {
    _pdfPreviewState.value = PdfPreviewUiState.Loading
    viewModelScope.launch {
      runCatching {
          val details =
            repository.getReportOnce(reportId) ?: error("Inspection report not found.")
          val result = pdfGenerator.generatePdf(details)
          val bitmaps = pdfGenerator.renderPdfPagesToBitmaps(result.file, scale = 1.8f)
          PdfPreviewUiState.Ready(pdfResult = result, pageBitmaps = bitmaps)
        }
        .onSuccess { readyState ->
          _pdfPreviewState.value = readyState
          if (settings.value.autoUploadPdfEnabled && authSession.value.isSignedIn) {
            uploadCurrentPdfToDrive(reportId)
          }
        }
        .onFailure { err ->
          _pdfPreviewState.value =
            PdfPreviewUiState.Error(err.localizedMessage ?: "Failed to generate PDF")
        }
    }
  }

  fun uploadCurrentPdfToDrive(reportId: String) {
    viewModelScope.launch {
      val details = repository.getReportOnce(reportId) ?: return@launch
      val currentReady = _pdfPreviewState.value as? PdfPreviewUiState.Ready
      if (currentReady != null) {
        _pdfPreviewState.value =
          currentReady.copy(isUploadingToDrive = true, driveMessage = "Uploading to Google Drive...")
      }

      if (!authSession.value.isSignedIn) {
        val msg = "Connect your Google account in Google Drive tab to upload."
        if (currentReady != null) {
          _pdfPreviewState.value = currentReady.copy(isUploadingToDrive = false, driveMessage = msg)
        }
        showToast(msg)
        return@launch
      }

      if (!isOnline.value) {
        syncCoordinator.enqueuePdfUpload(reportId)
        val msg = "Offline — PDF upload queued for automatic sync when online."
        if (currentReady != null) {
          _pdfPreviewState.value = currentReady.copy(isUploadingToDrive = false, driveMessage = msg)
        }
        showToast(msg)
        return@launch
      }

      val pdfResult =
        currentReady?.pdfResult
          ?: runCatching { pdfGenerator.generatePdf(details) }.getOrNull()
          ?: return@launch

      val token = authManager.getValidAccessToken(forceRefresh = false)
      if (token.isNullOrBlank()) {
        syncCoordinator.enqueuePdfUpload(reportId)
        val msg = "Authorization refresh needed — queued in Drive Sync."
        if (currentReady != null) {
          _pdfPreviewState.value = currentReady.copy(isUploadingToDrive = false, driveMessage = msg)
        }
        showToast(msg)
        return@launch
      }

      runCatching {
          val folders = driveClient.ensureFolderStructure(token)
          val uploaded =
            driveClient.uploadOrUpdatePdf(
              accessToken = token,
              pdfFolderId = folders.pdfReportsId,
              pdfResult = pdfResult,
              existingFileId = details.report.drivePdfFileId,
              existingContentHash = details.report.drivePdfContentHash,
              reportId = reportId,
            )
          repository.markReportDrivePdfSynced(
            reportId = reportId,
            fileId = uploaded.id,
            hash = pdfResult.sha256,
            webLink = uploaded.webViewLink,
          )
          uploaded
        }
        .onSuccess { uploaded ->
          val msg = "Uploaded to SnagPro/PDF Reports/${uploaded.name}"
          val latest = _pdfPreviewState.value as? PdfPreviewUiState.Ready
          if (latest != null) {
            _pdfPreviewState.value =
              latest.copy(
                isUploadingToDrive = false,
                driveMessage = msg,
                driveWebLink = uploaded.webViewLink,
              )
          }
          showToast("Uploaded PDF to Google Drive")
        }
        .onFailure { err ->
          syncCoordinator.enqueuePdfUpload(reportId)
          val msg = "Upload failed (${err.localizedMessage}). Queued for retry."
          val latest = _pdfPreviewState.value as? PdfPreviewUiState.Ready
          if (latest != null) {
            _pdfPreviewState.value = latest.copy(isUploadingToDrive = false, driveMessage = msg)
          }
          showToast(msg)
        }
    }
  }

  // =========================================================================
  // GOOGLE SIGN-IN, DRIVE BACKUP & RESTORE
  // =========================================================================

  fun signInWithGoogle(activity: Activity) {
    viewModelScope.launch {
      _driveUiState.value =
        _driveUiState.value.copy(
          statusMessage = "Signing in with Google...",
          showMissingClientIdDialog = false,
        )
      when (val outcome = authManager.signInWithGoogle(activity)) {
        is DriveAuthOutcome.Authorized -> {
          _driveUiState.value =
            _driveUiState.value.copy(
              statusMessage = "Connected as ${outcome.session.email}",
              pendingConsentIntent = null,
            )
          refreshDriveBackups()
        }
        is DriveAuthOutcome.NeedsConsent -> {
          _driveUiState.value =
            _driveUiState.value.copy(
              pendingConsentIntent = outcome.pendingIntent,
              statusMessage = "Approve Google Drive permission to finish setup.",
            )
        }
        is DriveAuthOutcome.MissingWebClientId -> {
          _driveUiState.value =
            _driveUiState.value.copy(
              showMissingClientIdDialog = true,
              statusMessage = "Google Web Client ID required before Sign-In.",
            )
        }
        is DriveAuthOutcome.Error -> {
          _driveUiState.value = _driveUiState.value.copy(statusMessage = outcome.message)
          showToast(outcome.message)
        }
      }
    }
  }

  fun onConsentResult(data: Intent?) {
    viewModelScope.launch {
      _driveUiState.value = _driveUiState.value.copy(pendingConsentIntent = null)
      when (val outcome = authManager.handleAuthorizationIntentResult(data)) {
        is DriveAuthOutcome.Authorized -> {
          _driveUiState.value =
            _driveUiState.value.copy(statusMessage = "Google Drive authorized for ${outcome.session.email}")
          refreshDriveBackups()
        }
        is DriveAuthOutcome.Error -> {
          _driveUiState.value = _driveUiState.value.copy(statusMessage = outcome.message)
          showToast(outcome.message)
        }
        else -> Unit
      }
    }
  }

  fun disconnectGoogleAccount() {
    viewModelScope.launch {
      authManager.signOut()
      _driveUiState.value = DriveBackupsUiState(statusMessage = "Google account disconnected.")
      showToast("Disconnected Google account")
    }
  }

  fun refreshDriveBackups() {
    viewModelScope.launch {
      if (!authSession.value.isSignedIn) return@launch
      if (!isOnline.value) {
        _driveUiState.value =
          _driveUiState.value.copy(statusMessage = "Offline — connect to internet to list Drive backups.")
        return@launch
      }
      _driveUiState.value = _driveUiState.value.copy(isLoadingBackups = true)
      val token = authManager.getValidAccessToken()
      if (token.isNullOrBlank()) {
        _driveUiState.value =
          _driveUiState.value.copy(
            isLoadingBackups = false,
            statusMessage = "Re-authorize Google Drive access to list backups.",
          )
        return@launch
      }

      runCatching {
          val folders = driveClient.ensureFolderStructure(token)
          val list = driveClient.listBackups(token, folders.appBackupsId)
          folders to list
        }
        .onSuccess { (_, list) ->
          _driveUiState.value =
            _driveUiState.value.copy(
              isLoadingBackups = false,
              backups = list,
              folderReady = true,
              statusMessage = "Connected to SnagPro Drive folder (${list.size} backup(s)).",
            )
        }
        .onFailure { err ->
          _driveUiState.value =
            _driveUiState.value.copy(
              isLoadingBackups = false,
              statusMessage = err.localizedMessage ?: "Failed to list backups",
            )
        }
    }
  }

  fun backupNow() {
    viewModelScope.launch {
      if (!authSession.value.isSignedIn) {
        showToast("Sign in to Google Drive first")
        return@launch
      }
      if (!isOnline.value) {
        syncCoordinator.enqueueFullBackup()
        showToast("Offline — full backup queued for automatic sync")
        return@launch
      }
      val token = authManager.getValidAccessToken()
      if (token.isNullOrBlank()) {
        syncCoordinator.enqueueFullBackup()
        showToast("Authorization needed — backup queued")
        return@launch
      }

      _driveUiState.value =
        _driveUiState.value.copy(isBackingUpNow = true, statusMessage = "Backing up reports & images...")
      runCatching {
          val folders = driveClient.ensureFolderStructure(token)
          val allReports = repository.getAllReportsOnce()
          for (rep in allReports) {
            for (img in rep.images) {
              if (File(img.localFilePath).exists() && img.driveFileId.isNullOrBlank()) {
                val driveId =
                  driveClient.uploadOrReuseImage(token, folders.inspectionImagesId, img)
                repository.markImageDriveSynced(img.id, driveId)
              }
            }
          }
          val refreshed = repository.getAllReportsOnce()
          val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
          val fileName = "SnagPro_Backup_$ts.zip"
          val tempZip = File(app.cacheDir, "exports/$fileName")
          val manifest =
            backupManager.createBackupZip(
              reports = refreshed,
              accountEmail = authSession.value.email,
              outputZipFile = tempZip,
            )
          driveClient.uploadBackupZip(
            accessToken = token,
            backupsFolderId = folders.appBackupsId,
            zipFile = tempZip,
            fileName = fileName,
            reportsCount = manifest.reportsCount,
            imagesCount = manifest.imagesCount,
          )
          tempZip.delete()
          preferencesStore.recordBackupResult(
            System.currentTimeMillis(),
            "Backed up ${manifest.reportsCount} report(s) & ${manifest.imagesCount} photo(s)",
          )
          refreshed.forEach { repository.markReportSyncStatus(it.report.id, SyncStatus.SYNCED) }
          manifest
        }
        .onSuccess { manifest ->
          _driveUiState.value =
            _driveUiState.value.copy(
              isBackingUpNow = false,
              folderReady = true,
              statusMessage =
                "Backup complete: ${manifest.reportsCount} report(s), ${manifest.imagesCount} image(s).",
            )
          showToast("Google Drive backup complete")
          refreshDriveBackups()
        }
        .onFailure { err ->
          syncCoordinator.enqueueFullBackup()
          val msg = "Backup failed (${err.localizedMessage}). Queued for automatic retry."
          _driveUiState.value =
            _driveUiState.value.copy(isBackingUpNow = false, statusMessage = msg)
          showToast(msg)
        }
    }
  }

  fun restoreFromDriveBackup(backupItem: DriveBackupItem) {
    viewModelScope.launch {
      val token = authManager.getValidAccessToken()
      if (token.isNullOrBlank()) {
        showToast("Sign in to Google Drive to restore")
        return@launch
      }
      _driveUiState.value =
        _driveUiState.value.copy(
          isRestoring = true,
          restoreSummary = null,
          statusMessage = "Downloading & validating ${backupItem.name}...",
        )

      val tempZip = File(app.cacheDir, "exports/restore_${backupItem.id}.zip")
      runCatching {
          driveClient.downloadFile(token, backupItem.id, tempZip)
          val validated = backupManager.parseAndValidateBackupZip(tempZip)
          repository.restoreReportsSafely(
            backupReports = validated.reports,
            imageBytesById = validated.imageBytesById,
            overwriteIfNewer = true,
          )
        }
        .also { tempZip.delete() }
        .onSuccess { summary ->
          _driveUiState.value =
            _driveUiState.value.copy(
              isRestoring = false,
              restoreSummary = summary,
              statusMessage =
                "Restored ${summary.restoredReports} report(s) & ${summary.restoredImages} image(s). Skipped ${summary.skippedDuplicates} up-to-date duplicate(s).",
            )
          showToast("Restore completed safely")
        }
        .onFailure { err ->
          val msg = "Restore aborted: ${err.localizedMessage ?: "Invalid backup archive"}"
          _driveUiState.value =
            _driveUiState.value.copy(isRestoring = false, statusMessage = msg)
          showToast(msg)
        }
    }
  }

  fun retryPendingSyncs() {
    viewModelScope.launch {
      syncCoordinator.retryAllPending()
      showToast("Retrying pending Drive uploads...")
    }
  }

  // =========================================================================
  // SETTINGS
  // =========================================================================

  fun setAutoBackupEnabled(enabled: Boolean) {
    viewModelScope.launch { preferencesStore.setAutoBackupEnabled(enabled) }
  }

  fun setAutoUploadPdfEnabled(enabled: Boolean) {
    viewModelScope.launch { preferencesStore.setAutoUploadPdfEnabled(enabled) }
  }

  fun setWifiOnlySync(wifiOnly: Boolean) {
    viewModelScope.launch { preferencesStore.setWifiOnlySync(wifiOnly) }
  }

  fun setDefaultTechnician(name: String) {
    viewModelScope.launch { preferencesStore.setDefaultTechnician(name) }
  }

  fun setCustomWebClientId(clientId: String) {
    viewModelScope.launch {
      preferencesStore.setCustomWebClientId(clientId)
      _driveUiState.value = _driveUiState.value.copy(showMissingClientIdDialog = false)
      showToast("Saved OAuth Web Client ID")
    }
  }

  fun dismissMissingClientIdDialog() {
    _driveUiState.value = _driveUiState.value.copy(showMissingClientIdDialog = false)
  }

  private fun scheduleAutoBackupIfEnabled(reportId: String) {
    autoBackupDebounceJob?.cancel()
    autoBackupDebounceJob =
      viewModelScope.launch {
        delay(2500L)
        val currentSettings = preferencesStore.getCurrentSettings()
        val session = authManager.sessionFlow.first()
        if (currentSettings.autoBackupEnabled && session.isSignedIn) {
          syncCoordinator.enqueueFullBackup(reportId)
        }
      }
  }
}
