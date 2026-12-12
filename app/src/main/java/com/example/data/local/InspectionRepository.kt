package com.example.data.local

import android.net.Uri
import androidx.room.withTransaction
import java.io.File
import kotlinx.coroutines.flow.Flow

data class RestoreSummary(
  val restoredReports: Int,
  val skippedDuplicates: Int,
  val restoredImages: Int,
  val integrityWarnings: Int,
)

class InspectionRepository(
  private val database: SnagProDatabase,
  private val dao: InspectionDao,
  private val imageStorage: ImageStorageManager,
  private val preferences: AppPreferencesStore,
) {
  val allReports: Flow<List<ReportWithDetails>> = dao.observeAllReportsWithDetails()
  val syncTasks: Flow<List<PendingSyncTaskEntity>> = dao.observeSyncTasks()

  fun observeReport(reportId: String): Flow<ReportWithDetails?> =
    dao.observeReportWithDetails(reportId)

  suspend fun getReportOnce(reportId: String): ReportWithDetails? =
    dao.getReportWithDetailsOnce(reportId)

  suspend fun getAllReportsOnce(): List<ReportWithDetails> = dao.getAllReportsWithDetailsOnce()

  suspend fun createNewReport(): String {
    val settings = preferences.getCurrentSettings()
    val reportId = newId("rep")
    val obsId = newId("obs")
    val now = System.currentTimeMillis()
    val report =
      InspectionReportEntity(
        id = reportId,
        siteName = "",
        unitType = "",
        unitNo = "",
        inspectionDate = todayIsoDate(),
        inspectorName = settings.defaultTechnician,
        partsRequiredText = "",
        syncStatus = SyncStatus.LOCAL_ONLY,
        createdAt = now,
        updatedAt = now,
      )
    val initialObs = ObservationEntity(id = obsId, reportId = reportId, sortOrder = 0, description = "")
    database.withTransaction {
      dao.upsertReport(report)
      dao.upsertObservation(initialObs)
    }
    return reportId
  }

  suspend fun updateReportDetails(
    reportId: String,
    siteName: String,
    unitType: String,
    unitNo: String,
    inspectionDate: String,
    inspectorName: String,
    partsRequiredText: String,
  ) {
    val existing = dao.getReportById(reportId) ?: return
    val updated =
      existing.copy(
        siteName = siteName,
        unitType = unitType,
        unitNo = unitNo,
        inspectionDate = inspectionDate.ifBlank { todayIsoDate() },
        inspectorName = inspectorName.ifBlank { SnagProDefaults.DEFAULT_TECHNICIAN },
        partsRequiredText = partsRequiredText,
        syncStatus = SyncStatus.PENDING_SYNC,
        updatedAt = System.currentTimeMillis(),
      )
    dao.upsertReport(updated)
  }

  suspend fun addObservation(reportId: String): String {
    val existingObs = dao.getObservationsForReport(reportId)
    val nextOrder = (existingObs.maxOfOrNull { it.sortOrder } ?: -1) + 1
    val obsId = newId("obs")
    database.withTransaction {
      dao.upsertObservation(
        ObservationEntity(id = obsId, reportId = reportId, sortOrder = nextOrder, description = "")
      )
      touchReportUpdated(reportId)
    }
    return obsId
  }

  suspend fun updateObservationDescription(reportId: String, observationId: String, description: String) {
    database.withTransaction {
      dao.updateObservationDescription(observationId, description)
      touchReportUpdated(reportId)
    }
  }

  suspend fun moveObservation(reportId: String, observationId: String, delta: Int) {
    val list = dao.getObservationsForReport(reportId).sortedBy { it.sortOrder }.toMutableList()
    val index = list.indexOfFirst { it.id == observationId }
    val target = index + delta
    if (index < 0 || target < 0 || target >= list.size) return
    val item = list.removeAt(index)
    list.add(target, item)
    val reindexed = list.mapIndexed { idx, obs -> obs.copy(sortOrder = idx) }
    database.withTransaction {
      dao.upsertObservations(reindexed)
      touchReportUpdated(reportId)
    }
  }

  suspend fun deleteObservation(reportId: String, observationId: String) {
    val details = dao.getReportWithDetailsOnce(reportId) ?: return
    val remaining = details.observations.filter { it.id != observationId }.sortedBy { it.sortOrder }
    val imagesToDelete =
      details.images.filter { it.ownerType == ImageOwnerType.OBSERVATION && it.ownerId == observationId }

    database.withTransaction {
      imagesToDelete.forEach { dao.deleteImageById(it.id) }
      dao.deleteObservationById(observationId)

      if (remaining.isEmpty()) {
        // Match original HTML behavior: deleting the last observation creates a blank one
        dao.upsertObservation(
          ObservationEntity(
            id = newId("obs"),
            reportId = reportId,
            sortOrder = 0,
            description = "",
          )
        )
      } else {
        dao.upsertObservations(remaining.mapIndexed { idx, obs -> obs.copy(sortOrder = idx) })
      }
      touchReportUpdated(reportId)
    }
    imagesToDelete.forEach { imageStorage.deleteImageFile(it.localFilePath) }
  }

  suspend fun attachNameplateFromUri(reportId: String, uri: Uri): Boolean {
    val imageId = newId("np")
    val meta = imageStorage.compressAndSaveUri(uri, reportId, imageId) ?: return false
    saveNameplateMetadata(reportId, imageId, meta)
    return true
  }

  suspend fun attachNameplateFromFile(reportId: String, file: File): Boolean {
    val imageId = newId("np")
    val meta = imageStorage.compressAndSaveFile(file, reportId, imageId) ?: return false
    saveNameplateMetadata(reportId, imageId, meta)
    return true
  }

  private suspend fun saveNameplateMetadata(
    reportId: String,
    imageId: String,
    meta: StoredImageMetadata,
  ) {
    val existing = dao.getImagesForReport(reportId).filter { it.ownerType == ImageOwnerType.NAMEPLATE }
    database.withTransaction {
      dao.deleteImagesByOwnerType(reportId, ImageOwnerType.NAMEPLATE)
      dao.upsertImage(
        InspectionImageEntity(
          id = imageId,
          reportId = reportId,
          ownerType = ImageOwnerType.NAMEPLATE,
          ownerId = reportId,
          sortOrder = 0,
          localFilePath = meta.filePath,
          sha256 = meta.sha256,
          width = meta.width,
          height = meta.height,
          sizeBytes = meta.sizeBytes,
        )
      )
      val rep = dao.getReportById(reportId)
      if (rep != null) {
        dao.upsertReport(
          rep.copy(
            nameplateImageId = imageId,
            syncStatus = SyncStatus.PENDING_SYNC,
            updatedAt = System.currentTimeMillis(),
          )
        )
      }
    }
    existing.forEach { imageStorage.deleteImageFile(it.localFilePath) }
  }

  suspend fun removeNameplate(reportId: String) {
    val existing = dao.getImagesForReport(reportId).filter { it.ownerType == ImageOwnerType.NAMEPLATE }
    database.withTransaction {
      dao.deleteImagesByOwnerType(reportId, ImageOwnerType.NAMEPLATE)
      val rep = dao.getReportById(reportId)
      if (rep != null) {
        dao.upsertReport(
          rep.copy(
            nameplateImageId = null,
            syncStatus = SyncStatus.PENDING_SYNC,
            updatedAt = System.currentTimeMillis(),
          )
        )
      }
    }
    existing.forEach { imageStorage.deleteImageFile(it.localFilePath) }
  }

  suspend fun attachParameterHistoryUris(reportId: String, uris: List<Uri>): Int {
    val currentMax =
      dao.getImagesForReport(reportId)
        .filter { it.ownerType == ImageOwnerType.PARAM_HISTORY }
        .maxOfOrNull { it.sortOrder } ?: -1
    var added = 0
    uris.forEachIndexed { idx, uri ->
      val imgId = newId("prm")
      val meta = imageStorage.compressAndSaveUri(uri, reportId, imgId)
      if (meta != null) {
        dao.upsertImage(
          InspectionImageEntity(
            id = imgId,
            reportId = reportId,
            ownerType = ImageOwnerType.PARAM_HISTORY,
            ownerId = reportId,
            sortOrder = currentMax + 1 + idx,
            localFilePath = meta.filePath,
            sha256 = meta.sha256,
            width = meta.width,
            height = meta.height,
            sizeBytes = meta.sizeBytes,
          )
        )
        added++
      }
    }
    if (added > 0) touchReportUpdated(reportId)
    return added
  }

  suspend fun attachParameterHistoryFile(reportId: String, file: File): Boolean {
    val currentMax =
      dao.getImagesForReport(reportId)
        .filter { it.ownerType == ImageOwnerType.PARAM_HISTORY }
        .maxOfOrNull { it.sortOrder } ?: -1
    val imgId = newId("prm")
    val meta = imageStorage.compressAndSaveFile(file, reportId, imgId) ?: return false
    database.withTransaction {
      dao.upsertImage(
        InspectionImageEntity(
          id = imgId,
          reportId = reportId,
          ownerType = ImageOwnerType.PARAM_HISTORY,
          ownerId = reportId,
          sortOrder = currentMax + 1,
          localFilePath = meta.filePath,
          sha256 = meta.sha256,
          width = meta.width,
          height = meta.height,
          sizeBytes = meta.sizeBytes,
        )
      )
      touchReportUpdated(reportId)
    }
    return true
  }

  suspend fun attachObservationUris(reportId: String, observationId: String, uris: List<Uri>): Int {
    val currentMax =
      dao.getImagesForReport(reportId)
        .filter { it.ownerType == ImageOwnerType.OBSERVATION && it.ownerId == observationId }
        .maxOfOrNull { it.sortOrder } ?: -1
    var added = 0
    uris.forEachIndexed { idx, uri ->
      val imgId = newId("obsimg")
      val meta = imageStorage.compressAndSaveUri(uri, reportId, imgId)
      if (meta != null) {
        dao.upsertImage(
          InspectionImageEntity(
            id = imgId,
            reportId = reportId,
            ownerType = ImageOwnerType.OBSERVATION,
            ownerId = observationId,
            sortOrder = currentMax + 1 + idx,
            localFilePath = meta.filePath,
            sha256 = meta.sha256,
            width = meta.width,
            height = meta.height,
            sizeBytes = meta.sizeBytes,
          )
        )
        added++
      }
    }
    if (added > 0) touchReportUpdated(reportId)
    return added
  }

  suspend fun attachObservationFile(reportId: String, observationId: String, file: File): Boolean {
    val currentMax =
      dao.getImagesForReport(reportId)
        .filter { it.ownerType == ImageOwnerType.OBSERVATION && it.ownerId == observationId }
        .maxOfOrNull { it.sortOrder } ?: -1
    val imgId = newId("obsimg")
    val meta = imageStorage.compressAndSaveFile(file, reportId, imgId) ?: return false
    database.withTransaction {
      dao.upsertImage(
        InspectionImageEntity(
          id = imgId,
          reportId = reportId,
          ownerType = ImageOwnerType.OBSERVATION,
          ownerId = observationId,
          sortOrder = currentMax + 1,
          localFilePath = meta.filePath,
          sha256 = meta.sha256,
          width = meta.width,
          height = meta.height,
          sizeBytes = meta.sizeBytes,
        )
      )
      touchReportUpdated(reportId)
    }
    return true
  }

  suspend fun removeImage(reportId: String, imageId: String) {
    val existing = dao.getImageById(imageId) ?: return
    database.withTransaction {
      dao.deleteImageById(imageId)
      val rep = dao.getReportById(reportId)
      if (rep != null) {
        dao.upsertReport(
          rep.copy(
            nameplateImageId = if (rep.nameplateImageId == imageId) null else rep.nameplateImageId,
            syncStatus = SyncStatus.PENDING_SYNC,
            updatedAt = System.currentTimeMillis(),
          )
        )
      }
    }
    imageStorage.deleteImageFile(existing.localFilePath)
  }

  suspend fun deleteReport(reportId: String) {
    dao.deleteReportById(reportId)
    imageStorage.deleteReportImagesDir(reportId)
  }

  suspend fun enqueueSyncTask(reportId: String, taskType: String): PendingSyncTaskEntity {
    val existing = dao.findActiveTask(reportId, taskType)
    val now = System.currentTimeMillis()
    val task =
      existing?.copy(status = SyncTaskStatus.PENDING, lastError = null, updatedAt = now)
        ?: PendingSyncTaskEntity(
          id = newId("sync"),
          reportId = reportId,
          taskType = taskType,
          status = SyncTaskStatus.PENDING,
          attemptCount = 0,
          createdAt = now,
          updatedAt = now,
        )
    dao.upsertSyncTask(task)
    return task
  }

  suspend fun markReportDrivePdfSynced(
    reportId: String,
    fileId: String,
    hash: String,
    webLink: String?,
  ) {
    dao.updateReportDrivePdfMetadata(
      reportId = reportId,
      fileId = fileId,
      hash = hash,
      webLink = webLink,
      syncStatus = SyncStatus.SYNCED,
    )
  }

  suspend fun markImageDriveSynced(imageId: String, driveFileId: String) {
    dao.updateImageDriveFileId(imageId, driveFileId)
  }

  suspend fun getActionableSyncTasks(): List<PendingSyncTaskEntity> = dao.getActionableSyncTasks()

  suspend fun updateSyncTask(task: PendingSyncTaskEntity) = dao.updateSyncTask(task)

  suspend fun markReportSyncStatus(reportId: String, status: String) =
    dao.updateReportSyncStatus(reportId, status)

  /**
   * Safe merge restore from a validated backup payload:
   * - Never deletes existing local reports that aren't in the backup.
   * - Skips exact/older duplicates; restores newer or missing reports cleanly.
   * - Validates image SHA-256 checksums before writing to local storage.
   */
  suspend fun restoreReportsSafely(
    backupReports: List<RestorableReportData>,
    imageBytesById: Map<String, ByteArray>,
    overwriteIfNewer: Boolean = true,
  ): RestoreSummary {
    var restoredCount = 0
    var skippedDuplicates = 0
    var restoredImages = 0
    var warnings = 0

    for (entry in backupReports) {
      val localExisting = dao.getReportWithDetailsOnce(entry.report.id)
      if (localExisting != null) {
        if (!overwriteIfNewer || localExisting.report.updatedAt >= entry.report.updatedAt) {
          skippedDuplicates++
          continue
        }
      }

      val restoredImgEntities = mutableListOf<InspectionImageEntity>()
      for (imgMeta in entry.images) {
        val raw = imageBytesById[imgMeta.id]
        if (raw == null) {
          warnings++
          continue
        }
        val saved =
          imageStorage.saveVerifiedRestoreBytes(
            jpegBytes = raw,
            reportId = entry.report.id,
            imageId = imgMeta.id,
            expectedSha256 = imgMeta.sha256,
          )
        if (saved == null) {
          warnings++
          continue
        }
        restoredImgEntities.add(
          imgMeta.copy(
            localFilePath = saved.filePath,
            sha256 = saved.sha256,
            width = saved.width,
            height = saved.height,
            sizeBytes = saved.sizeBytes,
          )
        )
        restoredImages++
      }

      val safeObservations =
        if (entry.observations.isEmpty()) {
          listOf(
            ObservationEntity(
              id = newId("obs"),
              reportId = entry.report.id,
              sortOrder = 0,
              description = "",
            )
          )
        } else {
          entry.observations.sortedBy { it.sortOrder }.mapIndexed { idx, o ->
            o.copy(reportId = entry.report.id, sortOrder = idx)
          }
        }

      database.withTransaction {
        dao.upsertReport(entry.report.copy(syncStatus = SyncStatus.SYNCED))
        dao.deleteObservationsForReport(entry.report.id)
        dao.upsertObservations(safeObservations)
        if (restoredImgEntities.isNotEmpty()) {
          dao.upsertImages(restoredImgEntities)
        }
      }
      restoredCount++
    }

    return RestoreSummary(
      restoredReports = restoredCount,
      skippedDuplicates = skippedDuplicates,
      restoredImages = restoredImages,
      integrityWarnings = warnings,
    )
  }

  private suspend fun touchReportUpdated(reportId: String) {
    val rep = dao.getReportById(reportId) ?: return
    dao.upsertReport(
      rep.copy(syncStatus = SyncStatus.PENDING_SYNC, updatedAt = System.currentTimeMillis())
    )
  }
}

data class RestorableReportData(
  val report: InspectionReportEntity,
  val observations: List<ObservationEntity>,
  val images: List<InspectionImageEntity>,
)
