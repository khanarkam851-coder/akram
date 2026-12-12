package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

@Composable
fun CameraCaptureScreen(
  title: String,
  onPhotoCaptured: (File) -> Unit,
  onCancel: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var hasPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    )
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasPermission = granted
    }

  LaunchedEffect(Unit) {
    if (!hasPermission) {
      permissionLauncher.launch(Manifest.permission.CAMERA)
    }
  }

  if (!hasPermission) {
    Surface(color = Color(0xFF090D16), modifier = Modifier.fillMaxSize()) {
      Column(
        modifier =
          Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector = Icons.Default.CameraAlt,
          contentDescription = null,
          tint = Color(0xFF38BDF8),
          modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
          text = "Camera Permission Needed",
          color = Color.White,
          style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(8.dp))
        Text(
          text = "Allow camera access to photograph equipment nameplates and inspection snags.",
          color = Color(0xFF94A3B8),
          style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
          Text("Grant Camera Permission")
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onCancel) { Text("Back") }
      }
    }
    return
  }

  var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
  var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
  var isCapturing by remember { mutableStateOf(false) }
  var cameraError by remember { mutableStateOf<String?>(null) }

  val previewView = remember { PreviewView(context) }
  val imageCapture =
    remember(flashMode) {
      ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
        .setFlashMode(flashMode)
        .build()
    }

  DisposableEffect(lensFacing, imageCapture) {
    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
    val executor = ContextCompat.getMainExecutor(context)
    var providerRef: ProcessCameraProvider? = null

    cameraProviderFuture.addListener(
      {
        runCatching {
            val provider = cameraProviderFuture.get()
            providerRef = provider
            val preview = Preview.Builder().build().apply { surfaceProvider = previewView.surfaceProvider }
            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            provider.unbindAll()
            provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
          }
          .onFailure { err ->
            cameraError = err.localizedMessage ?: "Camera unavailable on this device."
          }
      },
      executor,
    )

    onDispose { runCatching { providerRef?.unbindAll() } }
  }

  Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
    if (cameraError != null) {
      Column(
        modifier = Modifier.align(Alignment.Center).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(cameraError!!, color = Color.White, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onCancel) { Text("Close Camera") }
      }
    } else {
      AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
    }

    // Top controls
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .align(Alignment.TopCenter)
          .background(Color(0x88090D16))
          .windowInsetsPadding(WindowInsets.statusBars)
          .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = "Cancel camera",
          tint = Color.White,
        )
      }
      Text(text = title, color = Color.White, style = MaterialTheme.typography.titleMedium)
      IconButton(
        onClick = {
          flashMode =
            when (flashMode) {
              ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
              ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
              else -> ImageCapture.FLASH_MODE_AUTO
            }
        },
        modifier = Modifier.size(48.dp),
      ) {
        Icon(
          imageVector =
            when (flashMode) {
              ImageCapture.FLASH_MODE_ON -> Icons.Default.FlashOn
              ImageCapture.FLASH_MODE_OFF -> Icons.Default.FlashOff
              else -> Icons.Default.FlashAuto
            },
          contentDescription = "Toggle flash",
          tint = Color.White,
        )
      }
    }

    // Bottom shutter bar
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .align(Alignment.BottomCenter)
          .background(Color(0xAA090D16))
          .windowInsetsPadding(WindowInsets.navigationBars)
          .padding(horizontal = 24.dp, vertical = 18.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Spacer(Modifier.size(48.dp))

      Box(
        modifier =
          Modifier.size(72.dp)
            .clip(CircleShape)
            .background(Color.White)
            .testTag("camera_shutter_button"),
        contentAlignment = Alignment.Center,
      ) {
        IconButton(
          enabled = !isCapturing && cameraError == null,
          onClick = {
            isCapturing = true
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val outFile = File(dir, "cam_${System.currentTimeMillis()}.jpg")
            val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
            imageCapture.takePicture(
              outputOptions,
              ContextCompat.getMainExecutor(context),
              object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                  isCapturing = false
                  onPhotoCaptured(outFile)
                }

                override fun onError(exception: ImageCaptureException) {
                  isCapturing = false
                  cameraError = exception.localizedMessage ?: "Capture failed"
                }
              },
            )
          },
          modifier = Modifier.size(64.dp),
        ) {
          if (isCapturing) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), color = Color(0xFF2563EB))
          } else {
            Icon(
              imageVector = Icons.Default.CameraAlt,
              contentDescription = "Capture photo",
              tint = Color(0xFF090D16),
              modifier = Modifier.size(32.dp),
            )
          }
        }
      }

      IconButton(
        onClick = {
          lensFacing =
            if (lensFacing == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT
            else CameraSelector.LENS_FACING_BACK
        },
        modifier = Modifier.size(48.dp),
      ) {
        Icon(
          imageVector = Icons.Default.Cameraswitch,
          contentDescription = "Switch camera",
          tint = Color.White,
        )
      }
    }
  }
}
