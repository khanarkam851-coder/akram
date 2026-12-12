package com.example.cloud

import com.example.data.local.ImageStorageManager
import com.example.data.local.InspectionImageEntity
import com.example.data.local.InspectionReportEntity
import com.example.data.local.ObservationEntity
import com.example.data.local.ReportWithDetails
import com.example.data.local.RestorableReportData
import com.example.data.local.SyncStatus
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@JsonClass(generateAdapter = true)
data class BackupManifestDto(
  val app: String = "SnagPro-Android",
  val schemaVersion: Int = 1,
  val createdAt: Long,
  val accountEmail: String?,
  val reportsCount: Int,
  val imagesCount: Int,
  val reports: List<BackupReportDto>,
)

@JsonClass(generateAdapter = true)
data class BackupReportDto(
  val id: String,
  val siteName: String,
  val unitType: String,
  val unitNo: String,
  val inspectionDate: String,
  val inspectorName: String,
  val partsRequiredText: String,
  val nameplateImageId: String?,
  val drivePdfFileId: String?,
  val drivePdfContentHash: String?,
  val drivePdfWebLink: String?,
  val createdAt: Long,
  val updatedAt: Long,
  val observations: List<BackupObservationDto>,
  val images: List<BackupImageDto>,
)

@JsonClass(generateAdapter = true)
data class BackupObservationDto(
  val id: String,
  val sortOrder: Int,
  val description: String,
)

@JsonClass(generateAdapter = true)
data class BackupImageDto(
  val id: String,
  val ownerType: String,
  val ownerId: String,
  val sortOrder: Int,
  val archivePath: String,
  val sha256: String,
  val width: Int,
  val height: Int,
  val sizeBytes: Long,
  val driveFileId: String?,
  val createdAt: Long,
)

data class ValidatedBackupPackage(
  val manifest: BackupManifestDto,
  val reports: List<RestorableReportData>,
  val imageBytesById: Map<String, ByteArray>,
  val warnings: List<String>,
)

class BackupArchiveManager {
  private val moshi = Moshi.Builder().build()
  private val manifestAdapter = moshi.adapter(BackupManifestDto::class.java)

  fun createBackupZip(
    reports: List<ReportWithDetails>,
    accountEmail: String?,
    outputZipFile: File,
  ): BackupManifestDto {
    outputZipFile.parentFile?.mkdirs()

    val reportDtos = mutableListOf<BackupReportDto>()
    val filesToPack = mutableListOf<Pair<String, File>>()
    var totalImages = 0

    for (item in reports) {
      val imgDtos = mutableListOf<BackupImageDto>()
      for (img in item.images) {
        val localFile = File(img.localFilePath)
        if (!localFile.exists() || localFile.length() == 0L) continue
        val archivePath = "images/${img.id}.jpg"
        filesToPack.add(archivePath to localFile)
        totalImages++
        imgDtos.add(
          BackupImageDto(
            id = img.id,
            ownerType = img.ownerType,
            ownerId = img.ownerId,
            sortOrder = img.sortOrder,
            archivePath = archivePath,
            sha256 = img.sha256,
            width = img.width,
            height = img.height,
            sizeBytes = img.sizeBytes,
            driveFileId = img.driveFileId,
            createdAt = img.createdAt,
          )
        )
      }

      reportDtos.add(
        BackupReportDto(
          id = item.report.id,
          siteName = item.report.siteName,
          unitType = item.report.unitType,
          unitNo = item.report.unitNo,
          inspectionDate = item.report.inspectionDate,
          inspectorName = item.report.inspectorName,
          partsRequiredText = item.report.partsRequiredText,
          nameplateImageId = item.report.nameplateImageId,
          drivePdfFileId = item.report.drivePdfFileId,
          drivePdfContentHash = item.report.drivePdfContentHash,
          drivePdfWebLink = item.report.drivePdfWebLink,
          createdAt = item.report.createdAt,
          updatedAt = item.report.updatedAt,
          observations =
            item.observations.sortedBy { it.sortOrder }.map { obs ->
              BackupObservationDto(
                id = obs.id,
                sortOrder = obs.sortOrder,
                description = obs.description,
              )
            },
          images = imgDtos,
        )
      )
    }

    val manifest =
      BackupManifestDto(
        createdAt = System.currentTimeMillis(),
        accountEmail = accountEmail,
        reportsCount = reportDtos.size,
        imagesCount = totalImages,
        reports = reportDtos,
      )

    ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZipFile))).use { zos ->
      zos.putNextEntry(ZipEntry("manifest.json"))
      zos.write(manifestAdapter.toJson(manifest).toByteArray(Charsets.UTF_8))
      zos.closeEntry()

      val seenEntries = mutableSetOf<String>()
      for ((archivePath, file) in filesToPack) {
        if (!seenEntries.add(archivePath)) continue
        zos.putNextEntry(ZipEntry(archivePath))
        FileInputStream(file).use { fis -> fis.copyTo(zos) }
        zos.closeEntry()
      }
    }

    return manifest
  }

  fun parseAndValidateBackupZip(zipFile: File): ValidatedBackupPackage {
    require(zipFile.exists() && zipFile.length() > 0L) { "Backup file is empty or missing." }

    var manifestJson: String? = null
    val rawEntries = mutableMapOf<String, ByteArray>()
    var totalDecompressedBytes = 0L
    val maxTotalBytes = 120L * 1024L * 1024L // 120 MB safety guard

    ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        if (!entry.isDirectory) {
          val name = entry.name
          // Guard against Zip Slip path traversal
          require(!name.contains("..") && !name.startsWith("/") && !name.startsWith("\\")) {
            "Unsafe entry path in backup archive: $name"
          }
          val baos = ByteArrayOutputStream()
          val buf = ByteArray(8192)
          var read = zis.read(buf)
          while (read != -1) {
            totalDecompressedBytes += read
            require(totalDecompressedBytes <= maxTotalBytes) {
              "Backup archive exceeds maximum safe uncompressed size."
            }
            baos.write(buf, 0, read)
            read = zis.read(buf)
          }
          if (name == "manifest.json") {
            manifestJson = baos.toString(Charsets.UTF_8.name())
          } else if (name.startsWith("images/") && name.endsWith(".jpg")) {
            rawEntries[name] = baos.toByteArray()
          }
        }
        zis.closeEntry()
        entry = zis.nextEntry
      }
    }

    val json = manifestJson ?: throw IllegalArgumentException("Backup is missing manifest.json.")
    val manifest =
      manifestAdapter.fromJson(json)
        ?: throw IllegalArgumentException("Backup manifest.json is malformed.")
    require(manifest.app == "SnagPro-Android") { "Unrecognized backup application format." }
    require(manifest.schemaVersion == 1) {
      "Unsupported backup schema version: ${manifest.schemaVersion}"
    }

    val warnings = mutableListOf<String>()
    val imageBytesById = mutableMapOf<String, ByteArray>()
    val restorableReports =
      manifest.reports.map { r ->
        val imgEntities =
          r.images.map { img ->
            val bytes = rawEntries[img.archivePath]
            if (bytes == null) {
              warnings.add("Missing image ${img.id} for report ${r.siteName.ifBlank { r.id }}")
            } else {
              val actualSha = ImageStorageManager.sha256Hex(bytes)
              if (img.sha256.isNotBlank() && !actualSha.equals(img.sha256, ignoreCase = true)) {
                warnings.add("Checksum mismatch on image ${img.id}")
              } else {
                imageBytesById[img.id] = bytes
              }
            }
            InspectionImageEntity(
              id = img.id,
              reportId = r.id,
              ownerType = img.ownerType,
              ownerId = img.ownerId,
              sortOrder = img.sortOrder,
              localFilePath = "",
              sha256 = img.sha256,
              width = img.width,
              height = img.height,
              sizeBytes = img.sizeBytes,
              driveFileId = img.driveFileId,
              createdAt = img.createdAt,
            )
          }

        RestorableReportData(
          report =
            InspectionReportEntity(
              id = r.id,
              siteName = r.siteName,
              unitType = r.unitType,
              unitNo = r.unitNo,
              inspectionDate = r.inspectionDate,
              inspectorName = r.inspectorName,
              partsRequiredText = r.partsRequiredText,
              nameplateImageId = r.nameplateImageId,
              drivePdfFileId = r.drivePdfFileId,
              drivePdfContentHash = r.drivePdfContentHash,
              drivePdfWebLink = r.drivePdfWebLink,
              syncStatus = SyncStatus.SYNCED,
              createdAt = r.createdAt,
              updatedAt = r.updatedAt,
            ),
          observations =
            r.observations.map { o ->
              ObservationEntity(
                id = o.id,
                reportId = r.id,
                sortOrder = o.sortOrder,
                description = o.description,
              )
            },
          images = imgEntities,
        )
      }

    return ValidatedBackupPackage(
      manifest = manifest,
      reports = restorableReports,
      imageBytesById = imageBytesById,
      warnings = warnings,
    )
  }
}
