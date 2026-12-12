package com.example

import com.example.cloud.BackupArchiveManager
import com.example.data.local.ImageOwnerType
import com.example.data.local.ImageStorageManager
import com.example.data.local.InspectionImageEntity
import com.example.data.local.InspectionReportEntity
import com.example.data.local.ObservationEntity
import com.example.data.local.ReportWithDetails
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupArchiveManagerTest {

  @get:Rule val tempFolder = TemporaryFolder()

  private val backupManager = BackupArchiveManager()

  @Test
  fun createAndValidateBackupZip_roundTripsReportsObservationsUnicodeAndImages() {
    val imgBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
    val imgFile = tempFolder.newFile("obs_img.jpg").apply { writeBytes(imgBytes) }
    val sha = ImageStorageManager.sha256Hex(imgBytes)

    val report =
      InspectionReportEntity(
        id = "rep_100",
        siteName = "Burj HVAC Plant",
        unitType = "Chiller",
        unitNo = "3",
        inspectionDate = "2026-12-12",
        inspectorName = "Mohd Akram",
        partsRequiredText = "HP switch × 1",
        createdAt = 1000L,
        updatedAt = 2000L,
      )
    val obs =
      ObservationEntity(
        id = "obs_100",
        reportId = "rep_100",
        sortOrder = 0,
        description = "Oil level low — ΔT 11°C ✓",
      )
    val img =
      InspectionImageEntity(
        id = "img_100",
        reportId = "rep_100",
        ownerType = ImageOwnerType.OBSERVATION,
        ownerId = "obs_100",
        sortOrder = 0,
        localFilePath = imgFile.absolutePath,
        sha256 = sha,
        width = 1280,
        height = 960,
        sizeBytes = imgBytes.size.toLong(),
      )

    val outZip = File(tempFolder.root, "backup.zip")
    val manifest =
      backupManager.createBackupZip(
        reports = listOf(ReportWithDetails(report, listOf(obs), listOf(img))),
        accountEmail = "akram@example.com",
        outputZipFile = outZip,
      )

    assertEquals(1, manifest.reportsCount)
    assertEquals(1, manifest.imagesCount)
    assertTrue(outZip.exists() && outZip.length() > 0L)

    val validated = backupManager.parseAndValidateBackupZip(outZip)
    assertTrue(validated.warnings.isEmpty())
    assertEquals(1, validated.reports.size)
    assertEquals("Burj HVAC Plant", validated.reports[0].report.siteName)
    assertEquals("Oil level low — ΔT 11°C ✓", validated.reports[0].observations[0].description)
    assertArrayEquals(imgBytes, validated.imageBytesById["img_100"])
  }

  @Test
  fun parseAndValidateBackupZip_detectsChecksumTampering() {
    val imgBytes = "VALID_JPEG_DATA".toByteArray()
    val imgFile = tempFolder.newFile("np.jpg").apply { writeBytes(imgBytes) }

    val report = InspectionReportEntity(id = "rep_t", siteName = "Test Site")
    val img =
      InspectionImageEntity(
        id = "img_t",
        reportId = "rep_t",
        ownerType = ImageOwnerType.NAMEPLATE,
        ownerId = "rep_t",
        sortOrder = 0,
        localFilePath = imgFile.absolutePath,
        sha256 = "0000000000000000000000000000000000000000000000000000000000000000",
        width = 640,
        height = 480,
        sizeBytes = imgBytes.size.toLong(),
      )

    val zip = File(tempFolder.root, "tampered.zip")
    backupManager.createBackupZip(
      reports = listOf(ReportWithDetails(report, emptyList(), listOf(img))),
      accountEmail = null,
      outputZipFile = zip,
    )

    val validated = backupManager.parseAndValidateBackupZip(zip)
    assertEquals(1, validated.warnings.size)
    assertTrue(validated.warnings[0].contains("Checksum mismatch"))
    assertFalse(validated.imageBytesById.containsKey("img_t"))
  }

  @Test(expected = IllegalArgumentException::class)
  fun parseAndValidateBackupZip_rejectsZipSlipTraversal() {
    val evilZip = File(tempFolder.root, "evil.zip")
    ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
      zos.putNextEntry(ZipEntry("../../etc/passwd"))
      zos.write("bad".toByteArray())
      zos.closeEntry()
    }
    backupManager.parseAndValidateBackupZip(evilZip)
  }
}
