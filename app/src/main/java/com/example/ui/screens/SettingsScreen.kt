package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cloud.AuthSession
import com.example.data.local.AppSettings
import com.example.data.local.ReportWithDetails
import com.example.ui.theme.SnagBlue
import com.example.ui.theme.SnagEmerald
import com.example.ui.theme.SnagNavy
import java.util.Locale

@Composable
fun SettingsScreen(
  settings: AppSettings,
  authSession: AuthSession,
  reports: List<ReportWithDetails>,
  onSetAutoBackup: (Boolean) -> Unit,
  onSetAutoUploadPdf: (Boolean) -> Unit,
  onSetWifiOnlySync: (Boolean) -> Unit,
  onSetDefaultTechnician: (String) -> Unit,
  onOpenDriveSync: () -> Unit,
  onNotifySaved: (String) -> Unit,
  onNavigateBack: () -> Unit,
) {
  var technicianInput by remember(settings.defaultTechnician) {
    mutableStateOf(settings.defaultTechnician)
  }

  val totalImages = remember(reports) { reports.sumOf { it.images.size } }
  val totalImageBytes =
    remember(reports) { reports.sumOf { rep -> rep.images.sumOf { it.sizeBytes } } }
  val totalSizeMb = String.format(Locale.US, "%.2f MB", totalImageBytes / (1024f * 1024f))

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
            modifier = Modifier.testTag("settings_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              tint = Color.White,
            )
          }
          Text(
            text = "SnagPro Settings",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp),
          )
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
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Default.Cloud, contentDescription = null, tint = SnagBlue)
              Text(
                text = "CLOUD SYNC PREFERENCES",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
              )
            }

            SettingToggleRow(
              title = "Auto-Backup to Google Drive",
              subtitle = "Automatically queue full backups when reports change",
              checked = settings.autoBackupEnabled,
              testTag = "switch_auto_backup",
              onCheckedChange = onSetAutoBackup,
            )
            HorizontalDivider()
            SettingToggleRow(
              title = "Auto-Upload Generated PDFs",
              subtitle = "Upload the A4 PDF to Drive whenever previewed while online",
              checked = settings.autoUploadPdfEnabled,
              testTag = "switch_auto_upload_pdf",
              onCheckedChange = onSetAutoUploadPdf,
            )
            HorizontalDivider()
            SettingToggleRow(
              title = "Sync over Wi-Fi Only",
              subtitle = "Wait for unmetered Wi-Fi before uploading photos & ZIP backups",
              checked = settings.wifiOnlySync,
              testTag = "switch_wifi_only",
              onCheckedChange = onSetWifiOnlySync,
            )

            FilledTonalButton(
              onClick = onOpenDriveSync,
              modifier = Modifier.fillMaxWidth().testTag("settings_open_drive_button"),
            ) {
              Text(
                if (authSession.isSignedIn) "Manage Drive Sync (${authSession.email})"
                else "Connect Google Drive Account"
              )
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Default.Person, contentDescription = null, tint = SnagEmerald)
              Text(
                text = "INSPECTOR DEFAULTS",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
              )
            }

            OutlinedTextField(
              value = technicianInput,
              onValueChange = { technicianInput = it },
              label = { Text("Default Technician / Inspector") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("default_technician_input"),
            )

            Button(
              onClick = {
                onSetDefaultTechnician(technicianInput)
                onNotifySaved("Saved default technician")
              },
              colors = ButtonDefaults.buttonColors(containerColor = SnagBlue),
              modifier = Modifier.align(Alignment.End).testTag("save_default_technician_button"),
            ) {
              Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Save Default")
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
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Default.Storage, contentDescription = null, tint = SnagBlue)
              Text(
                text = "OFFLINE STORAGE DIAGNOSTICS",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
              )
            }
            Text(
              text = "Saved Inspection Reports: ${reports.size}",
              style = MaterialTheme.typography.bodyMedium,
            )
            Text(
              text = "Compressed Inspection Photos: $totalImages ($totalSizeMb)",
              style = MaterialTheme.typography.bodyMedium,
            )
            Text(
              text =
                "All reports and images are persisted locally in Room + app-private storage so field inspections never fail offline.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SettingToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  testTag: String,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}
