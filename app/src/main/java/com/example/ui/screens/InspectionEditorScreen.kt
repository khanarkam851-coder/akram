package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.data.local.InspectionImageEntity
import com.example.data.local.ReportWithDetails
import com.example.data.local.SnagProDefaults
import com.example.data.local.formatDateDdMmYyyy
import com.example.ui.theme.SnagAmber
import com.example.ui.theme.SnagBlue
import com.example.ui.theme.SnagEmeraldLight
import com.example.ui.theme.SnagNavy
import com.example.ui.theme.SnagRose
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InspectionEditorScreen(
  reportDetails: ReportWithDetails?,
  isSaving: Boolean,
  onNavigateBack: () -> Unit,
  onStartNewReport: () -> Unit,
  onUpdateFields:
    (
      siteName: String,
      unitType: String,
      unitNo: String,
      inspectionDate: String,
      inspectorName: String,
      partsRequiredText: String,
    ) -> Unit,
  onAddObservation: () -> Unit,
  onUpdateObservationDescription: (observationId: String, description: String) -> Unit,
  onMoveObservation: (observationId: String, delta: Int) -> Unit,
  onDeleteObservation: (observationId: String) -> Unit,
  onOpenCameraForNameplate: () -> Unit,
  onPickNameplateUri: (Uri) -> Unit,
  onRemoveNameplate: () -> Unit,
  onOpenCameraForParamHistory: () -> Unit,
  onPickParamHistoryUris: (List<Uri>) -> Unit,
  onOpenCameraForObservation: (observationId: String) -> Unit,
  onPickObservationUris: (observationId: String, List<Uri>) -> Unit,
  onRemoveImage: (imageId: String) -> Unit,
  onViewImageFullScreen: (localPath: String) -> Unit,
  onUploadPdfToDrive: () -> Unit,
  onPreviewPdf: () -> Unit,
) {
  if (reportDetails == null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Text("Loading inspection...")
    }
    return
  }

  val report = reportDetails.report
  var siteName by remember(report.id) { mutableStateOf(report.siteName) }
  var unitType by remember(report.id) { mutableStateOf(report.unitType) }
  var unitNo by remember(report.id) { mutableStateOf(report.unitNo) }
  var inspectionDate by remember(report.id) { mutableStateOf(report.inspectionDate) }
  var inspectorName by remember(report.id) { mutableStateOf(report.inspectorName) }
  var partsRequiredText by remember(report.id) { mutableStateOf(report.partsRequiredText) }
  var showDatePicker by remember { mutableStateOf(false) }

  var pendingObsTargetId by remember { mutableStateOf<String?>(null) }

  // Sync incoming DB changes if external restore occurred
  LaunchedEffect(report.id) {
    siteName = report.siteName
    unitType = report.unitType
    unitNo = report.unitNo
    inspectionDate = report.inspectionDate
    inspectorName = report.inspectorName
    partsRequiredText = report.partsRequiredText
  }

  fun pushFieldChanges() {
    onUpdateFields(
      siteName,
      unitType,
      unitNo,
      inspectionDate,
      inspectorName,
      partsRequiredText,
    )
  }

  val nameplatePicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) onPickNameplateUri(uri)
    }

  val paramHistoryPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
      if (uris.isNotEmpty()) onPickParamHistoryUris(uris)
    }

  val observationPhotoPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
      val obsId = pendingObsTargetId
      pendingObsTargetId = null
      if (obsId != null && uris.isNotEmpty()) {
        onPickObservationUris(obsId, uris)
      }
    }

  val orderedObservations = reportDetails.orderedObservationsWithImages
  val paramImages = reportDetails.parameterHistoryImages
  val nameplateImage = reportDetails.nameplateImage

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      Surface(color = SnagNavy, shadowElevation = 6.dp) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .windowInsetsPadding(WindowInsets.statusBars)
              .padding(horizontal = 8.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
          ) {
            IconButton(
              onClick = {
                pushFieldChanges()
                onNavigateBack()
              },
              modifier = Modifier.size(48.dp).testTag("editor_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to Reports",
                tint = Color.White,
              )
            }
            Column {
              Text(
                text = "HVAC Inspection",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Box(
                  modifier =
                    Modifier.size(7.dp)
                      .clip(CircleShape)
                      .background(if (isSaving) SnagAmber else SnagEmeraldLight)
                )
                Text(
                  text = if (isSaving) "Saving..." else "Saved locally",
                  color = if (isSaving) Color(0xFFFCD34D) else SnagEmeraldLight,
                  style = MaterialTheme.typography.bodySmall,
                )
              }
            }
          }

          TextButton(
            onClick = {
              pushFieldChanges()
              onStartNewReport()
            },
            modifier = Modifier.heightIn(min = 48.dp).testTag("editor_new_button"),
          ) {
            Text("+ New", color = Color(0xFF93C5FD), fontWeight = FontWeight.Bold)
          }
        }
      }
    },
    bottomBar = {
      Surface(color = SnagNavy, shadowElevation = 10.dp) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .windowInsetsPadding(WindowInsets.navigationBars)
              .padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = onAddObservation,
            modifier =
              Modifier.weight(1f).height(48.dp).testTag("dock_add_observation"),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 6.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = Color(0xFF1F2937),
                contentColor = Color.White,
              ),
          ) {
            Text("+ Obs", fontWeight = FontWeight.Bold, maxLines = 1)
          }

          Button(
            onClick = {
              pushFieldChanges()
              onUploadPdfToDrive()
            },
            modifier =
              Modifier.weight(1.1f).height(48.dp).testTag("dock_google_drive"),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 6.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = Color(0xFF065F46),
                contentColor = Color(0xFFA7F3D0),
              ),
          ) {
            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Drive", fontWeight = FontWeight.Bold, maxLines = 1)
          }

          Button(
            onClick = {
              pushFieldChanges()
              onPreviewPdf()
            },
            modifier =
              Modifier.weight(1.25f).height(48.dp).testTag("dock_preview_pdf"),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SnagBlue, contentColor = Color.White),
          ) {
            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Preview PDF", fontWeight = FontWeight.Bold, maxLines = 1)
          }
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // =====================================================================
        // SECTION 01 • EQUIPMENT & SITE INFO
        // =====================================================================
        item {
          SectionCard(title = "01 • Equipment & Site Info", subtitle = "Auto-Saved") {
            OutlinedTextField(
              value = siteName,
              onValueChange = {
                siteName = it
                pushFieldChanges()
              },
              label = { Text("Site Name") },
              placeholder = { Text("e.g. Marina Tower / Substation A") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("site_name_input"),
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedTextField(
                value = unitType,
                onValueChange = {
                  unitType = it
                  pushFieldChanges()
                },
                label = { Text("Unit Type") },
                placeholder = { Text("Select preset or type equipment...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("unit_type_input"),
              )
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                SnagProDefaults.UNIT_TYPE_PRESETS.forEach { preset ->
                  val selected = unitType.trim().equals(preset, ignoreCase = true)
                  FilterChip(
                    selected = selected,
                    onClick = {
                      unitType = preset
                      pushFieldChanges()
                    },
                    label = { Text(preset) },
                    modifier = Modifier.testTag("unit_type_chip_$preset"),
                    colors =
                      FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                      ),
                  )
                }
              }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedTextField(
                value = unitNo,
                onValueChange = {
                  unitNo = it
                  pushFieldChanges()
                },
                label = { Text("Unit No.") },
                placeholder = { Text("Select 1-8 or type unit no...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("unit_no_input"),
              )
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                SnagProDefaults.UNIT_NUMBER_PRESETS.forEach { num ->
                  val selected = unitNo.trim() == num
                  FilterChip(
                    selected = selected,
                    onClick = {
                      unitNo = num
                      pushFieldChanges()
                    },
                    label = { Text(num) },
                    modifier = Modifier.testTag("unit_no_chip_$num"),
                    colors =
                      FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                      ),
                  )
                }
              }
            }

            OutlinedButton(
              onClick = { showDatePicker = true },
              modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("inspection_date_button"),
              shape = RoundedCornerShape(10.dp),
            ) {
              Icon(Icons.Default.CalendarToday, contentDescription = "Select Inspection Date")
              Spacer(Modifier.width(8.dp))
              Text(
                text = "Inspection Date: ${formatDateDdMmYyyy(inspectionDate)}",
                fontWeight = FontWeight.Bold,
              )
            }

            OutlinedTextField(
              value = inspectorName,
              onValueChange = {
                inspectorName = it
                pushFieldChanges()
              },
              label = { Text("Technician") },
              placeholder = { Text(SnagProDefaults.DEFAULT_TECHNICIAN) },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("technician_input"),
            )

            // Nameplate Picture
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(
                text = "NAMEPLATE PICTURE",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (nameplateImage != null && File(nameplateImage.localFilePath).exists()) {
                Card(
                  shape = RoundedCornerShape(12.dp),
                  colors = CardDefaults.cardColors(containerColor = SnagNavy),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Column {
                    Image(
                      painter = rememberAsyncImagePainter(File(nameplateImage.localFilePath)),
                      contentDescription = "Equipment Nameplate Preview",
                      contentScale = ContentScale.Fit,
                      modifier =
                        Modifier.fillMaxWidth()
                          .heightIn(max = 210.dp)
                          .clickable { onViewImageFullScreen(nameplateImage.localFilePath) },
                    )
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Text(
                        text = "Nameplate Attached",
                        color = SnagEmeraldLight,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                      )
                      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onOpenCameraForNameplate) {
                          Text("Camera", color = Color.White)
                        }
                        TextButton(
                          onClick = {
                            nameplatePicker.launch(
                              PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                          }
                        ) {
                          Text("Gallery", color = Color.White)
                        }
                        TextButton(onClick = onRemoveNameplate) {
                          Text("Remove", color = Color(0xFFFDA4AF))
                        }
                      }
                    }
                  }
                }
              } else {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedButton(
                    onClick = onOpenCameraForNameplate,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("nameplate_camera_btn"),
                    shape = RoundedCornerShape(10.dp),
                  ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Camera")
                  }
                  OutlinedButton(
                    onClick = {
                      nameplatePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                      )
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("nameplate_gallery_btn"),
                    shape = RoundedCornerShape(10.dp),
                  ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Gallery")
                  }
                }
              }
            }
          }
        }

        // =====================================================================
        // SECTION 02 • PARAMETER & ALARM HISTORY
        // =====================================================================
        item {
          SectionCard(
            title = "02 • Parameter & Alarm History",
            subtitle = "${paramImages.size} photo(s)",
          ) {
            if (paramImages.isNotEmpty()) {
              PhotoThumbnailGrid(
                images = paramImages,
                onClickImage = { onViewImageFullScreen(it.localFilePath) },
                onDeleteImage = { onRemoveImage(it.id) },
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = onOpenCameraForParamHistory,
                modifier = Modifier.weight(1f).height(48.dp).testTag("param_camera_btn"),
                shape = RoundedCornerShape(10.dp),
              ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Camera")
              }
              OutlinedButton(
                onClick = {
                  paramHistoryPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                  )
                },
                modifier = Modifier.weight(1f).height(48.dp).testTag("param_gallery_btn"),
                shape = RoundedCornerShape(10.dp),
              ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Gallery (Multi)")
              }
            }
          }
        }

        // =====================================================================
        // SECTION 03 • OBSERVATIONS
        // =====================================================================
        item {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "03 • OBSERVATIONS",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "${orderedObservations.size} Item(s)",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        itemsIndexed(orderedObservations, key = { _, item -> item.observation.id }) { idx, obsWithImgs ->
          val obs = obsWithImgs.observation
          var localDesc by remember(obs.id) { mutableStateOf(obs.description) }
          LaunchedEffect(obs.id, obs.description) {
            if (localDesc != obs.description && obs.description.isNotEmpty() && localDesc.isEmpty()) {
              localDesc = obs.description
            }
          }

          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth().testTag("observation_card_$idx"),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Surface(color = SnagNavy, shape = RoundedCornerShape(8.dp)) {
                  Text(
                    text = "OBSERVATION #${idx + 1}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                  )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                  IconButton(
                    onClick = { onMoveObservation(obs.id, -1) },
                    enabled = idx > 0,
                    modifier = Modifier.size(48.dp).testTag("obs_move_up_$idx"),
                  ) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move observation up")
                  }
                  IconButton(
                    onClick = { onMoveObservation(obs.id, 1) },
                    enabled = idx < orderedObservations.lastIndex,
                    modifier = Modifier.size(48.dp).testTag("obs_move_down_$idx"),
                  ) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move observation down")
                  }
                  IconButton(
                    onClick = { onDeleteObservation(obs.id) },
                    modifier = Modifier.size(48.dp).testTag("obs_delete_$idx"),
                  ) {
                    Icon(
                      Icons.Default.DeleteOutline,
                      contentDescription = "Delete observation",
                      tint = SnagRose,
                    )
                  }
                }
              }

              OutlinedTextField(
                value = localDesc,
                onValueChange = {
                  localDesc = it
                  onUpdateObservationDescription(obs.id, it)
                },
                placeholder = { Text("Describe observation or required rectification...") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("obs_description_input_$idx"),
              )

              if (obsWithImgs.images.isNotEmpty()) {
                PhotoThumbnailGrid(
                  images = obsWithImgs.images,
                  onClickImage = { onViewImageFullScreen(it.localFilePath) },
                  onDeleteImage = { onRemoveImage(it.id) },
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedButton(
                  onClick = { onOpenCameraForObservation(obs.id) },
                  modifier = Modifier.weight(1f).height(48.dp).testTag("obs_camera_btn_$idx"),
                  shape = RoundedCornerShape(10.dp),
                ) {
                  Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Camera")
                }
                OutlinedButton(
                  onClick = {
                    pendingObsTargetId = obs.id
                    observationPhotoPicker.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                  },
                  modifier = Modifier.weight(1f).height(48.dp).testTag("obs_gallery_btn_$idx"),
                  shape = RoundedCornerShape(10.dp),
                ) {
                  Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Gallery")
                }
              }
            }
          }
        }

        item {
          OutlinedButton(
            onClick = onAddObservation,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("add_observation_button"),
          ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Add Observation", fontWeight = FontWeight.Bold)
          }
        }

        // =====================================================================
        // SECTION 04 • PARTS REQUIRED FOR REPAIR
        // =====================================================================
        item {
          SectionCard(title = "04 • Parts Required for Repair", subtitle = "Optional") {
            OutlinedTextField(
              value = partsRequiredText,
              onValueChange = {
                partsRequiredText = it
                pushFieldChanges()
              },
              label = { Text("List Required Parts") },
              placeholder = {
                Text("e.g.\nFor observation 1 HP switch\nFor observation 2 cooler switch")
              },
              minLines = 4,
              modifier = Modifier.fillMaxWidth().testTag("parts_required_input"),
            )
          }
        }

        item { Spacer(Modifier.height(12.dp)) }
      }
    }
  }

  if (showDatePicker) {
    val datePickerState = rememberDatePickerState()
    DatePickerDialog(
      onDismissRequest = { showDatePicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            datePickerState.selectedDateMillis?.let { millis ->
              val formatted =
                Instant.ofEpochMilli(millis)
                  .atZone(ZoneOffset.UTC)
                  .toLocalDate()
                  .format(DateTimeFormatter.ISO_LOCAL_DATE)
              inspectionDate = formatted
              pushFieldChanges()
            }
            showDatePicker = false
          }
        ) {
          Text("OK")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
      },
    ) {
      DatePicker(state = datePickerState)
    }
  }
}

@Composable
private fun SectionCard(
  title: String,
  subtitle: String,
  content: @Composable () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = title.uppercase(),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        content()
      }
    }
  }
}

@Composable
private fun PhotoThumbnailGrid(
  images: List<InspectionImageEntity>,
  onClickImage: (InspectionImageEntity) -> Unit,
  onDeleteImage: (InspectionImageEntity) -> Unit,
) {
  val rows = images.chunked(2)
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    rows.forEach { pair ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        pair.forEach { img ->
          Box(
            modifier =
              Modifier.weight(1f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(SnagNavy)
                .clickable { onClickImage(img) }
          ) {
            Image(
              painter = rememberAsyncImagePainter(File(img.localFilePath)),
              contentDescription = "Inspection photo",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
            IconButton(
              onClick = { onDeleteImage(img) },
              modifier =
                Modifier.align(Alignment.TopEnd)
                  .padding(4.dp)
                  .size(34.dp)
                  .clip(CircleShape)
                  .background(Color(0xCC090D16)),
            ) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Delete photo",
                tint = Color.White,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
        if (pair.size == 1) {
          Spacer(Modifier.weight(1f))
        }
      }
    }
  }
}
