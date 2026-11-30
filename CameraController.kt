package com.anant.a36procamera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.*
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

enum class ProCameraMode {
    AUTO, NIGHT, HDR, BOKEH, PRO, VIDEO
}

class CameraController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val previewView: PreviewView,
    private val onStatusUpdate: (String) -> Unit
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null

    var currentZoom: Float = 1.0f
        private set

    fun initialize(onReady: (A36DeviceCapabilities) -> Unit) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            cameraProvider = providerFuture.get()
            val extFuture = ExtensionsManager.getInstanceAsync(context, cameraProvider!!)
            extFuture.addListener({
                extensionsManager = extFuture.get()
                val caps = A36CapabilityInspector.inspect(
                    context,
                    extensionsManager,
                    CameraSelector.DEFAULT_BACK_CAMERA
                )
                bindMode(ProCameraMode.AUTO, useFrontCamera = false)
                onReady(caps)
            }, ContextCompat.getMainExecutor(context))
        }, ContextCompat.getMainExecutor(context))
    }

    fun bindMode(mode: ProCameraMode, useFrontCamera: Boolean, enable4kVideo: Boolean = false) {
        val provider = cameraProvider ?: return
        provider.unbindAll()

        val baseSelector = if (useFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        val extensionMode = when (mode) {
            ProCameraMode.AUTO -> ExtensionMode.AUTO
            ProCameraMode.NIGHT -> ExtensionMode.NIGHT
            ProCameraMode.HDR -> ExtensionMode.HDR
            ProCameraMode.BOKEH -> ExtensionMode.BOKEH
            ProCameraMode.PRO, ProCameraMode.VIDEO -> ExtensionMode.NONE
        }

        val finalSelector = if (
            extensionMode != ExtensionMode.NONE &&
            extensionsManager?.isExtensionAvailable(baseSelector, extensionMode) == true
        ) {
            extensionsManager!!.getExtensionEnabledCameraSelector(baseSelector, extensionMode)
        } else {
            baseSelector
        }

        val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
        }

        if (mode == ProCameraMode.VIDEO) {
            val quality = if (enable4kVideo) Quality.UHD else Quality.FHD
            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(quality))
                .build()
            videoCapture = VideoCapture.withOutput(recorder)
            camera = provider.bindToLifecycle(lifecycleOwner, finalSelector, preview, videoCapture)
        } else {
            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()
            camera = provider.bindToLifecycle(lifecycleOwner, finalSelector, preview, imageCapture)
        }
        onStatusUpdate("Mode: ${mode.name} ready")
    }

    fun setZoomRatio(ratio: Float) {
        currentZoom = ratio
        camera?.cameraControl?.setZoomRatio(ratio)
    }

    fun setExposureCompensation(evIndex: Int) {
        camera?.cameraControl?.setExposureCompensationIndex(evIndex)
    }

    fun toggleTorch(enabled: Boolean) {
        camera?.cameraControl?.enableTorch(enabled)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyProSettings(iso: Int?, shutterNs: Long?, focusDistance: Float?) {
        val camControl = camera?.cameraControl ?: return
        val c2Control = Camera2CameraControl.from(camControl)
        val builder = CaptureRequestOptions.Builder()

        if (iso != null && shutterNs != null) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterNs)
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        }

        if (focusDistance != null) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            builder.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistance)
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        }

        c2Control.setCaptureRequestOptions(builder.build())
    }

    fun captureAndEnhance(useCloudAi: Boolean, autoLighting: Boolean) {
        val capture = imageCapture ?: return
        val tempFile = File.createTempFile("a36_raw_", ".jpg", context.cacheDir)
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()

        onStatusUpdate("Capturing...")
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    CoroutineScope(Dispatchers.Default).launch {
                        var bitmap = BitmapFactory.decodeFile(tempFile.absolutePath)
                        if (autoLighting) {
                            bitmap = AutoLightingProcessor.enhanceLighting(bitmap)
                        }
                        if (useCloudAi) {
                            onStatusUpdate("Enhancing via Cloud AI...")
                            val cloudRes = CloudEnhanceClient.enhanceOverInternet(
                                bitmap = bitmap,
                                zoomRatio = currentZoom,
                                autoLighting = autoLighting
                            )
                            cloudRes.onSuccess { enhanced ->
                                bitmap = enhanced
                                onStatusUpdate("Cloud AI Enhance Complete!")
                            }.onFailure {
                                onStatusUpdate("Saved local enhance (Cloud offline)")
                            }
                        }
                        saveBitmapToGallery(bitmap)
                        tempFile.delete()
                        if (!useCloudAi) onStatusUpdate("Saved with Auto-Lighting!")
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onStatusUpdate("Capture error: ${exception.message}")
                }
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun toggleVideoRecording() {
        val vc = videoCapture ?: return
        if (activeRecording != null) {
            activeRecording?.stop()
            activeRecording = null
            onStatusUpdate("Video saved!")
            return
        }
        val name = "A36_VID_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        }
        val mediaStoreOutput = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()

        activeRecording = vc.output
            .prepareRecording(context, mediaStoreOutput)
            .withAudioEnabled()
            .start(ContextCompat.getMainExecutor(context)) { event ->
                if (event is VideoRecordEvent.Start) {
                    onStatusUpdate("Recording...")
                }
            }
    }

    private fun saveBitmapToGallery(bitmap: Bitmap) {
        val name = "A36_PRO_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/A36ProCamera")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 96, out)
        }
    }
}
