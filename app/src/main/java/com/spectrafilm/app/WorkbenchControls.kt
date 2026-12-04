/*
 * Spektrafilm for Android — shared workbench controls (Porcelain-Ivory + Charcoal + Ruby-Crimson).
 * GPLv3. Film modeling powered by spektrafilm.
 *
 * Palette is derived directly from the app's launcher character icon:
 *   - Porcelain Ivory (#F4EFEA) & Crisp White (#FFFFFF) for the machined camera body and cards
 *   - Deep Charcoal Slate (#221F25) for primary ink and fine technical rules
 *   - Ruby Crimson (#B53841) & Soft Blush (#F8E4E3) for the shutter, active pills and meter needles
 */
package com.spectrafilm.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.round
import kotlin.math.roundToInt

// Icon-derived Porcelain-Ivory / Charcoal-Slate / Ruby-Crimson camera design tokens
internal val WorkbenchVoid = Color(0xFF161518)          // Neutral obsidian darkroom canvas
internal val WorkbenchBody = Color(0xFFF3EEE9)          // Warm porcelain-ivory machined camera body
internal val WorkbenchCard = Color(0xFFFFFFFF)          // Pure crisp paper-white floating cards
internal val WorkbenchPanel = Color(0xFFEBE4DD)         // Recessed warm ivory control well
internal val WorkbenchLine = Color(0xFFDDD4CC)          // Subtle warm aluminum seam
internal val WorkbenchLineBright = Color(0xFFC8BDB4)    // Crisp engraved dial / border line
internal val WorkbenchInk = Color(0xFF221F25)           // Deep charcoal slate (icon hair tone)
internal val WorkbenchMuted = Color(0xFF776F78)         // Muted warm slate secondary text
internal val WorkbenchCrimson = Color(0xFFB53841)       // Signature ruby-crimson (icon eye/ribbon)
internal val WorkbenchBlush = Color(0xFFF8E5E4)         // Soft blush rose active pill tint
internal val WorkbenchSlateAccent = Color(0xFF4A4552)   // Grain scale charcoal accent
internal val WorkbenchWarmAccent = Color(0xFFC96045)    // Halation warm vermilion accent

private const val METER_STEP = 0.1f

private enum class MeterKind(val accent: Color) {
    EXPOSURE(WorkbenchCrimson),
    GRAIN(WorkbenchSlateAccent),
    HALATION(WorkbenchWarmAccent),
}

@Composable
internal fun PlateTextButton(
    label: String,
    description: String,
    onClick: () -> Unit,
    accent: Boolean = false,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(if (accent) WorkbenchCrimson else WorkbenchCard)
            .border(1.dp, if (accent) WorkbenchCrimson else WorkbenchLine, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (accent) Color.White else WorkbenchInk,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// Sliding tape-measure EV dial (fixed crimson needle, movable ruler tape)
// ---------------------------------------------------------------------------

@Composable
internal fun ExposureTapeDial(
    exposureEv: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val range = -2f..2f
    val label = stringResource(R.string.workbench_exposure)
    val valueText = String.format(Locale.US, "%+.1f", if (exposureEv == 0f) 0f else exposureEv)
    val latestEv by rememberUpdatedState(exposureEv)
    val latestOnChange by rememberUpdatedState(onChange)
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomEnd = 4.dp, bottomStart = 14.dp)

    Box(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .background(WorkbenchCard)
            .border(1.2.dp, WorkbenchInk.copy(alpha = 0.22f), shape)
            .pointerInput(range) {
                var accumPx = 0f
                val pxPerTenthEv = 14.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { accumPx = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        // Dragging the tape right moves to lower EV (natural physical wheel feel)
                        accumPx -= dragAmount
                        val steps = (accumPx / pxPerTenthEv).toInt()
                        if (steps != 0) {
                            accumPx -= steps * pxPerTenthEv
                            val next = stepMeterValue(latestEv, range, steps * 0.1f)
                            if (next != latestEv) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnChange(next)
                            }
                        }
                    },
                )
            }
            .semantics {
                contentDescription = label
                stateDescription = valueText
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = exposureEv,
                    range = range,
                    steps = 39,
                )
                setProgress { proposed ->
                    latestOnChange(snapMeterValue(proposed, range))
                    true
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val pxPerTenth = 14.dp.toPx()
            val topY = 6.dp.toPx()
            // Draw ticks from -2.0 to +2.0 in 0.1 EV steps (41 ticks), shifted by -exposureEv
            for (step in -20..20) {
                val evAtTick = step / 10f
                val x = centerX + (evAtTick - exposureEv) * 10f * pxPerTenth
                if (x < -4f || x > size.width + 4f) continue
                val isInteger = step % 10 == 0
                val isHalf = step % 5 == 0
                val tickH = when {
                    isInteger -> 16.dp.toPx()
                    isHalf -> 11.dp.toPx()
                    else -> 7.dp.toPx()
                }
                val isZero = step == 0
                drawLine(
                    color = when {
                        isZero -> WorkbenchInk
                        isInteger -> WorkbenchMuted
                        else -> WorkbenchLineBright
                    },
                    start = Offset(x, topY),
                    end = Offset(x, topY + tickH),
                    strokeWidth = if (isInteger) 1.5.dp.toPx() else 1.dp.toPx(),
                )
            }

            // Soft porcelain edge fades so the sliding tape melts into the housing
            val fadeW = 28.dp.toPx()
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(WorkbenchCard, WorkbenchCard.copy(alpha = 0f)),
                    startX = 0f,
                    endX = fadeW,
                ),
                topLeft = Offset.Zero,
                size = Size(fadeW, size.height),
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(WorkbenchCard.copy(alpha = 0f), WorkbenchCard),
                    startX = size.width - fadeW,
                    endX = size.width,
                ),
                topLeft = Offset(size.width - fadeW, 0f),
                size = Size(fadeW, size.height),
            )

            // Fixed central Ruby-Crimson avant-garde triangular index pointer + fine stem
            val pointerW = 5.5.dp.toPx()
            val pointerH = 5.5.dp.toPx()
            val wedge = androidx.compose.ui.graphics.Path().apply {
                moveTo(centerX - pointerW, 0f)
                lineTo(centerX + pointerW, 0f)
                lineTo(centerX, pointerH)
                close()
            }
            drawPath(wedge, color = WorkbenchCrimson)
            drawLine(
                color = WorkbenchCrimson,
                start = Offset(centerX, pointerH),
                end = Offset(centerX, size.height - 17.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
            )
        }
        // Subtle scale reference markers at left / center / right
        Row(
            Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "−2",
                color = WorkbenchMuted.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
            )
            Text(
                if (exposureEv == 0f) "0.0" else valueText,
                color = if (exposureEv == 0f) WorkbenchInk else WorkbenchCrimson,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
            )
            Text(
                "+2",
                color = WorkbenchMuted.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Camera meter deck (Exposure, Grain, Halation)
// ---------------------------------------------------------------------------

@Composable
internal fun CameraMeterDeck(
    selection: WorkbenchSelection,
    onSelectionChange: (WorkbenchSelection) -> Unit,
    photoMode: Boolean,
    showExposure: Boolean = true,
) {
    val exposureLabel = stringResource(R.string.workbench_exposure)
    val grainLabel = stringResource(R.string.workbench_grain)
    val halationLabel = stringResource(R.string.workbench_halation)
    val hint = stringResource(
        if (photoMode) {
            R.string.workbench_meter_photo_hint
        } else {
            R.string.workbench_meter_camera_hint
        },
    )

    Column(Modifier.fillMaxWidth().background(WorkbenchBody)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(3.dp).height(11.dp).clip(RoundedCornerShape(2.dp)).background(WorkbenchCrimson))
            Spacer(Modifier.width(7.dp))
            Text(
                stringResource(R.string.workbench_meter_title).uppercase(Locale.ROOT),
                color = WorkbenchInk,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                hint,
                color = WorkbenchMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (showExposure) {
            MeterChannel(
                label = exposureLabel,
                value = selection.exposureEv,
                range = -2f..2f,
                kind = MeterKind.EXPOSURE,
                onChange = { onSelectionChange(selection.copy(exposureEv = it)) },
                modifier = Modifier.fillMaxWidth(),
            )
            MeterDivider()
        }
        MeterChannel(
            label = grainLabel,
            value = selection.grain,
            range = 0f..2f,
            kind = MeterKind.GRAIN,
            onChange = { onSelectionChange(selection.copy(grain = it)) },
            modifier = Modifier.fillMaxWidth(),
        )
        MeterDivider()
        MeterChannel(
            label = halationLabel,
            value = selection.halation,
            range = 0f..2f,
            kind = MeterKind.HALATION,
            onChange = { onSelectionChange(selection.copy(halation = it)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MeterDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(WorkbenchLine))
}

@Composable
private fun MeterChannel(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    kind: MeterKind,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val valueText = meterText(kind, value)
    val steps = ((range.endInclusive - range.start) / METER_STEP).roundToInt() - 1
    val decreaseDescription = stringResource(R.string.workbench_meter_decrease, label)
    val increaseDescription = stringResource(R.string.workbench_meter_increase, label)
    Column(modifier.padding(horizontal = 14.dp, vertical = 5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                color = WorkbenchMuted,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                valueText,
                color = kind.accent,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MeterStepButton(
                symbol = "−",
                description = decreaseDescription,
                valueText = valueText,
                enabled = value > range.start,
                onClick = { onChange(stepMeterValue(value, range, -METER_STEP)) },
            )
            MeterTrack(
                kind = kind,
                value = value,
                range = range,
                onChange = onChange,
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = label
                        stateDescription = valueText
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = value,
                            range = range,
                            steps = steps.coerceAtLeast(0),
                        )
                        setProgress { proposed ->
                            onChange(snapMeterValue(proposed, range))
                            true
                        }
                    },
            )
            MeterStepButton(
                symbol = "+",
                description = increaseDescription,
                valueText = valueText,
                enabled = value < range.endInclusive,
                onClick = { onChange(stepMeterValue(value, range, METER_STEP)) },
            )
        }
    }
}

@Composable
private fun MeterStepButton(
    symbol: String,
    description: String,
    valueText: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .size(40.dp)
            .clip(shape)
            .background(WorkbenchCard)
            .border(1.dp, WorkbenchLine, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = description
                stateDescription = valueText
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            symbol,
            color = if (enabled) WorkbenchInk else WorkbenchMuted.copy(alpha = 0.4f),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
    }
}

@Composable
private fun MeterTrack(
    kind: MeterKind,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnChange by rememberUpdatedState(onChange)
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .height(34.dp)
            .clip(shape)
            .background(WorkbenchCard)
            .border(1.dp, WorkbenchLine, shape)
            .clipToBounds()
            .pointerInput(kind, range) {
                detectTapGestures { position ->
                    if (size.width > 0) {
                        latestOnChange(meterValueAt(position.x / size.width, range))
                    }
                }
            }
            .pointerInput(kind, range) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) {
                        latestOnChange(meterValueAt(change.position.x / size.width, range))
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
            val span = range.endInclusive - range.start
            val fraction = if (span <= 0f) 0f
            else ((value - range.start) / span).coerceIn(0f, 1f)
            val inset = 2.dp.toPx()
            val usable = (size.width - inset * 2f).coerceAtLeast(1f)
            val needleX = inset + usable * fraction
            val baselineY = size.height * 0.72f
            val hair = 0.9.dp.toPx()

            drawLine(
                color = WorkbenchLine,
                start = Offset(inset, baselineY),
                end = Offset(size.width - inset, baselineY),
                strokeWidth = hair,
            )
            drawLine(
                color = kind.accent.copy(alpha = 0.42f),
                start = Offset(inset, baselineY + 1.5.dp.toPx()),
                end = Offset(needleX, baselineY + 1.5.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
            )

            val divisions = when (kind) {
                MeterKind.EXPOSURE -> 20
                MeterKind.GRAIN -> 16
                MeterKind.HALATION -> 12
            }
            for (index in 0..divisions) {
                val x = inset + usable * index / divisions
                val major = index == 0 || index == divisions ||
                    (kind == MeterKind.EXPOSURE && index == divisions / 2)
                val tick = if (major) 9.dp.toPx() else 5.dp.toPx()
                drawLine(
                    color = if (major) WorkbenchMuted else WorkbenchLineBright,
                    start = Offset(x, baselineY - 2.dp.toPx()),
                    end = Offset(x, baselineY - 2.dp.toPx() - tick),
                    strokeWidth = hair,
                )
            }

            if (kind == MeterKind.HALATION) {
                val bloom = WorkbenchCrimson.copy(alpha = 0.08f + 0.16f * fraction)
                drawCircle(
                    color = bloom,
                    radius = 13.dp.toPx(),
                    center = Offset(needleX, baselineY - 5.dp.toPx()),
                )
            }

            drawLine(
                color = kind.accent,
                start = Offset(needleX, baselineY - 14.dp.toPx()),
                end = Offset(needleX, baselineY + 4.dp.toPx()),
                strokeWidth = 2.2.dp.toPx(),
            )
            drawCircle(
                color = kind.accent,
                radius = 2.3.dp.toPx(),
                center = Offset(needleX, baselineY - 15.dp.toPx()),
            )
        }
    }
}

private fun meterText(kind: MeterKind, value: Float): String {
    val normalized = if (value == 0f) 0f else value
    return when (kind) {
        MeterKind.EXPOSURE -> String.format(Locale.getDefault(), "%+.1f", normalized)
        MeterKind.GRAIN, MeterKind.HALATION ->
            String.format(Locale.getDefault(), "%.1f", normalized)
    }
}

private fun meterValueAt(fraction: Float, range: ClosedFloatingPointRange<Float>): Float {
    val clamped = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
    val raw = range.start + (range.endInclusive - range.start) * clamped
    return snapMeterValue(raw, range)
}

private fun snapMeterValue(raw: Float, range: ClosedFloatingPointRange<Float>): Float {
    val snapped = (round(raw * 10f) / 10f).coerceIn(range.start, range.endInclusive)
    return if (snapped == 0f) 0f else snapped
}

/** One -/+ press is exactly one 0.1 step, clamped and snapped to the same contract as the track. */
internal fun stepMeterValue(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    delta: Float,
): Float {
    val base = if (value.isFinite()) value else range.start
    return snapMeterValue(base + delta, range)
}

// ---------------------------------------------------------------------------
// Film rail & loaded stock strip
// ---------------------------------------------------------------------------

@Composable
internal fun LoadedFilmStrip(name: String, description: String) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .background(WorkbenchBody)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(WorkbenchCrimson),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name,
                color = WorkbenchInk,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (description.isNotBlank()) {
                Text(
                    description,
                    color = WorkbenchMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier
                .clip(shape)
                .background(WorkbenchCard)
                .border(1.dp, WorkbenchLine, shape)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                SpectraIcons.Simulation,
                contentDescription = null,
                tint = WorkbenchCrimson,
                modifier = Modifier.size(12.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                "35 mm",
                color = WorkbenchInk,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun FilmRail(
    presets: List<BuiltInPreset>,
    packagingByStock: Map<String, PackagingEntry>,
    selectedId: String,
    onSelect: (BuiltInPreset) -> Unit,
) {
    val context = LocalContext.current
    val state = rememberLazyListState()
    LaunchedEffect(selectedId, presets) {
        val index = presets.indexOfFirst { it.id == selectedId }
        if (index >= 0) state.scrollToItem(index)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().background(WorkbenchBody)) {
        val itemWidth = 116.dp
        val horizontal = ((maxWidth - itemWidth) / 2).coerceAtLeast(12.dp)
        LazyRow(
            state = state,
            modifier = Modifier.fillMaxWidth().heightIn(min = 124.dp),
            contentPadding = PaddingValues(horizontal = horizontal, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(presets, key = { it.id }) { preset ->
                val isSelected = preset.id == selectedId
                FilmBox(
                    modelName = StockCatalog.displayName(context, preset.filmProfile),
                    entry = packagingByStock[preset.filmProfile],
                    selected = isSelected,
                    onClick = { onSelect(preset) },
                    modifier = Modifier.width(itemWidth),
                )
            }
        }
    }
}

@Composable
private fun FilmBox(
    modelName: String,
    entry: PackagingEntry?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .heightIn(min = 112.dp)
            .clip(shape)
            .background(WorkbenchCard)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) WorkbenchCrimson else WorkbenchLine,
                shape = shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = modelName
                this.selected = selected
            },
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (entry != null) {
                PackagingVisual(
                    entry = entry,
                    modelName = modelName,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .clearAndSetSemantics { },
                )
            } else {
                FilmBoxFallback(Modifier.fillMaxWidth().height(58.dp))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(if (selected) WorkbenchBlush else WorkbenchCard)
                    .heightIn(min = 50.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    modelName,
                    color = if (selected) WorkbenchCrimson else WorkbenchInk,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    minLines = 2,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp,
                )
            }
        }
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(WorkbenchCrimson),
            )
        }
    }
}

@Composable
internal fun FilmBoxFallback(modifier: Modifier = Modifier) {
    Box(modifier.background(WorkbenchPanel)) {
        Text(
            "35 mm",
            color = WorkbenchMuted,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

// ---------------------------------------------------------------------------
// Finishing options (border & date stamp)
// ---------------------------------------------------------------------------

@Composable
internal fun WorkbenchFinishingOptions(
    selection: WorkbenchSelection,
    onSelectionChange: (WorkbenchSelection) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(WorkbenchBody)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        fun chooseDate(value: WorkbenchDate) {
            val timestamp = if (value == WorkbenchDate.OFF || selection.captureTimestampMs > 0L) {
                selection.captureTimestampMs
            } else {
                System.currentTimeMillis()
            }
            onSelectionChange(selection.copy(date = value, captureTimestampMs = timestamp))
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(R.string.workbench_border),
                color = WorkbenchMuted,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(end = 4.dp),
            )
            FinishingOptionChip(
                label = stringResource(R.string.workbench_border_none),
                selected = selection.border == WorkbenchBorder.NONE,
                onClick = { onSelectionChange(selection.copy(border = WorkbenchBorder.NONE)) },
            )
            FinishingOptionChip(
                label = stringResource(R.string.workbench_border_white),
                selected = selection.border == WorkbenchBorder.WHITE,
                onClick = { onSelectionChange(selection.copy(border = WorkbenchBorder.WHITE)) },
            )
            FinishingOptionChip(
                label = stringResource(R.string.workbench_border_black),
                selected = selection.border == WorkbenchBorder.BLACK,
                onClick = { onSelectionChange(selection.copy(border = WorkbenchBorder.BLACK)) },
            )
            FinishingOptionChip(
                label = stringResource(R.string.workbench_border_polaroid),
                selected = selection.border == WorkbenchBorder.POLAROID,
                onClick = { onSelectionChange(selection.copy(border = WorkbenchBorder.POLAROID)) },
            )
            FinishingOptionChip(
                label = stringResource(R.string.workbench_border_film35),
                selected = selection.border == WorkbenchBorder.FILM_35MM,
                onClick = { onSelectionChange(selection.copy(border = WorkbenchBorder.FILM_35MM)) },
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(R.string.workbench_date),
                color = WorkbenchMuted,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(end = 4.dp),
            )
            FinishingOptionChip(
                label = stringResource(R.string.workbench_date_off),
                selected = selection.date == WorkbenchDate.OFF,
                onClick = { chooseDate(WorkbenchDate.OFF) },
            )
            FinishingOptionChip(
                label = stringResource(R.string.workbench_date_quartz),
                selected = selection.date == WorkbenchDate.QUARTZ,
                onClick = { chooseDate(WorkbenchDate.QUARTZ) },
            )
            FinishingOptionChip(
                label = stringResource(R.string.workbench_date_date),
                selected = selection.date == WorkbenchDate.DATE,
                onClick = { chooseDate(WorkbenchDate.DATE) },
            )
            FinishingOptionChip(
                label = stringResource(R.string.workbench_date_datetime),
                selected = selection.date == WorkbenchDate.DATE_TIME,
                onClick = { chooseDate(WorkbenchDate.DATE_TIME) },
            )
        }
    }
}

@Composable
private fun FinishingOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(if (selected) WorkbenchBlush else WorkbenchCard)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) WorkbenchCrimson else WorkbenchLine,
                shape = shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) WorkbenchCrimson else WorkbenchInk,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

internal fun nextFlash(flash: WorkbenchFlash): WorkbenchFlash = when (flash) {
    WorkbenchFlash.AUTO -> WorkbenchFlash.OFF
    WorkbenchFlash.OFF -> WorkbenchFlash.ON
    WorkbenchFlash.ON -> WorkbenchFlash.AUTO
}
