package com.anant.a36procamera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import androidx.camera.core.CameraSelector
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager

data class LensReport(
    val cameraId: String,
    val facing: String,
    val hardwareLevel: String,
    val focalLengthsMm: List<Float>,
    val supportsRaw: Boolean,
    val supportsOis: Boolean,
    val isoRange: String,
    val maxDigitalZoom: Float
)

data class A36DeviceCapabilities(
    val deviceModel: String,
    val lenses: List<LensReport>,
    val supportedExtensions: List<String>
)

object A36CapabilityInspector {

    fun inspect(
        context: Context,
        extensionsManager: ExtensionsManager?,
        cameraSelector: CameraSelector
    ): A36DeviceCapabilities {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val lenses = mutableListOf<LensReport>()

        for (id in manager.cameraIdList) {
            val chars = manager.getCameraCharacteristics(id)
            val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_BACK -> "Back"
                CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                else -> "External"
            }

            val hwLevel = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                else -> "LEGACY"
            }

            val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
            val supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)

            val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: intArrayOf()
            val supportsOis = oisModes.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON)

            val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList() ?: emptyList()
            val isoRangeObj = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            val isoRange = if (isoRangeObj != null) "${isoRangeObj.lower}-${isoRangeObj.upper}" else "Auto"
            val maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f

            lenses.add(
                LensReport(
                    cameraId = id,
                    facing = facing,
                    hardwareLevel = hwLevel,
                    focalLengthsMm = focalLengths,
                    supportsRaw = supportsRaw,
                    supportsOis = supportsOis,
                    isoRange = isoRange,
                    maxDigitalZoom = maxZoom
                )
            )
        }

        val extNames = mutableListOf<String>()
        if (extensionsManager != null) {
            val modes = listOf(
                ExtensionMode.AUTO to "AUTO",
                ExtensionMode.NIGHT to "NIGHT",
                ExtensionMode.HDR to "HDR",
                ExtensionMode.BOKEH to "BOKEH",
                ExtensionMode.FACE_RETOUCH to "FACE_RETOUCH"
            )
            for ((mode, label) in modes) {
                if (extensionsManager.isExtensionAvailable(cameraSelector, mode)) {
                    extNames.add(label)
                }
            }
        }

        return A36DeviceCapabilities(
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})",
            lenses = lenses,
            supportedExtensions = extNames
        )
    }
}
