package com.example.overlay

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import com.example.model.OverlayConfig

/**
 * Physically-calibrated optical HUD renderer matched to the exact pixel cross-sections
 * sampled from both original laser speed gun photos:
 * - On saved photos (isLivePreview = false): uses real optical photon addition (PorterDuff.Mode.ADD)
 *   layered over a subtle 12% red filter tint so gray asphalt, red car paint, dark poles, and
 *   white road markings react identically to a real laser beamsplitter HUD.
 * - Calibrated Gaussian defocus blur falloff (~14px ramp on 1920x1280) for authentic optical
 *   softness ("độ mờ") and luminous bloom ("độ bóng").
 * - Authentic mitered-trapezoid 7-segment digits & rounded monoline LED "km/h" / "m" glyphs.
 */
object OverlayRenderer {

    private val ADD_XFERMODE = PorterDuffXfermode(PorterDuff.Mode.ADD)

    private val DIGIT_SEGMENTS = mapOf(
        '0' to 0b0111111,
        '1' to 0b0000110,
        '2' to 0b1011011,
        '3' to 0b1001111,
        '4' to 0b1100110,
        '5' to 0b1101101,
        '6' to 0b1111101,
        '7' to 0b0000111,
        '8' to 0b1111111,
        '9' to 0b1101111,
        '-' to 0b1000000
    )

    fun getMapRect(width: Float, height: Float): RectF {
        val isLandscape = width >= height
        val mapW = if (isLandscape) {
            minOf(width * (400f / 1920f), height * (400f / 1280f))
        } else {
            width * 0.34f
        }
        val mapH = mapW * 0.75f
        return RectF(width - mapW, 0f, width, mapH)
    }

    fun drawOverlay(
        canvas: Canvas,
        width: Float,
        height: Float,
        config: OverlayConfig,
        mapBitmap: Bitmap?,
        stampTypeface: Typeface?,
        isLivePreview: Boolean = false
    ) {
        if (width <= 0f || height <= 0f) return

        val isLandscape = width >= height
        val refHeight = if (isLandscape) height else width * (2f / 3f)

        // 1. Top-Right 4:3 Map Inset
        if (config.showMap) {
            drawMapInset(canvas, width, height, mapBitmap)
        }

        // 2. Center Optical Laser Ring Reticle
        if (config.showReticle) {
            val rx = width * config.reticleXFraction
            val ry = height * config.reticleYFraction
            val radius = refHeight * 0.0255f * config.hudScale
            val strokeWidth = refHeight * 0.0155f * config.hudScale
            drawOpticalReticle(
                canvas = canvas,
                cx = rx,
                cy = ry,
                radius = radius,
                strokeWidth = strokeWidth,
                glowIntensity = config.hudGlowIntensity,
                isLivePreview = isLivePreview
            )
        }

        // 3. Optical Mitered 7-Segment LED Speed & Distance Block
        if (config.showSpeedHud || config.showDistanceHud) {
            val hudCenterX = width * config.hudXFraction
            val speedCenterY = height * config.hudYFraction
            val speedDigitH = refHeight * 0.125f * config.hudScale
            val distDigitH = refHeight * 0.078f * config.hudScale

            if (config.showSpeedHud) {
                drawLedMetricRow(
                    canvas = canvas,
                    centerX = hudCenterX,
                    centerY = speedCenterY,
                    valueText = config.effectiveSpeedText.trim(),
                    isKmPerHour = true,
                    digitHeight = speedDigitH,
                    glowIntensity = config.hudGlowIntensity,
                    intensityScale = 1.0f,
                    isLivePreview = isLivePreview
                )
            }

            if (config.showDistanceHud) {
                val distCenterY = if (config.showSpeedHud) {
                    speedCenterY + speedDigitH * 0.5f + distDigitH * 0.5f + refHeight * 0.060f * config.hudScale
                } else {
                    speedCenterY
                }
                drawLedMetricRow(
                    canvas = canvas,
                    centerX = hudCenterX - speedDigitH * 0.06f,
                    centerY = distCenterY,
                    valueText = config.distanceText.trim(),
                    isKmPerHour = false,
                    digitHeight = distDigitH,
                    glowIntensity = config.hudGlowIntensity,
                    intensityScale = 0.86f,
                    isLivePreview = isLivePreview
                )
            }
        }

        // 4. Bottom-Left 4-Line Bold Red Timestamp, GPS, Location & Officer Metadata
        drawBottomLeftMetadata(
            canvas = canvas,
            width = width,
            height = height,
            isLandscape = isLandscape,
            config = config,
            stampTypeface = stampTypeface
        )
    }

    private fun drawMapInset(
        canvas: Canvas,
        width: Float,
        height: Float,
        mapBitmap: Bitmap?
    ) {
        val destRect = getMapRect(width, height)

        if (mapBitmap != null && !mapBitmap.isRecycled) {
            val srcAspect = mapBitmap.width.toFloat() / mapBitmap.height.toFloat()
            val dstAspect = destRect.width() / destRect.height()
            val srcRect = if (kotlin.math.abs(srcAspect - dstAspect) < 0.01f) {
                null
            } else if (srcAspect > dstAspect) {
                val cropW = (mapBitmap.height * dstAspect).toInt().coerceAtLeast(1)
                val left = (mapBitmap.width - cropW) / 2
                android.graphics.Rect(left, 0, left + cropW, mapBitmap.height)
            } else {
                val cropH = (mapBitmap.width / dstAspect).toInt().coerceAtLeast(1)
                val top = (mapBitmap.height - cropH) / 2
                android.graphics.Rect(0, top, mapBitmap.width, top + cropH)
            }

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(mapBitmap, srcRect, destRect, paint)
        } else {
            val placeholderBg = Paint().apply { color = Color.rgb(224, 244, 228) }
            canvas.drawRect(destRect, placeholderBg)
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(65, 85, 72)
                textSize = (destRect.height() * 0.10f).coerceAtLeast(14f)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(
                "Đang tải bản đồ...",
                destRect.centerX(),
                destRect.centerY() + labelPaint.textSize * 0.35f,
                labelPaint
            )
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(65, 0, 0, 0)
            style = Paint.Style.STROKE
            strokeWidth = (width * 0.0008f).coerceAtLeast(1f)
        }
        canvas.drawLine(destRect.left, destRect.top, destRect.left, destRect.bottom, borderPaint)
        canvas.drawLine(destRect.left, destRect.bottom, destRect.right, destRect.bottom, borderPaint)
    }

    /**
     * Optical laser ring reticle:
     * Uses real additive light (PorterDuff.Mode.ADD) on captured photo bitmaps so the ring glows
     * identically to a real laser beamsplitter with smooth ~14px Gaussian optical defocus softness.
     */
    private fun drawOpticalReticle(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        strokeWidth: Float,
        glowIntensity: Float,
        isLivePreview: Boolean
    ) {
        val g = glowIntensity.coerceIn(0.35f, 1.5f)

        if (!isLivePreview) {
            // Pass 1: Subtle beamsplitter red filter tint (~14% green attenuation, matches sampled profile)
            val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth * 0.95f
                color = Color.argb((36 * g).toInt().coerceIn(16, 60), 255, 8, 22)
                maskFilter = BlurMaskFilter((strokeWidth * 0.50f).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx, cy, radius, filterPaint)

            // Pass 2: Wide soft optical scatter bloom ("độ bóng") via ADD light
            val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth * 1.45f
                color = Color.argb(255, (72 * g).toInt().coerceIn(25, 115), 3, (10 * g).toInt().coerceIn(4, 18))
                xfermode = ADD_XFERMODE
                maskFilter = BlurMaskFilter((strokeWidth * 1.40f * g).coerceAtLeast(1.5f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx, cy, radius, bloomPaint)

            // Pass 3: Main optical defocus light ring ("độ mờ") via ADD light
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth * 1.00f
                color = Color.argb(255, (182 * g).toInt().coerceIn(90, 235), 6, (18 * g).toInt().coerceIn(8, 28))
                xfermode = ADD_XFERMODE
                maskFilter = BlurMaskFilter((strokeWidth * 0.62f).coerceAtLeast(1.2f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx, cy, radius, bodyPaint)

            // Pass 4: Luminous inner core sheen via ADD light
            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth * 0.62f
                color = Color.argb(255, (92 * g).toInt().coerceIn(45, 130), (14 * g).toInt().coerceIn(6, 22), (22 * g).toInt().coerceIn(10, 32))
                xfermode = ADD_XFERMODE
                maskFilter = BlurMaskFilter((strokeWidth * 0.34f).coerceAtLeast(0.8f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx, cy, radius, corePaint)
        } else {
            // Live Compose overlay approximation (since PreviewView sits in a separate surface below)
            val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth * 1.45f
                color = Color.argb((68 * g).toInt().coerceIn(25, 115), 255, 45, 62)
                maskFilter = BlurMaskFilter((strokeWidth * 1.35f * g).coerceAtLeast(1.5f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx, cy, radius, bloomPaint)

            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth * 1.00f
                color = Color.argb((125 * g).toInt().coerceIn(65, 165), 255, 68, 82)
                maskFilter = BlurMaskFilter((strokeWidth * 0.60f).coerceAtLeast(1.2f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx, cy, radius, bodyPaint)

            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth * 0.62f
                color = Color.argb(162, 255, 115, 126)
                maskFilter = BlurMaskFilter((strokeWidth * 0.34f).coerceAtLeast(0.8f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(cx, cy, radius, corePaint)
        }
    }

    private fun drawLedMetricRow(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        valueText: String,
        isKmPerHour: Boolean,
        digitHeight: Float,
        glowIntensity: Float,
        intensityScale: Float,
        isLivePreview: Boolean
    ) {
        val digitWidth = digitHeight * 0.46f
        val segThick = digitHeight * 0.168f
        val charGap = digitHeight * 0.22f
        val punctWidth = digitHeight * 0.18f
        val unitGap = digitHeight * 0.28f

        val unitHeight = digitHeight * 0.37f
        val unitStroke = unitHeight * 0.22f
        val unitWidth = if (isKmPerHour) unitHeight * 2.95f else unitHeight * 0.92f

        var digitsTotalW = 0f
        valueText.forEachIndexed { idx, ch ->
            digitsTotalW += when (ch) {
                '.', ',' -> punctWidth
                '1' -> digitWidth * 0.44f
                ' ' -> digitWidth * 0.36f
                else -> digitWidth
            }
            if (idx < valueText.lastIndex) {
                val next = valueText[idx + 1]
                digitsTotalW += if (ch == '.' || ch == ',' || next == '.' || next == ',') {
                    charGap * 0.55f
                } else {
                    charGap
                }
            }
        }

        val totalWidth = digitsTotalW + unitGap + unitWidth
        var cursorX = centerX - totalWidth / 2f
        val topY = centerY - digitHeight / 2f

        val g = glowIntensity.coerceIn(0.35f, 1.5f) * intensityScale

        val combinedDigitsPath = Path()
        valueText.forEachIndexed { idx, ch ->
            val charW = when (ch) {
                '.', ',' -> punctWidth
                '1' -> digitWidth * 0.44f
                ' ' -> digitWidth * 0.36f
                else -> digitWidth
            }
            when (ch) {
                '.' -> {
                    val dotR = segThick * 0.54f
                    val dotCx = cursorX + charW * 0.50f
                    val dotCy = topY + digitHeight - dotR * 0.95f
                    combinedDigitsPath.addCircle(dotCx, dotCy, dotR, Path.Direction.CW)
                }
                ',' -> {
                    val commaW = segThick * 0.80f
                    val commaH = segThick * 1.55f
                    val left = cursorX + charW * 0.22f
                    val bottom = topY + digitHeight + segThick * 0.38f
                    val top = bottom - commaH
                    combinedDigitsPath.moveTo(left + commaW * 0.25f, top)
                    combinedDigitsPath.lineTo(left + commaW, top)
                    combinedDigitsPath.lineTo(left + commaW * 0.65f, bottom)
                    combinedDigitsPath.lineTo(left - commaW * 0.10f, bottom)
                    combinedDigitsPath.close()
                }
                else -> {
                    val mask = DIGIT_SEGMENTS[ch]
                    if (mask != null) {
                        val drawLeft = if (ch == '1') cursorX - (digitWidth - segThick) else cursorX
                        appendMiteredSevenSegmentDigit(
                            path = combinedDigitsPath,
                            left = drawLeft,
                            top = topY,
                            width = digitWidth,
                            height = digitHeight,
                            thickness = segThick,
                            mask = mask
                        )
                    }
                }
            }
            val stepGap = if (idx < valueText.lastIndex) {
                val next = valueText[idx + 1]
                if (ch == '.' || ch == ',' || next == '.' || next == ',') charGap * 0.55f else charGap
            } else {
                0f
            }
            cursorX += charW + stepGap
        }

        // Draw slanted (~6.5°) mitered 7-segment digits with physically calibrated optical glow & defocus blur
        canvas.save()
        canvas.translate(centerX, centerY)
        canvas.skew(-0.115f, 0f)
        canvas.translate(-centerX, -centerY)
        drawOpticalFilledPath(
            canvas = canvas,
            path = combinedDigitsPath,
            refStroke = segThick,
            g = g,
            isLivePreview = isLivePreview
        )
        canvas.restore()

        // Draw upright monoline LED "km/h" or "m" with slightly gentler optical intensity matching Image 2 profile
        val unitLeftX = cursorX + unitGap - digitHeight * 0.04f
        val unitBottomY = topY + digitHeight - segThick * 0.10f
        val unitPath = buildLedUnitPath(
            leftX = unitLeftX,
            bottomY = unitBottomY,
            unitHeight = unitHeight,
            isKmPerHour = isKmPerHour
        )
        drawOpticalStrokedPath(
            canvas = canvas,
            path = unitPath,
            strokeWidth = unitStroke,
            g = g * 0.86f,
            isLivePreview = isLivePreview
        )
    }

    private fun drawOpticalFilledPath(
        canvas: Canvas,
        path: Path,
        refStroke: Float,
        g: Float,
        isLivePreview: Boolean
    ) {
        if (!isLivePreview) {
            // Pass 1: Subtle ~12% beamsplitter tint (produces exact -12 green dip measured in original photos)
            val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb((32 * g).toInt().coerceIn(14, 54), 255, 8, 22)
                maskFilter = BlurMaskFilter((refStroke * 0.45f).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, filterPaint)

            // Pass 2: Wide atmospheric red optical bloom ("độ bóng") via ADD light
            val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL_AND_STROKE
                strokeWidth = refStroke * 0.30f
                color = Color.argb(255, (64 * g).toInt().coerceIn(22, 105), 3, (9 * g).toInt().coerceIn(3, 16))
                xfermode = ADD_XFERMODE
                maskFilter = BlurMaskFilter((refStroke * 1.35f).coerceAtLeast(1.5f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, bloomPaint)

            // Pass 3: Main defocused optical laser light ("độ mờ") via ADD light
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb(255, (165 * g).toInt().coerceIn(78, 220), 6, (15 * g).toInt().coerceIn(6, 25))
                xfermode = ADD_XFERMODE
                maskFilter = BlurMaskFilter((refStroke * 0.58f).coerceAtLeast(1.2f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, bodyPaint)

            // Pass 4: Luminous inner core sheen via ADD light
            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb(255, (78 * g).toInt().coerceIn(36, 118), (12 * g).toInt().coerceIn(5, 20), (18 * g).toInt().coerceIn(8, 28))
                xfermode = ADD_XFERMODE
                maskFilter = BlurMaskFilter((refStroke * 0.30f).coerceAtLeast(0.8f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, corePaint)
        } else {
            val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL_AND_STROKE
                strokeWidth = refStroke * 0.28f
                color = Color.argb((64 * g).toInt().coerceIn(22, 110), 255, 48, 64)
                maskFilter = BlurMaskFilter((refStroke * 1.30f).coerceAtLeast(1.5f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, bloomPaint)

            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb((122 * g).toInt().coerceIn(60, 162), 255, 72, 86)
                maskFilter = BlurMaskFilter((refStroke * 0.55f).coerceAtLeast(1.2f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, bodyPaint)

            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb((156 * g.coerceAtMost(1.1f)).toInt().coerceIn(95, 175), 255, 118, 128)
                maskFilter = BlurMaskFilter((refStroke * 0.30f).coerceAtLeast(0.8f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, corePaint)
        }
    }

    private fun drawOpticalStrokedPath(
        canvas: Canvas,
        path: Path,
        strokeWidth: Float,
        g: Float,
        isLivePreview: Boolean
    ) {
        if (!isLivePreview) {
            val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.strokeWidth = strokeWidth * 1.00f
                color = Color.argb((28 * g).toInt().coerceIn(12, 48), 255, 8, 22)
                maskFilter = BlurMaskFilter((strokeWidth * 0.50f).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, filterPaint)

            val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.strokeWidth = strokeWidth * 1.45f
                color = Color.argb(255, (58 * g).toInt().coerceIn(20, 96), 3, (8 * g).toInt().coerceIn(3, 14))
                xfermode = ADD_XFERMODE
                maskFilter = BlurMaskFilter((strokeWidth * 1.35f).coerceAtLeast(1.2f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, bloomPaint)

            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.strokeWidth = strokeWidth * 1.02f
                color = Color.argb(255, (148 * g).toInt().coerceIn(68, 200), 5, (14 * g).toInt().coerceIn(6, 22))
                xfermode = ADD_XFERMODE
                maskFilter = BlurMaskFilter((strokeWidth * 0.60f).coerceAtLeast(1.0f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, bodyPaint)

            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.strokeWidth = strokeWidth * 0.65f
                color = Color.argb(255, (68 * g).toInt().coerceIn(30, 105), (10 * g).toInt().coerceIn(4, 18), (16 * g).toInt().coerceIn(6, 24))
                xfermode = ADD_XFERMODE
                maskFilter = BlurMaskFilter((strokeWidth * 0.34f).coerceAtLeast(0.7f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, corePaint)
        } else {
            val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.strokeWidth = strokeWidth * 1.45f
                color = Color.argb((60 * g).toInt().coerceIn(20, 102), 255, 48, 64)
                maskFilter = BlurMaskFilter((strokeWidth * 1.30f).coerceAtLeast(1.2f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, bloomPaint)

            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.strokeWidth = strokeWidth * 1.02f
                color = Color.argb((114 * g).toInt().coerceIn(55, 152), 255, 72, 86)
                maskFilter = BlurMaskFilter((strokeWidth * 0.58f).coerceAtLeast(1.0f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, bodyPaint)

            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.strokeWidth = strokeWidth * 0.65f
                color = Color.argb((148 * g.coerceAtMost(1.1f)).toInt().coerceIn(88, 168), 255, 118, 128)
                maskFilter = BlurMaskFilter((strokeWidth * 0.34f).coerceAtLeast(0.7f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, corePaint)
        }
    }

    private fun appendMiteredSevenSegmentDigit(
        path: Path,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        thickness: Float,
        mask: Int
    ) {
        val right = left + width
        val bottom = top + height
        val midY = top + height * 0.5f
        val t = thickness
        val halfT = t * 0.5f
        val gap = t * 0.16f
        val chamfer = t * 0.30f

        if ((mask and 0b0000001) != 0) {
            val xL = left + chamfer + gap * 0.4f
            val xR = right - chamfer - gap * 0.4f
            path.moveTo(xL, top)
            path.lineTo(xR, top)
            path.lineTo(right - t - gap * 0.3f, top + t)
            path.lineTo(left + t + gap * 0.3f, top + t)
            path.close()
        }

        if ((mask and 0b0001000) != 0) {
            val xL = left + chamfer + gap * 0.4f
            val xR = right - chamfer - gap * 0.4f
            path.moveTo(left + t + gap * 0.3f, bottom - t)
            path.lineTo(right - t - gap * 0.3f, bottom - t)
            path.lineTo(xR, bottom)
            path.lineTo(xL, bottom)
            path.close()
        }

        if ((mask and 0b0100000) != 0) {
            val yTopOuter = top + chamfer + gap * 0.4f
            val yBotOuter = midY - gap * 0.7f
            path.moveTo(left, yTopOuter)
            path.lineTo(left + t, top + t + gap * 0.4f)
            path.lineTo(left + t, midY - halfT - gap * 0.5f)
            path.lineTo(left + t * 0.32f, yBotOuter)
            path.lineTo(left, yBotOuter - t * 0.22f)
            path.close()
        }

        if ((mask and 0b0000010) != 0) {
            val yTopOuter = top + chamfer + gap * 0.4f
            val yBotOuter = midY - gap * 0.7f
            path.moveTo(right, yTopOuter)
            path.lineTo(right, yBotOuter - t * 0.22f)
            path.lineTo(right - t * 0.32f, yBotOuter)
            path.lineTo(right - t, midY - halfT - gap * 0.5f)
            path.lineTo(right - t, top + t + gap * 0.4f)
            path.close()
        }

        if ((mask and 0b0010000) != 0) {
            val yTopOuter = midY + gap * 0.7f
            val yBotOuter = bottom - chamfer - gap * 0.4f
            path.moveTo(left + t * 0.32f, yTopOuter)
            path.lineTo(left + t, midY + halfT + gap * 0.5f)
            path.lineTo(left + t, bottom - t - gap * 0.4f)
            path.lineTo(left, yBotOuter)
            path.lineTo(left, yTopOuter + t * 0.22f)
            path.close()
        }

        if ((mask and 0b0000100) != 0) {
            val yTopOuter = midY + gap * 0.7f
            val yBotOuter = bottom - chamfer - gap * 0.4f
            path.moveTo(right - t * 0.32f, yTopOuter)
            path.lineTo(right, yTopOuter + t * 0.22f)
            path.lineTo(right, yBotOuter)
            path.lineTo(right - t, bottom - t - gap * 0.4f)
            path.lineTo(right - t, midY + halfT + gap * 0.5f)
            path.close()
        }

        if ((mask and 0b1000000) != 0) {
            val xL = left + t * 0.48f + gap * 0.4f
            val xR = right - t * 0.48f - gap * 0.4f
            path.moveTo(xL, midY)
            path.lineTo(left + t + gap * 0.2f, midY - halfT)
            path.lineTo(right - t - gap * 0.2f, midY - halfT)
            path.lineTo(xR, midY)
            path.lineTo(right - t - gap * 0.2f, midY + halfT)
            path.lineTo(left + t + gap * 0.2f, midY + halfT)
            path.close()
        }
    }

    private fun buildLedUnitPath(
        leftX: Float,
        bottomY: Float,
        unitHeight: Float,
        isKmPerHour: Boolean
    ): Path {
        val path = Path()
        val topY = bottomY - unitHeight
        val xHeightTop = bottomY - unitHeight * 0.68f

        fun appendGlyphM(x: Float, w: Float) {
            val archTop = xHeightTop
            val archCurveY = archTop + (bottomY - archTop) * 0.28f
            val midX = x + w * 0.50f
            val rightX = x + w
            path.moveTo(x, bottomY)
            path.lineTo(x, archCurveY)
            path.quadTo(x, archTop, x + w * 0.25f, archTop)
            path.quadTo(midX, archTop, midX, archCurveY)
            path.lineTo(midX, bottomY)

            path.moveTo(midX, archCurveY)
            path.quadTo(midX, archTop, x + w * 0.75f, archTop)
            path.quadTo(rightX, archTop, rightX, archCurveY)
            path.lineTo(rightX, bottomY)
        }

        if (!isKmPerHour) {
            appendGlyphM(leftX, unitHeight * 0.90f)
            return path
        }

        var x = leftX
        val gap = unitHeight * 0.21f

        val kW = unitHeight * 0.50f
        val kMidY = xHeightTop + (bottomY - xHeightTop) * 0.56f
        path.moveTo(x, topY)
        path.lineTo(x, bottomY)
        path.moveTo(x + kW, xHeightTop + unitHeight * 0.04f)
        path.lineTo(x + kW * 0.14f, kMidY)
        path.lineTo(x + kW, bottomY)
        x += kW + gap

        val mW = unitHeight * 0.88f
        appendGlyphM(x, mW)
        x += mW + gap * 0.78f

        val slashW = unitHeight * 0.36f
        path.moveTo(x + slashW, topY - unitHeight * 0.04f)
        path.lineTo(x, bottomY + unitHeight * 0.08f)
        x += slashW + gap * 0.78f

        val hW = unitHeight * 0.52f
        val hCurveY = xHeightTop + (bottomY - xHeightTop) * 0.28f
        path.moveTo(x, topY)
        path.lineTo(x, bottomY)
        path.moveTo(x, hCurveY)
        path.quadTo(x, xHeightTop, x + hW * 0.52f, xHeightTop)
        path.quadTo(x + hW, xHeightTop, x + hW, hCurveY)
        path.lineTo(x + hW, bottomY)

        return path
    }

    private fun drawBottomLeftMetadata(
        canvas: Canvas,
        width: Float,
        height: Float,
        isLandscape: Boolean,
        config: OverlayConfig,
        stampTypeface: Typeface?
    ) {
        val rawLines = listOfNotNull(
            config.effectiveTimeText.takeIf { it.isNotBlank() },
            config.effectiveCoordText.takeIf { it.isNotBlank() },
            config.locationLine.takeIf { it.isNotBlank() },
            config.officerLine.takeIf { it.isNotBlank() }
        )
        if (rawLines.isEmpty()) return

        val baseTextSize = if (isLandscape) {
            height * (36f / 1280f) * config.textScale
        } else {
            width * (34f / 1080f) * config.textScale
        }
        val leftMargin = width * (20f / 1920f)
        val bottomBaselineMargin = height * (34f / 1280f)
        val maxLineWidth = width - leftMargin * 2.2f

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 24, 24)
            textSize = baseTextSize
            typeface = Typeface.create(stampTypeface ?: Typeface.SANS_SERIF, Typeface.BOLD)
            isSubpixelText = true
            if (config.textShadowEnabled) {
                setShadowLayer(baseTextSize * 0.12f, 1.5f, 1.5f, Color.argb(180, 0, 0, 0))
            }
        }

        val wrappedLines = mutableListOf<String>()
        for (line in rawLines) {
            wrappedLines.addAll(wrapText(line, textPaint, maxLineWidth))
        }

        val lineSpacing = baseTextSize * (48f / 36f)
        val lastBaselineY = height - bottomBaselineMargin

        for (i in wrappedLines.indices) {
            val reverseIdx = wrappedLines.lastIndex - i
            val baselineY = lastBaselineY - reverseIdx * lineSpacing
            canvas.drawText(wrappedLines[i], leftMargin, baselineY, textPaint)
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (paint.measureText(text) <= maxWidth) return listOf(text)
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) {
                    lines.add(current.toString())
                    current = StringBuilder(word)
                } else {
                    lines.add(word)
                }
            }
        }
        if (current.isNotEmpty()) {
            lines.add(current.toString())
        }
        return lines
    }
}
