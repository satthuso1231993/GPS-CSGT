package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Rect
import android.location.Location
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.camera.OpticalLensOption
import com.example.data.LocationService
import com.example.data.MapTileLoader
import com.example.data.PhotoStorageRepository
import com.example.data.SettingsRepository
import com.example.model.CapturedPhoto
import com.example.model.CoordFormat
import com.example.model.FlashOption
import com.example.model.MapStyle
import com.example.model.OverlayConfig
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SpeedCamUiState(
    val config: OverlayConfig = OverlayConfig(),
    val mapBitmap: Bitmap? = null,
    val isLoadingMap: Boolean = false,
    val flashOption: FlashOption = FlashOption.OFF,
    val zoomRatio: Float = 1f,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 8f,
    val availableLenses: List<OpticalLensOption> = emptyList(),
    val activeLens: OpticalLensOption? = null,
    val isCapturing: Boolean = false,
    val shutterFlashTick: Long = 0L,
    val isDragHudMode: Boolean = false,
    val isEditorSheetOpen: Boolean = false,
    val editorInitialTab: Int = 0,
    val isGalleryOpen: Boolean = false,
    val savedPhotos: List<CapturedPhoto> = emptyList(),
    val selectedPhoto: CapturedPhoto? = null,
    val statusMessage: String? = null
)

class SpeedCamViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepo = SettingsRepository(application)
    private val locationService = LocationService(application)
    private val mapTileLoader = MapTileLoader()
    private val photoRepo = PhotoStorageRepository(application)

    private val _uiState = MutableStateFlow(SpeedCamUiState())
    val uiState: StateFlow<SpeedCamUiState> = _uiState.asStateFlow()

    private var locationJob: Job? = null
    private var mapLoadJob: Job? = null
    private var saveConfigJob: Job? = null
    private var lastMapLat: Double? = null
    private var lastMapLon: Double? = null
    private var lastMapZoom: Int = -1
    private var lastMapStyle: MapStyle? = null
    private var lastGeocodeLat: Double? = null
    private var lastGeocodeLon: Double? = null

    init {
        viewModelScope.launch {
            val loaded = settingsRepo.savedConfig.first()
            _uiState.update { state ->
                state.copy(
                    config = loaded.copy(currentTimeText = OverlayConfig.formatCurrentTime())
                )
            }
            refreshMap(force = true)
            refreshGallery()
        }
        startClockTicker()
    }

    private fun startClockTicker() {
        viewModelScope.launch {
            while (isActive) {
                val now = OverlayConfig.formatCurrentTime()
                _uiState.update { state ->
                    if (state.config.currentTimeText != now) {
                        state.copy(config = state.config.copy(currentTimeText = now))
                    } else {
                        state
                    }
                }
                delay(1000L)
            }
        }
    }

    fun startLocationUpdates() {
        if (locationJob?.isActive == true) return
        locationJob = viewModelScope.launch {
            locationService.observeLocation().collect { reading ->
                _uiState.update { state ->
                    state.copy(
                        config = state.config.copy(
                            liveLatitude = reading.latitude,
                            liveLongitude = reading.longitude,
                            liveGpsSpeedKmh = reading.speedKmh,
                            gpsAccuracyMeters = reading.accuracyMeters,
                            hasGpsFix = true
                        )
                    )
                }

                val cfg = _uiState.value.config
                if (cfg.useAutoGps) {
                    val movedEnoughForMap = shouldRefreshForDistance(
                        lastMapLat, lastMapLon, reading.latitude, reading.longitude, 20f
                    )
                    if (movedEnoughForMap) {
                        refreshMap(force = false)
                    }
                }

                val movedEnoughForGeocode = shouldRefreshForDistance(
                    lastGeocodeLat, lastGeocodeLon, reading.latitude, reading.longitude, 60f
                )
                if (movedEnoughForGeocode) {
                    lastGeocodeLat = reading.latitude
                    lastGeocodeLon = reading.longitude
                    fetchAddressFromCoords(reading.latitude, reading.longitude, applyToLocationLine = false)
                }
            }
        }
    }

    fun stopLocationUpdates() {
        locationJob?.cancel()
        locationJob = null
    }

    private fun shouldRefreshForDistance(
        prevLat: Double?,
        prevLon: Double?,
        newLat: Double,
        newLon: Double,
        thresholdMeters: Float
    ): Boolean {
        if (prevLat == null || prevLon == null) return true
        val results = FloatArray(1)
        Location.distanceBetween(prevLat, prevLon, newLat, newLon, results)
        return results[0] >= thresholdMeters
    }

    fun refreshMap(force: Boolean = true) {
        val cfg = _uiState.value.config
        val lat = cfg.effectiveLatitude
        val lon = cfg.effectiveLongitude
        val zoom = cfg.mapZoom
        val style = cfg.mapStyle

        if (!force &&
            lastMapLat == lat && lastMapLon == lon &&
            lastMapZoom == zoom && lastMapStyle == style &&
            _uiState.value.mapBitmap != null
        ) {
            return
        }

        lastMapLat = lat
        lastMapLon = lon
        lastMapZoom = zoom
        lastMapStyle = style

        mapLoadJob?.cancel()
        mapLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMap = true) }
            val bmp = runCatching {
                mapTileLoader.loadMapSnapshot(
                    latitude = lat,
                    longitude = lon,
                    zoom = zoom,
                    style = style,
                    widthPx = 400,
                    heightPx = 300
                )
            }.getOrNull()
            _uiState.update { it.copy(mapBitmap = bmp ?: it.mapBitmap, isLoadingMap = false) }
        }
    }

    fun applyGpsAddressNow() {
        val cfg = _uiState.value.config
        fetchAddressFromCoords(cfg.effectiveLatitude, cfg.effectiveLongitude, applyToLocationLine = true)
    }

    private fun fetchAddressFromCoords(lat: Double, lon: Double, applyToLocationLine: Boolean) {
        viewModelScope.launch {
            val address = locationService.reverseGeocodeVietnamese(lat, lon)
            if (!address.isNullOrBlank()) {
                _uiState.update { state ->
                    val updatedCfg = state.config.copy(
                        autoAddressFromGps = address,
                        locationLine = if (applyToLocationLine) address else state.config.locationLine
                    )
                    state.copy(config = updatedCfg)
                }
                if (applyToLocationLine) {
                    schedulePersistConfig()
                    showStatus("Đã cập nhật địa chỉ từ GPS")
                }
            } else if (applyToLocationLine) {
                showStatus("Chưa lấy được địa chỉ (kiểm tra mạng)")
            }
        }
    }

    fun updateConfig(reloadMapIfNeeded: Boolean = false, transform: (OverlayConfig) -> OverlayConfig) {
        val before = _uiState.value.config
        val after = transform(before)
        _uiState.update { it.copy(config = after) }
        schedulePersistConfig()

        if (reloadMapIfNeeded ||
            before.effectiveLatitude != after.effectiveLatitude ||
            before.effectiveLongitude != after.effectiveLongitude ||
            before.mapZoom != after.mapZoom ||
            before.mapStyle != after.mapStyle
        ) {
            refreshMap(force = true)
        }
    }

    fun stepManualSpeed(delta: Int) {
        updateConfig { cfg ->
            val current = cfg.manualSpeed.toIntOrNull() ?: 60
            val next = (current + delta).coerceIn(0, 399)
            cfg.copy(useGpsSpeed = false, manualSpeed = next.toString())
        }
    }

    fun stepDistance(deltaMeters: Double) {
        updateConfig { cfg ->
            val useComma = cfg.distanceText.contains(',')
            val normalized = cfg.distanceText.replace(',', '.').toDoubleOrNull() ?: 10.0
            val next = (normalized + deltaMeters).coerceIn(0.0, 9999.9)
            val formatted = String.format(java.util.Locale.US, "%.1f", next).let {
                if (useComma) it.replace('.', ',') else it
            }
            cfg.copy(distanceText = formatted)
        }
    }

    fun resetHudLayout() {
        val defaults = OverlayConfig()
        updateConfig { cfg ->
            cfg.copy(
                reticleXFraction = defaults.reticleXFraction,
                reticleYFraction = defaults.reticleYFraction,
                hudXFraction = defaults.hudXFraction,
                hudYFraction = defaults.hudYFraction,
                hudScale = defaults.hudScale,
                hudGlowIntensity = defaults.hudGlowIntensity,
                textScale = defaults.textScale
            )
        }
        showStatus("Đã đặt lại vị trí & kích thước mặc định")
    }

    fun cycleFlashOption() {
        _uiState.update { state ->
            val next = when (state.flashOption) {
                FlashOption.OFF -> FlashOption.AUTO
                FlashOption.AUTO -> FlashOption.ON
                FlashOption.ON -> FlashOption.OFF
            }
            state.copy(flashOption = next)
        }
    }

    fun setAvailableLenses(lenses: List<OpticalLensOption>) {
        if (lenses.isEmpty()) return
        _uiState.update { state ->
            val currentActive = state.activeLens?.let { prev ->
                lenses.firstOrNull { it.id == prev.id }
            } ?: lenses.firstOrNull { kotlin.math.abs(it.opticalMultiplier - 1f) < 0.1f }
                ?: lenses.first()
            state.copy(
                availableLenses = lenses,
                activeLens = currentActive
            )
        }
    }

    fun selectOpticalLens(lens: OpticalLensOption) {
        _uiState.update { state ->
            val sameCamera = state.activeLens?.cameraId == lens.cameraId
            state.copy(
                activeLens = lens,
                zoomRatio = if (lens.isPhysicalSwitch) {
                    1f
                } else if (sameCamera) {
                    lens.targetZoomRatio.coerceIn(state.minZoomRatio, state.maxZoomRatio)
                } else {
                    lens.targetZoomRatio
                }
            )
        }
    }

    fun updateZoomBounds(minZoom: Float, maxZoom: Float) {
        _uiState.update { state ->
            state.copy(
                minZoomRatio = minZoom.coerceAtLeast(0.4f),
                maxZoomRatio = maxZoom.coerceAtLeast(1f),
                zoomRatio = state.zoomRatio.coerceIn(minZoom, maxZoom)
            )
        }
    }

    fun setZoomRatio(ratio: Float) {
        _uiState.update { state ->
            state.copy(zoomRatio = ratio.coerceIn(state.minZoomRatio, state.maxZoomRatio))
        }
    }

    fun toggleDragHudMode() {
        _uiState.update { it.copy(isDragHudMode = !it.isDragHudMode) }
    }

    fun openEditor(tabIndex: Int = 0) {
        _uiState.update {
            it.copy(
                isEditorSheetOpen = true,
                editorInitialTab = tabIndex.coerceIn(0, 2),
                isDragHudMode = false
            )
        }
    }

    fun closeEditor() {
        _uiState.update { it.copy(isEditorSheetOpen = false) }
    }

    fun openGallery(initialPhoto: CapturedPhoto? = null) {
        refreshGallery()
        _uiState.update {
            it.copy(
                isGalleryOpen = true,
                selectedPhoto = initialPhoto ?: it.savedPhotos.firstOrNull()
            )
        }
    }

    fun closeGallery() {
        _uiState.update { it.copy(isGalleryOpen = false, selectedPhoto = null) }
    }

    fun selectPhoto(photo: CapturedPhoto?) {
        _uiState.update { it.copy(selectedPhoto = photo) }
    }

    fun refreshGallery() {
        viewModelScope.launch {
            val photos = photoRepo.loadSavedPhotos()
            _uiState.update { state ->
                state.copy(savedPhotos = photos)
            }
        }
    }

    fun deletePhoto(photo: CapturedPhoto) {
        viewModelScope.launch {
            val deleted = photoRepo.deletePhoto(photo)
            if (deleted) {
                _uiState.update { state ->
                    val remaining = state.savedPhotos.filterNot { it.id == photo.id }
                    val nextSelected = if (state.selectedPhoto?.id == photo.id) {
                        remaining.firstOrNull()
                    } else {
                        state.selectedPhoto
                    }
                    state.copy(savedPhotos = remaining, selectedPhoto = nextSelected)
                }
                showStatus("Đã xóa ảnh")
            }
        }
    }

    fun beginCapture() {
        _uiState.update {
            it.copy(
                isCapturing = true,
                shutterFlashTick = System.currentTimeMillis()
            )
        }
    }

    fun finishCaptureWithBitmap(
        sourceBitmap: Bitmap,
        rotationDegrees: Int,
        cropRect: Rect?
    ) {
        val currentState = _uiState.value
        val snapshotConfig = currentState.config.copy(
            currentTimeText = OverlayConfig.formatCurrentTime()
        )
        val snapshotMap = currentState.mapBitmap

        // Release shutter immediately so rapid consecutive captures feel instant
        _uiState.update { it.copy(isCapturing = false) }

        viewModelScope.launch {
            val result = photoRepo.stampAndSavePhoto(
                sourceBitmap = sourceBitmap,
                rotationDegrees = rotationDegrees,
                cropRect = cropRect,
                config = snapshotConfig,
                mapBitmap = snapshotMap
            )
            result.onSuccess { savedPhoto ->
                _uiState.update { state ->
                    state.copy(
                        savedPhotos = listOf(savedPhoto) + state.savedPhotos.filterNot { it.id == savedPhoto.id }
                    )
                }
                showStatus("Đã lưu ảnh: ${savedPhoto.displayName}")
            }.onFailure { err ->
                showStatus("Lỗi lưu ảnh: ${err.localizedMessage ?: "Không xác định"}")
            }
        }
    }

    fun onCaptureFailed(message: String) {
        _uiState.update { it.copy(isCapturing = false) }
        showStatus("Không thể chụp ảnh: $message")
    }

    fun showStatus(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
        viewModelScope.launch {
            delay(2600L)
            _uiState.update { state ->
                if (state.statusMessage == message) state.copy(statusMessage = null) else state
            }
        }
    }

    private fun schedulePersistConfig() {
        saveConfigJob?.cancel()
        saveConfigJob = viewModelScope.launch {
            delay(350L)
            settingsRepo.saveConfig(_uiState.value.config)
        }
    }
}
