package com.example

import com.example.data.local.ImageOwnerType
import com.example.data.local.ImageStorageManager
import com.example.data.local.InspectionImageEntity
import com.example.data.local.InspectionReportEntity
import com.example.data.local.ObservationEntity
import com.example.data.local.ReportWithDetails
import com.example.data.local.SnagProDefaults
import com.example.data.local.buildPdfFileName
import com.example.data.local.formatDateDdMmYyyy
import com.example.data.local.formatUnitLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectionHelpersTest {

  @Test
  fun defaults_matchRequiredTechnicianAndPresets() {
    assertEquals("Mohd Akram", SnagProDefaults.DEFAULT_TECHNICIAN)
    assertTrue(SnagProDefaults.CONTACT_NOTE.contains("Mohd Akram"))
    assertTrue(SnagProDefaults.CONTACT_NOTE.contains("+971 58 847 7188"))
    assertEquals(
      listOf("Chiller", "Primary Pump", "Secondary Pump", "Dosing Pump", "DX Unit"),
      SnagProDefaults.UNIT_TYPE_PRESETS,
    )
    assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8"), SnagProDefaults.UNIT_NUMBER_PRESETS)
  }

  @Test
  fun formatDateDdMmYyyy_convertsIsoDateAndHandlesBlank() {
    assertEquals("12-12-2026", formatDateDdMmYyyy("2026-12-12"))
    assertEquals("05-01-2025", formatDateDdMmYyyy("2025-01-05T14:30:00Z"))
    assertEquals("-", formatDateDdMmYyyy(""))
    assertEquals("-", formatDateDdMmYyyy(null))
  }

  @Test
  fun formatUnitLabel_avoidsDuplicateUnitTypePrefix() {
    assertEquals("Chiller 1", formatUnitLabel("Chiller", "1"))
    assertEquals("Chiller 2", formatUnitLabel("Chiller", "Chiller 2"))
    assertEquals("Primary Pump", formatUnitLabel("Primary Pump", ""))
    assertEquals("4", formatUnitLabel("", "4"))
  }

  @Test
  fun buildPdfFileName_formatsExactPatternAndSanitizesIllegalChars() {
    val report =
      InspectionReportEntity(
        id = "rep_1",
        siteName = "Marina: Tower/A*",
        unitType = "Chiller",
        unitNo = "1",
        inspectionDate = "2026-12-12",
      )
    assertEquals(
      "Marina TowerA - Chiller 1 - Inspection Report (12-12-2026).pdf",
      buildPdfFileName(report),
    )
  }

  @Test
  fun reportWithDetails_ordersObservationsAndAssociatesImagesCorrectly() {
    val obs1 = ObservationEntity(id = "obs_1", reportId = "rep_1", sortOrder = 1, description = "Second")
    val obs0 = ObservationEntity(id = "obs_0", reportId = "rep_1", sortOrder = 0, description = "First")
    val nameplate =
      InspectionImageEntity(
        id = "img_np",
        reportId = "rep_1",
        ownerType = ImageOwnerType.NAMEPLATE,
        ownerId = "rep_1",
        sortOrder = 0,
        localFilePath = "/tmp/np.jpg",
        sha256 = "abc",
        width = 800,
        height = 600,
        sizeBytes = 1024,
      )
    val param =
      InspectionImageEntity(
        id = "img_p",
        reportId = "rep_1",
        ownerType = ImageOwnerType.PARAM_HISTORY,
        ownerId = "rep_1",
        sortOrder = 0,
        localFilePath = "/tmp/p.jpg",
        sha256 = "def",
        width = 800,
        height = 600,
        sizeBytes = 1024,
      )
    val obsImg =
      InspectionImageEntity(
        id = "img_o0",
        reportId = "rep_1",
        ownerType = ImageOwnerType.OBSERVATION,
        ownerId = "obs_0",
        sortOrder = 0,
        localFilePath = "/tmp/o0.jpg",
        sha256 = "ghi",
        width = 800,
        height = 600,
        sizeBytes = 1024,
      )

    val details =
      ReportWithDetails(
        report = InspectionReportEntity(id = "rep_1", nameplateImageId = "img_np"),
        observations = listOf(obs1, obs0),
        images = listOf(obsImg, param, nameplate),
      )

    assertNotNull(details.nameplateImage)
    assertEquals("img_np", details.nameplateImage?.id)
    assertEquals(listOf("img_p"), details.parameterHistoryImages.map { it.id })
    val ordered = details.orderedObservationsWithImages
    assertEquals(listOf("obs_0", "obs_1"), ordered.map { it.observation.id })
    assertEquals(listOf("img_o0"), ordered[0].images.map { it.id })
    assertTrue(ordered[1].images.isEmpty())
  }

  @Test
  fun sha256Hex_producesDeterministic64CharHex() {
    val hash = ImageStorageManager.sha256Hex("SnagPro-HVAC".toByteArray(Charsets.UTF_8))
    assertEquals(64, hash.length)
    assertEquals(hash, ImageStorageManager.sha256Hex("SnagPro-HVAC".toByteArray(Charsets.UTF_8)))
  }
}
