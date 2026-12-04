/*
 * Spektrafilm for Android — Porcelain-Ivory & Ruby-Crimson tactile camera body. GPLv3.
 * Film modeling powered by spektrafilm.
 *
 * Designed to match the app's launcher icon palette (Porcelain Ivory, Charcoal Slate, Ruby
 * Crimson) with a clean single-screen industrial camera layout:
 *   - Uncluttered 3-item top plate (Flash / live 36-frame roll counter / Darkroom)
 *   - Edge-to-edge optical viewfinder with tap-to-focus reticle, ISO HUD, 35mm-eq focal pills & flip
 *   - Floating overlay drawers for Film Roll & Tools so the viewfinder never squishes
 *   - Film Capsule Card (real ISO) + EV Box + sliding tape-measure EV dial with haptic detents
 *   - Concentric dial lines behind a signature Ruby-Crimson mechanical shutter
 */
package com.spectrafilm.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private enum class CameraDrawer { NONE, FILM, TOOLS }

@Composable
internal fun WorkbenchCameraBody(
    selection: WorkbenchSelection,
    onSelectionChange: (WorkbenchSelection) -> Unit,
    presets: List<BuiltInPreset>,
    selectedPreset: BuiltInPreset?,
    packagingByStock: Map<String, PackagingEntry>,
    preview: Bitmap?,
    hasPhoto: Boolean,
    onOpenPhotoPicker: () -> Unit,
    onOpenRawPicker: () -> Unit,
    onOpenDarkroom: () -> Unit,
    onOpenLightTable: () -> Unit,
    onUsePhoto: (Uri, WorkbenchSelection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val haptic = LocalHapticFeedback.current
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val store = remember(context) { CaptureFileStore(context) }
    val hasCamera = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var shutterPulse by remember { mutableIntStateOf(0) }
    var shutterCurtainClosed by remember { mutableStateOf(false) }
    var captureGeneration by remember { mutableIntStateOf(0) }
    var captureError by rememberSaveable { mutableStateOf<String?>(null) }
    var previewStatus by remember { mutableStateOf(CameraPreviewStatus()) }
    var activeDrawer by rememberSaveable { mutableStateOf(CameraDrawer.NONE) }
    val pendingFile = pendingPath?.let(::File)

    LaunchedEffect(shutterPulse) {
        if (shutterPulse > 0) {
            shutterCurtainClosed = true
            delay(130)
            shutterCurtainClosed = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionGranted = granted
        permissionDenied = !granted
    }
    val flashMode = when (selection.flash) {
        WorkbenchFlash.AUTO -> ImageCapture.FLASH_MODE_AUTO
        WorkbenchFlash.OFF -> ImageCapture.FLASH_MODE_OFF
        WorkbenchFlash.ON -> ImageCapture.FLASH_MODE_ON
    }
    SideEffect { previewStatus.imageCapture?.flashMode = flashMode }

    fun discardPending() {
        pendingPath?.let { runCatching { store.discard(File(it)) } }
        pendingPath = null
    }

    fun capturePhoto() {
        val capture = previewStatus.imageCapture
        if (!previewStatus.ready || capture == null || capturing) return
        val file = runCatching { store.newFile() }.getOrNull()
        if (file == null) {
            captureError = resources.getString(R.string.camera_capture_unavailable)
            return
        }
        val requestGeneration = captureGeneration
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        shutterPulse++
        capturing = true
        captureError = null
        activeDrawer = CameraDrawer.NONE
        capture.flashMode = flashMode
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (requestGeneration == captureGeneration) {
                        pendingPath = file.absolutePath
                        capturing = false
                    } else {
                        runCatching { store.discard(file) }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    runCatching { store.discard(file) }
                    capturing = false
                    captureError = resources.getString(
                        R.string.camera_capture_failed,
                        exception.message ?: "ImageCaptureException",
                    )
                }
            },
        )
    }

    BackHandler(enabled = pendingFile != null || activeDrawer != CameraDrawer.NONE) {
        if (pendingFile != null) {
            discardPending()
        } else {
            activeDrawer = CameraDrawer.NONE
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            captureGeneration++
            if (activity?.isChangingConfigurations != true) {
                pendingPath?.let { runCatching { store.discard(File(it)) } }
            }
        }
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA,
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val stockEntry = selectedPreset?.let { StockCatalog.entry(context, it.filmProfile) }
    val loadedStockName = stockEntry?.displayName
        ?: selectedPreset?.let { StockCatalog.displayName(context, it.filmProfile) }
        ?: stringResource(R.string.workbench_title)
    val isoText = stockEntry?.iso?.let { "ISO $it" } ?: "35MM"
    val loadedPackaging = selectedPreset?.let { packagingByStock[it.filmProfile] }
    val toolsModified = selection.grain != 1f ||
        selection.halation != 1f ||
        !selection.finishingConfig().isIdentity

    Column(modifier.fillMaxSize().background(WorkbenchBody)) {
        CameraTopPlate(
            flash = selection.flash,
            frameNumber = selection.nextFrame,
            capturing = capturing,
            onFlash = {
                onSelectionChange(selection.copy(flash = nextFlash(selection.flash)))
            },
            onOpenDarkroom = onOpenDarkroom,
        )

        // Full-bleed edge-to-edge optical viewfinder + floating drawer overlay so opening
        // the Film Roll or Tools panel never squishes the live preview.
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(WorkbenchVoid),
        ) {
            when {
                pendingFile != null -> CaptureConfirmation(
                    file = pendingFile,
                    store = store,
                    errorMessage = captureError,
                    onRetake = {
                        discardPending()
                        captureError = null
                    },
                    onUse = {
                        val file = pendingFile
                        val uri = runCatching { store.uriFor(file) }.getOrNull()
                        if (uri == null) {
                            captureError = resources.getString(R.string.camera_capture_unavailable)
                        } else {
                            pendingPath = null
                            onUsePhoto(uri, selection.advanceFrame())
                        }
                    },
                )
                !hasCamera -> CameraMessage(
                    body = stringResource(R.string.camera_unavailable),
                    onOpenPhotoPicker = onOpenPhotoPicker,
                )
                !permissionGranted -> PermissionExplanation(
                    denied = permissionDenied,
                    onAllow = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null),
                                ),
                            )
                        }
                    },
                    onOpenPhotoPicker = onOpenPhotoPicker,
                )
                else -> OpticalViewfinder(
                    context = context,
                    lifecycleOwner = lifecycleOwner,
                    hudText = "$isoText · $loadedStockName",
                    lensFacing = if (selection.lens == WorkbenchLens.BACK) {
                        CameraSelector.LENS_FACING_BACK
                    } else {
                        CameraSelector.LENS_FACING_FRONT
                    },
                    capturing = capturing,
                    previewStatus = previewStatus,
                    onStatus = { previewStatus = it },
                    onFlip = {
                        onSelectionChange(
                            selection.copy(
                                lens = if (selection.lens == WorkbenchLens.BACK) {
                                    WorkbenchLens.FRONT
                                } else {
                                    WorkbenchLens.BACK
                                },
                            ),
                        )
                    },
                )
            }

            // Mechanical shutter curtain blackout
            val curtainAlpha by animateFloatAsState(
                targetValue = if (shutterCurtainClosed) 0.96f else 0f,
                animationSpec = tween(durationMillis = if (shutterCurtainClosed) 45 else 110),
                label = "shutterCurtain",
            )
            if (curtainAlpha > 0.01f) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = curtainAlpha)))
            }

            // Dismissible scrim + floating drawer anchored to the bottom of the viewfinder
            if (pendingFile == null && activeDrawer != CameraDrawer.NONE) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { activeDrawer = CameraDrawer.NONE },
                )
            }

            if (pendingFile == null) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = activeDrawer != CameraDrawer.NONE,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    val drawerShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(drawerShape)
                            .background(WorkbenchBody)
                            .border(1.dp, WorkbenchLine, drawerShape),
                    ) {
                        // Subtle drag-handle pill
                        Box(
                            Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(top = 8.dp, bottom = 2.dp)
                                .width(34.dp)
                                .height(3.5.dp)
                                .clip(CircleShape)
                                .background(WorkbenchLineBright),
                        )
                        when (activeDrawer) {
                            CameraDrawer.FILM -> {
                                if (selectedPreset != null) {
                                    LoadedFilmStrip(
                                        name = BuiltInPresets.displayName(context, selectedPreset),
                                        description = BuiltInPresets.displayDescription(context, selectedPreset),
                                    )
                                }
                                FilmRail(
                                    presets = presets,
                                    packagingByStock = packagingByStock,
                                    selectedId = selectedPreset?.id.orEmpty(),
                                    onSelect = { preset ->
                                        onSelectionChange(selection.copy(presetId = preset.id))
                                    },
                                )
                            }
                            CameraDrawer.TOOLS -> {
                                CameraMeterDeck(
                                    selection = selection,
                                    onSelectionChange = onSelectionChange,
                                    photoMode = false,
                                    showExposure = false,
                                )
                                WorkbenchFinishingOptions(
                                    selection = selection,
                                    onSelectionChange = onSelectionChange,
                                )
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PlateTextButton(
                                        label = stringResource(R.string.workbench_action_photo),
                                        description = stringResource(R.string.workbench_open_photo),
                                        onClick = {
                                            activeDrawer = CameraDrawer.NONE
                                            onOpenPhotoPicker()
                                        },
                                    )
                                    PlateTextButton(
                                        label = stringResource(R.string.workbench_action_raw),
                                        description = stringResource(R.string.workbench_open_raw),
                                        onClick = {
                                            activeDrawer = CameraDrawer.NONE
                                            onOpenRawPicker()
                                        },
                                    )
                                    PlateTextButton(
                                        label = stringResource(R.string.workbench_action_darkroom),
                                        description = stringResource(R.string.workbench_darkroom),
                                        accent = true,
                                        onClick = {
                                            activeDrawer = CameraDrawer.NONE
                                            onOpenDarkroom()
                                        },
                                    )
                                }
                            }
                            CameraDrawer.NONE -> Unit
                        }
                    }
                }
            }
        }

        val errorText = captureError ?: if (previewStatus.failed) {
            stringResource(R.string.camera_failed)
        } else {
            null
        }
        if (errorText != null && pendingFile == null) {
            Text(
                errorText,
                color = WorkbenchCrimson,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WorkbenchBlush)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        if (pendingFile == null) {
            CameraIndustrialDeck(
                selection = selection,
                loadedStockName = loadedStockName,
                isoText = isoText,
                loadedPackaging = loadedPackaging,
                preview = preview,
                hasPhoto = hasPhoto,
                ready = previewStatus.ready && hasCamera && permissionGranted,
                capturing = capturing,
                activeDrawer = activeDrawer,
                toolsModified = toolsModified,
                onExposureChange = { ev -> onSelectionChange(selection.copy(exposureEv = ev)) },
                onToggleDrawer = { drawer ->
                    activeDrawer = if (activeDrawer == drawer) CameraDrawer.NONE else drawer
                },
                onCapture = ::capturePhoto,
                onOpenLightTableOrPicker = {
                    if (hasPhoto) onOpenLightTable() else onOpenPhotoPicker()
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Ultra-clean 3-item top plate: [Flash]   01 / 36 · RAW   [Darkroom]
// ---------------------------------------------------------------------------

@Composable
private fun CameraTopPlate(
    flash: WorkbenchFlash,
    frameNumber: Int,
    capturing: Boolean,
    onFlash: () -> Unit,
    onOpenDarkroom: () -> Unit,
) {
    val flashDesc = stringResource(
        when (flash) {
            WorkbenchFlash.AUTO -> R.string.workbench_flash_auto
            WorkbenchFlash.OFF -> R.string.workbench_flash_off
            WorkbenchFlash.ON -> R.string.workbench_flash_on
        },
    )
    val darkroomDesc = stringResource(R.string.workbench_darkroom)

    Row(
        Modifier
            .fillMaxWidth()
            .background(WorkbenchBody)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left: Crisp circular Flash toggle
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (flash == WorkbenchFlash.ON) WorkbenchBlush else WorkbenchCard)
                .border(
                    1.dp,
                    if (flash == WorkbenchFlash.ON) WorkbenchCrimson else WorkbenchInk.copy(alpha = 0.25f),
                    CircleShape,
                )
                .clickable(enabled = !capturing, role = Role.Button, onClick = onFlash)
                .semantics { contentDescription = flashDesc },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(20.dp)) {
                val color = if (flash == WorkbenchFlash.ON) WorkbenchCrimson else WorkbenchInk
                val bolt = Path().apply {
                    moveTo(size.width * 0.56f, size.height * 0.12f)
                    lineTo(size.width * 0.28f, size.height * 0.54f)
                    lineTo(size.width * 0.52f, size.height * 0.54f)
                    lineTo(size.width * 0.44f, size.height * 0.88f)
                    lineTo(size.width * 0.72f, size.height * 0.46f)
                    lineTo(size.width * 0.48f, size.height * 0.46f)
                    close()
                }
                drawPath(
                    bolt,
                    color = color,
                    style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round),
                )
                if (flash == WorkbenchFlash.OFF) {
                    drawLine(
                        color = WorkbenchInk,
                        start = Offset(size.width * 0.18f, size.height * 0.18f),
                        end = Offset(size.width * 0.82f, size.height * 0.82f),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                } else if (flash == WorkbenchFlash.AUTO) {
                    drawCircle(
                        color = WorkbenchCrimson,
                        radius = 2.4.dp.toPx(),
                        center = Offset(size.width * 0.80f, size.height * 0.22f),
                    )
                }
            }
        }

        // Center: Avant-garde editorial 36-frame counter with crimson slash & stacked EXP
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                String.format(Locale.US, "%02d", frameNumber),
                color = WorkbenchInk,
                fontSize = 22.sp,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Black,
            )
            Text(
                "/",
                color = WorkbenchCrimson,
                fontSize = 18.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
            Column(verticalArrangement = Arrangement.spacedBy((-2).dp)) {
                Text(
                    "${WorkbenchSelection.ROLL_LENGTH}",
                    color = WorkbenchInk,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 10.sp,
                )
                Text(
                    "EXP·35",
                    color = WorkbenchMuted,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                    lineHeight = 9.sp,
                )
            }
        }

        // Right: Crisp circular Sliders / Darkroom button
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(WorkbenchCard)
                .border(1.dp, WorkbenchInk.copy(alpha = 0.25f), CircleShape)
                .clickable(enabled = !capturing, role = Role.Button, onClick = onOpenDarkroom)
                .semantics { contentDescription = darkroomDesc },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(20.dp)) {
                val stroke = 1.5.dp.toPx()
                val y1 = size.height * 0.34f
                val y2 = size.height * 0.66f
                drawLine(WorkbenchInk, Offset(size.width * 0.15f, y1), Offset(size.width * 0.85f, y1), stroke, StrokeCap.Round)
                drawLine(WorkbenchInk, Offset(size.width * 0.15f, y2), Offset(size.width * 0.85f, y2), stroke, StrokeCap.Round)
                drawCircle(WorkbenchCard, radius = 3.dp.toPx(), center = Offset(size.width * 0.36f, y1))
                drawCircle(WorkbenchInk, radius = 3.dp.toPx(), center = Offset(size.width * 0.36f, y1), style = Stroke(stroke))
                drawCircle(WorkbenchCard, radius = 3.dp.toPx(), center = Offset(size.width * 0.64f, y2))
                drawCircle(WorkbenchCrimson, radius = 3.dp.toPx(), center = Offset(size.width * 0.64f, y2), style = Stroke(stroke))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Edge-to-edge optical viewfinder: tap-to-focus, pinch zoom, 35mm-eq pills, flip
// ---------------------------------------------------------------------------

@Composable
private fun OpticalViewfinder(
    context: android.content.Context,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    hudText: String,
    lensFacing: Int,
    capturing: Boolean,
    previewStatus: CameraPreviewStatus,
    onStatus: (CameraPreviewStatus) -> Unit,
    onFlip: () -> Unit,
) {
    val flipDescription = stringResource(R.string.camera_action_flip)
    val haptic = LocalHapticFeedback.current
    var requestedZoom by remember(lensFacing) { mutableStateOf(1f) }
    var boundPreviewView by remember { mutableStateOf<PreviewView?>(null) }
    var focusTap by remember { mutableStateOf<Offset?>(null) }
    var focusGeneration by remember { mutableIntStateOf(0) }
    val currentCapturing by rememberUpdatedState(capturing)
    val currentCamera by rememberUpdatedState(previewStatus.camera)
    val currentPreviewView by rememberUpdatedState(boundPreviewView)

    LaunchedEffect(previewStatus.minZoom, previewStatus.maxZoom, lensFacing) {
        requestedZoom = clampZoomRatio(
            requestedZoom,
            previewStatus.minZoom,
            previewStatus.maxZoom,
        )
    }
    LaunchedEffect(focusGeneration) {
        if (focusGeneration > 0) {
            delay(1100)
            focusTap = null
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CameraPreview(
            context = context,
            lifecycleOwner = lifecycleOwner,
            lensFacing = lensFacing,
            onStatus = onStatus,
            zoomRatio = requestedZoom,
            onPreviewView = { boundPreviewView = it },
            modifier = Modifier.fillMaxSize(),
        )
        // Tap-to-focus & metering layer + 2-finger-only pinch zoom
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(lensFacing) {
                    detectTapGestures { offset ->
                        if (currentCapturing) return@detectTapGestures
                        val view = currentPreviewView ?: return@detectTapGestures
                        val cam = currentCamera ?: return@detectTapGestures
                        focusTap = offset
                        focusGeneration++
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runCatching {
                            val point = view.meteringPointFactory.createPoint(offset.x, offset.y)
                            val action = FocusMeteringAction.Builder(point)
                                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                .build()
                            cam.cameraControl.startFocusAndMetering(action)
                        }
                    }
                }
                .pointerInput(lensFacing, previewStatus.minZoom, previewStatus.maxZoom) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2 && !currentCapturing) {
                                val zoom = event.calculateZoom()
                                if (zoom.isFinite() && zoom > 0f && abs(zoom - 1f) > 0.002f) {
                                    requestedZoom = clampZoomRatio(
                                        requestedZoom * zoom,
                                        previewStatus.minZoom,
                                        previewStatus.maxZoom,
                                    )
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
                },
        )

        // Avant-garde asymmetric optical framing overlay (editorial crop marks + off-center axis)
        Canvas(Modifier.fillMaxSize()) {
            val hair = 0.75.dp.toPx()
            val faint = Color.White.copy(alpha = 0.22f)
            val sharp = Color.White.copy(alpha = 0.52f)
            val inset = 14.dp.toPx()
            val arm = 16.dp.toPx()

            // Asymmetric L-brackets (top-left bold double tick, bottom-right crimson accent tick)
            drawLine(sharp, Offset(inset, inset), Offset(inset + arm, inset), 1.4.dp.toPx())
            drawLine(sharp, Offset(inset, inset), Offset(inset, inset + arm), 1.4.dp.toPx())
            drawLine(sharp, Offset(size.width - inset, inset), Offset(size.width - inset - arm * 0.6f, inset), hair)
            drawLine(sharp, Offset(size.width - inset, inset), Offset(size.width - inset, inset + arm * 0.6f), hair)
            drawLine(sharp, Offset(inset, size.height - inset), Offset(inset + arm * 0.6f, size.height - inset), hair)
            drawLine(sharp, Offset(inset, size.height - inset), Offset(inset, size.height - inset - arm * 0.6f), hair)
            drawLine(
                WorkbenchCrimson.copy(alpha = 0.85f),
                Offset(size.width - inset, size.height - inset),
                Offset(size.width - inset - arm, size.height - inset),
                1.6.dp.toPx(),
            )
            drawLine(
                WorkbenchCrimson.copy(alpha = 0.85f),
                Offset(size.width - inset, size.height - inset),
                Offset(size.width - inset, size.height - inset - arm),
                1.6.dp.toPx(),
            )

            // Fine off-center golden-ratio crosshairs (broken in center so subject stays clean)
            val gx = size.width * 0.382f
            val gy = size.height * 0.618f
            drawLine(faint, Offset(gx, inset * 2.5f), Offset(gx, gy - 24.dp.toPx()), hair)
            drawLine(faint, Offset(gx, gy + 24.dp.toPx()), Offset(gx, size.height - inset * 2.5f), hair)
            drawLine(faint, Offset(inset * 2.5f, gy), Offset(gx - 24.dp.toPx(), gy), hair)
            drawLine(faint, Offset(gx + 24.dp.toPx(), gy), Offset(size.width - inset * 2.5f, gy), hair)
            // Small registration cross at golden intersection
            val rCross = 4.dp.toPx()
            drawLine(sharp, Offset(gx - rCross, gy), Offset(gx + rCross, gy), 1.dp.toPx())
            drawLine(sharp, Offset(gx, gy - rCross), Offset(gx, gy + rCross), 1.dp.toPx())
        }

        // Animated tap-to-focus rangefinder reticle
        val tapPos = focusTap
        if (tapPos != null) {
            val reticleSizePx = with(LocalDensity.current) { 54.dp.toPx() }
            val reticleScale by animateFloatAsState(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 160),
                label = "focusReticle",
            )
            Canvas(
                Modifier
                    .offset {
                        IntOffset(
                            (tapPos.x - reticleSizePx / 2f).roundToInt(),
                            (tapPos.y - reticleSizePx / 2f).roundToInt(),
                        )
                    }
                    .size(54.dp)
                    .scale(reticleScale),
            ) {
                val arm = 12.dp.toPx()
                val s = 1.6.dp.toPx()
                val c = Color.White.copy(alpha = 0.94f)
                // Four rangefinder corner brackets
                drawLine(c, Offset(0f, 0f), Offset(arm, 0f), s)
                drawLine(c, Offset(0f, 0f), Offset(0f, arm), s)
                drawLine(c, Offset(size.width, 0f), Offset(size.width - arm, 0f), s)
                drawLine(c, Offset(size.width, 0f), Offset(size.width, arm), s)
                drawLine(c, Offset(0f, size.height), Offset(arm, size.height), s)
                drawLine(c, Offset(0f, size.height), Offset(0f, size.height - arm), s)
                drawLine(c, Offset(size.width, size.height), Offset(size.width - arm, size.height), s)
                drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - arm), s)
                // Ruby-Crimson center focus dot
                drawCircle(WorkbenchCrimson, radius = 2.4.dp.toPx(), center = center)
            }
        }

        // Top-left discreet translucent ISO + stock pill
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.36f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                hudText,
                color = Color.White.copy(alpha = 0.94f),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Bottom-center floating 35mm-equivalent focal circular pills
        FloatingFocalPills(
            ratio = previewStatus.zoomRatio,
            minZoom = previewStatus.minZoom,
            maxZoom = previewStatus.maxZoom,
            enabled = previewStatus.ready && !capturing,
            onSet = { ratio ->
                requestedZoom = clampZoomRatio(
                    ratio,
                    previewStatus.minZoom,
                    previewStatus.maxZoom,
                )
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
        )

        // Bottom-right clean pure white circular Flip Camera button
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .size(38.dp)
                .alpha(if (previewStatus.canFlip && !capturing) 1f else 0.35f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.92f))
                .clickable(
                    enabled = previewStatus.canFlip && !capturing,
                    role = Role.Button,
                    onClick = onFlip,
                )
                .semantics { contentDescription = flipDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                SpectraIcons.FlipCamera,
                contentDescription = null,
                tint = WorkbenchInk,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun FloatingFocalPills(
    ratio: Float,
    minZoom: Float,
    maxZoom: Float,
    enabled: Boolean,
    onSet: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val presets = zoomPresetRatios(minZoom, maxZoom)
    val items = if (presets.isNotEmpty()) presets else listOf(1f)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { preset ->
            val selected = abs(ratio - preset) < 0.08f
            val focalMm = (preset * 24f).roundToInt()
            val setDesc = stringResource(R.string.workbench_zoom_set, formatZoomRatio(preset))
            Column(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) Color.White.copy(alpha = 0.96f)
                        else Color.Black.copy(alpha = 0.36f),
                    )
                    .clickable(enabled = enabled, role = Role.Button) { onSet(preset) }
                    .semantics {
                        contentDescription = setDesc
                        this.selected = selected
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    "$focalMm",
                    color = if (selected) WorkbenchCrimson else Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    lineHeight = 11.sp,
                    maxLines = 1,
                )
                Text(
                    "mm",
                    color = if (selected) WorkbenchCrimson.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.72f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.sp,
                    lineHeight = 8.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Industrial Porcelain-Ivory Camera Deck with concentric etched dial rings
// ---------------------------------------------------------------------------

@Composable
private fun CameraIndustrialDeck(
    selection: WorkbenchSelection,
    loadedStockName: String,
    isoText: String,
    loadedPackaging: PackagingEntry?,
    preview: Bitmap?,
    hasPhoto: Boolean,
    ready: Boolean,
    capturing: Boolean,
    activeDrawer: CameraDrawer,
    toolsModified: Boolean,
    onExposureChange: (Float) -> Unit,
    onToggleDrawer: (CameraDrawer) -> Unit,
    onCapture: () -> Unit,
    onOpenLightTableOrPicker: () -> Unit,
) {
    val evText = if (selection.exposureEv == 0f) {
        "±0.0"
    } else {
        String.format(Locale.US, "%+.1f", selection.exposureEv)
    }

    Box(
        Modifier
            .fillMaxWidth()
            .background(WorkbenchBody)
            .clipToBounds(),
    ) {
        // Avant-garde asymmetric graphic deck: eccentric arcs, oblique axis slash & crimson ribbon curve
        Canvas(Modifier.matchParentSize()) {
            val shutterCenter = Offset(size.width / 2f, size.height - 52.dp.toPx())
            val eccentric = Offset(shutterCenter.x - 34.dp.toPx(), shutterCenter.y + 14.dp.toPx())
            val inkHair = WorkbenchInk.copy(alpha = 0.14f)
            val warmHair = WorkbenchLineBright.copy(alpha = 0.72f)
            val stroke = 0.9.dp.toPx()

            // Off-center eccentric technical arcs (deliberately breaking symmetry)
            drawCircle(warmHair, radius = 78.dp.toPx(), center = eccentric, style = Stroke(stroke))
            drawCircle(inkHair, radius = 124.dp.toPx(), center = eccentric, style = Stroke(stroke))
            drawArc(
                color = inkHair,
                startAngle = -145f,
                sweepAngle = 95f,
                useCenter = false,
                topLeft = Offset(shutterCenter.x - 54.dp.toPx(), shutterCenter.y - 54.dp.toPx()),
                size = Size(108.dp.toPx(), 108.dp.toPx()),
                style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
            )

            // Oblique architectural diagonal slash crossing behind the shutter
            drawLine(
                color = inkHair,
                start = Offset(size.width * 0.14f, size.height),
                end = Offset(size.width * 0.88f, size.height * 0.34f),
                strokeWidth = stroke,
            )

            // Expressive asymmetric crimson ribbon sweep (echoing the icon's red ribbon)
            val ribbon = Path().apply {
                moveTo(shutterCenter.x + 38.dp.toPx(), shutterCenter.y + 34.dp.toPx())
                cubicTo(
                    shutterCenter.x + 76.dp.toPx(),
                    shutterCenter.y + 12.dp.toPx(),
                    shutterCenter.x + 88.dp.toPx(),
                    shutterCenter.y - 24.dp.toPx(),
                    shutterCenter.x + 122.dp.toPx(),
                    shutterCenter.y - 36.dp.toPx(),
                )
            }
            drawPath(
                ribbon,
                color = WorkbenchCrimson.copy(alpha = 0.55f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )

            // Micro editorial registration marks (+)
            val cross = 3.5.dp.toPx()
            val m1 = Offset(size.width * 0.25f, shutterCenter.y - 22.dp.toPx())
            val m2 = Offset(size.width * 0.74f, shutterCenter.y + 24.dp.toPx())
            listOf(m1, m2).forEach { pt ->
                drawLine(WorkbenchInk.copy(alpha = 0.30f), Offset(pt.x - cross, pt.y), Offset(pt.x + cross, pt.y), 1.dp.toPx())
                drawLine(WorkbenchInk.copy(alpha = 0.30f), Offset(pt.x, pt.y - cross), Offset(pt.x, pt.y + cross), 1.dp.toPx())
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Row 1: Asymmetric chamfered Film Capsule Card + Inverted Charcoal EV Block
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val filmCardShape = RoundedCornerShape(
                    topStart = 4.dp,
                    topEnd = 20.dp,
                    bottomEnd = 4.dp,
                    bottomStart = 20.dp,
                )
                val filmOpen = activeDrawer == CameraDrawer.FILM
                val filmDesc = stringResource(R.string.workbench_film_drawer_desc)
                Row(
                    Modifier
                        .weight(1f)
                        .height(58.dp)
                        .clip(filmCardShape)
                        .background(WorkbenchCard)
                        .border(
                            width = if (filmOpen) 1.8.dp else 1.2.dp,
                            color = if (filmOpen) WorkbenchCrimson else WorkbenchInk.copy(alpha = 0.22f),
                            shape = filmCardShape,
                        )
                        .clickable(enabled = !capturing, role = Role.Button) {
                            onToggleDrawer(CameraDrawer.FILM)
                        }
                        .semantics {
                            contentDescription = "$filmDesc: $loadedStockName"
                            this.selected = filmOpen
                        }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(width = 48.dp, height = 34.dp)
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 8.dp, bottomEnd = 2.dp, bottomStart = 8.dp))
                            .background(WorkbenchPanel)
                            .border(
                                0.8.dp,
                                WorkbenchLine,
                                RoundedCornerShape(topStart = 2.dp, topEnd = 8.dp, bottomEnd = 2.dp, bottomStart = 8.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (loadedPackaging != null) {
                            PackagingVisual(
                                entry = loadedPackaging,
                                modelName = loadedStockName,
                                modifier = Modifier.fillMaxSize().clearAndSetSemantics { },
                            )
                        } else {
                            Icon(
                                SpectraIcons.Simulation,
                                contentDescription = null,
                                tint = WorkbenchCrimson,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            loadedStockName,
                            color = WorkbenchInk,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${stringResource(R.string.workbench_tab_film)} // $isoText",
                            color = WorkbenchCrimson,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                    // Asymmetric slanted 2-bar selector mark
                    Canvas(Modifier.size(width = 12.dp, height = 20.dp).padding(end = 2.dp)) {
                        val c = if (filmOpen) WorkbenchCrimson else WorkbenchInk.copy(alpha = 0.55f)
                        drawLine(c, Offset(size.width * 0.2f, size.height * 0.22f), Offset(size.width * 0.9f, size.height * 0.36f), 1.8.dp.toPx(), StrokeCap.Round)
                        drawLine(c, Offset(size.width * 0.2f, size.height * 0.55f), Offset(size.width * 0.9f, size.height * 0.69f), 1.8.dp.toPx(), StrokeCap.Round)
                    }
                }

                // Inverted Deep Charcoal EV Block (high-contrast editorial accent)
                val evShape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 4.dp,
                    bottomEnd = 18.dp,
                    bottomStart = 4.dp,
                )
                val evActive = selection.exposureEv != 0f
                Box(
                    Modifier
                        .width(86.dp)
                        .height(58.dp)
                        .clip(evShape)
                        .background(if (evActive) WorkbenchCrimson else WorkbenchInk)
                        .clickable(enabled = !capturing, role = Role.Button) {
                            if (evActive) onExposureChange(0f) else onToggleDrawer(CameraDrawer.TOOLS)
                        },
                ) {
                    // Sharp crimson corner accent tag when neutral
                    if (!evActive) {
                        Canvas(Modifier.matchParentSize()) {
                            val tag = Path().apply {
                                moveTo(size.width - 14.dp.toPx(), 0f)
                                lineTo(size.width, 0f)
                                lineTo(size.width, 14.dp.toPx())
                                close()
                            }
                            drawPath(tag, color = WorkbenchCrimson)
                        }
                    }
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            evText,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            stringResource(R.string.workbench_exposure),
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Row 2: Direct sliding tape-measure EV dial with fixed crimson needle
            ExposureTapeDial(
                exposureEv = selection.exposureEv,
                onChange = onExposureChange,
            )

            // Row 3: [Light Table Thumbnail]   [Signature Ruby-Crimson Shutter]   [2×2 Tools Grid]
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LightTableThumbnailSlot(
                    preview = preview,
                    hasPhoto = hasPhoto,
                    enabled = !capturing,
                    onClick = onOpenLightTableOrPicker,
                )
                RubyShutterButton(
                    enabled = ready && !capturing,
                    capturing = capturing,
                    onClick = onCapture,
                )
                ToolsGridButton(
                    open = activeDrawer == CameraDrawer.TOOLS,
                    modified = toolsModified,
                    enabled = !capturing,
                    onClick = { onToggleDrawer(CameraDrawer.TOOLS) },
                )
            }
        }
    }
}

@Composable
private fun RubyShutterButton(
    enabled: Boolean,
    capturing: Boolean,
    onClick: () -> Unit,
) {
    val description = stringResource(R.string.workbench_shutter_desc)
    val state = when {
        capturing -> stringResource(R.string.camera_capturing)
        enabled -> stringResource(R.string.workbench_shutter_ready)
        else -> stringResource(R.string.workbench_shutter_unavailable)
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val plungerScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.90f else 1f,
        animationSpec = tween(durationMillis = 70),
        label = "shutterPlunger",
    )

    Box(
        Modifier
            .size(78.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        // Broken asymmetric outer mechanical ring (3 unequal arcs + crimson detent mark)
        Canvas(Modifier.fillMaxSize()) {
            val pad = 2.dp.toPx()
            val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
            val topLeft = Offset(pad, pad)
            val inkRing = WorkbenchInk.copy(alpha = 0.72f)
            val s = 1.6.dp.toPx()
            drawArc(inkRing, -130f, 118f, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
            drawArc(inkRing, 18f, 94f, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
            drawArc(WorkbenchCrimson, 146f, 44f, false, topLeft, arcSize, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
        }
        if (capturing) {
            CircularProgressIndicator(
                color = WorkbenchCrimson,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(28.dp),
            )
        } else {
            Box(
                Modifier
                    .size(62.dp)
                    .scale(plungerScale)
                    .clip(CircleShape)
                    .background(if (enabled) WorkbenchCrimson else WorkbenchLineBright),
                contentAlignment = Alignment.Center,
            ) {
                // Avant-garde stylized eye-prism / aperture emblem inspired by the character icon's
                // crimson eye + white specular catchlight (asymmetric, organic, unforgettable)
                Canvas(Modifier.size(34.dp)) {
                    val eyeShape = Path().apply {
                        moveTo(size.width * 0.08f, size.height * 0.54f)
                        quadraticTo(
                            size.width * 0.48f,
                            size.height * 0.08f,
                            size.width * 0.92f,
                            size.height * 0.46f,
                        )
                        quadraticTo(
                            size.width * 0.52f,
                            size.height * 0.92f,
                            size.width * 0.08f,
                            size.height * 0.54f,
                        )
                        close()
                    }
                    drawPath(eyeShape, color = Color.White.copy(alpha = 0.95f))
                    // Deep charcoal iris slightly off-center for lively gaze
                    drawCircle(
                        color = WorkbenchInk,
                        radius = size.minDimension * 0.21f,
                        center = Offset(size.width * 0.52f, size.height * 0.50f),
                    )
                    // Signature off-center white specular catchlight dot
                    drawCircle(
                        color = Color.White,
                        radius = size.minDimension * 0.068f,
                        center = Offset(size.width * 0.59f, size.height * 0.42f),
                    )
                }
            }
        }
    }
}

@Composable
private fun LightTableThumbnailSlot(
    preview: Bitmap?,
    hasPhoto: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val leased = preview?.let { rememberLeasedImage(it) }
    val description = stringResource(
        if (hasPhoto) R.string.workbench_open_light_table_desc else R.string.workbench_open_photo,
    )
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .size(52.dp)
            .clip(shape)
            .background(WorkbenchCard)
            .border(
                width = if (hasPhoto) 1.5.dp else 1.dp,
                color = if (hasPhoto) WorkbenchInk else WorkbenchLineBright,
                shape = shape,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (hasPhoto && leased != null) {
            Image(
                bitmap = leased,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                if (hasPhoto) SpectraIcons.Simulation else SpectraIcons.OpenPhoto,
                contentDescription = null,
                tint = if (hasPhoto) WorkbenchCrimson else WorkbenchInk,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun ToolsGridButton(
    open: Boolean,
    modified: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val desc = stringResource(R.string.workbench_tab_finish)
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(if (open) WorkbenchBlush else WorkbenchCard)
            .border(
                width = if (open) 1.5.dp else 1.dp,
                color = if (open) WorkbenchCrimson else WorkbenchInk.copy(alpha = 0.28f),
                shape = CircleShape,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = desc
                this.selected = open
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(20.dp)) {
            val color = if (open) WorkbenchCrimson else WorkbenchInk
            val stroke = 1.6.dp.toPx()
            val box = size.width * 0.36f
            val gap = size.width * 0.14f
            val r = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
            val start = (size.width - (box * 2 + gap)) / 2f
            for (row in 0..1) {
                for (col in 0..1) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(start + col * (box + gap), start + row * (box + gap)),
                        size = Size(box, box),
                        cornerRadius = r,
                        style = Stroke(width = stroke),
                    )
                }
            }
        }
        if (modified && !open) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(WorkbenchCrimson),
            )
        }
    }
}
