package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.ui.PdfPreviewUiState
import com.example.ui.theme.SnagBlue
import com.example.ui.theme.SnagEmerald
import com.example.ui.theme.SnagNavy
import com.example.ui.theme.SnagRose
import com.example.ui.theme.SnagSky
import java.io.File
import java.io.FileInputStream

@Composable
fun PdfPreviewScreen(
  reportId: String,
  uiState: PdfPreviewUiState,
  onGeneratePdf: () -> Unit,
  onUploadToDrive: () -> Unit,
  onNotifyMessage: (String) -> Unit,
  onNavigateBack: () -> Unit,
) {
  val context = LocalContext.current
  val uriHandler = LocalUriHandler.current

  LaunchedEffect(reportId) { onGeneratePdf() }

  val readyState = uiState as? PdfPreviewUiState.Ready

  val saveDocumentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) {
      destUri ->
      val pdfFile = readyState?.pdfResult?.file
      if (destUri != null && pdfFile != null && pdfFile.exists()) {
        runCatching {
            context.contentResolver.openOutputStream(destUri)?.use { out ->
              FileInputStream(pdfFile).use { input -> input.copyTo(out) }
            } ?: error("Cannot write to selected destination")
          }
          .onSuccess { onNotifyMessage("Saved PDF copy to device storage") }
          .onFailure { onNotifyMessage("Save failed: ${it.localizedMessage}") }
      }
    }

  fun sharePdfFile(file: File, fileName: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent =
          Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        context.startActivity(Intent.createChooser(shareIntent, "Share Inspection Report PDF"))
      }
      .onFailure { onNotifyMessage("Share failed: ${it.localizedMessage}") }
  }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      Surface(color = SnagNavy, tonalElevation = 4.dp) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .windowInsetsPadding(WindowInsets.statusBars)
              .padding(horizontal = 8.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.testTag("pdf_preview_back"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back to editor",
              tint = Color.White,
            )
          }

          Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(
              text = "A4 PDF Report Preview",
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              fontWeight = FontWeight.Bold,
            )
            if (readyState != null) {
              Text(
                text =
                  "${readyState.pdfResult.fileName} • ${readyState.pdfResult.pageCount} page(s)",
                style = MaterialTheme.typography.labelSmall,
                color = SnagSky,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          IconButton(
            onClick = onGeneratePdf,
            modifier = Modifier.testTag("pdf_regenerate_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Refresh,
              contentDescription = "Regenerate PDF",
              tint = Color.White,
            )
          }
        }
      }
    },
    bottomBar = {
      if (readyState != null) {
        Surface(
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 8.dp,
          shadowElevation = 8.dp,
        ) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilledTonalButton(
              onClick = onUploadToDrive,
              enabled = !readyState.isUploadingToDrive,
              modifier = Modifier.weight(1f).testTag("pdf_upload_drive_button"),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
            ) {
              if (readyState.isUploadingToDrive) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              } else {
                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
              }
              Spacer(Modifier.width(6.dp))
              Text("Drive", maxLines = 1)
            }

            OutlinedButton(
              onClick = { saveDocumentLauncher.launch(readyState.pdfResult.fileName) },
              modifier = Modifier.weight(1f).testTag("pdf_save_button"),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
            ) {
              Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Save PDF", maxLines = 1)
            }

            Button(
              onClick = {
                sharePdfFile(readyState.pdfResult.file, readyState.pdfResult.fileName)
              },
              colors = ButtonDefaults.buttonColors(containerColor = SnagBlue),
              modifier = Modifier.weight(1f).testTag("pdf_share_button"),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
            ) {
              Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Share", maxLines = 1)
            }
          }
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.Center,
    ) {
      when (uiState) {
        PdfPreviewUiState.Idle,
        PdfPreviewUiState.Loading -> {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            CircularProgressIndicator()
            Text(
              text = "Rendering A4 inspection report...",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        is PdfPreviewUiState.Error -> {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp),
          ) {
            Icon(
              imageVector = Icons.Default.ErrorOutline,
              contentDescription = null,
              tint = SnagRose,
              modifier = Modifier.size(48.dp),
            )
            Text(
              text = uiState.message,
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Button(onClick = onGeneratePdf) { Text("Retry PDF Generation") }
          }
        }

        is PdfPreviewUiState.Ready -> {
          Column(modifier = Modifier.fillMaxSize()) {
            if (!uiState.driveMessage.isNullOrBlank()) {
              Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = uiState.driveMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                  )
                  val link = uiState.driveWebLink
                  if (!link.isNullOrBlank()) {
                    TextButton(onClick = { runCatching { uriHandler.openUri(link) } }) {
                      Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                      )
                      Spacer(Modifier.width(4.dp))
                      Text("Open")
                    }
                  }
                }
              }
            }

            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(16.dp),
              verticalArrangement = Arrangement.spacedBy(16.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              itemsIndexed(uiState.pageBitmaps) { index, bitmap ->
                Column(
                  modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "PAGE ${index + 1} OF ${uiState.pageBitmaps.size}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "${uiState.pdfResult.sizeBytes / 1024} KB",
                      style = MaterialTheme.typography.labelSmall,
                      color = SnagEmerald,
                    )
                  }

                  Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Image(
                      bitmap = bitmap.asImageBitmap(),
                      contentDescription = "PDF Page ${index + 1}",
                      contentScale = ContentScale.FillWidth,
                      modifier =
                        Modifier.fillMaxWidth()
                          .background(Color.White)
                          .aspectRatio(
                            if (bitmap.height > 0) bitmap.width.toFloat() / bitmap.height.toFloat()
                            else 595f / 842f
                          ),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
