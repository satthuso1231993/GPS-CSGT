package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.graphics.Typeface
import android.hardware.camera2.CaptureRequest
import android.view.OrientationEventListener
import android.view.Surface
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.camera.OpticalCameraHelper
import com.example.camera.OpticalLensOption
import com.example.model.FlashOption
import com.example.model.OverlayConfig
import com.example.overlay.OverlayRenderer
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalGreen
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot

@Composable
fun CameraScreen(
    uiState: SpeedCamUiState,
    onUpdateConfig: (Boolean, (OverlayConfig) -> OverlayConfig) -> Unit,
    onCycleFlash: () -> Unit,
    onLensesDiscovered: (List<OpticalLensOption>) -> Unit,
    onSelectLens: (OpticalLensOption) -> Unit,
    onUpdateZoomBounds: (Float, Float) -> Unit,
    onSetZoom: (Float) -> Unit,
    onToggleDragMode: () -> Unit,
    onOpenEditor: (Int) -> Unit,
    onOpenGallery: () -> Unit,
    onRefreshMap: () -> Unit,
    onBeginCapture: () -> Unit,
    onImageCaptured: (Bitmap, Int, Rect?) -> Unit,
    onCaptureFailed: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val stampTypeface: Typeface? = remember(context) {
        runCatching { ResourcesCompat.getFont(context, R.font.roboto) }.getOrNull()
    }

    val captureExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { captureExecutor.shutdown() }
    }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var currentSurfaceRotation by remember { mutableIntStateOf(Surface.ROTATION_0) }
    var focusIndicatorPos by remember { mutableStateOf<Offset?>(null) }
    var showShutterFlash by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.shutterFlashTick) {
        if (uiState.shutterFlashTick > 0L) {
            showShutterFlash = true
            delay(130L)
            showShutterFlash = false
        }
    }

    LaunchedEffect(focusIndicatorPos) {
        if (focusIndicatorPos != null) {
            delay(900L)
            focusIndicatorPos = null
        }
    }

    // Track physical device rotation so portrait and landscape captures always have exact orientation
    DisposableEffect(context) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val rotation = when (orientation) {
                    in 45 until 135 -> Surface.ROTATION_270
                    in 135 until 225 -> Surface.ROTATION_180
                    in 225 until 315 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                if (rotation != currentSurfaceRotation) {
                    currentSurfaceRotation = rotation
                    imageCapture?.targetRotation = rotation
                }
            }
        }
        listener.enable()
        onDispose { listener.disable() }
    }

    // Observe CameraX zoomState LiveData so min/max zoom bounds always match the active lens
    DisposableEffect(camera, lifecycleOwner) {
        val cam = camera
        val observer = androidx.lifecycle.Observer<androidx.camera.core.ZoomState> { zs ->
            if (zs != null) {
                onUpdateZoomBounds(zs.minZoomRatio, zs.maxZoomRatio)
            }
        }
        cam?.cameraInfo?.zoomState?.observe(lifecycleOwner, observer)
        onDispose {
            cam?.cameraInfo?.zoomState?.removeObserver(observer)
        }
    }

    LaunchedEffect(uiState.flashOption, imageCapture) {
        imageCapture?.flashMode = when (uiState.flashOption) {
            FlashOption.OFF -> ImageCapture.FLASH_MODE_OFF
            FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
            FlashOption.ON -> ImageCapture.FLASH_MODE_ON
        }
    }

    LaunchedEffect(uiState.zoomRatio, camera) {
        camera?.cameraControl?.setZoomRatio(uiState.zoomRatio)
    }

    val activeCameraId = uiState.activeLens?.cameraId ?: ""

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val isLandscape = maxWidth > maxHeight
        val safeInsets = WindowInsets.statusBars
            .union(WindowInsets.navigationBars)
            .union(WindowInsets.displayCutout)

        val triggerCapture = {
            val capture = imageCapture
            val pv = previewViewRef
            if (capture != null && !uiState.isCapturing) {
                val rot = pv?.display?.rotation ?: currentSurfaceRotation
                capture.targetRotation = rot
                onBeginCapture()
                capture.takePicture(
                    captureExecutor,
                    object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            try {
                                val rawBitmap = imageProxyToBitmap(image)
                                val rotDeg = image.imageInfo.rotationDegrees
                                if (rawBitmap != null) {
                                    onImageCaptured(rawBitmap, rotDeg, null)
                                } else {
                                    onCaptureFailed("Không giải mã được khung hình camera")
                                }
                            } catch (e: Exception) {
                                onCaptureFailed(e.localizedMessage ?: "Lỗi xử lý ảnh")
                            } finally {
                                image.close()
                            }
                        }

                        override fun onError(exception: ImageCaptureException) {
                            onCaptureFailed(exception.localizedMessage ?: "Lỗi máy ảnh")
                        }
                    }
                )
            }
        }

        // Bind CameraX whenever PreviewView is ready, orientation switches, OR physical optical cameraId changes!
        LaunchedEffect(previewViewRef, isLandscape, activeCameraId) {
            val pv = previewViewRef ?: return@LaunchedEffect
            pv.post {
                val displayRot = pv.display?.rotation ?: currentSurfaceRotation
                currentSurfaceRotation = displayRot
                bindCameraUseCases(
                    context = context,
                    lifecycleOwner = lifecycleOwner,
                    previewView = pv,
                    displayRotation = displayRot,
                    flashOption = uiState.flashOption,
                    targetCameraId = activeCameraId,
                    initialZoomRatio = uiState.zoomRatio,
                    onLensesDiscovered = { lenses ->
                        if (uiState.availableLenses.isEmpty()) {
                            onLensesDiscovered(lenses)
                        }
                    },
                    onBound = { boundCamera, boundCapture ->
                        camera = boundCamera
                        imageCapture = boundCapture
                    },
                    onError = { msg -> onCaptureFailed(msg) }
                )
            }
        }

        val framedViewfinder: @Composable (Modifier, Float) -> Unit = { containerModifier, targetAspect ->
            BoxWithConstraints(
                modifier = containerModifier.background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val availW = maxWidth
                val availH = maxHeight
                val availAspect = if (availH > 0.dp) availW / availH else targetAspect
                val frameModifier = if (availAspect > targetAspect) {
                    Modifier
                        .height(availH)
                        .width(availH * targetAspect)
                } else {
                    Modifier
                        .width(availW)
                        .height(availW / targetAspect)
                }

                Box(
                    modifier = frameModifier
                        .background(Color.Black)
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                previewViewRef = this
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(uiState.isDragHudMode) {
                                if (uiState.isDragHudMode) {
                                    var draggingReticle = true
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            val w = size.width.toFloat().coerceAtLeast(1f)
                                            val h = size.height.toFloat().coerceAtLeast(1f)
                                            val rx = w * uiState.config.reticleXFraction
                                            val ry = h * uiState.config.reticleYFraction
                                            val hx = w * uiState.config.hudXFraction
                                            val hy = h * uiState.config.hudYFraction
                                            draggingReticle =
                                                hypot(start.x - rx, start.y - ry) <= hypot(start.x - hx, start.y - hy)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val w = size.width.toFloat().coerceAtLeast(1f)
                                            val h = size.height.toFloat().coerceAtLeast(1f)
                                            onUpdateConfig(false) { cfg ->
                                                if (draggingReticle) {
                                                    cfg.copy(
                                                        reticleXFraction = (cfg.reticleXFraction + dragAmount.x / w).coerceIn(0.08f, 0.92f),
                                                        reticleYFraction = (cfg.reticleYFraction + dragAmount.y / h).coerceIn(0.08f, 0.88f)
                                                    )
                                                } else {
                                                    cfg.copy(
                                                        hudXFraction = (cfg.hudXFraction + dragAmount.x / w).coerceIn(0.14f, 0.88f),
                                                        hudYFraction = (cfg.hudYFraction + dragAmount.y / h).coerceIn(0.14f, 0.86f)
                                                    )
                                                }
                                            }
                                        }
                                    )
                                } else {
                                    detectTransformGestures { _, _, zoomChange, _ ->
                                        if (zoomChange != 1f) {
                                            onSetZoom(uiState.zoomRatio * zoomChange)
                                        }
                                    }
                                }
                            }
                            .pointerInput(uiState.isDragHudMode, uiState.config.showMap) {
                                if (!uiState.isDragHudMode) {
                                    detectTapGestures { tapOffset ->
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val mapRect = OverlayRenderer.getMapRect(w, h)

                                        if (uiState.config.showMap && mapRect.contains(tapOffset.x, tapOffset.y)) {
                                            onOpenEditor(2)
                                            return@detectTapGestures
                                        }

                                        if (tapOffset.x <= w * 0.85f && tapOffset.y >= h * 0.80f) {
                                            onOpenEditor(1)
                                            return@detectTapGestures
                                        }

                                        val pv = previewViewRef
                                        val cam = camera
                                        if (pv != null && cam != null) {
                                            focusIndicatorPos = tapOffset
                                            val point = pv.meteringPointFactory.createPoint(tapOffset.x, tapOffset.y)
                                            val action = FocusMeteringAction.Builder(point).build()
                                            cam.cameraControl.startFocusAndMetering(action)
                                        }
                                    }
                                }
                            }
                    ) {
                        drawIntoCanvas { composeCanvas ->
                            OverlayRenderer.drawOverlay(
                                canvas = composeCanvas.nativeCanvas,
                                width = size.width,
                                height = size.height,
                                config = uiState.config,
                                mapBitmap = uiState.mapBitmap,
                                stampTypeface = stampTypeface,
                                isLivePreview = true
                            )
                        }

                        if (uiState.isDragHudMode) {
                            val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                            val rx = size.width * uiState.config.reticleXFraction
                            val ry = size.height * uiState.config.reticleYFraction
                            drawCircle(
                                color = Color.White.copy(alpha = 0.85f),
                                radius = 52f,
                                center = Offset(rx, ry),
                                style = Stroke(width = 3f, pathEffect = dash)
                            )
                            val hx = size.width * uiState.config.hudXFraction
                            val hy = size.height * uiState.config.hudYFraction
                            drawCircle(
                                color = SignalAmber.copy(alpha = 0.9f),
                                radius = 68f,
                                center = Offset(hx, hy),
                                style = Stroke(width = 3f, pathEffect = dash)
                            )
                        }

                        focusIndicatorPos?.let { pos ->
                            drawCircle(
                                color = Color.White.copy(alpha = 0.9f),
                                radius = 40f,
                                center = pos,
                                style = Stroke(width = 2.5f)
                            )
                        }
                    }

                    val flashAlpha by animateFloatAsState(
                        targetValue = if (showShutterFlash) 0.55f else 0f,
                        label = "shutterFlash"
                    )
                    if (flashAlpha > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.White.copy(alpha = flashAlpha))
                        )
                    }
                }
            }
        }

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    framedViewfinder(Modifier.fillMaxSize(), 3f / 2f)

                    TopLeftControlBar(
                        uiState = uiState,
                        onCycleFlash = onCycleFlash,
                        onRefreshMap = onRefreshMap,
                        onToggleDragMode = onToggleDragMode,
                        onOpenEditor = { onOpenEditor(1) },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                            .padding(start = 10.dp, top = 8.dp)
                    )
                }

                LandscapeSideDock(
                    uiState = uiState,
                    onSelectLens = onSelectLens,
                    onSetZoom = onSetZoom,
                    onOpenEditor = onOpenEditor,
                    onOpenGallery = onOpenGallery,
                    onCapture = triggerCapture,
                    modifier = Modifier
                        .fillMaxHeight()
                        .windowInsetsPadding(safeInsets)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    framedViewfinder(Modifier.fillMaxSize(), 2f / 3f)

                    TopLeftControlBar(
                        uiState = uiState,
                        onCycleFlash = onCycleFlash,
                        onRefreshMap = onRefreshMap,
                        onToggleDragMode = onToggleDragMode,
                        onOpenEditor = { onOpenEditor(1) },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                            .padding(start = 10.dp, top = 8.dp)
                    )
                }

                PortraitBottomDock(
                    uiState = uiState,
                    onSelectLens = onSelectLens,
                    onSetZoom = onSetZoom,
                    onOpenEditor = onOpenEditor,
                    onOpenGallery = onOpenGallery,
                    onCapture = triggerCapture
                )
            }
        }

        AnimatedVisibility(
            visible = uiState.isDragHudMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 56.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Kéo tâm ngắm hoặc số LED để đổi vị trí",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.35f),
                        modifier = Modifier
                            .clickable(onClick = onToggleDragMode)
                            .testTag("finish_drag_mode_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Xong", style = MaterialTheme.typography.labelLarge, color = Color.White)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.statusMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 12.dp)
        ) {
            uiState.statusMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

private fun computeEffectiveZoom(uiState: SpeedCamUiState): Pair<Float, Boolean> {
    val active = uiState.activeLens
    if (active == null) return uiState.zoomRatio to (abs(uiState.zoomRatio - 1f) < 0.08f)
    return if (active.isPhysicalSwitch) {
        val total = active.opticalMultiplier * uiState.zoomRatio
        val isPureOptical = active.isOptical && abs(uiState.zoomRatio - 1f) < 0.08f
        total to isPureOptical
    } else {
        val total = uiState.zoomRatio
        val nearOptical = uiState.availableLenses.any {
            it.isOptical && abs(it.targetZoomRatio - uiState.zoomRatio) < 0.15f
        }
        total to nearOptical
    }
}

@Composable
private fun TopLeftControlBar(
    uiState: SpeedCamUiState,
    onCycleFlash: () -> Unit,
    onRefreshMap: () -> Unit,
    onToggleDragMode: () -> Unit,
    onOpenEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (effectiveZoom, isOpticalActive) = computeEffectiveZoom(uiState)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.Black.copy(alpha = 0.62f),
            border = BorderStroke(
                1.dp,
                if (uiState.config.hasGpsFix) SignalGreen.copy(alpha = 0.7f) else SignalAmber.copy(alpha = 0.6f)
            ),
            modifier = Modifier
                .clickable(onClick = onOpenEditor)
                .testTag("gps_status_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (uiState.config.hasGpsFix) Icons.Rounded.GpsFixed else Icons.Rounded.GpsOff,
                    contentDescription = "Trạng thái GPS",
                    tint = if (uiState.config.hasGpsFix) SignalGreen else SignalAmber,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = when {
                        !uiState.config.useAutoGps -> "GPS Tay"
                        uiState.config.hasGpsFix -> "GPS ±${uiState.config.gpsAccuracyMeters?.toInt() ?: 5}m"
                        else -> "Đang dò GPS"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                )
            }
        }

        // Optical vs Digital Zoom Live Indicator Badge
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.Black.copy(alpha = 0.62f),
            border = BorderStroke(
                1.dp,
                if (isOpticalActive) SignalGreen.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.28f)
            )
        ) {
            Text(
                text = "${OpticalCameraHelper.formatZoomLabel(effectiveZoom)} ${if (isOpticalActive) "Quang" else "Số"}",
                style = MaterialTheme.typography.labelMedium,
                color = if (isOpticalActive) SignalGreen else Color.White,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
            )
        }

        CompactCircleIconButton(
            onClick = onCycleFlash,
            contentDescription = "Đèn Flash",
            testTag = "flash_toggle_button"
        ) {
            val icon = when (uiState.flashOption) {
                FlashOption.OFF -> Icons.Rounded.FlashOff
                FlashOption.AUTO -> Icons.Rounded.FlashAuto
                FlashOption.ON -> Icons.Rounded.FlashOn
            }
            Icon(
                imageVector = icon,
                contentDescription = "Flash",
                tint = if (uiState.flashOption == FlashOption.ON) SignalAmber else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        CompactCircleIconButton(
            onClick = onRefreshMap,
            contentDescription = "Tải lại bản đồ",
            testTag = "refresh_map_button"
        ) {
            if (uiState.isLoadingMap) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Tải lại bản đồ",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        CompactCircleIconButton(
            onClick = onToggleDragMode,
            contentDescription = "Di chuyển tâm ngắm và LED",
            highlighted = uiState.isDragHudMode,
            testTag = "drag_hud_button"
        ) {
            Icon(
                imageVector = Icons.Rounded.OpenWith,
                contentDescription = "Di chuyển HUD",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LandscapeSideDock(
    uiState: SpeedCamUiState,
    onSelectLens: (OpticalLensOption) -> Unit,
    onSetZoom: (Float) -> Unit,
    onOpenEditor: (Int) -> Unit,
    onOpenGallery: () -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.width(106.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenEditor(0) }
                    .testTag("edit_overlay_button")
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Sửa thông số",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${uiState.config.effectiveSpeedText} km/h",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "${uiState.config.distanceText} m",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                    )
                }
            }

            // Real Optical Lens Switcher Grid (shows phone's actual physical/logical optical lenses)
            val lenses = uiState.availableLenses
            if (lenses.isNotEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    lenses.chunked(2).forEach { rowLenses ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            rowLenses.forEach { lens ->
                                val isActive = isLensSelected(uiState, lens)
                                Surface(
                                    shape = CircleShape,
                                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    border = if (lens.isOptical && !isActive) {
                                        BorderStroke(1.dp, SignalGreen.copy(alpha = 0.55f))
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clickable { onSelectLens(lens) }
                                        .testTag("lens_${lens.label}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = lens.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                ZoomStrip(
                    uiState = uiState,
                    onSelectLens = onSelectLens,
                    onSetZoom = onSetZoom
                )
            }

            ShutterButton(
                isCapturing = uiState.isCapturing,
                onClick = onCapture
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GalleryThumbnailButton(
                    latestPhoto = uiState.savedPhotos.firstOrNull(),
                    onClick = onOpenGallery
                )
                IconButton(
                    onClick = { onOpenEditor(1) },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("edit_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Cài đặt thông tin & bản đồ",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PortraitBottomDock(
    uiState: SpeedCamUiState,
    onSelectLens: (OpticalLensOption) -> Unit,
    onSetZoom: (Float) -> Unit,
    onOpenEditor: (Int) -> Unit,
    onOpenGallery: () -> Unit,
    onCapture: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .clickable { onOpenEditor(0) }
                        .testTag("quick_speed_dist_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Sửa tốc độ và khoảng cách",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "${uiState.config.effectiveSpeedText} km/h  •  ${uiState.config.distanceText} m",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                ZoomStrip(
                    uiState = uiState,
                    onSelectLens = onSelectLens,
                    onSetZoom = onSetZoom
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GalleryThumbnailButton(
                    latestPhoto = uiState.savedPhotos.firstOrNull(),
                    onClick = onOpenGallery
                )

                ShutterButton(
                    isCapturing = uiState.isCapturing,
                    onClick = onCapture
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .clickable { onOpenEditor(1) }
                        .testTag("edit_overlay_button")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Tùy chỉnh thông tin và bản đồ",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Tùy chỉnh",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

private fun isLensSelected(uiState: SpeedCamUiState, lens: OpticalLensOption): Boolean {
    val active = uiState.activeLens ?: return false
    return if (lens.isPhysicalSwitch) {
        active.cameraId == lens.cameraId && abs(uiState.zoomRatio - 1f) < 0.25f
    } else {
        active.cameraId == lens.cameraId && abs(uiState.zoomRatio - lens.targetZoomRatio) < 0.25f
    }
}

@Composable
private fun ZoomStrip(
    uiState: SpeedCamUiState,
    onSelectLens: (OpticalLensOption) -> Unit,
    onSetZoom: (Float) -> Unit
) {
    val lenses = uiState.availableLenses
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Black.copy(alpha = 0.54f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (lenses.isNotEmpty()) {
                lenses.forEach { lens ->
                    val active = isLensSelected(uiState, lens)
                    Surface(
                        shape = CircleShape,
                        color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                        border = if (lens.isOptical && !active) {
                            BorderStroke(1.dp, SignalGreen.copy(alpha = 0.55f))
                        } else {
                            null
                        },
                        modifier = Modifier
                            .size(34.dp)
                            .clickable { onSelectLens(lens) }
                            .testTag("lens_${lens.label}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = lens.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                }
            } else {
                listOf(1f, 2f, 3f, 5f).filter { it <= uiState.maxZoomRatio + 0.1f }.forEach { stop ->
                    val active = abs(uiState.zoomRatio - stop) < 0.35f
                    Surface(
                        shape = CircleShape,
                        color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier
                            .size(34.dp)
                            .clickable { onSetZoom(stop) }
                            .testTag("zoom_${stop.toInt()}x")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${stop.toInt()}x",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShutterButton(
    isCapturing: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(66.dp)
            .clip(CircleShape)
            .border(3.dp, Color.White, CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(if (isCapturing) Color.Gray else MaterialTheme.colorScheme.primary)
            .clickable(enabled = !isCapturing, onClick = onClick)
            .testTag("shutter_button"),
        contentAlignment = Alignment.Center
    ) {
        if (isCapturing) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = Color.White,
                strokeWidth = 2.5.dp
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = "Chụp ảnh",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun GalleryThumbnailButton(
    latestPhoto: com.example.model.CapturedPhoto?,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .border(1.5.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("gallery_button"),
        contentAlignment = Alignment.Center
    ) {
        if (latestPhoto != null) {
            AsyncImage(
                model = latestPhoto.uri,
                contentDescription = "Mở thư viện ảnh",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.PhotoLibrary,
                contentDescription = "Mở thư viện ảnh",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun CompactCircleIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    highlighted: Boolean = false,
    testTag: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (highlighted) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.56f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
        modifier = Modifier
            .size(38.dp)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@OptIn(ExperimentalCamera2Interop::class)
private fun bindCameraUseCases(
    context: Context,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    previewView: PreviewView,
    displayRotation: Int,
    flashOption: FlashOption,
    targetCameraId: String,
    initialZoomRatio: Float,
    onLensesDiscovered: (List<OpticalLensOption>) -> Unit,
    onBound: (Camera, ImageCapture) -> Unit,
    onError: (String) -> Unit
) {
    val providerFuture = ProcessCameraProvider.getInstance(context)
    providerFuture.addListener({
        runCatching {
            val cameraProvider = providerFuture.get()
            val discoveredLenses = OpticalCameraHelper.discoverBackLenses(context, cameraProvider)
            onLensesDiscovered(discoveredLenses)

            // Use native 4:3 aspect selector without forcing non-standard sizes so OEM HALs
            // engage real optical telephoto lenses cleanly!
            val aspectResolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .build()

            val previewBuilder = Preview.Builder()
                .setTargetRotation(displayRotation)
                .setResolutionSelector(aspectResolutionSelector)

            // Enable Optical Image Stabilization (OIS) when supported by the telephoto/main lens
            Camera2Interop.Extender(previewBuilder).setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
            )

            val preview = previewBuilder.build()
                .also { it.surfaceProvider = previewView.surfaceProvider }

            val captureBuilder = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setResolutionSelector(aspectResolutionSelector)
                .setJpegQuality(90)
                .setTargetRotation(displayRotation)
                .setFlashMode(
                    when (flashOption) {
                        FlashOption.OFF -> ImageCapture.FLASH_MODE_OFF
                        FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
                        FlashOption.ON -> ImageCapture.FLASH_MODE_ON
                    }
                )

            Camera2Interop.Extender(captureBuilder).setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
            )

            val capture = captureBuilder.build()

            val groupBuilder = UseCaseGroup.Builder()
                .addUseCase(preview)
                .addUseCase(capture)
            previewView.viewPort?.let { groupBuilder.setViewPort(it) }

            val effectiveId = targetCameraId.ifBlank {
                discoveredLenses.firstOrNull { abs(it.opticalMultiplier - 1f) < 0.1f }?.cameraId
                    ?: discoveredLenses.firstOrNull()?.cameraId.orEmpty()
            }
            val selector = OpticalCameraHelper.buildSelectorForCameraId(cameraProvider, effectiveId)

            cameraProvider.unbindAll()
            val boundCamera = cameraProvider.bindToLifecycle(
                lifecycleOwner,
                selector,
                groupBuilder.build()
            )
            boundCamera.cameraControl.setZoomRatio(initialZoomRatio)
            onBound(boundCamera, capture)
        }.onFailure { err ->
            onError(err.localizedMessage ?: "Không thể khởi động camera")
        }
    }, ContextCompat.getMainExecutor(context))
}

private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
    return runCatching {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        buffer.rewind()
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sampleSize = 1
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxSide / (sampleSize * 2) >= 1920) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: image.toBitmap()
    }.getOrElse {
        runCatching { image.toBitmap() }.getOrNull()
    }
}
