package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cloud.AuthSession
import com.example.data.local.AppSettings
import com.example.data.local.PendingSyncTaskEntity
import com.example.data.local.ReportWithDetails
import com.example.data.local.SyncStatus
import com.example.data.local.SyncTaskStatus
import com.example.data.local.formatDateDdMmYyyy
import com.example.data.local.formatUnitLabel
import com.example.ui.theme.SnagAmber
import com.example.ui.theme.SnagBlue
import com.example.ui.theme.SnagEmerald
import com.example.ui.theme.SnagEmeraldLight
import com.example.ui.theme.SnagNavy
import com.example.ui.theme.SnagRose
import com.example.ui.theme.SnagSky
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
  reports: List<ReportWithDetails>,
  settings: AppSettings,
  authSession: AuthSession,
  syncTasks: List<PendingSyncTaskEntity>,
  isOnline: Boolean,
  onNewInspection: () -> Unit,
  onOpenReport: (String) -> Unit,
  onPreviewReportPdf: (String) -> Unit,
  onDeleteReport: (String) -> Unit,
  onOpenDriveSync: () -> Unit,
  onOpenSettings: () -> Unit,
  onBackupNow: () -> Unit,
) {
  var searchQuery by remember { mutableStateOf("") }
  var pendingDeleteReport by remember { mutableStateOf<ReportWithDetails?>(null) }

  val filteredReports =
    remember(reports, searchQuery) {
      val q = searchQuery.trim().lowercase()
      if (q.isEmpty()) reports
      else {
        reports.filter { item ->
          val r = item.report
          r.siteName.lowercase().contains(q) ||
            r.unitType.lowercase().contains(q) ||
            r.unitNo.lowercase().contains(q) ||
            formatDateDdMmYyyy(r.inspectionDate).lowercase().contains(q) ||
            r.inspectorName.lowercase().contains(q)
        }
      }
    }

  val pendingCount =
    syncTasks.count { it.status == SyncTaskStatus.PENDING || it.status == SyncTaskStatus.FAILED }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      Surface(color = SnagNavy, shadowElevation = 6.dp) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .windowInsetsPadding(WindowInsets.statusBars)
              .padding(horizontal = 16.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Box(
              modifier =
                Modifier.size(38.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .background(Brush.linearGradient(listOf(SnagBlue, SnagSky))),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = "SP",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
              )
            }
            Column {
              Text(
                text = "SnagPro",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
              )
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Box(
                  modifier =
                    Modifier.size(7.dp)
                      .clip(CircleShape)
                      .background(if (isOnline) SnagEmeraldLight else SnagAmber)
                )
                Text(
                  text = if (isOnline) "Offline-First • Online" else "Offline Mode Ready",
                  color = if (isOnline) SnagEmeraldLight else Color(0xFFFCD34D),
                  style = MaterialTheme.typography.bodySmall,
                )
              }
            }
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = onOpenDriveSync,
              modifier = Modifier.size(48.dp).testTag("drive_sync_nav_button"),
            ) {
              Icon(
                imageVector =
                  if (authSession.isSignedIn) Icons.Default.CloudDone else Icons.Default.CloudOff,
                contentDescription = "Google Drive Sync",
                tint = if (authSession.isSignedIn) SnagEmeraldLight else Color(0xFF94A3B8),
              )
            }
            IconButton(
              onClick = onOpenSettings,
              modifier = Modifier.size(48.dp).testTag("settings_nav_button"),
            ) {
              Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "Application Settings",
                tint = Color.White,
              )
            }
          }
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .windowInsetsPadding(WindowInsets.navigationBars),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        item {
          // Hero Action & Status Summary Card
          Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = SnagNavy),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = "HVAC Equipment Inspection Report",
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                MetricPill(
                  label = "REPORTS",
                  value = reports.size.toString(),
                  modifier = Modifier.weight(1f),
                )
                MetricPill(
                  label = "SYNC QUEUE",
                  value = pendingCount.toString(),
                  modifier = Modifier.weight(1f),
                )
                MetricPill(
                  label = "LAST BACKUP",
                  value =
                    if (settings.lastBackupTimestamp > 0L) {
                      SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                        .format(Date(settings.lastBackupTimestamp))
                    } else {
                      "None"
                    },
                  modifier = Modifier.weight(1.25f),
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Button(
                  onClick = onNewInspection,
                  modifier =
                    Modifier.weight(1.3f).height(50.dp).testTag("new_inspection_button"),
                  shape = RoundedCornerShape(12.dp),
                  colors =
                    ButtonDefaults.buttonColors(
                      containerColor = SnagBlue,
                      contentColor = Color.White,
                    ),
                ) {
                  Icon(Icons.Default.Add, contentDescription = null)
                  Spacer(Modifier.width(6.dp))
                  Text("New Inspection", fontWeight = FontWeight.Bold)
                }

                FilledTonalButton(
                  onClick = {
                    if (authSession.isSignedIn) onBackupNow() else onOpenDriveSync()
                  },
                  modifier = Modifier.weight(1f).height(50.dp).testTag("dashboard_backup_button"),
                  shape = RoundedCornerShape(12.dp),
                  colors =
                    ButtonDefaults.filledTonalButtonColors(
                      containerColor = Color(0xFF064E3B),
                      contentColor = Color(0xFFA7F3D0),
                    ),
                ) {
                  Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(if (authSession.isSignedIn) "Backup" else "Drive", fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }

        item {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().testTag("search_reports_input"),
            placeholder = { Text("Search site, unit, date (DD-MM-YYYY)...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search reports") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
          )
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "SAVED REPORTS (${filteredReports.size})",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (authSession.isSignedIn) {
              Text(
                text = authSession.email,
                style = MaterialTheme.typography.bodySmall,
                color = SnagEmerald,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        if (filteredReports.isEmpty()) {
          item {
            Card(
              shape = RoundedCornerShape(16.dp),
              colors =
                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.Description,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(40.dp),
                )
                Text(
                  text =
                    if (reports.isEmpty()) "No inspection reports yet"
                    else "No reports match \"$searchQuery\"",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text = "Tap \"New Inspection\" to record equipment details, photos, and observations offline.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          items(filteredReports, key = { it.report.id }) { item ->
            SavedReportCard(
              item = item,
              onOpen = { onOpenReport(item.report.id) },
              onPreviewPdf = { onPreviewReportPdf(item.report.id) },
              onDelete = { pendingDeleteReport = item },
            )
          }
        }
      }
    }
  }

  pendingDeleteReport?.let { target ->
    val label =
      listOf(
          target.report.siteName.ifBlank { "Untitled Site" },
          formatUnitLabel(target.report.unitType, target.report.unitNo),
        )
        .filter { it.isNotBlank() }
        .joinToString(" — ")
    AlertDialog(
      onDismissRequest = { pendingDeleteReport = null },
      title = { Text("Delete Inspection Report?") },
      text = {
        Text(
          "This permanently removes \"$label\" and its local photos from this device. Any existing Google Drive backup will remain intact."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteReport(target.report.id)
            pendingDeleteReport = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = SnagRose, contentColor = Color.White),
        ) {
          Text("Delete")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeleteReport = null }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun MetricPill(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(
    color = Color(0xFF161E2E),
    shape = RoundedCornerShape(10.dp),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
      Text(
        text = label,
        color = Color(0xFF94A3B8),
        style = MaterialTheme.typography.labelMedium,
      )
      Spacer(Modifier.height(2.dp))
      Text(
        text = value,
        color = Color.White,
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SavedReportCard(
  item: ReportWithDetails,
  onOpen: () -> Unit,
  onPreviewPdf: () -> Unit,
  onDelete: () -> Unit,
) {
  val rep = item.report
  val unitLbl = formatUnitLabel(rep.unitType, rep.unitNo)
  val title =
    listOf(rep.siteName.trim().ifBlank { "Untitled Site" }, unitLbl)
      .filter { it.isNotBlank() }
      .joinToString(" — ")
  val dateStr = formatDateDdMmYyyy(rep.inspectionDate)
  val obsCount = item.observations.size
  val photoCount = item.images.size

  val (statusLabel, statusColor) =
    when (rep.syncStatus) {
      SyncStatus.SYNCED -> "Synced" to SnagEmerald
      SyncStatus.PENDING_SYNC -> "Pending Sync" to SnagAmber
      SyncStatus.FAILED -> "Sync Retry" to SnagRose
      else -> "Saved Locally" to SnagBlue
    }

  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onOpen)
        .testTag("saved_report_card_${rep.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "$dateStr • $obsCount observation(s) • $photoCount photo(s)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            color = statusColor.copy(alpha = 0.14f),
            shape = RoundedCornerShape(6.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Default.CloudSync,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(13.dp),
              )
              Text(
                text = statusLabel,
                color = statusColor,
                style = MaterialTheme.typography.labelMedium,
              )
            }
          }
          Text(
            text = "Tech: ${rep.inspectorName}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = onPreviewPdf,
          modifier = Modifier.size(48.dp).testTag("preview_pdf_item_${rep.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.PictureAsPdf,
            contentDescription = "Preview PDF",
            tint = MaterialTheme.colorScheme.primary,
          )
        }
        IconButton(
          onClick = onDelete,
          modifier = Modifier.size(48.dp).testTag("delete_report_${rep.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.DeleteOutline,
            contentDescription = "Delete Report",
            tint = SnagRose,
          )
        }
      }
    }
  }
}
