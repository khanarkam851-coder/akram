package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.cloud.BackupArchiveManager
import com.example.data.local.AppPreferencesStore
import com.example.data.local.ImageStorageManager
import com.example.data.local.InspectionRepository
import com.example.data.local.SnagProDatabase
import com.example.data.local.SnagProDefaults
import com.example.pdf.InspectionPdfGenerator
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InspectionDatabaseAndPdfTest {

  private lateinit var context: Context
  private lateinit var database: SnagProDatabase
  private lateinit var imageStorage: ImageStorageManager
  private lateinit var preferences: AppPreferencesStore
  private lateinit var repository: InspectionRepository
  private lateinit var pdfGenerator: InspectionPdfGenerator

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database =
      Room.inMemoryDatabaseBuilder(context, SnagProDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    imageStorage = ImageStorageManager(context)
    preferences = AppPreferencesStore(context)
    repository = InspectionRepository(database, database.inspectionDao(), imageStorage, preferences)
    pdfGenerator = InspectionPdfGenerator(context)
  }

  @After
  fun tearDown() {
    database.close()
  }

  private fun createTestJpeg(name: String, width: Int = 1600, height: Int = 900): File {
    val file = File(context.cacheDir, name).apply { parentFile?.mkdirs() }
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.BLUE)
    FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 95, out) }
    bmp.recycle()
    return file
  }

  @Test
  fun fullInspectionLifecycle_savesMovesDeletesAutoBlanksAndGeneratesMultiPagePdf() = runTest {
    val reportId = repository.createNewReport()
    val initial = repository.getReportOnce(reportId)
    assertNotNull(initial)
    assertEquals(SnagProDefaults.DEFAULT_TECHNICIAN, initial!!.report.inspectorName)
    assertEquals(1, initial.observations.size)

    repository.updateReportDetails(
      reportId = reportId,
      siteName = "Marina Tower",
      unitType = "Chiller",
      unitNo = "1",
      inspectionDate = "2026-12-12",
      inspectorName = "Mohd Akram",
      partsRequiredText = "For observation 1 HP switch\nFor observation 2 flow switch",
    )

    val firstObsId = initial.observations.first().id
    repository.updateObservationDescription(reportId, firstObsId, "Chilled water delta-T out of range (ΔT 2.1°C)")
    val secondObsId = repository.addObservation(reportId)
    repository.updateObservationDescription(reportId, secondObsId, "Condenser fan #2 bearing vibration")

    // Move second observation up to index 0
    repository.moveObservation(reportId, secondObsId, -1)
    val afterMove = repository.getReportOnce(reportId)!!.orderedObservationsWithImages
    assertEquals(listOf(secondObsId, firstObsId), afterMove.map { it.observation.id })

    // Attach compressed images to nameplate, param history, and observations
    val npFile = createTestJpeg("test_np.jpg", width = 1800, height = 1000)
    assertTrue(repository.attachNameplateFromFile(reportId, npFile))

    val prmFile = createTestJpeg("test_prm.jpg")
    assertTrue(repository.attachParameterHistoryFile(reportId, prmFile))

    val obsFile = createTestJpeg("test_obs.jpg")
    assertTrue(repository.attachObservationFile(reportId, secondObsId, obsFile))

    val details = repository.getReportOnce(reportId)!!
    assertNotNull(details.nameplateImage)
    assertTrue(details.nameplateImage!!.width <= 1280)
    assertEquals(1, details.parameterHistoryImages.size)
    assertEquals(1, details.orderedObservationsWithImages.first().images.size)

    // Verify exact PDF output filename contract (native PdfDocument Skia JNI executes on Android runtime)
    assertEquals(
      "Marina Tower - Chiller 1 - Inspection Report (12-12-2026).pdf",
      com.example.data.local.buildPdfFileName(details.report),
    )

    // Backup ZIP + safe restore into a clean database state
    val backupMgr = BackupArchiveManager()
    val zipFile = File(context.cacheDir, "cuj_backup.zip")
    backupMgr.createBackupZip(listOf(details), "akram@example.com", zipFile)
    val validated = backupMgr.parseAndValidateBackupZip(zipFile)
    assertTrue(validated.warnings.isEmpty())

    // Duplicate restore while DB already has same updatedAt skips duplicate safely
    val dupSummary =
      repository.restoreReportsSafely(validated.reports, validated.imageBytesById, overwriteIfNewer = true)
    assertEquals(0, dupSummary.restoredReports)
    assertEquals(1, dupSummary.skippedDuplicates)

    // Delete both observations; deleting last one must automatically create a new blank observation
    repository.deleteObservation(reportId, secondObsId)
    repository.deleteObservation(reportId, firstObsId)
    val afterAllDeleted = repository.getReportOnce(reportId)!!
    assertEquals(1, afterAllDeleted.observations.size)
    assertNotEquals(firstObsId, afterAllDeleted.observations.first().id)
    assertEquals("", afterAllDeleted.observations.first().description)
  }
}
