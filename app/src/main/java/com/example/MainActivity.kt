package com.example

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.SnagProViewModel
import com.example.ui.screens.CameraCaptureScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GoogleDriveScreen
import com.example.ui.screens.InspectionEditorScreen
import com.example.ui.screens.PdfPreviewScreen
import com.example.ui.screens.PhotoViewerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch

object SnagProRoutes {
  const val DASHBOARD = "dashboard"
  const val EDITOR = "editor/{reportId}"
  const val CAMERA = "camera/{targetType}/{reportId}/{observationId}"
  const val PDF_PREVIEW = "preview/{reportId}"
  const val PHOTO_VIEWER = "photo_viewer?path={encodedPath}"
  const val DRIVE_SYNC = "drive_sync"
  const val SETTINGS = "settings"

  fun editor(reportId: String) = "editor/$reportId"
  fun camera(targetType: String, reportId: String, observationId: String = "none") =
    "camera/$targetType/$reportId/$observationId"
  fun pdfPreview(reportId: String) = "preview/$reportId"
  fun photoViewer(localPath: String) = "photo_viewer?path=${Uri.encode(localPath)}"
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      MyApplicationTheme {
        SnagProAppRoot()
      }
    }
  }
}

@Composable
fun SnagProAppRoot(viewModel: SnagProViewModel = viewModel()) {
  val navController = rememberNavController()
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  val reports by viewModel.reports.collectAsStateWithLifecycle()
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val authSession by viewModel.authSession.collectAsStateWithLifecycle()
  val syncTasks by viewModel.syncTasks.collectAsStateWithLifecycle()
  val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
  val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
  val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
  val pdfPreviewState by viewModel.pdfPreviewState.collectAsStateWithLifecycle()
  val driveUiState by viewModel.driveUiState.collectAsStateWithLifecycle()

  LaunchedEffect(toastMessage) {
    val msg = toastMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearToast()
  }

  Scaffold(
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      NavHost(
        navController = navController,
        startDestination = SnagProRoutes.DASHBOARD,
      ) {
        composable(SnagProRoutes.DASHBOARD) {
          DashboardScreen(
            reports = reports,
            settings = settings,
            authSession = authSession,
            syncTasks = syncTasks,
            isOnline = isOnline,
            onNewInspection = {
              scope.launch {
                val newId = viewModel.createNewReport()
                navController.navigate(SnagProRoutes.editor(newId))
              }
            },
            onOpenReport = { reportId ->
              navController.navigate(SnagProRoutes.editor(reportId))
            },
            onPreviewReportPdf = { reportId ->
              navController.navigate(SnagProRoutes.pdfPreview(reportId))
            },
            onDeleteReport = { reportId -> viewModel.deleteReport(reportId) },
            onOpenDriveSync = { navController.navigate(SnagProRoutes.DRIVE_SYNC) },
            onOpenSettings = { navController.navigate(SnagProRoutes.SETTINGS) },
            onBackupNow = {
              if (authSession.isSignedIn) {
                viewModel.backupNow()
              } else {
                navController.navigate(SnagProRoutes.DRIVE_SYNC)
              }
            },
          )
        }

        composable(
          route = SnagProRoutes.EDITOR,
          arguments = listOf(navArgument("reportId") { type = NavType.StringType }),
        ) { backStackEntry ->
          val reportId = backStackEntry.arguments?.getString("reportId") ?: return@composable
          val reportDetails by
            viewModel.observeReport(reportId).collectAsStateWithLifecycle(initialValue = null)

          InspectionEditorScreen(
            reportDetails = reportDetails,
            isSaving = isSaving,
            onNavigateBack = { navController.popBackStack() },
            onStartNewReport = {
              scope.launch {
                val newId = viewModel.createNewReport()
                navController.navigate(SnagProRoutes.editor(newId)) {
                  popUpTo(SnagProRoutes.DASHBOARD)
                }
              }
            },
            onUpdateFields = { site, type, no, date, tech, parts ->
              viewModel.updateReportFields(
                reportId = reportId,
                siteName = site,
                unitType = type,
                unitNo = no,
                inspectionDate = date,
                inspectorName = tech,
                partsRequiredText = parts,
              )
            },
            onAddObservation = { viewModel.addObservation(reportId) },
            onUpdateObservationDescription = { obsId, desc ->
              viewModel.updateObservationDescription(reportId, obsId, desc)
            },
            onMoveObservation = { obsId, delta ->
              viewModel.moveObservation(reportId, obsId, delta)
            },
            onDeleteObservation = { obsId -> viewModel.deleteObservation(reportId, obsId) },
            onOpenCameraForNameplate = {
              navController.navigate(SnagProRoutes.camera("nameplate", reportId))
            },
            onPickNameplateUri = { uri -> viewModel.attachNameplateFromUri(reportId, uri) },
            onRemoveNameplate = { viewModel.removeNameplate(reportId) },
            onOpenCameraForParamHistory = {
              navController.navigate(SnagProRoutes.camera("param", reportId))
            },
            onPickParamHistoryUris = { uris -> viewModel.attachParameterHistoryUris(reportId, uris) },
            onOpenCameraForObservation = { obsId ->
              navController.navigate(SnagProRoutes.camera("obs", reportId, obsId))
            },
            onPickObservationUris = { obsId, uris ->
              viewModel.attachObservationUris(reportId, obsId, uris)
            },
            onRemoveImage = { imageId -> viewModel.removeImage(reportId, imageId) },
            onViewImageFullScreen = { localPath ->
              navController.navigate(SnagProRoutes.photoViewer(localPath))
            },
            onUploadPdfToDrive = { viewModel.uploadCurrentPdfToDrive(reportId) },
            onPreviewPdf = { navController.navigate(SnagProRoutes.pdfPreview(reportId)) },
          )
        }

        composable(
          route = SnagProRoutes.CAMERA,
          arguments =
            listOf(
              navArgument("targetType") { type = NavType.StringType },
              navArgument("reportId") { type = NavType.StringType },
              navArgument("observationId") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
          val targetType = backStackEntry.arguments?.getString("targetType") ?: "nameplate"
          val reportId = backStackEntry.arguments?.getString("reportId") ?: return@composable
          val obsId = backStackEntry.arguments?.getString("observationId") ?: "none"

          val cameraTitle =
            when (targetType) {
              "nameplate" -> "Capture Nameplate Photo"
              "param" -> "Capture Parameter / Alarm Photo"
              else -> "Capture Observation Photo"
            }

          CameraCaptureScreen(
            title = cameraTitle,
            onPhotoCaptured = { file ->
              when (targetType) {
                "nameplate" -> viewModel.attachNameplateFromFile(reportId, file)
                "param" -> viewModel.attachParameterHistoryFile(reportId, file)
                else -> viewModel.attachObservationFile(reportId, obsId, file)
              }
              navController.popBackStack()
            },
            onCancel = { navController.popBackStack() },
          )
        }

        composable(
          route = SnagProRoutes.PDF_PREVIEW,
          arguments = listOf(navArgument("reportId") { type = NavType.StringType }),
        ) { backStackEntry ->
          val reportId = backStackEntry.arguments?.getString("reportId") ?: return@composable
          PdfPreviewScreen(
            reportId = reportId,
            uiState = pdfPreviewState,
            onGeneratePdf = { viewModel.generatePdfForPreview(reportId) },
            onUploadToDrive = { viewModel.uploadCurrentPdfToDrive(reportId) },
            onNotifyMessage = { msg -> viewModel.showToast(msg) },
            onNavigateBack = { navController.popBackStack() },
          )
        }

        composable(
          route = SnagProRoutes.PHOTO_VIEWER,
          arguments = listOf(navArgument("encodedPath") { type = NavType.StringType; defaultValue = "" }),
        ) { backStackEntry ->
          val raw = backStackEntry.arguments?.getString("encodedPath") ?: ""
          val decoded = Uri.decode(raw)
          PhotoViewerScreen(
            localFilePath = decoded,
            onClose = { navController.popBackStack() },
          )
        }

        composable(SnagProRoutes.DRIVE_SYNC) {
          GoogleDriveScreen(
            authSession = authSession,
            settings = settings,
            driveUiState = driveUiState,
            syncTasks = syncTasks,
            isOnline = isOnline,
            onSignIn = { activity -> viewModel.signInWithGoogle(activity) },
            onConsentResult = { intent -> viewModel.onConsentResult(intent) },
            onDisconnect = { viewModel.disconnectGoogleAccount() },
            onRefreshBackups = { viewModel.refreshDriveBackups() },
            onBackupNow = { viewModel.backupNow() },
            onRestoreBackup = { backup -> viewModel.restoreFromDriveBackup(backup) },
            onRetryPendingSyncs = { viewModel.retryPendingSyncs() },
            onSaveWebClientId = { clientId -> viewModel.setCustomWebClientId(clientId) },
            onDismissMissingClientIdDialog = { viewModel.dismissMissingClientIdDialog() },
            onNavigateBack = { navController.popBackStack() },
          )
        }

        composable(SnagProRoutes.SETTINGS) {
          SettingsScreen(
            settings = settings,
            authSession = authSession,
            reports = reports,
            onSetAutoBackup = { viewModel.setAutoBackupEnabled(it) },
            onSetAutoUploadPdf = { viewModel.setAutoUploadPdfEnabled(it) },
            onSetWifiOnlySync = { viewModel.setWifiOnlySync(it) },
            onSetDefaultTechnician = { viewModel.setDefaultTechnician(it) },
            onOpenDriveSync = { navController.navigate(SnagProRoutes.DRIVE_SYNC) },
            onNotifySaved = { viewModel.showToast(it) },
            onNavigateBack = { navController.popBackStack() },
          )
        }
      }
    }
  }
}
