package com.example.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.SnagProApplication
import com.example.cloud.BackupArchiveManager
import com.example.cloud.DriveApiException
import com.example.cloud.GoogleAuthManager
import com.example.cloud.GoogleDriveApiClient
import com.example.data.local.AppPreferencesStore
import com.example.data.local.InspectionRepository
import com.example.data.local.SyncStatus
import com.example.data.local.SyncTaskStatus
import com.example.data.local.SyncTaskType
import com.example.pdf.InspectionPdfGenerator
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.first

class CloudSyncWorker(
  appContext: Context,
  params: WorkerParameters,
  private val dependencyProvider: (() -> CloudSyncDependencies)? = null,
) : CoroutineWorker(appContext, params) {

  constructor(appContext: Context, params: WorkerParameters) : this(appContext, params, null)

  override suspend fun doWork(): Result {
    val deps =
      dependencyProvider?.invoke()
        ?: (applicationContext as SnagProApplication).let { app ->
          CloudSyncDependencies(
            repository = app.repository,
            authManager = app.authManager,
            driveClient = app.driveClient,
            pdfGenerator = app.pdfGenerator,
            backupManager = app.backupManager,
            preferencesStore = app.preferencesStore,
          )
        }

    val tasks = deps.repository.getActionableSyncTasks()
    if (tasks.isEmpty()) return Result.success()

    var token: String =
      deps.authManager.getValidAccessToken(forceRefresh = false)?.takeIf { it.isNotBlank() }
        ?: run {
          tasks.forEach { t ->
            deps.repository.updateSyncTask(
              t.copy(
                status = SyncTaskStatus.FAILED,
                attemptCount = t.attemptCount + 1,
                lastError = "Google Drive authorization required. Open Google Drive tab to sign in.",
                updatedAt = System.currentTimeMillis(),
              )
            )
          }
          return Result.failure()
        }

    var shouldRetry = false
    for (task in tasks) {
      deps.repository.updateSyncTask(
        task.copy(status = SyncTaskStatus.RUNNING, updatedAt = System.currentTimeMillis())
      )
      try {
        executeSingleTask(deps, token, task.reportId, task.taskType)
        deps.repository.updateSyncTask(
          task.copy(
            status = SyncTaskStatus.COMPLETED,
            attemptCount = task.attemptCount + 1,
            lastError = null,
            updatedAt = System.currentTimeMillis(),
          )
        )
      } catch (e: DriveApiException) {
        if (e.isAuthError) {
          val refreshed = deps.authManager.getValidAccessToken(forceRefresh = true)
          if (!refreshed.isNullOrBlank()) {
            token = refreshed
            try {
              executeSingleTask(deps, token, task.reportId, task.taskType)
              deps.repository.updateSyncTask(
                task.copy(
                  status = SyncTaskStatus.COMPLETED,
                  attemptCount = task.attemptCount + 1,
                  lastError = null,
                  updatedAt = System.currentTimeMillis(),
                )
              )
              continue
            } catch (retryErr: Exception) {
              deps.repository.updateSyncTask(
                task.copy(
                  status = SyncTaskStatus.FAILED,
                  attemptCount = task.attemptCount + 1,
                  lastError = retryErr.localizedMessage ?: "Retry failed",
                  updatedAt = System.currentTimeMillis(),
                )
              )
              deps.repository.markReportSyncStatus(task.reportId, SyncStatus.FAILED)
              continue
            }
          }
        }
        val transient = e.httpCode in 500..599 || e.httpCode == 429
        deps.repository.updateSyncTask(
          task.copy(
            status = SyncTaskStatus.FAILED,
            attemptCount = task.attemptCount + 1,
            lastError = e.message,
            updatedAt = System.currentTimeMillis(),
          )
        )
        deps.repository.markReportSyncStatus(task.reportId, SyncStatus.FAILED)
        if (transient) shouldRetry = true
      } catch (io: IOException) {
        deps.repository.updateSyncTask(
          task.copy(
            status = SyncTaskStatus.PENDING,
            attemptCount = task.attemptCount + 1,
            lastError = io.localizedMessage ?: "Network unavailable — queued for retry",
            updatedAt = System.currentTimeMillis(),
          )
        )
        shouldRetry = true
      } catch (e: Exception) {
        deps.repository.updateSyncTask(
          task.copy(
            status = SyncTaskStatus.FAILED,
            attemptCount = task.attemptCount + 1,
            lastError = e.localizedMessage ?: "Sync error",
            updatedAt = System.currentTimeMillis(),
          )
        )
        deps.repository.markReportSyncStatus(task.reportId, SyncStatus.FAILED)
      }
    }

    return if (shouldRetry) Result.retry() else Result.success()
  }

  private suspend fun executeSingleTask(
    deps: CloudSyncDependencies,
    token: String,
    reportId: String,
    taskType: String,
  ) {
    val folders = deps.driveClient.ensureFolderStructure(token)
    when (taskType) {
      SyncTaskType.UPLOAD_PDF -> {
        val report = deps.repository.getReportOnce(reportId) ?: return
        val pdf = deps.pdfGenerator.generatePdf(report)
        val uploaded =
          deps.driveClient.uploadOrUpdatePdf(
            accessToken = token,
            pdfFolderId = folders.pdfReportsId,
            pdfResult = pdf,
            existingFileId = report.report.drivePdfFileId,
            existingContentHash = report.report.drivePdfContentHash,
            reportId = report.report.id,
          )
        deps.repository.markReportDrivePdfSynced(
          reportId = report.report.id,
          fileId = uploaded.id,
          hash = pdf.sha256,
          webLink = uploaded.webViewLink,
        )
      }
      SyncTaskType.FULL_BACKUP -> {
        val allReports = deps.repository.getAllReportsOnce()
        for (rep in allReports) {
          for (img in rep.images) {
            if (File(img.localFilePath).exists() && img.driveFileId.isNullOrBlank()) {
              val driveId =
                deps.driveClient.uploadOrReuseImage(token, folders.inspectionImagesId, img)
              deps.repository.markImageDriveSynced(img.id, driveId)
            }
          }
        }
        val refreshedReports = deps.repository.getAllReportsOnce()
        val sessionEmail =
          runCatching { deps.authManager.sessionFlow.first().email }.getOrDefault("")
        val tsLabel = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val tempZip = File(applicationContext.cacheDir, "exports/SnagPro_Backup_$tsLabel.zip")
        val manifest =
          deps.backupManager.createBackupZip(
            reports = refreshedReports,
            accountEmail = sessionEmail.ifBlank { null },
            outputZipFile = tempZip,
          )
        deps.driveClient.uploadBackupZip(
          accessToken = token,
          backupsFolderId = folders.appBackupsId,
          zipFile = tempZip,
          fileName = "SnagPro_Backup_$tsLabel.zip",
          reportsCount = manifest.reportsCount,
          imagesCount = manifest.imagesCount,
        )
        tempZip.delete()
        val now = System.currentTimeMillis()
        deps.preferencesStore.recordBackupResult(
          timestamp = now,
          statusMessage = "Backed up ${manifest.reportsCount} report(s) & ${manifest.imagesCount} photo(s)",
        )
        refreshedReports.forEach { r ->
          deps.repository.markReportSyncStatus(r.report.id, SyncStatus.SYNCED)
        }
      }
    }
  }
}

data class CloudSyncDependencies(
  val repository: InspectionRepository,
  val authManager: GoogleAuthManager,
  val driveClient: GoogleDriveApiClient,
  val pdfGenerator: InspectionPdfGenerator,
  val backupManager: BackupArchiveManager,
  val preferencesStore: AppPreferencesStore,
)
