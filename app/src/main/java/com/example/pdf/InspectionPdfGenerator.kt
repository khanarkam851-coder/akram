package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.local.ImageStorageManager
import com.example.data.local.ReportWithDetails
import com.example.data.local.SnagProDefaults
import com.example.data.local.buildPdfFileName
import com.example.data.local.formatDateDdMmYyyy
import com.example.data.local.formatUnitLabel
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GeneratedPdfResult(
  val file: File,
  val fileName: String,
  val pageCount: Int,
  val sha256: String,
  val sizeBytes: Long,
)

class InspectionPdfGenerator(private val context: Context) {

  companion object {
    const val PAGE_WIDTH = 595 // A4 Portrait points (72 dpi)
    const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 30f
    private const val MARGIN_TOP = 28f
    private const val MARGIN_BOTTOM = 36f
    private const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN_X * 2f

    private val COLOR_DARK = Color.rgb(9, 13, 22)
    private val COLOR_MUTED = Color.rgb(89, 102, 122)
    private val COLOR_BLUE = Color.rgb(37, 99, 235)
    private val COLOR_BG = Color.rgb(247, 250, 252)
    private val COLOR_BORDER = Color.rgb(203, 213, 225)
  }

  suspend fun generatePdf(details: ReportWithDetails): GeneratedPdfResult =
    withContext(Dispatchers.IO) {
      val report = details.report
      val fileName = buildPdfFileName(report)
      val outDir = File(context.filesDir, "pdfs").apply { mkdirs() }
      val outFile = File(outDir, "${report.id}.pdf")

      val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK }
      val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_BG
        style = Paint.Style.FILL
      }
      val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
      }
      val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_BORDER
        style = Paint.Style.STROKE
        strokeWidth = 0.9f
      }
      val darkStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_DARK
        style = Paint.Style.STROKE
        strokeWidth = 0.7f
      }
      val headerDividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_DARK
        strokeWidth = 2f
      }
      val sectionDividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_BORDER
        strokeWidth = 1.2f
      }

      fun makeTextPaint(size: Float, bold: Boolean, color: Int): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
          textSize = size
          this.color = color
          typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

      fun buildStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
          .setAlignment(Layout.Alignment.ALIGN_NORMAL)
          .setLineSpacing(2f, 1.0f)
          .setIncludePad(false)
          .build()

      val site = report.siteName.trim()
      val unitLabel = formatUnitLabel(report.unitType, report.unitNo)
      val technician = report.inspectorName.trim().ifBlank { SnagProDefaults.DEFAULT_TECHNICIAN }
      val headline =
        listOf(site.ifBlank { "Equipment Inspection" }, unitLabel)
          .filter { it.isNotEmpty() }
          .joinToString(" - ")
      val dateText = "Date: ${formatDateDdMmYyyy(report.inspectionDate)}"

      val pagesOps = mutableListOf<MutableList<(Canvas) -> Unit>>()
      var currentOps = mutableListOf<(Canvas) -> Unit>()
      var y = MARGIN_TOP

      fun drawTopHeader(ops: MutableList<(Canvas) -> Unit>) {
        val kickerPaint = makeTextPaint(8.5f, bold = true, COLOR_BLUE)
        val titlePaint = makeTextPaint(15f, bold = true, COLOR_DARK)
        val datePaint = makeTextPaint(9.5f, bold = false, COLOR_MUTED)

        val dateWidth = datePaint.measureText(dateText)
        val maxTitleWidth = (CONTENT_WIDTH - dateWidth - 16f).toInt().coerceAtLeast(120)
        val titleLayout = buildStaticLayout(headline, titlePaint, maxTitleWidth)

        var headerY = MARGIN_TOP
        ops.add { c -> c.drawText("EQUIPMENT INSPECTION REPORT", MARGIN_X, headerY + 9f, kickerPaint) }
        headerY += 15f
        val titleTop = headerY
        ops.add { c ->
          c.save()
          c.translate(MARGIN_X, titleTop)
          titleLayout.draw(c)
          c.restore()
          c.drawText(dateText, PAGE_WIDTH - MARGIN_X - dateWidth, titleTop + 12f, datePaint)
        }
        headerY += maxOf(20f, titleLayout.height.toFloat()) + 6f
        val dividerY = headerY
        ops.add { c -> c.drawLine(MARGIN_X, dividerY, PAGE_WIDTH - MARGIN_X, dividerY, headerDividerPaint) }
        y = dividerY + 14f
      }

      fun startNewPage() {
        if (currentOps.isNotEmpty()) {
          pagesOps.add(currentOps)
        }
        currentOps = mutableListOf()
        drawTopHeader(currentOps)
      }

      fun ensureSpace(neededHeight: Float) {
        if (y + neededHeight > PAGE_HEIGHT - MARGIN_BOTTOM) {
          startNewPage()
        }
      }

      // =========================================================================
      // PAGE 1: HEADER + EQUIPMENT SUMMARY + NAMEPLATE + SCOPE OF WORK
      // =========================================================================
      drawTopHeader(currentOps)

      val metaH = 140f
      val metaTop = y
      val leftW = CONTENT_WIDTH * 0.57f
      val rightX = MARGIN_X + leftW + 12f
      val rightW = CONTENT_WIDTH - leftW - 22f
      val labelPaint = makeTextPaint(8.5f, bold = true, COLOR_MUTED)
      val valPaint = makeTextPaint(9.8f, bold = true, COLOR_DARK)
      val blueValPaint = makeTextPaint(9.8f, bold = true, COLOR_BLUE)
      val obsList = details.orderedObservationsWithImages

      currentOps.add { c ->
        val box = RectF(MARGIN_X, metaTop, MARGIN_X + CONTENT_WIDTH, metaTop + metaH)
        c.drawRect(box, bgPaint)
        c.drawRect(box, borderPaint)
        c.drawLine(MARGIN_X + leftW, metaTop + 10f, MARGIN_X + leftW, metaTop + metaH - 10f, borderPaint)
      }

      val kvRows =
        listOf(
          "SITE NAME:" to site.ifBlank { "-" },
          "UNIT TYPE:" to report.unitType.trim().ifBlank { "-" },
          "UNIT:" to unitLabel.ifBlank { "-" },
          "TECHNICIAN:" to technician,
          "OBSERVATIONS:" to obsList.size.toString(),
        )

      var rowY = metaTop + 21f
      kvRows.forEachIndexed { idx, (label, value) ->
        val drawY = rowY
        val p = if (idx == kvRows.lastIndex) blueValPaint else valPaint
        val valLayout = buildStaticLayout(value, p, (leftW - 108f).toInt())
        currentOps.add { c ->
          c.drawText(label, MARGIN_X + 12f, drawY, labelPaint)
          c.save()
          c.translate(MARGIN_X + 102f, drawY - 9f)
          valLayout.draw(c)
          c.restore()
          if (idx < kvRows.lastIndex) {
            c.drawLine(MARGIN_X + 12f, drawY + 8f, MARGIN_X + leftW - 8f, drawY + 8f, borderPaint)
          }
        }
        rowY += 24f
      }

      val npBoxTop = metaTop + 25f
      val npBoxH = metaH - 35f
      val npImage = details.nameplateImage
      currentOps.add { c ->
        c.drawText("UNIT NAMEPLATE", rightX, metaTop + 18f, labelPaint)
        val frame = RectF(rightX, npBoxTop, rightX + rightW, npBoxTop + npBoxH)
        c.drawRect(frame, whitePaint)
        c.drawRect(frame, borderPaint)
        if (npImage != null && File(npImage.localFilePath).exists()) {
          drawBitmapFitted(c, npImage.localFilePath, rightX + 3f, npBoxTop + 3f, rightW - 6f, npBoxH - 6f)
        } else {
          val emptyPaint = makeTextPaint(8.5f, bold = false, COLOR_MUTED)
          val msg = "No nameplate attached"
          val mw = emptyPaint.measureText(msg)
          c.drawText(msg, rightX + (rightW - mw) / 2f, npBoxTop + npBoxH / 2f + 3f, emptyPaint)
        }
      }

      y = metaTop + metaH + 18f

      // SCOPE OF WORK
      val sectionTitlePaint = makeTextPaint(10f, bold = true, COLOR_DARK)
      val bodyPaint = makeTextPaint(10f, bold = false, COLOR_DARK)
      val bodyBoldPaint = makeTextPaint(10f, bold = true, COLOR_DARK)

      fun drawSectionHeading(title: String) {
        ensureSpace(28f)
        val top = y
        currentOps.add { c ->
          c.drawText(title, MARGIN_X, top + 9f, sectionTitlePaint)
          c.drawLine(MARGIN_X, top + 14f, PAGE_WIDTH - MARGIN_X, top + 14f, sectionDividerPaint)
        }
        y = top + 24f
      }

      drawSectionHeading("SCOPE OF WORK")
      if (obsList.isEmpty()) {
        val emptyTop = y
        currentOps.add { c ->
          c.drawText("No scope items recorded.", MARGIN_X + 4f, emptyTop + 10f, makeTextPaint(9.5f, false, COLOR_MUTED))
        }
        y += 18f
      } else {
        obsList.forEachIndexed { idx, item ->
          val desc = item.observation.description.trim().ifBlank { "(No description entered)" }
          val scopeLayout = buildStaticLayout("${idx + 1}. $desc", bodyPaint, (CONTENT_WIDTH - 8f).toInt())
          val h = scopeLayout.height.toFloat()
          ensureSpace(h + 6f)
          val drawTop = y
          currentOps.add { c ->
            c.save()
            c.translate(MARGIN_X + 4f, drawTop)
            scopeLayout.draw(c)
            c.restore()
          }
          y += h + 6f
        }
      }

      // =========================================================================
      // PAGE 2+: OBSERVATIONS, PARAMETER & ALARM HISTORY, PARTS REQUIRED
      // =========================================================================
      val activeObs = obsList.filter { it.observation.description.isNotBlank() || it.images.isNotEmpty() }
      val paramImages = details.parameterHistoryImages.filter { File(it.localFilePath).exists() }
      val partsText = report.partsRequiredText.trim()

      fun drawPhotoGrid(imagePaths: List<String>) {
        if (imagePaths.isEmpty()) return
        val colGap = 10f
        val cellW = (CONTENT_WIDTH - colGap) / 2f
        val cellH = 190f

        for (i in imagePaths.indices step 2) {
          ensureSpace(cellH + 10f)
          val rowTop = y
          val leftPath = imagePaths[i]
          val rightPath = imagePaths.getOrNull(i + 1)
          currentOps.add { c ->
            val leftRect = RectF(MARGIN_X, rowTop, MARGIN_X + cellW, rowTop + cellH)
            c.drawRect(leftRect, whitePaint)
            c.drawRect(leftRect, darkStrokePaint)
            drawBitmapFitted(c, leftPath, MARGIN_X + 2f, rowTop + 2f, cellW - 4f, cellH - 4f)

            if (rightPath != null) {
              val rx = MARGIN_X + cellW + colGap
              val rightRect = RectF(rx, rowTop, rx + cellW, rowTop + cellH)
              c.drawRect(rightRect, whitePaint)
              c.drawRect(rightRect, darkStrokePaint)
              drawBitmapFitted(c, rightPath, rx + 2f, rowTop + 2f, cellW - 4f, cellH - 4f)
            }
          }
          y = rowTop + cellH + 10f
        }
      }

      if (activeObs.isNotEmpty() || paramImages.isNotEmpty() || partsText.isNotEmpty()) {
        startNewPage()
      }

      if (activeObs.isNotEmpty()) {
        obsList.forEachIndexed { idx, obsWithImgs ->
          val desc = obsWithImgs.observation.description.trim()
          val paths = obsWithImgs.images.map { it.localFilePath }.filter { File(it).exists() }
          if (desc.isEmpty() && paths.isEmpty()) return@forEachIndexed

          val text = "${idx + 1}. ${desc.ifBlank { "Observation #${idx + 1}" }}"
          val obsLayout = buildStaticLayout(text, bodyBoldPaint, CONTENT_WIDTH.toInt())
          val firstRowMin = if (paths.isNotEmpty()) 198f else 0f
          ensureSpace(obsLayout.height + 10f + firstRowMin)

          val obsTop = y
          currentOps.add { c ->
            c.save()
            c.translate(MARGIN_X, obsTop)
            obsLayout.draw(c)
            c.restore()
          }
          y = obsTop + obsLayout.height + 8f

          if (paths.isNotEmpty()) {
            drawPhotoGrid(paths)
          }
          y += 8f
        }
      }

      if (paramImages.isNotEmpty()) {
        ensureSpace(220f)
        y += 4f
        drawSectionHeading("PARAMETER & ALARM HISTORY")
        drawPhotoGrid(paramImages.map { it.localFilePath })
        y += 6f
      }

      if (partsText.isNotEmpty()) {
        ensureSpace(54f)
        y += 4f
        drawSectionHeading("PARTS REQUIRED FOR REPAIR")
        val lines = partsText.split(Regex("\\r?\\n"))
        lines.forEach { rawLine ->
          val lineStr = rawLine.ifBlank { " " }
          val layout = buildStaticLayout(lineStr, bodyPaint, (CONTENT_WIDTH - 8f).toInt())
          ensureSpace(layout.height + 4f)
          val lineTop = y
          currentOps.add { c ->
            c.save()
            c.translate(MARGIN_X + 4f, lineTop)
            layout.draw(c)
            c.restore()
          }
          y = lineTop + layout.height + 4f
        }
        y += 8f
      }

      // =========================================================================
      // LAST PAGE CONTACT NOTE (PINNED AT BOTTOM DIRECTLY ABOVE Page X of Y)
      // =========================================================================
      val contactPaint = makeTextPaint(9.5f, bold = false, COLOR_DARK)
      val contactLayout =
        buildStaticLayout(SnagProDefaults.CONTACT_NOTE, contactPaint, (CONTENT_WIDTH - 24f).toInt())
      val contactBoxH = contactLayout.height + 18f
      val contactBoxTop = PAGE_HEIGHT - MARGIN_BOTTOM - contactBoxH - 6f

      if (y + 10f > contactBoxTop) {
        startNewPage()
      }

      currentOps.add { c ->
        val box = RectF(MARGIN_X, contactBoxTop, PAGE_WIDTH - MARGIN_X, contactBoxTop + contactBoxH)
        c.drawRect(box, bgPaint)
        c.drawRect(box, borderPaint)
        c.save()
        c.translate(MARGIN_X + 12f, contactBoxTop + 9f)
        contactLayout.draw(c)
        c.restore()
      }

      pagesOps.add(currentOps)

      // =========================================================================
      // PASS 2: RENDER ALL PAGES WITH EXACT "Page X of Y" FOOTER
      // =========================================================================
      val totalPages = pagesOps.size
      val footerPaint = makeTextPaint(9.5f, bold = false, COLOR_DARK)
      val pdf = PdfDocument()

      try {
        pagesOps.forEachIndexed { pageIdx, ops ->
          val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIdx + 1).create()
          val page = pdf.startPage(pageInfo)
          val canvas = page.canvas
          canvas.drawColor(Color.WHITE)
          ops.forEach { it(canvas) }

          val pageLabel = "Page ${pageIdx + 1} of $totalPages"
          val labelWidth = footerPaint.measureText(pageLabel)
          canvas.drawText(pageLabel, PAGE_WIDTH - MARGIN_X - labelWidth, PAGE_HEIGHT - 16f, footerPaint)
          pdf.finishPage(page)
        }

        FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }
      } finally {
        pdf.close()
      }

      val hash = ImageStorageManager.sha256File(outFile)
      GeneratedPdfResult(
        file = outFile,
        fileName = fileName,
        pageCount = totalPages,
        sha256 = hash,
        sizeBytes = outFile.length(),
      )
    }

  suspend fun renderPdfPagesToBitmaps(pdfFile: File, scale: Float = 2.0f): List<Bitmap> =
    withContext(Dispatchers.IO) {
      if (!pdfFile.exists()) return@withContext emptyList()
      val bitmaps = mutableListOf<Bitmap>()
      ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
          for (i in 0 until renderer.pageCount) {
            renderer.openPage(i).use { page ->
              val w = (page.width * scale).toInt().coerceAtLeast(1)
              val h = (page.height * scale).toInt().coerceAtLeast(1)
              val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
              bmp.eraseColor(Color.WHITE)
              page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              bitmaps.add(bmp)
            }
          }
        }
      }
      bitmaps
    }

  private fun drawBitmapFitted(
    canvas: Canvas,
    filePath: String,
    boxX: Float,
    boxY: Float,
    boxW: Float,
    boxH: Float,
  ) {
    val file = File(filePath)
    if (!file.exists()) return
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(filePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return

    val targetPxW = (boxW * 2.5f).toInt().coerceAtLeast(300)
    val targetPxH = (boxH * 2.5f).toInt().coerceAtLeast(300)
    var sample = 1
    while (bounds.outWidth / sample > targetPxW * 2 || bounds.outHeight / sample > targetPxH * 2) {
      sample *= 2
    }
    val bmp =
      BitmapFactory.decodeFile(filePath, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return

    try {
      val scale = minOf(boxW / bmp.width.toFloat(), boxH / bmp.height.toFloat())
      val dw = bmp.width * scale
      val dh = bmp.height * scale
      val dx = boxX + (boxW - dw) / 2f
      val dy = boxY + (boxH - dh) / 2f
      val dest = RectF(dx, dy, dx + dw, dy + dh)
      canvas.drawBitmap(bmp, null, dest, null)
    } finally {
      bmp.recycle()
    }
  }
}
