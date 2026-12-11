package com.example.model

import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

enum class MapStyle(val label: String, val attribution: String) {
    ROADMAP("Đường phố", "Map data ©2026"),
    SATELLITE("Vệ tinh", "Imagery ©2026"),
    HYBRID("Kết hợp", "Map data ©2026"),
    OSM("OpenStreetMap", "© OpenStreetMap")
}

enum class CoordFormat(val label: String) {
    DMS_VN("Độ Phút,00 Giây (Mẫu)"),
    DMS_STD("Độ Phút Giây (Chuẩn)"),
    DECIMAL("Thập phân (Lat, Lng)")
}

enum class FlashOption(val label: String) {
    OFF("Tắt"),
    AUTO("Tự động"),
    ON("Bật")
}

data class CapturedPhoto(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val dateAddedSec: Long
)

data class OverlayConfig(
    // Speed & Distance
    val useGpsSpeed: Boolean = false,
    val manualSpeed: String = "63",
    val liveGpsSpeedKmh: Int = 0,
    val distanceText: String = "7,4",

    // Time
    val useAutoTime: Boolean = true,
    val manualTimeText: String = "2026/07/04 12:49:13",
    val currentTimeText: String = formatCurrentTime(),

    // GPS & Coordinates
    val useAutoGps: Boolean = true,
    val liveLatitude: Double? = null,
    val liveLongitude: Double? = null,
    val gpsAccuracyMeters: Float? = null,
    val hasGpsFix: Boolean = false,
    val manualLatitude: Double = 13.257378,
    val manualLongitude: Double = 109.252089,
    val coordFormat: CoordFormat = CoordFormat.DMS_VN,
    val useCustomCoordText: Boolean = false,
    val customCoordText: String = "",

    // Bottom-left text lines 3 & 4
    val locationLine: String = "Km 1311+200 QL1(Đường đôi, có gắn biển báo giới hạn tốc độ 50km/h), xã Ô Loan , Đắk Lắk",
    val autoAddressFromGps: String = "",
    val officerLine: String = "Thượng úy Phan Bảo Trung",

    // Map settings
    val showMap: Boolean = true,
    val mapZoom: Int = 15,
    val mapStyle: MapStyle = MapStyle.ROADMAP,

    // HUD & visual controls
    val showReticle: Boolean = true,
    val showSpeedHud: Boolean = true,
    val showDistanceHud: Boolean = true,
    val reticleXFraction: Float = 0.502f,
    val reticleYFraction: Float = 0.411f,
    val hudXFraction: Float = 0.625f,
    val hudYFraction: Float = 0.643f,
    val hudScale: Float = 1.0f,
    val hudGlowIntensity: Float = 1.0f,
    val textScale: Float = 1.0f,
    val textShadowEnabled: Boolean = false
) {
    val effectiveSpeedText: String
        get() = if (useGpsSpeed) liveGpsSpeedKmh.toString() else manualSpeed.ifBlank { "0" }

    val effectiveLatitude: Double
        get() = if (useAutoGps && liveLatitude != null) liveLatitude else manualLatitude

    val effectiveLongitude: Double
        get() = if (useAutoGps && liveLongitude != null) liveLongitude else manualLongitude

    val effectiveTimeText: String
        get() = if (useAutoTime) currentTimeText else manualTimeText

    val effectiveCoordText: String
        get() {
            if (useCustomCoordText && customCoordText.isNotBlank()) {
                return customCoordText
            }
            return formatCoordinates(effectiveLatitude, effectiveLongitude, coordFormat)
        }

    companion object {
        fun formatCurrentTime(millis: Long = System.currentTimeMillis()): String {
            val sdf = SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US)
            return sdf.format(Date(millis))
        }

        fun formatCoordinates(lat: Double, lon: Double, format: CoordFormat): String {
            return when (format) {
                CoordFormat.DMS_VN -> "${toDmsVn(lat)}, ${toDmsVn(lon)}"
                CoordFormat.DMS_STD -> "${toDmsStd(lat)}, ${toDmsStd(lon)}"
                CoordFormat.DECIMAL -> String.format(Locale.US, "%.6f, %.6f", lat, lon)
            }
        }

        private fun toDmsVn(value: Double): String {
            val sign = if (value < 0) "-" else ""
            val absVal = abs(value)
            val degrees = floor(absVal).toInt()
            val minutesFull = (absVal - degrees) * 60.0
            val minutes = floor(minutesFull).toInt()
            val seconds = (minutesFull - minutes) * 60.0
            val minStr = String.format(Locale.US, "%d,00", minutes)
            val secStr = String.format(Locale.US, "%.2f", seconds).replace('.', ',')
            return "$sign${degrees}° ${minStr}′ ${secStr}″"
        }

        private fun toDmsStd(value: Double): String {
            val sign = if (value < 0) "-" else ""
            val absVal = abs(value)
            val degrees = floor(absVal).toInt()
            val minutesFull = (absVal - degrees) * 60.0
            val minutes = floor(minutesFull).toInt()
            val seconds = (minutesFull - minutes) * 60.0
            val secStr = String.format(Locale.US, "%05.2f", seconds).replace('.', ',')
            return "$sign${degrees}° ${String.format(Locale.US, "%02d", minutes)}′ ${secStr}″"
        }
    }
}
