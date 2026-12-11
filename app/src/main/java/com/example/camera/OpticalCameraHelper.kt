package com.example.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Represents an optical zoom stop on the device's rear camera system.
 *
 * - When [isPhysicalSwitch] is true, selecting this stop binds CameraX directly to that
 *   physical rear cameraId (e.g., dedicated 0.6x ultrawide, 3x telephoto, 5x/10x periscope)
 *   at native 1.0x sensor readout — guaranteeing true optical zoom with zero digital crop.
 * - When [isPhysicalSwitch] is false, this stop uses the logical multi-camera's exact optical
 *   zoom ratio (e.g., Pixel / Samsung logical camera internal optical switch points).
 */
data class OpticalLensOption(
    val id: String,
    val cameraId: String,
    val label: String,
    val opticalMultiplier: Float,
    val targetZoomRatio: Float,
    val isPhysicalSwitch: Boolean,
    val isOptical: Boolean
)

object OpticalCameraHelper {

    @OptIn(ExperimentalCamera2Interop::class)
    fun discoverBackLenses(
        context: Context,
        cameraProvider: ProcessCameraProvider
    ): List<OpticalLensOption> {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

        data class RawBackCamera(
            val cameraInfo: CameraInfo,
            val cameraId: String,
            val eqFocal35mm: Float,
            val isLogicalMulti: Boolean,
            val physicalSubIds: Set<String>,
            val minZoom: Float,
            val maxZoom: Float
        )

        val backCameras = cameraProvider.availableCameraInfos.mapNotNull { info ->
            runCatching {
                val c2 = Camera2CameraInfo.from(info)
                val facing = c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
                if (facing != CameraCharacteristics.LENS_FACING_BACK) return@runCatching null

                val camId = c2.cameraId
                val focals = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val sensorSize = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val focal = focals?.firstOrNull() ?: 4.5f
                val sensorW = sensorSize?.width?.takeIf { it > 0.5f } ?: 6.0f
                // 35mm full-frame equivalent focal length accounts for different sensor sizes across lenses
                val eq35 = 36f * focal / sensorW

                val caps = c2.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    ?: IntArray(0)
                val isLogical = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)
                } else {
                    false
                }

                val subIds: Set<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && cameraManager != null) {
                    runCatching { cameraManager.getCameraCharacteristics(camId).physicalCameraIds }
                        .getOrDefault(emptySet())
                } else {
                    emptySet()
                }

                val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                } else {
                    null
                }
                val minZ = zoomRange?.lower ?: info.zoomState.value?.minZoomRatio ?: 1f
                val maxZ = zoomRange?.upper ?: info.zoomState.value?.maxZoomRatio ?: 8f

                RawBackCamera(
                    cameraInfo = info,
                    cameraId = camId,
                    eqFocal35mm = eq35,
                    isLogicalMulti = isLogical,
                    physicalSubIds = subIds,
                    minZoom = minZ,
                    maxZoom = maxZ
                )
            }.getOrNull()
        }

        if (backCameras.isEmpty()) {
            return listOf(
                OpticalLensOption(
                    id = "default_1x",
                    cameraId = "",
                    label = "1x",
                    opticalMultiplier = 1f,
                    targetZoomRatio = 1f,
                    isPhysicalSwitch = false,
                    isOptical = true
                )
            )
        }

        // Identify the primary 1x wide camera (cameraId "0", or logical multi-cam, or closest to 24-26mm eq)
        val mainCam = backCameras.firstOrNull { it.cameraId == "0" }
            ?: backCameras.firstOrNull { it.isLogicalMulti }
            ?: backCameras.minBy { abs(it.eqFocal35mm - 25f) }

        val mainEqFocal = mainCam.eqFocal35mm.coerceAtLeast(12f)
        val options = mutableListOf<OpticalLensOption>()

        // 1. Add the main 1x camera
        options.add(
            OpticalLensOption(
                id = "phys_${mainCam.cameraId}_1x",
                cameraId = mainCam.cameraId,
                label = "1x",
                opticalMultiplier = 1f,
                targetZoomRatio = 1f,
                isPhysicalSwitch = true,
                isOptical = true
            )
        )

        // 2. Add any OTHER physical back cameras exposed directly by CameraProvider (e.g. Samsung/Xiaomi/Oppo/Vivo tele/UW)
        for (cam in backCameras) {
            if (cam.cameraId == mainCam.cameraId) continue
            val ratio = (cam.eqFocal35mm / mainEqFocal).coerceIn(0.4f, 15f)
            // Skip macro/depth cameras with nearly identical focal length to an existing lens
            val alreadyNear = options.any { abs(it.opticalMultiplier - ratio) / ratio < 0.18f }
            if (alreadyNear) continue

            // Ignore ultra-close macro sensors that have weirdly short or duplicate effective zoom
            val snapped = snapOpticalLabelValue(ratio)
            if (snapped < 0.45f) continue

            options.add(
                OpticalLensOption(
                    id = "phys_${cam.cameraId}_${formatZoomLabel(snapped)}",
                    cameraId = cam.cameraId,
                    label = formatZoomLabel(snapped),
                    opticalMultiplier = snapped,
                    targetZoomRatio = 1f, // Native 1.0x on the physical optical lens = 100% optical!
                    isPhysicalSwitch = true,
                    isOptical = true
                )
            )
        }

        // 3. Also inspect physical sub-cameras INSIDE the logical multi-camera (e.g. Pixel Pro / Samsung Logical Multi-Cam)
        if (mainCam.isLogicalMulti && mainCam.physicalSubIds.isNotEmpty() && cameraManager != null) {
            val subEqFocals = mainCam.physicalSubIds.mapNotNull { subId ->
                runCatching {
                    val chars = cameraManager.getCameraCharacteristics(subId)
                    val f = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                        ?: return@runCatching null
                    val sw = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.width
                        ?.takeIf { it > 0.5f } ?: return@runCatching null
                    36f * f / sw
                }.getOrNull()
            }
            // Reference 1x inside logical sub-cameras is the one closest to 24-27mm
            val logicalMainEq = subEqFocals.minByOrNull { abs(it - 25f) } ?: mainEqFocal

            for (subEq in subEqFocals) {
                val ratio = (subEq / logicalMainEq).coerceIn(mainCam.minZoom, mainCam.maxZoom)
                val snapped = snapOpticalLabelValue(ratio)
                val alreadyNear = options.any { abs(it.opticalMultiplier - snapped) / snapped.coerceAtLeast(0.5f) < 0.18f }
                if (!alreadyNear && snapped >= mainCam.minZoom - 0.05f && snapped <= mainCam.maxZoom + 0.05f) {
                    options.add(
                        OpticalLensOption(
                            id = "logical_${mainCam.cameraId}_${formatZoomLabel(snapped)}",
                            cameraId = mainCam.cameraId,
                            label = formatZoomLabel(snapped),
                            opticalMultiplier = snapped,
                            targetZoomRatio = ratio.coerceIn(mainCam.minZoom, mainCam.maxZoom),
                            isPhysicalSwitch = false,
                            isOptical = true
                        )
                    )
                }
            }
        }

        // 4. If logical camera supports ultrawide (minZoom < 0.85) and we don't have one yet, add it
        if (mainCam.minZoom < 0.85f && options.none { it.opticalMultiplier < 0.85f }) {
            val uw = snapOpticalLabelValue(mainCam.minZoom)
            options.add(
                OpticalLensOption(
                    id = "logical_uw_${mainCam.cameraId}",
                    cameraId = mainCam.cameraId,
                    label = formatZoomLabel(uw),
                    opticalMultiplier = uw,
                    targetZoomRatio = mainCam.minZoom,
                    isPhysicalSwitch = false,
                    isOptical = true
                )
            )
        }

        // 5. If device only had 1x optical (or add helpful 2x/5x quick stops only if none close)
        if (options.size == 1) {
            listOf(2f, 3f, 5f).filter { it <= mainCam.maxZoom + 0.1f }.forEach { z ->
                options.add(
                    OpticalLensOption(
                        id = "zoom_${z.toInt()}x",
                        cameraId = mainCam.cameraId,
                        label = "${z.toInt()}x",
                        opticalMultiplier = z,
                        targetZoomRatio = z,
                        isPhysicalSwitch = false,
                        isOptical = false
                    )
                )
            }
        }

        return options.sortedBy { it.opticalMultiplier }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun buildSelectorForCameraId(
        cameraProvider: ProcessCameraProvider,
        cameraId: String
    ): CameraSelector {
        if (cameraId.isNotBlank()) {
            val hasExact = cameraProvider.availableCameraInfos.any { info ->
                runCatching { Camera2CameraInfo.from(info).cameraId == cameraId }.getOrDefault(false)
            }
            if (hasExact) {
                return CameraSelector.Builder()
                    .addCameraFilter { infos ->
                        val matched = infos.filter { info ->
                            runCatching { Camera2CameraInfo.from(info).cameraId == cameraId }
                                .getOrDefault(false)
                        }
                        matched.ifEmpty { infos }
                    }
                    .build()
            }
        }
        return if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
            CameraSelector.DEFAULT_BACK_CAMERA
        } else {
            CameraSelector.DEFAULT_FRONT_CAMERA
        }
    }

    private fun snapOpticalLabelValue(raw: Float): Float {
        return when {
            raw < 0.55f -> 0.5f
            raw < 0.72f -> 0.6f
            raw < 0.88f -> 0.8f
            raw < 1.25f -> 1f
            raw < 1.75f -> 1.5f
            raw < 2.35f -> 2f
            raw < 2.75f -> 2.5f
            raw < 3.45f -> 3f
            raw < 4.45f -> 4f
            raw < 5.8f -> 5f
            raw < 8.0f -> (raw * 2f).roundToInt() / 2f
            else -> raw.roundToInt().toFloat()
        }
    }

    fun formatZoomLabel(multiplier: Float): String {
        val rounded = (multiplier * 10f).roundToInt() / 10f
        return if (abs(rounded - rounded.roundToInt()) < 0.05f) {
            "${rounded.roundToInt()}x"
        } else {
            String.format(java.util.Locale.US, "%.1fx", rounded)
        }
    }
}
