package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

object SnagProDefaults {
  const val DEFAULT_TECHNICIAN = "Mohd Akram"
  const val CONTACT_PERSON = "Mohd Akram"
  const val CONTACT_PHONE = "+971 58 847 7188"
  const val CONTACT_NOTE =
    "If you have any questions or require further clarification regarding this report, please feel free to contact Mohd Akram at +971 58 847 7188."

  val UNIT_TYPE_PRESETS =
    listOf("Chiller", "Primary Pump", "Secondary Pump", "Dosing Pump", "DX Unit")

  val UNIT_NUMBER_PRESETS = listOf("1", "2", "3", "4", "5", "6", "7", "8")
}

object ImageOwnerType {
  const val NAMEPLATE = "NAMEPLATE"
  const val PARAM_HISTORY = "PARAM_HISTORY"
  const val OBSERVATION = "OBSERVATION"
}

object SyncStatus {
  const val LOCAL_ONLY = "LOCAL_ONLY"
  const val PENDING_SYNC = "PENDING_SYNC"
  const val SYNCED = "SYNCED"
  const val FAILED = "FAILED"
}

object SyncTaskType {
  const val UPLOAD_PDF = "UPLOAD_PDF"
  const val FULL_BACKUP = "FULL_BACKUP"
}

object SyncTaskStatus {
  const val PENDING = "PENDING"
  const val RUNNING = "RUNNING"
  const val FAILED = "FAILED"
  const val COMPLETED = "COMPLETED"
}

@Entity(tableName = "inspection_reports")
data class InspectionReportEntity(
  @PrimaryKey val id: String,
  val siteName: String = "",
  val unitType: String = "",
  val unitNo: String = "",
  val inspectionDate: String = todayIsoDate(),
  val inspectorName: String = SnagProDefaults.DEFAULT_TECHNICIAN,
  val partsRequiredText: String = "",
  val nameplateImageId: String? = null,
  val drivePdfFileId: String? = null,
  val drivePdfContentHash: String? = null,
  val drivePdfWebLink: String? = null,
  val syncStatus: String = SyncStatus.LOCAL_ONLY,
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "observations",
  foreignKeys =
    [
      ForeignKey(
        entity = InspectionReportEntity::class,
        parentColumns = ["id"],
        childColumns = ["reportId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index(value = ["reportId"])],
)
data class ObservationEntity(
  @PrimaryKey val id: String,
  val reportId: String,
  val sortOrder: Int,
  val description: String = "",
)

@Entity(
  tableName = "inspection_images",
  foreignKeys =
    [
      ForeignKey(
        entity = InspectionReportEntity::class,
        parentColumns = ["id"],
        childColumns = ["reportId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index(value = ["reportId"]), Index(value = ["ownerId"])],
)
data class InspectionImageEntity(
  @PrimaryKey val id: String,
  val reportId: String,
  val ownerType: String,
  val ownerId: String,
  val sortOrder: Int,
  val localFilePath: String,
  val sha256: String,
  val width: Int,
  val height: Int,
  val sizeBytes: Long,
  val driveFileId: String? = null,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "pending_sync_tasks")
data class PendingSyncTaskEntity(
  @PrimaryKey val id: String,
  val reportId: String,
  val taskType: String,
  val status: String = SyncTaskStatus.PENDING,
  val attemptCount: Int = 0,
  val lastError: String? = null,
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
)

data class ObservationWithImages(
  val observation: ObservationEntity,
  val images: List<InspectionImageEntity>,
)

data class ReportWithDetails(
  @Embedded val report: InspectionReportEntity,
  @Relation(parentColumn = "id", entityColumn = "reportId")
  val observations: List<ObservationEntity>,
  @Relation(parentColumn = "id", entityColumn = "reportId")
  val images: List<InspectionImageEntity>,
) {
  val nameplateImage: InspectionImageEntity?
    get() =
      images.firstOrNull {
        it.ownerType == ImageOwnerType.NAMEPLATE &&
          (report.nameplateImageId == null || it.id == report.nameplateImageId)
      }

  val parameterHistoryImages: List<InspectionImageEntity>
    get() =
      images
        .filter { it.ownerType == ImageOwnerType.PARAM_HISTORY }
        .sortedWith(compareBy({ it.sortOrder }, { it.createdAt }))

  val orderedObservationsWithImages: List<ObservationWithImages>
    get() {
      val imgByObs = images.filter { it.ownerType == ImageOwnerType.OBSERVATION }.groupBy { it.ownerId }
      return observations
        .sortedBy { it.sortOrder }
        .map { obs ->
          ObservationWithImages(
            observation = obs,
            images =
              (imgByObs[obs.id] ?: emptyList()).sortedWith(
                compareBy({ it.sortOrder }, { it.createdAt })
              ),
          )
        }
    }
}

fun newId(prefix: String): String =
  "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

fun todayIsoDate(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

fun formatDateDdMmYyyy(isoOrRaw: String?): String {
  if (isoOrRaw.isNullOrBlank()) return "-"
  val trimmed = isoOrRaw.trim()
  return runCatching {
      val parsed = LocalDate.parse(trimmed.take(10), DateTimeFormatter.ISO_LOCAL_DATE)
      parsed.format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
    }
    .getOrElse { trimmed }
}

fun formatUnitLabel(unitType: String, unitNo: String): String {
  val t = unitType.trim()
  val n = unitNo.trim()
  return when {
    t.isNotEmpty() && n.isNotEmpty() -> {
      if (n.startsWith(t, ignoreCase = true)) n else "$t $n"
    }
    t.isNotEmpty() -> t
    n.isNotEmpty() -> n
    else -> ""
  }
}

fun buildPdfFileName(report: InspectionReportEntity): String {
  val illegal = Regex("[\\\\/:*?\"<>|]")
  val site = report.siteName.trim().replace(illegal, "")
  val unit = formatUnitLabel(report.unitType, report.unitNo).replace(illegal, "")
  val date = formatDateDdMmYyyy(report.inspectionDate).replace(illegal, "")
  val parts = listOf(site, unit, "Inspection Report").filter { it.isNotEmpty() }
  val base = parts.joinToString(" - ")
  return if (date.isNotEmpty() && date != "-") "$base ($date).pdf" else "$base.pdf"
}
