package com.example.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import com.example.model.MapStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

class MapTileLoader {

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    // In-memory cache for 256x256 map tiles
    private val tileCache = object : LruCache<String, Bitmap>(72) {}

    suspend fun loadMapSnapshot(
        latitude: Double,
        longitude: Double,
        zoom: Int,
        style: MapStyle,
        widthPx: Int = 400,
        heightPx: Int = 300
    ): Bitmap = withContext(Dispatchers.IO) {
        val clampedZoom = zoom.coerceIn(11, 18)
        val clampedLat = latitude.coerceIn(-85.05112878, 85.05112878)
        val n = 1 shl clampedZoom
        val latRad = Math.toRadians(clampedLat)
        val xExact = (longitude + 180.0) / 360.0 * n
        val yExact = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n

        val centerTileX = floor(xExact).toInt()
        val centerTileY = floor(yExact).toInt()
        val fracX = (xExact - centerTileX).toFloat()
        val fracY = (yExact - centerTileY).toFloat()

        val tileSize = 256
        val coords = mutableListOf<Pair<Int, Int>>()
        for (dy in -1..1) {
            for (dx in -1..1) {
                coords.add(dx to dy)
            }
        }

        val fetchedTiles = coords.map { (dx, dy) ->
            async {
                val tx = ((centerTileX + dx) % n + n) % n
                val ty = (centerTileY + dy).coerceIn(0, n - 1)
                val bmp = fetchTileWithFallback(tx, ty, clampedZoom, style)
                Triple(dx, dy, bmp)
            }
        }.awaitAll()

        val output = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        // Soft Google-map-like pale mint/land background while tiles draw
        canvas.drawColor(Color.rgb(225, 245, 228))

        val centerPxX = widthPx / 2f
        val centerPxY = heightPx / 2f
        val centerTileLeft = centerPxX - fracX * tileSize
        val centerTileTop = centerPxY - fracY * tileSize

        var anyTileLoaded = false
        val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for ((dx, dy, bmp) in fetchedTiles) {
            if (bmp != null) {
                anyTileLoaded = true
                val left = centerTileLeft + dx * tileSize
                val top = centerTileTop + dy * tileSize
                canvas.drawBitmap(bmp, left, top, tilePaint)
            }
        }

        if (!anyTileLoaded) {
            drawOfflineFallbackGrid(canvas, widthPx, heightPx)
        }

        // Draw classic red map pin with white "A" at exact center (tip at centerPxX, centerPxY)
        drawRedMarkerPin(canvas, centerPxX, centerPxY, heightPx * 0.145f)

        // Draw subtle map attribution strip at bottom
        drawMapFooter(canvas, widthPx, heightPx, style)

        output
    }

    private fun fetchTileWithFallback(x: Int, y: Int, z: Int, style: MapStyle): Bitmap? {
        val cacheKey = "${style.name}_${z}_${x}_${y}"
        tileCache.get(cacheKey)?.let { return it }

        val urls = when (style) {
            MapStyle.ROADMAP -> listOf(
                "https://mt1.google.com/vt/lyrs=m&x=$x&y=$y&z=$z&hl=vi",
                "https://basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png",
                "https://tile.openstreetmap.org/$z/$x/$y.png"
            )
            MapStyle.SATELLITE -> listOf(
                "https://mt1.google.com/vt/lyrs=s&x=$x&y=$y&z=$z&hl=vi",
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x"
            )
            MapStyle.HYBRID -> listOf(
                "https://mt1.google.com/vt/lyrs=y&x=$x&y=$y&z=$z&hl=vi",
                "https://tile.openstreetmap.org/$z/$x/$y.png"
            )
            MapStyle.OSM -> listOf(
                "https://tile.openstreetmap.org/$z/$x/$y.png",
                "https://basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png"
            )
        }

        for (url in urls) {
            val bmp = downloadBitmap(url)
            if (bmp != null) {
                val scaled = if (bmp.width != 256 || bmp.height != 256) {
                    Bitmap.createScaledBitmap(bmp, 256, 256, true).also { bmp.recycle() }
                } else {
                    bmp
                }
                tileCache.put(cacheKey, scaled)
                return scaled
            }
        }
        return null
    }

    private fun downloadBitmap(url: String): Bitmap? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "SpeedCamGPS-Android/1.0")
                .header("Accept", "image/png,image/jpeg,image/*")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val bytes = response.body?.bytes() ?: return null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }

    private fun drawOfflineFallbackGrid(canvas: Canvas, width: Int, height: Int) {
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(198, 224, 204)
            strokeWidth = 1.5f
        }
        val step = 36f
        var x = 0f
        while (x < width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
            x += step
        }
        var y = 0f
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
            y += step
        }
        // Subtle stylized road line through center
        val roadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(122, 165, 232)
            strokeWidth = 9f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val roadPath = Path().apply {
            moveTo(width * 0.42f, 0f)
            cubicTo(width * 0.48f, height * 0.35f, width * 0.52f, height * 0.65f, width * 0.58f, height.toFloat())
        }
        canvas.drawPath(roadPath, roadPaint)
    }

    private fun drawRedMarkerPin(canvas: Canvas, tipX: Float, tipY: Float, pinHeight: Float) {
        val radius = pinHeight * 0.36f
        val circleCenterY = tipY - pinHeight + radius

        // Drop shadow ellipse at pin tip
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 0, 0, 0)
        }
        canvas.drawOval(
            RectF(tipX - radius * 0.55f, tipY - radius * 0.22f, tipX + radius * 0.55f, tipY + radius * 0.22f),
            shadowPaint
        )

        // Teardrop body
        val pinPath = Path().apply {
            moveTo(tipX, tipY)
            cubicTo(
                tipX - radius * 0.25f, tipY - pinHeight * 0.32f,
                tipX - radius * 1.05f, circleCenterY + radius * 0.5f,
                tipX - radius, circleCenterY
            )
            arcTo(
                RectF(tipX - radius, circleCenterY - radius, tipX + radius, circleCenterY + radius),
                180f,
                180f,
                false
            )
            cubicTo(
                tipX + radius * 1.05f, circleCenterY + radius * 0.5f,
                tipX + radius * 0.25f, tipY - pinHeight * 0.32f,
                tipX, tipY
            )
            close()
        }

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(228, 45, 38)
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(165, 22, 18)
            style = Paint.Style.STROKE
            strokeWidth = (pinHeight * 0.03f).coerceAtLeast(1.5f)
        }
        canvas.drawPath(pinPath, fillPaint)
        canvas.drawPath(pinPath, strokePaint)

        // Crisp white "A" inside marker head (matches reference image)
        val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = radius * 1.15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val fontMetrics = letterPaint.fontMetrics
        val baseline = circleCenterY - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText("A", tipX, baseline, letterPaint)
    }

    private fun drawMapFooter(canvas: Canvas, width: Int, height: Int, style: MapStyle) {
        val barHeight = (height * 0.09f).coerceAtLeast(22f)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 255, 255, 255)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(55, 65, 81)
            textSize = barHeight * 0.62f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val attrText = style.attribution
        val attrWidth = textPaint.measureText(attrText) + 12f
        canvas.drawRect(
            width - attrWidth,
            height - barHeight,
            width.toFloat(),
            height.toFloat(),
            bgPaint
        )
        canvas.drawText(attrText, width - 6f, height - barHeight * 0.28f, textPaint)
    }
}
