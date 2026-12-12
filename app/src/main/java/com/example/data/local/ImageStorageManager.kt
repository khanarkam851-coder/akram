package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class StoredImageMetadata(
  val filePath: String,
  val sha256: String,
  val width: Int,
  val height: Int,
  val sizeBytes: Long,
)

class ImageStorageManager(private val context: Context) {

  private val rootDir: File
    get() = File(context.filesDir, "inspection_images").apply { mkdirs() }

  suspend fun compressAndSaveUri(
    uri: Uri,
    reportId: String,
    imageId: String,
    maxDimension: Int = 1280,
    jpegQuality: Int = 80,
  ): StoredImageMetadata? =
    withContext(Dispatchers.IO) {
      val bytes =
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
          }
          .getOrNull() ?: return@withContext null
      if (bytes.isEmpty()) return@withContext null

      val orientation =
        runCatching {
            bytes.inputStream().use { stream ->
              ExifInterface(stream)
                .getAttributeInt(
                  ExifInterface.TAG_ORIENTATION,
                  ExifInterface.ORIENTATION_NORMAL,
                )
            }
          }
          .getOrDefault(ExifInterface.ORIENTATION_NORMAL)

      compressAndSaveBytes(
        rawBytes = bytes,
        orientation = orientation,
        reportId = reportId,
        imageId = imageId,
        maxDimension = maxDimension,
        jpegQuality = jpegQuality,
      )
    }

  suspend fun compressAndSaveFile(
    sourceFile: File,
    reportId: String,
    imageId: String,
    maxDimension: Int = 1280,
    jpegQuality: Int = 80,
  ): StoredImageMetadata? =
    withContext(Dispatchers.IO) {
      if (!sourceFile.exists() || sourceFile.length() == 0L) return@withContext null
      val bytes = runCatching { sourceFile.readBytes() }.getOrNull() ?: return@withContext null
      val orientation =
        runCatching {
            ExifInterface(sourceFile.absolutePath)
              .getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
              )
          }
          .getOrDefault(ExifInterface.ORIENTATION_NORMAL)

      compressAndSaveBytes(
        rawBytes = bytes,
        orientation = orientation,
        reportId = reportId,
        imageId = imageId,
        maxDimension = maxDimension,
        jpegQuality = jpegQuality,
      )
    }

  suspend fun saveVerifiedRestoreBytes(
    jpegBytes: ByteArray,
    reportId: String,
    imageId: String,
    expectedSha256: String?,
  ): StoredImageMetadata? =
    withContext(Dispatchers.IO) {
      if (jpegBytes.isEmpty()) return@withContext null
      val actualHash = sha256Hex(jpegBytes)
      if (!expectedSha256.isNullOrBlank() && !actualHash.equals(expectedSha256, ignoreCase = true)) {
        return@withContext null
      }
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

      val reportDir = File(rootDir, sanitizeSegment(reportId)).apply { mkdirs() }
      val destFile = File(reportDir, "${sanitizeSegment(imageId)}.jpg")
      destFile.writeBytes(jpegBytes)
      StoredImageMetadata(
        filePath = destFile.absolutePath,
        sha256 = actualHash,
        width = bounds.outWidth,
        height = bounds.outHeight,
        sizeBytes = destFile.length(),
      )
    }

  fun deleteImageFile(filePath: String?) {
    if (filePath.isNullOrBlank()) return
    runCatching {
      val file = File(filePath)
      val canonicalRoot = rootDir.canonicalPath
      if (file.canonicalPath.startsWith(canonicalRoot + File.separator) && file.exists()) {
        file.delete()
      }
    }
  }

  fun deleteReportImagesDir(reportId: String) {
    runCatching {
      val dir = File(rootDir, sanitizeSegment(reportId))
      val canonicalRoot = rootDir.canonicalPath
      if (dir.canonicalPath.startsWith(canonicalRoot + File.separator) && dir.exists()) {
        dir.deleteRecursively()
      }
    }
  }

  private fun compressAndSaveBytes(
    rawBytes: ByteArray,
    orientation: Int,
    reportId: String,
    imageId: String,
    maxDimension: Int,
    jpegQuality: Int,
  ): StoredImageMetadata? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (
      bounds.outWidth / sampleSize > maxDimension * 2 ||
        bounds.outHeight / sampleSize > maxDimension * 2
    ) {
      sampleSize *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
      ?: return null

    val rotated = applyExifOrientation(decoded, orientation)
    if (rotated !== decoded) decoded.recycle()

    val scale = minOf(1f, maxDimension.toFloat() / maxOf(rotated.width, rotated.height).toFloat())
    val targetW = maxOf(1, (rotated.width * scale).toInt())
    val targetH = maxOf(1, (rotated.height * scale).toInt())

    val finalBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(finalBitmap)
    canvas.drawColor(Color.WHITE)
    val scaled =
      if (targetW != rotated.width || targetH != rotated.height) {
        Bitmap.createScaledBitmap(rotated, targetW, targetH, true)
      } else {
        rotated
      }
    canvas.drawBitmap(scaled, 0f, 0f, null)
    if (scaled !== rotated) scaled.recycle()
    rotated.recycle()

    val outStream = ByteArrayOutputStream()
    finalBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, outStream)
    val jpegBytes = outStream.toByteArray()
    val w = finalBitmap.width
    val h = finalBitmap.height
    finalBitmap.recycle()

    val reportDir = File(rootDir, sanitizeSegment(reportId)).apply { mkdirs() }
    val destFile = File(reportDir, "${sanitizeSegment(imageId)}.jpg")
    destFile.writeBytes(jpegBytes)

    return StoredImageMetadata(
      filePath = destFile.absolutePath,
      sha256 = sha256Hex(jpegBytes),
      width = w,
      height = h,
      sizeBytes = destFile.length(),
    )
  }

  private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.postRotate(90f)
        matrix.preScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.postRotate(270f)
        matrix.preScale(-1f, 1f)
      }
      else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
  }

  private fun sanitizeSegment(raw: String): String =
    raw.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "item" }

  companion object {
    fun sha256Hex(bytes: ByteArray): String {
      val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
      return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256File(file: File): String {
      val md = MessageDigest.getInstance("SHA-256")
      FileInputStream(file).use { fis ->
        val buf = ByteArray(8192)
        var read = fis.read(buf)
        while (read != -1) {
          md.update(buf, 0, read)
          read = fis.read(buf)
        }
      }
      return md.digest().joinToString("") { "%02x".format(it) }
    }
  }
}
