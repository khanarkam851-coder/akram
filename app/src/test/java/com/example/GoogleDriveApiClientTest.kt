package com.example

import com.example.cloud.DriveApiException
import com.example.cloud.GoogleDriveApiClient
import com.example.pdf.GeneratedPdfResult
import java.io.File
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GoogleDriveApiClientTest {

  @get:Rule val tempFolder = TemporaryFolder()
  private lateinit var server: MockWebServer
  private lateinit var client: GoogleDriveApiClient

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()
    val base = server.url("").toString().trimEnd('/')
    client = GoogleDriveApiClient(baseUrl = base)
  }

  @After
  fun tearDown() {
    server.shutdown()
  }

  @Test
  fun ensureFolderStructure_createsAndReusesSnagProHierarchy() = runTest {
    // 1. SnagPro query empty -> create SnagPro
    server.enqueue(MockResponse().setBody("""{"files":[]}"""))
    server.enqueue(MockResponse().setBody("""{"id":"root_folder_1","name":"SnagPro"}"""))
    // 2. PDF Reports query returns existing
    server.enqueue(MockResponse().setBody("""{"files":[{"id":"pdf_folder_1","name":"PDF Reports"}]}"""))
    // 3. App Backups empty -> create
    server.enqueue(MockResponse().setBody("""{"files":[]}"""))
    server.enqueue(MockResponse().setBody("""{"id":"backups_folder_1","name":"App Backups"}"""))
    // 4. Inspection Images returns existing
    server.enqueue(MockResponse().setBody("""{"files":[{"id":"img_folder_1","name":"Inspection Images"}]}"""))

    val structure = client.ensureFolderStructure("test-token")
    assertEquals("root_folder_1", structure.rootId)
    assertEquals("pdf_folder_1", structure.pdfReportsId)
    assertEquals("backups_folder_1", structure.appBackupsId)
    assertEquals("img_folder_1", structure.inspectionImagesId)
  }

  @Test
  fun uploadOrUpdatePdf_skipsDuplicateWhenShaMatchesAndPatchesWhenModified() = runTest {
    val pdfFile = tempFolder.newFile("report.pdf").apply { writeBytes("%PDF-1.4\ntest".toByteArray()) }
    val pdfResult =
      GeneratedPdfResult(
        file = pdfFile,
        fileName = "Marina - Chiller 1 - Inspection Report (12-12-2026).pdf",
        pageCount = 2,
        sha256 = "hash_v1",
        sizeBytes = pdfFile.length(),
      )

    // Case A: Same hash & file still active -> GET check only, no upload
    server.enqueue(
      MockResponse()
        .setBody(
          """{"id":"drive_pdf_1","name":"Marina - Chiller 1 - Inspection Report (12-12-2026).pdf","trashed":false,"webViewLink":"https://drive.google.com/file/d/drive_pdf_1"}"""
        )
    )
    val reused =
      client.uploadOrUpdatePdf(
        accessToken = "tok",
        pdfFolderId = "pdf_folder_1",
        pdfResult = pdfResult,
        existingFileId = "drive_pdf_1",
        existingContentHash = "hash_v1",
        reportId = "rep_1",
      )
    assertEquals("drive_pdf_1", reused.id)
    assertEquals(1, server.requestCount)

    // Case B: Hash changed -> GET check + PATCH multipart upload
    server.enqueue(
      MockResponse().setBody("""{"id":"drive_pdf_1","name":"old.pdf","trashed":false}""")
    )
    server.enqueue(
      MockResponse()
        .setBody(
          """{"id":"drive_pdf_1","name":"Marina - Chiller 1 - Inspection Report (12-12-2026).pdf","webViewLink":"https://drive.google.com/file/d/drive_pdf_1"}"""
        )
    )
    val updated =
      client.uploadOrUpdatePdf(
        accessToken = "tok",
        pdfFolderId = "pdf_folder_1",
        pdfResult = pdfResult.copy(sha256 = "hash_v2"),
        existingFileId = "drive_pdf_1",
        existingContentHash = "hash_v1",
        reportId = "rep_1",
      )
    assertEquals("drive_pdf_1", updated.id)
    server.takeRequest() // consume Case A GET
    server.takeRequest() // consume Case B GET
    val patchReq = server.takeRequest()
    assertEquals("PATCH", patchReq.method)
    assertTrue(patchReq.path.orEmpty().contains("/upload/drive/v3/files/drive_pdf_1"))
  }

  @Test
  fun listBackups_andDownloadFile_workEndToEnd() = runTest {
    server.enqueue(
      MockResponse()
        .setBody(
          """{
            "files":[
              {
                "id":"bkp_1",
                "name":"SnagPro_Backup_20261212_100000.zip",
                "createdTime":"2026-12-12T10:00:00Z",
                "size":"204800",
                "appProperties":{"reportsCount":"4","imagesCount":"12"}
              },
              {
                "id":"ignore_txt",
                "name":"notes.txt",
                "size":"10"
              }
            ]
          }"""
        )
    )

    val list = client.listBackups("tok", "backups_folder_1")
    assertEquals(1, list.size)
    assertEquals("bkp_1", list[0].id)
    assertEquals(4, list[0].reportsCount)
    assertEquals(12, list[0].imagesCount)
    assertEquals(204800L, list[0].sizeBytes)

    server.enqueue(MockResponse().setBody("ZIP_BINARY_PAYLOAD"))
    val outFile = File(tempFolder.root, "downloaded.zip")
    client.downloadFile("tok", "bkp_1", outFile)
    assertEquals("ZIP_BINARY_PAYLOAD", outFile.readText())
  }

  @Test
  fun unauthorizedResponse_throwsDriveApiExceptionWithIsAuthError() = runTest {
    server.enqueue(MockResponse().setResponseCode(401).setBody("Unauthorized"))
    var caught: DriveApiException? = null
    try {
      client.listBackups("expired_tok", "backups_folder_1")
    } catch (e: DriveApiException) {
      caught = e
    }
    assertEquals(401, caught?.httpCode)
    assertEquals(true, caught?.isAuthError)
  }
}
