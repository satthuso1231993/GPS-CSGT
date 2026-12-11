package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.CoordFormat
import com.example.model.MapStyle
import com.example.model.OverlayConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.speedCamDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "speedcam_gps_prefs"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val USE_GPS_SPEED = booleanPreferencesKey("use_gps_speed")
        val MANUAL_SPEED = stringPreferencesKey("manual_speed")
        val DISTANCE_TEXT = stringPreferencesKey("distance_text")
        val USE_AUTO_TIME = booleanPreferencesKey("use_auto_time")
        val MANUAL_TIME_TEXT = stringPreferencesKey("manual_time_text")
        val USE_AUTO_GPS = booleanPreferencesKey("use_auto_gps")
        val MANUAL_LAT = doublePreferencesKey("manual_lat")
        val MANUAL_LON = doublePreferencesKey("manual_lon")
        val COORD_FORMAT = stringPreferencesKey("coord_format")
        val USE_CUSTOM_COORD_TEXT = booleanPreferencesKey("use_custom_coord_text")
        val CUSTOM_COORD_TEXT = stringPreferencesKey("custom_coord_text")
        val LOCATION_LINE = stringPreferencesKey("location_line")
        val OFFICER_LINE = stringPreferencesKey("officer_line")
        val SHOW_MAP = booleanPreferencesKey("show_map")
        val MAP_ZOOM = intPreferencesKey("map_zoom")
        val MAP_STYLE = stringPreferencesKey("map_style")
        val SHOW_RETICLE = booleanPreferencesKey("show_reticle")
        val SHOW_SPEED_HUD = booleanPreferencesKey("show_speed_hud")
        val SHOW_DISTANCE_HUD = booleanPreferencesKey("show_distance_hud")
        val RETICLE_X = floatPreferencesKey("reticle_x")
        val RETICLE_Y = floatPreferencesKey("reticle_y")
        val HUD_X = floatPreferencesKey("hud_x")
        val HUD_Y = floatPreferencesKey("hud_y")
        val HUD_SCALE = floatPreferencesKey("hud_scale")
        val HUD_GLOW = floatPreferencesKey("hud_glow")
        val TEXT_SCALE = floatPreferencesKey("text_scale")
        val TEXT_SHADOW = booleanPreferencesKey("text_shadow")
        val LAYOUT_VERSION = intPreferencesKey("layout_version")
        const val CURRENT_LAYOUT_VERSION = 2
    }

    val savedConfig: Flow<OverlayConfig> = context.speedCamDataStore.data.map { prefs ->
        val default = OverlayConfig()
        val mapStyle = prefs[Keys.MAP_STYLE]?.let {
            runCatching { MapStyle.valueOf(it) }.getOrNull()
        } ?: default.mapStyle
        val coordFormat = prefs[Keys.COORD_FORMAT]?.let {
            runCatching { CoordFormat.valueOf(it) }.getOrNull()
        } ?: default.coordFormat

        val isCalibrated = (prefs[Keys.LAYOUT_VERSION] ?: 1) >= Keys.CURRENT_LAYOUT_VERSION
        default.copy(
            useGpsSpeed = prefs[Keys.USE_GPS_SPEED] ?: default.useGpsSpeed,
            manualSpeed = prefs[Keys.MANUAL_SPEED] ?: default.manualSpeed,
            distanceText = prefs[Keys.DISTANCE_TEXT] ?: default.distanceText,
            useAutoTime = prefs[Keys.USE_AUTO_TIME] ?: default.useAutoTime,
            manualTimeText = prefs[Keys.MANUAL_TIME_TEXT] ?: default.manualTimeText,
            useAutoGps = prefs[Keys.USE_AUTO_GPS] ?: default.useAutoGps,
            manualLatitude = prefs[Keys.MANUAL_LAT] ?: default.manualLatitude,
            manualLongitude = prefs[Keys.MANUAL_LON] ?: default.manualLongitude,
            coordFormat = coordFormat,
            useCustomCoordText = prefs[Keys.USE_CUSTOM_COORD_TEXT] ?: default.useCustomCoordText,
            customCoordText = prefs[Keys.CUSTOM_COORD_TEXT] ?: default.customCoordText,
            locationLine = prefs[Keys.LOCATION_LINE] ?: default.locationLine,
            officerLine = prefs[Keys.OFFICER_LINE] ?: default.officerLine,
            showMap = prefs[Keys.SHOW_MAP] ?: default.showMap,
            mapZoom = prefs[Keys.MAP_ZOOM] ?: default.mapZoom,
            mapStyle = mapStyle,
            showReticle = prefs[Keys.SHOW_RETICLE] ?: default.showReticle,
            showSpeedHud = prefs[Keys.SHOW_SPEED_HUD] ?: default.showSpeedHud,
            showDistanceHud = prefs[Keys.SHOW_DISTANCE_HUD] ?: default.showDistanceHud,
            reticleXFraction = if (isCalibrated) (prefs[Keys.RETICLE_X] ?: default.reticleXFraction) else default.reticleXFraction,
            reticleYFraction = if (isCalibrated) (prefs[Keys.RETICLE_Y] ?: default.reticleYFraction) else default.reticleYFraction,
            hudXFraction = if (isCalibrated) (prefs[Keys.HUD_X] ?: default.hudXFraction) else default.hudXFraction,
            hudYFraction = if (isCalibrated) (prefs[Keys.HUD_Y] ?: default.hudYFraction) else default.hudYFraction,
            hudScale = if (isCalibrated) (prefs[Keys.HUD_SCALE] ?: default.hudScale) else default.hudScale,
            hudGlowIntensity = if (isCalibrated) (prefs[Keys.HUD_GLOW] ?: default.hudGlowIntensity) else default.hudGlowIntensity,
            textScale = if (isCalibrated) (prefs[Keys.TEXT_SCALE] ?: default.textScale) else default.textScale,
            textShadowEnabled = prefs[Keys.TEXT_SHADOW] ?: default.textShadowEnabled
        )
    }

    suspend fun saveConfig(config: OverlayConfig) {
        context.speedCamDataStore.edit { prefs ->
            prefs[Keys.USE_GPS_SPEED] = config.useGpsSpeed
            prefs[Keys.MANUAL_SPEED] = config.manualSpeed
            prefs[Keys.DISTANCE_TEXT] = config.distanceText
            prefs[Keys.USE_AUTO_TIME] = config.useAutoTime
            prefs[Keys.MANUAL_TIME_TEXT] = config.manualTimeText
            prefs[Keys.USE_AUTO_GPS] = config.useAutoGps
            prefs[Keys.MANUAL_LAT] = config.manualLatitude
            prefs[Keys.MANUAL_LON] = config.manualLongitude
            prefs[Keys.COORD_FORMAT] = config.coordFormat.name
            prefs[Keys.USE_CUSTOM_COORD_TEXT] = config.useCustomCoordText
            prefs[Keys.CUSTOM_COORD_TEXT] = config.customCoordText
            prefs[Keys.LOCATION_LINE] = config.locationLine
            prefs[Keys.OFFICER_LINE] = config.officerLine
            prefs[Keys.SHOW_MAP] = config.showMap
            prefs[Keys.MAP_ZOOM] = config.mapZoom
            prefs[Keys.MAP_STYLE] = config.mapStyle.name
            prefs[Keys.SHOW_RETICLE] = config.showReticle
            prefs[Keys.SHOW_SPEED_HUD] = config.showSpeedHud
            prefs[Keys.SHOW_DISTANCE_HUD] = config.showDistanceHud
            prefs[Keys.RETICLE_X] = config.reticleXFraction
            prefs[Keys.RETICLE_Y] = config.reticleYFraction
            prefs[Keys.HUD_X] = config.hudXFraction
            prefs[Keys.HUD_Y] = config.hudYFraction
            prefs[Keys.HUD_SCALE] = config.hudScale
            prefs[Keys.HUD_GLOW] = config.hudGlowIntensity
            prefs[Keys.TEXT_SCALE] = config.textScale
            prefs[Keys.TEXT_SHADOW] = config.textShadowEnabled
            prefs[Keys.LAYOUT_VERSION] = Keys.CURRENT_LAYOUT_VERSION
        }
    }
}
