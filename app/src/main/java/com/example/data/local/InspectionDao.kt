package com.example.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface InspectionDao {

  @Transaction
  @Query("SELECT * FROM inspection_reports ORDER BY updatedAt DESC")
  fun observeAllReportsWithDetails(): Flow<List<ReportWithDetails>>

  @Transaction
  @Query("SELECT * FROM inspection_reports ORDER BY updatedAt DESC")
  suspend fun getAllReportsWithDetailsOnce(): List<ReportWithDetails>

  @Transaction
  @Query("SELECT * FROM inspection_reports WHERE id = :reportId LIMIT 1")
  fun observeReportWithDetails(reportId: String): Flow<ReportWithDetails?>

  @Transaction
  @Query("SELECT * FROM inspection_reports WHERE id = :reportId LIMIT 1")
  suspend fun getReportWithDetailsOnce(reportId: String): ReportWithDetails?

  @Query("SELECT * FROM inspection_reports WHERE id = :reportId LIMIT 1")
  suspend fun getReportById(reportId: String): InspectionReportEntity?

  @Upsert
  suspend fun upsertReport(report: InspectionReportEntity)

  @Query("DELETE FROM inspection_reports WHERE id = :reportId")
  suspend fun deleteReportById(reportId: String)

  @Query(
    "UPDATE inspection_reports SET drivePdfFileId = :fileId, drivePdfContentHash = :hash, drivePdfWebLink = :webLink, syncStatus = :syncStatus WHERE id = :reportId"
  )
  suspend fun updateReportDrivePdfMetadata(
    reportId: String,
    fileId: String?,
    hash: String?,
    webLink: String?,
    syncStatus: String,
  )

  @Query("UPDATE inspection_reports SET syncStatus = :syncStatus WHERE id = :reportId")
  suspend fun updateReportSyncStatus(reportId: String, syncStatus: String)

  @Query("SELECT * FROM observations WHERE reportId = :reportId ORDER BY sortOrder ASC")
  suspend fun getObservationsForReport(reportId: String): List<ObservationEntity>

  @Upsert
  suspend fun upsertObservation(observation: ObservationEntity)

  @Upsert
  suspend fun upsertObservations(observations: List<ObservationEntity>)

  @Query("UPDATE observations SET description = :description WHERE id = :observationId")
  suspend fun updateObservationDescription(observationId: String, description: String)

  @Query("DELETE FROM observations WHERE id = :observationId")
  suspend fun deleteObservationById(observationId: String)

  @Query("DELETE FROM observations WHERE reportId = :reportId")
  suspend fun deleteObservationsForReport(reportId: String)

  @Query("SELECT * FROM inspection_images WHERE reportId = :reportId ORDER BY sortOrder ASC, createdAt ASC")
  suspend fun getImagesForReport(reportId: String): List<InspectionImageEntity>

  @Query("SELECT * FROM inspection_images WHERE id = :imageId LIMIT 1")
  suspend fun getImageById(imageId: String): InspectionImageEntity?

  @Upsert
  suspend fun upsertImage(image: InspectionImageEntity)

  @Upsert
  suspend fun upsertImages(images: List<InspectionImageEntity>)

  @Query("DELETE FROM inspection_images WHERE id = :imageId")
  suspend fun deleteImageById(imageId: String)

  @Query("DELETE FROM inspection_images WHERE reportId = :reportId AND ownerType = :ownerType")
  suspend fun deleteImagesByOwnerType(reportId: String, ownerType: String)

  @Query("UPDATE inspection_images SET driveFileId = :driveFileId WHERE id = :imageId")
  suspend fun updateImageDriveFileId(imageId: String, driveFileId: String)

  // Pending sync queue
  @Query("SELECT * FROM pending_sync_tasks ORDER BY createdAt DESC")
  fun observeSyncTasks(): Flow<List<PendingSyncTaskEntity>>

  @Query("SELECT * FROM pending_sync_tasks WHERE status IN ('PENDING', 'FAILED') ORDER BY createdAt ASC")
  suspend fun getActionableSyncTasks(): List<PendingSyncTaskEntity>

  @Query("SELECT * FROM pending_sync_tasks WHERE reportId = :reportId AND taskType = :taskType AND status != 'COMPLETED' LIMIT 1")
  suspend fun findActiveTask(reportId: String, taskType: String): PendingSyncTaskEntity?

  @Upsert
  suspend fun upsertSyncTask(task: PendingSyncTaskEntity)

  @Update
  suspend fun updateSyncTask(task: PendingSyncTaskEntity)

  @Query("DELETE FROM pending_sync_tasks WHERE status = 'COMPLETED'")
  suspend fun pruneCompletedSyncTasks()
}
