/*
 * Spektrafilm for Android — workbench finishing (border + date stamp). GPLv3.
 * Film modeling powered by spektrafilm.
 *
 * This is a POST-engine, app-side print finish. It must never reach the film engine: the frame
 * and date are composed onto the already graded Bitmap with Android Canvas, after the engine and
 * ColorGrade have run, so automatic exposure and the film simulation see exactly the unframed
 * image. The geometry/date decisions are pure JVM code in [WorkbenchFinishingGeometry] so they
 * can be unit-tested without a device; only [WorkbenchFinishing.render] touches Bitmap/Canvas.
 */
package com.spectrafilm.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class WorkbenchBorder { NONE, WHITE, BLACK, POLAROID, FILM_35MM }
internal enum class WorkbenchDate { OFF, DATE, DATE_TIME, QUARTZ }

internal const val WORKBENCH_MAX_CAPTURE_TIMESTAMP_MS = 253_402_300_799_999L

/**
 * The pending finishing recipe for the next photo. It is part of [WorkbenchSelection] so the
 * workbench state survives process death, but it is deliberately NOT part of SpektraParams: the
 * engine never sees a border or a date.
 */
internal data class WorkbenchFinishingConfig(
    val border: WorkbenchBorder = WorkbenchBorder.NONE,
    val date: WorkbenchDate = WorkbenchDate.OFF,
    val captureTimestampMs: Long = 0L,
) {
    val isIdentity: Boolean
        get() = border == WorkbenchBorder.NONE && date == WorkbenchDate.OFF

    fun normalizedCaptureTimestampMs(): Long =
        captureTimestampMs.coerceIn(0L, WORKBENCH_MAX_CAPTURE_TIMESTAMP_MS)

    /**
     * The cache-key contribution. NONE+OFF is deliberately the empty string, so an untouched
     * workbench keeps the historical (pre-finishing) cache identity and a legacy caller that
     * omits the key behaves exactly as it did. Any decoration or capture time joins the key.
     */
    fun cacheKey(): String = if (isIdentity) {
        ""
    } else {
        "border=${border.name};date=${date.name};ts=${normalizedCaptureTimestampMs()}"
    }
}

/**
 * Result of the pure geometry pass. Colours are ARGB longs rather than android.graphics.Color so
 * the whole calculation runs on the JVM test classpath.
 */
internal data class WorkbenchFinishingLayout(
    val outputWidth: Int,
    val outputHeight: Int,
    val imageLeft: Int,
    val imageTop: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    val border: WorkbenchBorder,
    val dateMode: WorkbenchDate,
    val hasFrame: Boolean,
    val frameColor: Long,
    val background: Long,
    val dateText: String?,
    val dateRight: Float,
    val dateBaseline: Float,
    val dateTextSizePx: Float,
    val dateTextColor: Long,
    val accentColor: Long,
)

internal object WorkbenchFinishingGeometry {
    const val BLACK = 0xFF000000L
    const val WHITE = 0xFFFFFFFFL
    const val POLAROID_PAPER = 0xFFF7F5F0L
    const val FILM_BASE = 0xFF0B0A09L
    const val QUARTZ_CORE = 0xFFFF7A26L
    const val QUARTZ_GLOW = 0x99FF3B00L
    const val FILM_EDGE_MARK = 0xFFD98F38L
    private const val DATE_ON_LIGHT = 0xFF141414L
    private const val DATE_ON_DARK = 0xFFE7EEE9L
    private const val ACCENT_ON_DARK = 0xFFE8A44FL
    private const val ACCENT_ON_LIGHT = 0xFF4A3A24L

    private const val DATE_PATTERN = "yyyy.MM.dd"
    private const val DATE_TIME_PATTERN = "yyyy.MM.dd  HH:mm"
    private const val QUARTZ_PATTERN = "''yy MM dd"

    /** Frame band as a fraction of the short edge, clamped to a sane physical thickness. */
    private const val FRAME_FRACTION = 0.030f
    private const val POLAROID_SIDE_FRACTION = 0.055f
    private const val POLAROID_BOTTOM_FRACTION = 0.210f
    private const val FILM_SPROCKET_BAND_FRACTION = 0.110f
    private const val FILM_SIDE_GAP_FRACTION = 0.022f
    private const val DATE_TEXT_FRACTION = 0.030f
    private const val QUARTZ_TEXT_FRACTION = 0.038f
    private const val DATE_PADDING_FRACTION = 0.020f

    fun dateText(
        date: WorkbenchDate,
        captureTimestampMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String? {
        if (date == WorkbenchDate.OFF) return null
        val pattern = when (date) {
            WorkbenchDate.OFF -> return null
            WorkbenchDate.DATE -> DATE_PATTERN
            WorkbenchDate.DATE_TIME -> DATE_TIME_PATTERN
            WorkbenchDate.QUARTZ -> QUARTZ_PATTERN
        }
        val format = SimpleDateFormat(pattern, Locale.US).apply { this.timeZone = timeZone }
        val safe = captureTimestampMs.coerceIn(0L, WORKBENCH_MAX_CAPTURE_TIMESTAMP_MS)
        return format.format(Date(safe))
    }

    fun layout(
        width: Int,
        height: Int,
        config: WorkbenchFinishingConfig,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): WorkbenchFinishingLayout {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        val shortEdge = min(w, h).toFloat()
        val text = dateText(config.date, config.captureTimestampMs, timeZone)
        val isQuartz = config.date == WorkbenchDate.QUARTZ
        val textSize = if (isQuartz) {
            (shortEdge * QUARTZ_TEXT_FRACTION).coerceAtLeast(12f)
        } else {
            (shortEdge * DATE_TEXT_FRACTION).coerceAtLeast(10f)
        }
        val padding = (shortEdge * DATE_PADDING_FRACTION).roundToInt().coerceAtLeast(4)

        val framed = config.border != WorkbenchBorder.NONE
        val left: Int
        val right: Int
        val top: Int
        val baseBottom: Int
        when (config.border) {
            WorkbenchBorder.NONE -> {
                left = 0; right = 0; top = 0; baseBottom = 0
            }
            WorkbenchBorder.WHITE, WorkbenchBorder.BLACK -> {
                val f = (shortEdge * FRAME_FRACTION).roundToInt().coerceAtLeast(2)
                left = f; right = f; top = f; baseBottom = f
            }
            WorkbenchBorder.POLAROID -> {
                val side = (shortEdge * POLAROID_SIDE_FRACTION).roundToInt().coerceAtLeast(4)
                val chin = (shortEdge * POLAROID_BOTTOM_FRACTION).roundToInt().coerceAtLeast(16)
                left = side; right = side; top = side; baseBottom = chin
            }
            WorkbenchBorder.FILM_35MM -> {
                val band = (shortEdge * FILM_SPROCKET_BAND_FRACTION).roundToInt().coerceAtLeast(12)
                val side = (shortEdge * FILM_SIDE_GAP_FRACTION).roundToInt().coerceAtLeast(2)
                left = side; right = side; top = band; baseBottom = band
            }
        }

        // Quartz date is printed INSIDE the lower-right corner of the photograph (just like a
        // 1990s point-and-shoot quartz date back) and never adds an extra strip below.
        // Polaroid already has a deep bottom chin that holds the print date naturally.
        val extraDateBand = if (text != null && !isQuartz && config.border != WorkbenchBorder.POLAROID) {
            (textSize * 1.7f + padding * 2f).roundToInt().coerceAtLeast(1)
        } else {
            0
        }

        val bottom = baseBottom + extraDateBand
        val outputWidth = w + left + right
        val outputHeight = h + top + bottom

        val background = when (config.border) {
            WorkbenchBorder.WHITE -> WHITE
            WorkbenchBorder.POLAROID -> POLAROID_PAPER
            WorkbenchBorder.FILM_35MM -> FILM_BASE
            WorkbenchBorder.BLACK, WorkbenchBorder.NONE -> BLACK
        }
        val textColor = when {
            isQuartz -> QUARTZ_CORE
            config.border == WorkbenchBorder.WHITE || config.border == WorkbenchBorder.POLAROID ->
                DATE_ON_LIGHT
            else -> DATE_ON_DARK
        }
        val accent = when {
            isQuartz -> QUARTZ_GLOW
            config.border == WorkbenchBorder.WHITE || config.border == WorkbenchBorder.POLAROID ->
                ACCENT_ON_LIGHT
            else -> ACCENT_ON_DARK
        }

        val baseline = when {
            text == null -> 0f
            isQuartz -> top + h - max(padding * 1.5f, textSize * 0.75f)
            config.border == WorkbenchBorder.POLAROID ->
                top + h + (baseBottom + textSize * 0.72f) / 2f
            else ->
                top + h + baseBottom + (extraDateBand + textSize * 0.72f) / 2f
        }
        val dateRight = when {
            isQuartz -> (left + w - max(padding * 1.8f, textSize * 0.85f))
            else -> (outputWidth - right - padding).toFloat()
        }

        return WorkbenchFinishingLayout(
            outputWidth = outputWidth,
            outputHeight = outputHeight,
            imageLeft = left,
            imageTop = top,
            imageWidth = w,
            imageHeight = h,
            border = config.border,
            dateMode = config.date,
            hasFrame = framed,
            frameColor = background,
            background = background,
            dateText = text,
            dateRight = dateRight,
            dateBaseline = baseline,
            dateTextSizePx = textSize,
            dateTextColor = textColor,
            accentColor = accent,
        )
    }
}

internal object WorkbenchFinishing {

    /**
     * Composite the print border/date onto [source]. Returns [source] itself for NONE+OFF (no
     * copy). Any other configuration returns a NEW bitmap; the caller owns it and the source is
     * never recycled here.
     */
    fun render(source: Bitmap, config: WorkbenchFinishingConfig): Bitmap {
        if (config.isIdentity || source.isRecycled) return source
        val layout = WorkbenchFinishingGeometry.layout(source.width, source.height, config)
        val output = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Bitmap.createBitmap(
                layout.outputWidth,
                layout.outputHeight,
                Bitmap.Config.ARGB_8888,
                false,
                source.colorSpace ?: android.graphics.ColorSpace.get(
                    android.graphics.ColorSpace.Named.SRGB,
                ),
            )
        } else {
            Bitmap.createBitmap(layout.outputWidth, layout.outputHeight, Bitmap.Config.ARGB_8888)
        }
        try {
            val canvas = Canvas(output)
            canvas.drawColor(layout.background.toInt())

            if (layout.border == WorkbenchBorder.FILM_35MM) {
                drawFilmSprockets(canvas, layout)
            }

            canvas.drawBitmap(source, layout.imageLeft.toFloat(), layout.imageTop.toFloat(), null)

            if (layout.border == WorkbenchBorder.POLAROID) {
                // Subtle inner recessed shadow around the Polaroid print window
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = 0x22000000
                    strokeWidth = max(1f, min(layout.imageWidth, layout.imageHeight) * 0.002f)
                }
                canvas.drawRect(
                    layout.imageLeft.toFloat(),
                    layout.imageTop.toFloat(),
                    (layout.imageLeft + layout.imageWidth).toFloat(),
                    (layout.imageTop + layout.imageHeight).toFloat(),
                    borderPaint,
                )
            }

            val text = layout.dateText
            if (text != null) {
                if (layout.dateMode == WorkbenchDate.QUARTZ) {
                    drawQuartzDate(canvas, layout, text)
                } else {
                    drawPrintDate(canvas, layout, text)
                }
            }
            return output
        } catch (failure: Throwable) {
            if (!output.isRecycled) output.recycle()
            throw failure
        }
    }

    private fun drawFilmSprockets(canvas: Canvas, layout: WorkbenchFinishingLayout) {
        val band = layout.imageTop.toFloat()
        val holeHeight = band * 0.44f
        val holeWidth = holeHeight * 1.42f
        val pitch = holeWidth * 2.15f
        val corner = holeHeight * 0.22f
        val topHoleY = (band - holeHeight) * 0.56f
        val bottomBandTop = (layout.imageTop + layout.imageHeight).toFloat()
        val bottomHoleY = bottomBandTop + (band - holeHeight) * 0.44f

        val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1F2120.toInt()
        }
        val holeRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0xFF343835.toInt()
            strokeWidth = max(1f, band * 0.02f)
        }
        val rect = RectF()
        var x = pitch * 0.35f
        while (x + holeWidth < layout.outputWidth) {
            rect.set(x, topHoleY, x + holeWidth, topHoleY + holeHeight)
            canvas.drawRoundRect(rect, corner, corner, holePaint)
            canvas.drawRoundRect(rect, corner, corner, holeRimPaint)

            rect.set(x, bottomHoleY, x + holeWidth, bottomHoleY + holeHeight)
            canvas.drawRoundRect(rect, corner, corner, holePaint)
            canvas.drawRoundRect(rect, corner, corner, holeRimPaint)
            x += pitch
        }

        // Amber film rebate edge code along the top margin
        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = WorkbenchFinishingGeometry.FILM_EDGE_MARK.toInt()
            textSize = max(9f, band * 0.22f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        val codeBaseline = topHoleY * 0.78f
        if (codeBaseline > codePaint.textSize * 0.7f) {
            canvas.drawText("SPEKTRAFILM  35MM", layout.imageLeft + band * 0.35f, codeBaseline, codePaint)
            val rightMark = "24A"
            val markW = codePaint.measureText(rightMark)
            canvas.drawText(
                rightMark,
                layout.outputWidth - layout.imageLeft - band * 0.35f - markW,
                codeBaseline,
                codePaint,
            )
        }
    }

    private fun drawQuartzDate(canvas: Canvas, layout: WorkbenchFinishingLayout, text: String) {
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = layout.dateTextColor.toInt()
            textSize = layout.dateTextSizePx
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.12f
            textAlign = Paint.Align.LEFT
        }
        val glowPaint = Paint(corePaint).apply {
            color = layout.accentColor.toInt()
            setShadowLayer(
                max(4f, layout.dateTextSizePx * 0.32f),
                0f,
                0f,
                WorkbenchFinishingGeometry.QUARTZ_GLOW.toInt(),
            )
        }
        val width = corePaint.measureText(text)
        val textLeft = layout.dateRight - width
        // Two passes: soft red-orange optical bleed underneath, crisp glowing LED core on top.
        canvas.drawText(text, textLeft, layout.dateBaseline, glowPaint)
        canvas.drawText(text, textLeft, layout.dateBaseline, corePaint)
    }

    private fun drawPrintDate(canvas: Canvas, layout: WorkbenchFinishingLayout, text: String) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = layout.dateTextColor.toInt()
            textSize = layout.dateTextSizePx
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
        val width = paint.measureText(text)
        val textLeft = layout.dateRight - width
        // A small engraved index mark, not a caption: one solid square at the left of the
        // stamp keeps the strip identifiable without a logo or a second typeface.
        val accent = max(3f, layout.dateTextSizePx * 0.22f)
        val accentTop = layout.dateBaseline - accent
        canvas.drawRect(
            textLeft - accent - layout.dateTextSizePx * 0.35f,
            accentTop,
            textLeft - layout.dateTextSizePx * 0.35f,
            layout.dateBaseline,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = layout.accentColor.toInt() },
        )
        canvas.drawText(text, textLeft, layout.dateBaseline, paint)
    }
}
