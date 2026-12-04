/*
 * Spektrafilm for Android — dedicated light table in Porcelain-Ivory & Ruby-Crimson gallery style.
 * GPLv3. Film modeling powered by spektrafilm.
 *
 * Keeps the photograph itself on a neutral obsidian canvas (#161518) for accurate colour judging,
 * while the top bar and tabbed Film / Meter / Finish dock match the Porcelain-Ivory camera body.
 */
package com.spectrafilm.app

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.Dispatchers

private enum class LightTableTab { FILM, METER, FINISH }

@Composable
internal fun WorkbenchLightTable(
    selection: WorkbenchSelection,
    onSelectionChange: (WorkbenchSelection) -> Unit,
    presets: List<BuiltInPreset>,
    selectedPreset: BuiltInPreset?,
    packagingByStock: Map<String, PackagingEntry>,
    preview: Bitmap?,
    onApplyPreset: (BuiltInPreset) -> Unit,
    onOpenCamera: () -> Unit,
    onOpenPhotoPicker: () -> Unit,
    onOpenRawPicker: () -> Unit,
    onOpenDarkroom: () -> Unit,
    onSavePhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var activeTab by rememberSaveable { mutableStateOf(LightTableTab.FILM) }
    val loadedName = selectedPreset?.let { BuiltInPresets.displayName(context, it) }
        ?: stringResource(R.string.workbench_action_light_table)
    val meterModified = selection.exposureEv != 0f || selection.grain != 1f || selection.halation != 1f
    val finishingModified = !selection.finishingConfig().isIdentity

    Column(modifier.fillMaxSize().background(WorkbenchBody)) {
        LightTableTopBar(
            title = loadedName,
            onOpenCamera = onOpenCamera,
            onOpenPhotoPicker = onOpenPhotoPicker,
            onOpenRawPicker = onOpenRawPicker,
            onOpenDarkroom = onOpenDarkroom,
        )

        // Neutral darkroom canvas for honest colour & border judging
        Box(Modifier.fillMaxWidth().weight(1f).background(WorkbenchVoid)) {
            PhotoStage(
                preview = preview,
                selection = selection,
                modifier = Modifier.fillMaxSize(),
            )
            if (meterModified) {
                RecipeReadoutPill(
                    selection = selection,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp),
                )
            }
        }

        Column(Modifier.fillMaxWidth().background(WorkbenchBody)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(WorkbenchLine))

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LightTableTabButton(
                    label = stringResource(R.string.workbench_tab_film),
                    selected = activeTab == LightTableTab.FILM,
                    hasIndicator = false,
                    onClick = { activeTab = LightTableTab.FILM },
                    modifier = Modifier.weight(1f),
                )
                LightTableTabButton(
                    label = stringResource(R.string.workbench_tab_meter),
                    selected = activeTab == LightTableTab.METER,
                    hasIndicator = meterModified,
                    onClick = { activeTab = LightTableTab.METER },
                    modifier = Modifier.weight(1f),
                )
                LightTableTabButton(
                    label = stringResource(R.string.workbench_tab_finish),
                    selected = activeTab == LightTableTab.FINISH,
                    hasIndicator = finishingModified,
                    onClick = { activeTab = LightTableTab.FINISH },
                    modifier = Modifier.weight(1f),
                )
            }

            when (activeTab) {
                LightTableTab.FILM -> {
                    if (selectedPreset != null) {
                        LoadedFilmStrip(
                            name = loadedName,
                            description = BuiltInPresets.displayDescription(context, selectedPreset),
                        )
                    }
                    FilmRail(
                        presets = presets,
                        packagingByStock = packagingByStock,
                        selectedId = selectedPreset?.id.orEmpty(),
                        onSelect = { preset ->
                            onSelectionChange(selection.copy(presetId = preset.id))
                            onApplyPreset(preset)
                        },
                    )
                }
                LightTableTab.METER -> CameraMeterDeck(
                    selection = selection,
                    onSelectionChange = onSelectionChange,
                    photoMode = true,
                )
                LightTableTab.FINISH -> WorkbenchFinishingOptions(
                    selection = selection,
                    onSelectionChange = onSelectionChange,
                )
            }

            WorkbenchSaveBar(onSavePhoto = onSavePhoto)
        }
    }
}

@Composable
private fun LightTableTopBar(
    title: String,
    onOpenCamera: () -> Unit,
    onOpenPhotoPicker: () -> Unit,
    onOpenRawPicker: () -> Unit,
    onOpenDarkroom: () -> Unit,
) {
    val backCameraDesc = stringResource(R.string.workbench_open_camera_desc)
    Column(Modifier.fillMaxWidth().background(WorkbenchBody)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(WorkbenchCard)
                    .border(1.dp, WorkbenchLineBright, RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onOpenCamera)
                    .semantics { contentDescription = backCameraDesc }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    SpectraIcons.Camera,
                    contentDescription = null,
                    tint = WorkbenchCrimson,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    stringResource(R.string.workbench_action_camera),
                    color = WorkbenchInk,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = WorkbenchInk,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.workbench_action_light_table),
                    color = WorkbenchMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val photoDesc = stringResource(R.string.workbench_open_photo)
                val rawDesc = stringResource(R.string.workbench_open_raw)
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(WorkbenchCard)
                        .border(1.dp, WorkbenchLine, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onOpenPhotoPicker)
                        .semantics { contentDescription = photoDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        SpectraIcons.OpenPhoto,
                        contentDescription = null,
                        tint = WorkbenchInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(WorkbenchCard)
                        .border(1.dp, WorkbenchLine, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onOpenRawPicker)
                        .semantics { contentDescription = rawDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        SpectraIcons.ImportRaw,
                        contentDescription = null,
                        tint = WorkbenchInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
                PlateTextButton(
                    label = stringResource(R.string.workbench_action_darkroom),
                    description = stringResource(R.string.workbench_darkroom),
                    onClick = onOpenDarkroom,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(WorkbenchLine))
    }
}

@Composable
private fun LightTableTabButton(
    label: String,
    selected: Boolean,
    hasIndicator: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(if (selected) WorkbenchBlush else WorkbenchCard)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) WorkbenchCrimson else WorkbenchLine,
                shape = shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                this.selected = selected
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (hasIndicator) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(WorkbenchCrimson))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            color = if (selected) WorkbenchCrimson else WorkbenchInk,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun RecipeReadoutPill(
    selection: WorkbenchSelection,
    modifier: Modifier = Modifier,
) {
    val readout = String.format(
        Locale.US,
        "EV %+.1f · G %.1f · H %.1f",
        selection.exposureEv,
        selection.grain,
        selection.halation,
    )
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.65f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            readout,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
    }
}

@Composable
private fun PhotoStage(
    preview: Bitmap?,
    selection: WorkbenchSelection,
    modifier: Modifier = Modifier,
) {
    val finishing = selection.finishingConfig()
    val finished by produceState<Bitmap?>(initialValue = null, preview, finishing) {
        val source = preview
        if (source == null) {
            value = null
            return@produceState
        }
        if (finishing.isIdentity) {
            value = source
            return@produceState
        }
        value = runCatching {
            withOwnedContext(
                context = Dispatchers.Default,
                dispose = { decorated: Bitmap ->
                    if (decorated !== source) retirePreviewBitmap(decorated)
                },
            ) {
                val lease = acquirePreviewLease(source)
                if (lease == null) {
                    source
                } else {
                    try {
                        WorkbenchFinishing.render(lease.value, finishing)
                    } finally {
                        lease.close()
                    }
                }
            }
        }.getOrNull()
    }
    DisposableEffect(finished) {
        val own = finished
        onDispose {
            if (own != null && own !== preview) retirePreviewBitmap(own)
        }
    }
    val sourceImage = if (preview != null) rememberLeasedImage(preview) else null
    val decoratedImage = if (finished != null && finished !== preview) {
        rememberLeasedImage(finished!!)
    } else {
        null
    }
    val shown = decoratedImage ?: sourceImage
    val developAlpha by animateFloatAsState(
        targetValue = if (shown != null) 1f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "lightTableDevelop",
    )
    Box(
        modifier.background(WorkbenchVoid).padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (shown != null) {
            Image(
                bitmap = shown,
                contentDescription = stringResource(R.string.workbench_photo_desc),
                modifier = Modifier.fillMaxSize().alpha(developAlpha),
                contentScale = ContentScale.Fit,
            )
        } else {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.width(28.dp).height(2.dp).background(WorkbenchCrimson))
                Text(
                    stringResource(R.string.workbench_no_photo),
                    color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun WorkbenchSaveBar(onSavePhoto: () -> Unit) {
    val label = stringResource(R.string.workbench_save_photo)
    Column(Modifier.fillMaxWidth().background(WorkbenchBody)) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .heightIn(min = 50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(WorkbenchCrimson)
                .clickable(role = Role.Button, onClick = onSavePhoto)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
            )
        }
    }
}
