package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cloud.AuthSession
import com.example.cloud.DriveBackupItem
import com.example.data.local.AppSettings
import com.example.data.local.PendingSyncTaskEntity
import com.example.data.local.SyncTaskStatus
import com.example.ui.DriveBackupsUiState
import com.example.ui.theme.SnagAmber
import com.example.ui.theme.SnagBlue
import com.example.ui.theme.SnagEmerald
import com.example.ui.theme.SnagNavy
import com.example.ui.theme.SnagRose
import com.example.ui.theme.SnagSky
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GoogleDriveScreen(
  authSession: AuthSession,
  settings: AppSettings,
  driveUiState: DriveBackupsUiState,
  syncTasks: List<PendingSyncTaskEntity>,
  isOnline: Boolean,
  onSignIn: (Activity) -> Unit,
  onConsentResult: (Intent?) -> Unit,
  onDisconnect: () -> Unit,
  onRefreshBackups: () -> Unit,
  onBackupNow: () -> Unit,
  onRestoreBackup: (DriveBackupItem) -> Unit,
  onRetryPendingSyncs: () -> Unit,
  onSaveWebClientId: (String) -> Unit,
  onDismissMissingClientIdDialog: () -> Unit,
  onNavigateBack: () -> Unit,
) {
  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }

  var pendingRestoreItem by remember { mutableStateOf<DriveBackupItem?>(null) }
  var showManualClientIdModal by remember { mutableStateOf(false) }

  val consentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result
      ->
      onConsentResult(result.data)
    }

  LaunchedEffect(driveUiState.pendingConsentIntent) {
    val pending = driveUiState.pendingConsentIntent ?: return@LaunchedEffect
    consentLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
  }

  LaunchedEffect(authSession.isSignedIn) {
    if (authSession.isSignedIn && driveUiState.backups.isEmpty() && !driveUiState.isLoadingBackups) {
      onRefreshBackups()
    }
  }

  val activeQueue =
    syncTasks.filter {
      it.status == SyncTaskStatus.PENDING ||
        it.status == SyncTaskStatus.RUNNING ||
        it.status == SyncTaskStatus.FAILED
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
            modifier = Modifier.testTag("drive_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              tint = Color.White,
            )
          }

          Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(
              text = "Google Drive Cloud Sync",
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = if (isOnline) "Network online" else "Offline — changes queue locally",
              style = MaterialTheme.typography.labelSmall,
              color = if (isOnline) SnagSky else SnagAmber,
            )
          }

          IconButton(
            onClick = { showManualClientIdModal = true },
            modifier = Modifier.testTag("drive_client_id_config_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Key,
              contentDescription = "Configure OAuth Web Client ID",
              tint = Color.White,
            )
          }
        }
      }
    },
  ) { innerPadding ->
    LazyColumn(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .windowInsetsPadding(WindowInsets.navigationBars),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector =
                  if (authSession.isSignedIn) Icons.Default.CloudDone else Icons.Default.CloudOff,
                contentDescription = null,
                tint = if (authSession.isSignedIn) SnagEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text =
                    if (authSession.isSignedIn) authSession.displayName.ifBlank { "Google Account Connected" }
                    else "Not Connected to Google Drive",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text =
                    if (authSession.isSignedIn) authSession.email
                    else "Sign in with Google to back up reports, photos, and PDFs.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            if (!driveUiState.statusMessage.isNullOrBlank()) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = driveUiState.statusMessage,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.padding(10.dp),
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              if (!authSession.isSignedIn) {
                Button(
                  onClick = { if (activity != null) onSignIn(activity) },
                  enabled = activity != null,
                  colors = ButtonDefaults.buttonColors(containerColor = SnagBlue),
                  modifier = Modifier.weight(1f).testTag("drive_signin_button"),
                ) {
                  Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(8.dp))
                  Text("Sign in with Google")
                }
              } else {
                FilledTonalButton(
                  onClick = onRefreshBackups,
                  enabled = !driveUiState.isLoadingBackups,
                  modifier = Modifier.weight(1f).testTag("drive_refresh_button"),
                ) {
                  Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Refresh")
                }
                OutlinedButton(
                  onClick = onDisconnect,
                  modifier = Modifier.weight(1f).testTag("drive_disconnect_button"),
                ) {
                  Text("Disconnect", color = SnagRose)
                }
              }
            }
          }
        }
      }

      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "DRIVE FOLDER STRUCTURE",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
            )
            FolderRow("SnagPro/", "Root inspection workspace", driveUiState.folderReady)
            FolderRow("  └─ PDF Reports/", "Generated A4 inspection PDFs", driveUiState.folderReady)
            FolderRow("  └─ App Backups/", "Complete .zip database & photo backups", driveUiState.folderReady)
            FolderRow("  └─ Inspection Images/", "Deduplicated JPEG photos", driveUiState.folderReady)
          }
        }
      }

      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Full Cloud Backup",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                )
                val lastTs =
                  if (settings.lastBackupTimestamp > 0L) {
                    SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())
                      .format(Date(settings.lastBackupTimestamp))
                  } else {
                    "Never"
                  }
                Text(
                  text = "Last backup: $lastTs",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = settings.lastBackupStatus,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              Button(
                onClick = onBackupNow,
                enabled = authSession.isSignedIn && !driveUiState.isBackingUpNow,
                colors = ButtonDefaults.buttonColors(containerColor = SnagEmerald),
                modifier = Modifier.testTag("drive_backup_now_button"),
              ) {
                if (driveUiState.isBackingUpNow) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Color.White,
                  )
                } else {
                  Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text("Backup Now")
              }
            }

            if (activeQueue.isNotEmpty()) {
              HorizontalDivider()
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Default.SyncProblem,
                    contentDescription = null,
                    tint = SnagAmber,
                  )
                  Column {
                    Text(
                      text = "${activeQueue.size} pending sync task(s)",
                      style = MaterialTheme.typography.labelLarge,
                      fontWeight = FontWeight.SemiBold,
                    )
                    val firstError = activeQueue.firstNotNullOfOrNull { it.lastError }
                    if (!firstError.isNullOrBlank()) {
                      Text(
                        text = firstError,
                        style = MaterialTheme.typography.labelSmall,
                        color = SnagRose,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }
                FilledTonalButton(
                  onClick = onRetryPendingSyncs,
                  modifier = Modifier.testTag("drive_retry_sync_button"),
                ) {
                  Text("Retry")
                }
              }
            }
          }
        }
      }

      val summary = driveUiState.restoreSummary
      if (summary != null) {
        item {
          Card(
            shape = RoundedCornerShape(16.dp),
            colors =
              CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(16.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              Column {
                Text(
                  text = "Restore Summary",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                  text =
                    "Restored ${summary.restoredReports} report(s), ${summary.restoredImages} photo(s). Skipped ${summary.skippedDuplicates} up-to-date duplicate(s). Warnings: ${summary.integrityWarnings}.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
              }
            }
          }
        }
      }

      item {
        Row(
          modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "AVAILABLE DRIVE BACKUPS",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
          )
          if (driveUiState.isLoadingBackups || driveUiState.isRestoring) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
          }
        }
      }

      if (driveUiState.backups.isEmpty()) {
        item {
          Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
          ) {
            Text(
              text =
                if (authSession.isSignedIn) "No cloud backups found in SnagPro/App Backups yet."
                else "Sign in to view and restore cloud backups.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(16.dp),
            )
          }
        }
      } else {
        items(driveUiState.backups, key = { it.id }) { backup ->
          Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                  text = backup.name,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                val sizeLabel =
                  if (backup.sizeBytes >= 1024L * 1024L) {
                    String.format(Locale.US, "%.2f MB", backup.sizeBytes / (1024f * 1024f))
                  } else {
                    "${(backup.sizeBytes / 1024L).coerceAtLeast(1)} KB"
                  }
                Text(
                  text =
                    "${backup.reportsCount} report(s) • ${backup.imagesCount} photo(s) • $sizeLabel",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (backup.createdTime.isNotBlank()) {
                  Text(
                    text = backup.createdTime.take(19).replace("T", " "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              FilledTonalButton(
                onClick = { pendingRestoreItem = backup },
                enabled = !driveUiState.isRestoring,
                modifier = Modifier.testTag("restore_backup_${backup.id}"),
              ) {
                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Restore")
              }
            }
          }
        }
      }
    }
  }

  pendingRestoreItem?.let { item ->
    AlertDialog(
      onDismissRequest = { pendingRestoreItem = null },
      title = { Text("Restore Backup Archive?") },
      text = {
        Text(
          "SnagPro will download ${item.name}, verify every JPEG SHA-256 checksum, restore missing reports/images, and only overwrite duplicates if the backup is newer."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            pendingRestoreItem = null
            onRestoreBackup(item)
          }
        ) {
          Text("Restore Safely")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingRestoreItem = null }) { Text("Cancel") }
      },
    )
  }

  if (driveUiState.showMissingClientIdDialog || showManualClientIdModal) {
    var clientIdInput by remember(settings.customWebClientId) {
      mutableStateOf(settings.customWebClientId)
    }
    AlertDialog(
      onDismissRequest = {
        showManualClientIdModal = false
        onDismissMissingClientIdDialog()
      },
      title = { Text("Google OAuth Web Client ID") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text =
              "Create a Web OAuth 2.0 Client ID and an Android OAuth 2.0 Client ID (package: com.aistudio.snagpro.hvackx) in Google Cloud Console with Google Drive API enabled, then paste the Web Client ID below or set GOOGLE_WEB_CLIENT_ID in AI Studio Secrets.",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = clientIdInput,
            onValueChange = { clientIdInput = it },
            label = { Text("Web Client ID") },
            placeholder = { Text("123456-abc.apps.googleusercontent.com") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("oauth_web_client_id_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onSaveWebClientId(clientIdInput)
            showManualClientIdModal = false
          },
          modifier = Modifier.testTag("oauth_web_client_id_save"),
        ) {
          Text("Save Client ID")
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            showManualClientIdModal = false
            onDismissMissingClientIdDialog()
          }
        ) {
          Text("Close")
        }
      },
    )
  }
}

@Composable
private fun FolderRow(path: String, subtitle: String, ready: Boolean) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(
      imageVector = Icons.Default.Folder,
      contentDescription = null,
      tint = if (ready) SnagEmerald else SnagSky,
      modifier = Modifier.size(20.dp),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = path,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
