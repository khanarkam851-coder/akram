package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.ui.theme.SnagNavy
import java.io.File

@Composable
fun PhotoViewerScreen(
  localFilePath: String,
  onClose: () -> Unit,
) {
  var scale by remember { mutableFloatStateOf(1f) }
  var offset by remember { mutableStateOf(Offset.Zero) }
  val file = remember(localFilePath) { File(localFilePath) }

  Surface(color = SnagNavy, modifier = Modifier.fillMaxSize()) {
    Box(modifier = Modifier.fillMaxSize()) {
      if (file.exists()) {
        Image(
          painter = rememberAsyncImagePainter(model = file),
          contentDescription = "Inspection photo full-screen preview",
          contentScale = ContentScale.Fit,
          modifier =
            Modifier.fillMaxSize()
              .pointerInput(Unit) {
                detectTapGestures(
                  onDoubleTap = {
                    if (scale > 1.2f) {
                      scale = 1f
                      offset = Offset.Zero
                    } else {
                      scale = 2.5f
                    }
                  }
                )
              }
              .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                  val newScale = (scale * zoom).coerceIn(1f, 5f)
                  scale = newScale
                  offset =
                    if (newScale > 1.01f) {
                      offset + pan
                    } else {
                      Offset.Zero
                    }
                }
              }
              .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
              },
        )
      } else {
        Text(
          text = "Image file is no longer available on this device.",
          color = Color.White,
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.align(Alignment.Center).padding(24.dp),
        )
      }

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .align(Alignment.TopCenter)
            .background(SnagNavy.copy(alpha = 0.78f))
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        IconButton(
          onClick = onClose,
          modifier = Modifier.testTag("photo_viewer_close"),
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Close photo viewer",
            tint = Color.White,
          )
        }

        Text(
          text = file.name.ifBlank { "Inspection Photo" },
          color = Color.White,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )

        IconButton(
          onClick = {
            scale = 1f
            offset = Offset.Zero
          },
          modifier = Modifier.testTag("photo_viewer_reset"),
        ) {
          Icon(
            imageVector = Icons.Default.RestartAlt,
            contentDescription = "Reset zoom",
            tint = Color.White,
          )
        }
      }
    }
  }
}
