package com.example.cloud

import com.example.data.local.InspectionImageEntity
import com.example.pdf.GeneratedPdfResult
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class DriveFolderStructure(
  val rootId: String,
  val pdfReportsId: String,
  val appBackupsId: String,
  val inspectionImagesId: String,
)

data class DriveUploadedFile(
  val id: String,
  val name: String,
  val webViewLink: String?,
)

data class DriveBackupItem(
  val id: String,
  val name: String,
  val createdTime: String,
  val sizeBytes: Long,
  val reportsCount: Int,
  val imagesCount: Int,
)

class DriveApiException(
  val httpCode: Int,
  override val message: String,
) : IOException(message) {
  val isAuthError: Boolean get() = httpCode == 401
}

@JsonClass(generateAdapter = true)
internal data class DriveFileListResponse(
  val files: List<DriveFileItemDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
internal data class DriveFileItemDto(
  val id: String,
  val name: String = "",
  val mimeType: String? = null,
  val createdTime: String? = null,
  val size: String? = null,
  val trashed: Boolean? = null,
  val webViewLink: String? = null,
  val appProperties: Map<String, String>? = null,
)

@JsonClass(generateAdapter = true)
internal data class DriveFileMetadataRequest(
  val name: String,
  val mimeType: String? = null,
  val parents: List<String>? = null,
  val appProperties: Map<String, String>? = null,
)

class GoogleDriveApiClient(
  private val baseUrl: String = "https://www.googleapis.com",
  private val httpClient: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(25, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .writeTimeout(90, TimeUnit.SECONDS)
      .build(),
) {
  private val moshi = Moshi.Builder().build()
  private val listAdapter = moshi.adapter(DriveFileListResponse::class.java)
  private val itemAdapter = moshi.adapter(DriveFileItemDto::class.java)
  private val metaAdapter = moshi.adapter(DriveFileMetadataRequest::class.java)

  companion object {
    private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    const val ROOT_FOLDER_NAME = "SnagPro"
    const val PDF_FOLDER_NAME = "PDF Reports"
    const val BACKUPS_FOLDER_NAME = "App Backups"
    const val IMAGES_FOLDER_NAME = "Inspection Images"
  }

  suspend fun ensureFolderStructure(accessToken: String): DriveFolderStructure =
    withContext(Dispatchers.IO) {
      val rootId = findOrCreateFolder(accessToken, ROOT_FOLDER_NAME, parentId = "root")
      val pdfId = findOrCreateFolder(accessToken, PDF_FOLDER_NAME, parentId = rootId)
      val backupsId = findOrCreateFolder(accessToken, BACKUPS_FOLDER_NAME, parentId = rootId)
      val imagesId = findOrCreateFolder(accessToken, IMAGES_FOLDER_NAME, parentId = rootId)
      DriveFolderStructure(
        rootId = rootId,
        pdfReportsId = pdfId,
        appBackupsId = backupsId,
        inspectionImagesId = imagesId,
      )
    }

  suspend fun uploadOrUpdatePdf(
    accessToken: String,
    pdfFolderId: String,
    pdfResult: GeneratedPdfResult,
    existingFileId: String?,
    existingContentHash: String?,
    reportId: String,
  ): DriveUploadedFile =
    withContext(Dispatchers.IO) {
      if (!existingFileId.isNullOrBlank() && existingContentHash == pdfResult.sha256) {
        val active = getFileIfNotTrashed(accessToken, existingFileId)
        if (active != null) {
          return@withContext DriveUploadedFile(
            id = active.id,
            name = active.name.ifBlank { pdfResult.fileName },
            webViewLink = active.webViewLink,
          )
        }
      }

      val pdfBytes = pdfResult.file.readBytes()
      val props = mapOf("snagproReportId" to reportId, "sha256" to pdfResult.sha256)

      if (!existingFileId.isNullOrBlank() && getFileIfNotTrashed(accessToken, existingFileId) != null) {
        val metadata = DriveFileMetadataRequest(name = pdfResult.fileName, appProperties = props)
        return@withContext multipartUpload(
          accessToken = accessToken,
          method = "PATCH",
          url = "$baseUrl/upload/drive/v3/files/$existingFileId?uploadType=multipart&fields=id,name,webViewLink",
          metadata = metadata,
          contentMimeType = "application/pdf",
          fileBytes = pdfBytes,
        )
      }

      val metadata =
        DriveFileMetadataRequest(
          name = pdfResult.fileName,
          parents = listOf(pdfFolderId),
          appProperties = props,
        )
      multipartUpload(
        accessToken = accessToken,
        method = "POST",
        url = "$baseUrl/upload/drive/v3/files?uploadType=multipart&fields=id,name,webViewLink",
        metadata = metadata,
        contentMimeType = "application/pdf",
        fileBytes = pdfBytes,
      )
    }

  suspend fun uploadOrReuseImage(
    accessToken: String,
    imagesFolderId: String,
    image: InspectionImageEntity,
  ): String =
    withContext(Dispatchers.IO) {
      if (!image.driveFileId.isNullOrBlank()) {
        val active = getFileIfNotTrashed(accessToken, image.driveFileId)
        if (active != null) return@withContext active.id
      }

      val query =
        "'$imagesFolderId' in parents and trashed = false and appProperties has { key='snagproImageId' and value='${escapeQueryValue(image.id)}' }"
      val existing = queryFiles(accessToken, query, fields = "files(id,name,trashed)")
      if (existing.isNotEmpty()) {
        return@withContext existing.first().id
      }

      val file = File(image.localFilePath)
      val bytes = file.readBytes()
      val metadata =
        DriveFileMetadataRequest(
          name = "${image.reportId}_${image.id}.jpg",
          parents = listOf(imagesFolderId),
          appProperties =
            mapOf(
              "snagproImageId" to image.id,
              "snagproReportId" to image.reportId,
              "sha256" to image.sha256,
            ),
        )
      val uploaded =
        multipartUpload(
          accessToken = accessToken,
          method = "POST",
          url = "$baseUrl/upload/drive/v3/files?uploadType=multipart&fields=id,name,webViewLink",
          metadata = metadata,
          contentMimeType = "image/jpeg",
          fileBytes = bytes,
        )
      uploaded.id
    }

  suspend fun uploadBackupZip(
    accessToken: String,
    backupsFolderId: String,
    zipFile: File,
    fileName: String,
    reportsCount: Int,
    imagesCount: Int,
  ): DriveUploadedFile =
    withContext(Dispatchers.IO) {
      val bytes = zipFile.readBytes()
      val metadata =
        DriveFileMetadataRequest(
          name = fileName,
          parents = listOf(backupsFolderId),
          appProperties =
            mapOf(
              "snagproBackup" to "true",
              "reportsCount" to reportsCount.toString(),
              "imagesCount" to imagesCount.toString(),
            ),
        )
      multipartUpload(
        accessToken = accessToken,
        method = "POST",
        url = "$baseUrl/upload/drive/v3/files?uploadType=multipart&fields=id,name,webViewLink",
        metadata = metadata,
        contentMimeType = "application/zip",
        fileBytes = bytes,
      )
    }

  suspend fun listBackups(accessToken: String, backupsFolderId: String): List<DriveBackupItem> =
    withContext(Dispatchers.IO) {
      val q = "'$backupsFolderId' in parents and trashed = false"
      val items =
        queryFiles(
          accessToken = accessToken,
          q = q,
          fields = "files(id,name,createdTime,size,appProperties)",
          orderBy = "createdTime desc",
        )
      items
        .filter { it.name.endsWith(".zip", ignoreCase = true) }
        .map { dto ->
          DriveBackupItem(
            id = dto.id,
            name = dto.name,
            createdTime = dto.createdTime ?: "",
            sizeBytes = dto.size?.toLongOrNull() ?: 0L,
            reportsCount = dto.appProperties?.get("reportsCount")?.toIntOrNull() ?: 0,
            imagesCount = dto.appProperties?.get("imagesCount")?.toIntOrNull() ?: 0,
          )
        }
    }

  suspend fun downloadFile(accessToken: String, fileId: String, destFile: File): File =
    withContext(Dispatchers.IO) {
      destFile.parentFile?.mkdirs()
      val url = "$baseUrl/drive/v3/files/$fileId?alt=media"
      val req = Request.Builder().url(url).header("Authorization", "Bearer $accessToken").get().build()
      httpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
          throw DriveApiException(resp.code, "Drive download failed (${resp.code})")
        }
        val body = resp.body ?: throw DriveApiException(resp.code, "Empty response body")
        FileOutputStream(destFile).use { fos -> body.byteStream().copyTo(fos) }
      }
      destFile
    }

  private fun findOrCreateFolder(accessToken: String, name: String, parentId: String): String {
    val q =
      "name = '${escapeQueryValue(name)}' and mimeType = '$FOLDER_MIME' and '$parentId' in parents and trashed = false"
    val existing = queryFiles(accessToken, q, fields = "files(id,name)")
    if (existing.isNotEmpty()) return existing.first().id

    val meta =
      DriveFileMetadataRequest(
        name = name,
        mimeType = FOLDER_MIME,
        parents = listOf(parentId),
      )
    val json = metaAdapter.toJson(meta)
    val req =
      Request.Builder()
        .url("$baseUrl/drive/v3/files?fields=id,name")
        .header("Authorization", "Bearer $accessToken")
        .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()

    httpClient.newCall(req).execute().use { resp ->
      val bodyStr = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw DriveApiException(resp.code, "Failed to create folder '$name': ${resp.code}")
      }
      val dto =
        itemAdapter.fromJson(bodyStr)
          ?: throw DriveApiException(resp.code, "Invalid folder creation response")
      return dto.id
    }
  }

  private fun getFileIfNotTrashed(accessToken: String, fileId: String): DriveFileItemDto? {
    val req =
      Request.Builder()
        .url("$baseUrl/drive/v3/files/$fileId?fields=id,name,trashed,webViewLink")
        .header("Authorization", "Bearer $accessToken")
        .get()
        .build()
    httpClient.newCall(req).execute().use { resp ->
      if (resp.code == 404) return null
      if (!resp.isSuccessful) {
        throw DriveApiException(resp.code, "Failed checking Drive file (${resp.code})")
      }
      val dto = itemAdapter.fromJson(resp.body?.string().orEmpty()) ?: return null
      return if (dto.trashed == true) null else dto
    }
  }

  private fun queryFiles(
    accessToken: String,
    q: String,
    fields: String,
    orderBy: String? = null,
  ): List<DriveFileItemDto> {
    val urlBuilder =
      "$baseUrl/drive/v3/files".toHttpUrl().newBuilder()
        .addQueryParameter("q", q)
        .addQueryParameter("fields", fields)
        .addQueryParameter("spaces", "drive")
        .addQueryParameter("pageSize", "100")
    if (!orderBy.isNullOrBlank()) {
      urlBuilder.addQueryParameter("orderBy", orderBy)
    }

    val req =
      Request.Builder()
        .url(urlBuilder.build())
        .header("Authorization", "Bearer $accessToken")
        .get()
        .build()
    httpClient.newCall(req).execute().use { resp ->
      val bodyStr = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw DriveApiException(resp.code, "Drive query failed (${resp.code})")
      }
      return listAdapter.fromJson(bodyStr)?.files ?: emptyList()
    }
  }

  private fun multipartUpload(
    accessToken: String,
    method: String,
    url: String,
    metadata: DriveFileMetadataRequest,
    contentMimeType: String,
    fileBytes: ByteArray,
  ): DriveUploadedFile {
    val boundary = "snagpro_${UUID.randomUUID().toString().replace("-", "")}"
    val metaJson = metaAdapter.toJson(metadata)

    val payload = java.io.ByteArrayOutputStream()
    payload.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
    payload.write(metaJson.toByteArray(Charsets.UTF_8))
    payload.write("\r\n--$boundary\r\nContent-Type: $contentMimeType\r\n\r\n".toByteArray())
    payload.write(fileBytes)
    payload.write("\r\n--$boundary--\r\n".toByteArray())

    val mediaType = "multipart/related; boundary=$boundary".toMediaTypeOrNull()
    val body = payload.toByteArray().toRequestBody(mediaType)

    val reqBuilder =
      Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $accessToken")
    if (method == "PATCH") reqBuilder.patch(body) else reqBuilder.post(body)

    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
      val respBody = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw DriveApiException(resp.code, "Drive upload failed (${resp.code})")
      }
      val dto =
        itemAdapter.fromJson(respBody)
          ?: throw DriveApiException(resp.code, "Invalid upload response from Drive")
      return DriveUploadedFile(
        id = dto.id,
        name = dto.name.ifBlank { metadata.name },
        webViewLink = dto.webViewLink,
      )
    }
  }

  private fun escapeQueryValue(value: String): String =
    value.replace("\\", "\\\\").replace("'", "\\'")
}
