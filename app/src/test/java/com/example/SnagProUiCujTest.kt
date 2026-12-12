package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.cloud.AuthSession
import com.example.data.local.AppSettings
import com.example.data.local.InspectionReportEntity
import com.example.data.local.ObservationEntity
import com.example.data.local.ReportWithDetails
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.InspectionEditorScreen
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class SnagProUiCujTest {

  @get:Rule val composeRule = createComposeRule()

  @Test
  fun dashboardScreen_displaysReportsAndTriggersNewInspection() {
    var createdClicked = false
    var openedId: String? = null
    val sampleReport =
      ReportWithDetails(
        report =
          InspectionReportEntity(
            id = "rep_ui_1",
            siteName = "Atlantis HVAC",
            unitType = "Chiller",
            unitNo = "2",
            inspectionDate = "2026-12-12",
            inspectorName = "Mohd Akram",
          ),
        observations =
          listOf(ObservationEntity(id = "obs_1", reportId = "rep_ui_1", sortOrder = 0, description = "Test snag")),
        images = emptyList(),
      )

    composeRule.setContent {
      MyApplicationTheme {
        DashboardScreen(
          reports = listOf(sampleReport),
          settings = AppSettings(),
          authSession = AuthSession(),
          syncTasks = emptyList(),
          isOnline = true,
          onNewInspection = { createdClicked = true },
          onOpenReport = { openedId = it },
          onPreviewReportPdf = {},
          onDeleteReport = {},
          onOpenDriveSync = {},
          onOpenSettings = {},
          onBackupNow = {},
        )
      }
    }

    composeRule.onNodeWithText("SnagPro").assertIsDisplayed()
    composeRule.onNodeWithTag("saved_report_card_rep_ui_1").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("Atlantis HVAC", substring = true).assertIsDisplayed()
    composeRule.onNodeWithText("12-12-2026", substring = true).assertIsDisplayed()

    composeRule.onNodeWithTag("new_inspection_button").performClick()
    assertTrue(createdClicked)

    composeRule.onNodeWithTag("saved_report_card_rep_ui_1").performClick()
    assertEquals("rep_ui_1", openedId)
  }

  @Test
  fun inspectionEditorScreen_showsAllRequiredSectionsAndActionDock() {
    var addObsClicked = false
    var previewClicked = false
    val sample =
      ReportWithDetails(
        report =
          InspectionReportEntity(
            id = "rep_edit_1",
            siteName = "Marina Tower",
            unitType = "Chiller",
            unitNo = "1",
            inspectionDate = "2026-12-12",
            inspectorName = "Mohd Akram",
          ),
        observations =
          listOf(ObservationEntity(id = "obs_1", reportId = "rep_edit_1", sortOrder = 0, description = "")),
        images = emptyList(),
      )

    composeRule.setContent {
      MyApplicationTheme {
        InspectionEditorScreen(
          reportDetails = sample,
          isSaving = false,
          onNavigateBack = {},
          onStartNewReport = {},
          onUpdateFields = { _, _, _, _, _, _ -> },
          onAddObservation = { addObsClicked = true },
          onUpdateObservationDescription = { _, _ -> },
          onMoveObservation = { _, _ -> },
          onDeleteObservation = {},
          onOpenCameraForNameplate = {},
          onPickNameplateUri = {},
          onRemoveNameplate = {},
          onOpenCameraForParamHistory = {},
          onPickParamHistoryUris = {},
          onOpenCameraForObservation = {},
          onPickObservationUris = { _, _ -> },
          onRemoveImage = {},
          onViewImageFullScreen = {},
          onUploadPdfToDrive = {},
          onPreviewPdf = { previewClicked = true },
        )
      }
    }

    composeRule.onNodeWithText("01 • EQUIPMENT & SITE INFO").assertIsDisplayed()
    composeRule.onNodeWithText("12-12-2026", substring = true).assertIsDisplayed()
    composeRule.onNodeWithTag("dock_add_observation").performClick()
    assertTrue(addObsClicked)

    composeRule.onNodeWithTag("dock_preview_pdf").performClick()
    assertTrue(previewClicked)
  }
}
