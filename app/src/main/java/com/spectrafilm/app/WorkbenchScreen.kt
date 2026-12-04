/*
 * Spektrafilm for Android — capture workbench orchestrator (Camera Body + Light Table). GPLv3.
 * Film modeling powered by spektrafilm.
 */
package com.spectrafilm.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun WorkbenchScreen(
    selection: WorkbenchSelection,
    onSelectionChange: (WorkbenchSelection) -> Unit,
    presets: List<BuiltInPreset>,
    preview: Bitmap?,
    photoMode: Boolean,
    hasPhoto: Boolean,
    onOpenCamera: () -> Unit,
    onOpenLightTable: () -> Unit,
    onApplyPreset: (BuiltInPreset) -> Unit,
    onOpenPhotoPicker: () -> Unit,
    onOpenRawPicker: () -> Unit,
    onOpenDarkroom: () -> Unit,
    onUsePhoto: (Uri, WorkbenchSelection) -> Unit,
    onSavePhoto: () -> Unit,
) {
    val context = LocalContext.current
    val packagingByStock = remember(context) {
        runCatching { PackagingCatalog.load(context) }.getOrNull()
            .orEmpty().associateBy(PackagingEntry::stockId)
    }
    val selected = presets.firstOrNull { it.id == selection.presetId }
        ?: presets.firstOrNull()

    BackHandler(enabled = photoMode) {
        onOpenCamera()
    }

    Surface(color = WorkbenchBody, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            if (photoMode) {
                WorkbenchLightTable(
                    selection = selection,
                    onSelectionChange = onSelectionChange,
                    presets = presets,
                    selectedPreset = selected,
                    packagingByStock = packagingByStock,
                    preview = preview,
                    onApplyPreset = onApplyPreset,
                    onOpenCamera = onOpenCamera,
                    onOpenPhotoPicker = onOpenPhotoPicker,
                    onOpenRawPicker = onOpenRawPicker,
                    onOpenDarkroom = onOpenDarkroom,
                    onSavePhoto = onSavePhoto,
                )
            } else {
                WorkbenchCameraBody(
                    selection = selection,
                    onSelectionChange = onSelectionChange,
                    presets = presets,
                    selectedPreset = selected,
                    packagingByStock = packagingByStock,
                    preview = preview,
                    hasPhoto = hasPhoto,
                    onOpenPhotoPicker = onOpenPhotoPicker,
                    onOpenRawPicker = onOpenRawPicker,
                    onOpenDarkroom = onOpenDarkroom,
                    onOpenLightTable = onOpenLightTable,
                    onUsePhoto = onUsePhoto,
                )
            }
        }
    }
}
