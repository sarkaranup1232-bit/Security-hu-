package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.math.min

/**
 * Compact Picture-in-Picture CameraX Live Vision preview embedded directly inside the Live Orb HUD.
 * - Captures throttled frames (~1 FPS) scaled to <= 640px JPEG (quality 70) so 4GB-8GB RAM devices stay cool.
 * - Supports front/rear flip, rear flashlight/torch toggle, and automatic camera + torch release on dispose.
 */
@Composable
fun LiveCameraPipPreview(
  isFrontCamera: Boolean,
  isTorchEnabled: Boolean,
  onFlipCamera: () -> Unit,
  onToggleTorch: () -> Unit,
  onClose: () -> Unit,
  onFrameJpeg: (ByteArray) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val latestOnFrame by rememberUpdatedState(onFrameJpeg)

  val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
  val previewView =
    remember {
      PreviewView(context).apply {
        scaleType = PreviewView.ScaleType.FILL_CENTER
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
      }
    }

  var boundCamera by remember { mutableStateOf<Camera?>(null) }
  var lastProcessedMs by remember { mutableLongStateOf(0L) }

  LaunchedEffect(isTorchEnabled, isFrontCamera, boundCamera) {
    runCatching {
      boundCamera?.cameraControl?.enableTorch(isTorchEnabled && !isFrontCamera)
    }
  }

  DisposableEffect(lifecycleOwner, isFrontCamera) {
    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
    var cameraProvider: ProcessCameraProvider? = null
    val listener =
      Runnable {
        runCatching {
          val provider = cameraProviderFuture.get()
          cameraProvider = provider
          val preview =
            Preview.Builder().build().also {
              it.surfaceProvider = previewView.surfaceProvider
            }
          val imageAnalysis =
            ImageAnalysis.Builder()
              .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
              .build()
              .also { analysis ->
                analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                  try {
                    val now = System.currentTimeMillis()
                    if (now - lastProcessedMs >= 950L) {
                      lastProcessedMs = now
                      encodeProxyToCompactJpeg(imageProxy)?.let(latestOnFrame)
                    }
                  } finally {
                    imageProxy.close()
                  }
                }
              }
          val selector =
            if (isFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA
            else CameraSelector.DEFAULT_BACK_CAMERA
          provider.unbindAll()
          boundCamera =
            provider.bindToLifecycle(
              lifecycleOwner,
              selector,
              preview,
              imageAnalysis,
            )
        }
      }
    cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

    onDispose {
      runCatching { boundCamera?.cameraControl?.enableTorch(false) }
      runCatching { cameraProvider?.unbindAll() }
      boundCamera = null
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      analyzerExecutor.shutdown()
    }
  }

  Surface(
    shape = RoundedCornerShape(22.dp),
    color = Color(0xFF070C18),
    border =
      BorderStroke(
        width = 1.6.dp,
        brush = Brush.linearGradient(listOf(NeonCyan, ElectricBlue, Color(0xFFEC4899))),
      ),
    shadowElevation = 14.dp,
    modifier =
      modifier
        .width(136.dp)
        .height(192.dp)
        .testTag("live_camera_pip_preview"),
  ) {
    Box(modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp))) {
      AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize(),
      )

      // Top live badge
      Surface(
        shape = CircleShape,
        color = Color(0xFF060B16).copy(alpha = 0.78f),
        modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Box(
            modifier =
              Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(NeonGreen)
          )
          Text(
            text = "LIVE VISION",
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }

      // Bottom camera controls (Flip, Torch, Close)
      Row(
        modifier =
          Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(Color(0xFF050914).copy(alpha = 0.72f))
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onFlipCamera,
          modifier = Modifier.minimumInteractiveComponentSize().size(40.dp).testTag("live_pip_flip_camera"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Cameraswitch,
            contentDescription = "Flip Camera",
            tint = Color.White,
            modifier = Modifier.size(18.dp),
          )
        }

        if (!isFrontCamera) {
          IconButton(
            onClick = onToggleTorch,
            modifier = Modifier.minimumInteractiveComponentSize().size(40.dp).testTag("live_pip_torch_toggle"),
          ) {
            Icon(
              imageVector = if (isTorchEnabled) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
              contentDescription = if (isTorchEnabled) "Turn Off Flashlight" else "Turn On Flashlight",
              tint = if (isTorchEnabled) Color(0xFFFACC15) else Color.White,
              modifier = Modifier.size(18.dp),
            )
          }
        }

        IconButton(
          onClick = onClose,
          modifier = Modifier.minimumInteractiveComponentSize().size(40.dp).testTag("live_pip_close_camera"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Close Live Camera",
            tint = Color(0xFFFCA5A5),
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

private fun encodeProxyToCompactJpeg(imageProxy: ImageProxy): ByteArray? =
  runCatching {
    val rawBitmap = imageProxy.toBitmap()
    val rotation = imageProxy.imageInfo.rotationDegrees
    val rotated =
      if (rotation != 0) {
        val m = Matrix().apply { postRotate(rotation.toFloat()) }
        Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, m, true).also {
          if (it !== rawBitmap) rawBitmap.recycle()
        }
      } else {
        rawBitmap
      }

    val maxDim = 640
    val w = rotated.width
    val h = rotated.height
    val scaled =
      if (w > maxDim || h > maxDim) {
        val scale = min(maxDim.toFloat() / w, maxDim.toFloat() / h)
        Bitmap.createScaledBitmap(
          rotated,
          (w * scale).toInt().coerceAtLeast(1),
          (h * scale).toInt().coerceAtLeast(1),
          true,
        ).also {
          if (it !== rotated) rotated.recycle()
        }
      } else {
        rotated
      }

    val baos = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 70, baos)
    scaled.recycle()
    baos.toByteArray()
  }.getOrNull()
