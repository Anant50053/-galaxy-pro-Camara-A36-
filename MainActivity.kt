package com.anant.a36procamera

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CameraAppRoot()
            }
        }
    }
}

@Composable
fun CameraAppRoot() {
    val context = LocalContext.current
    var hasPermissions by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasPermissions = perms[Manifest.permission.CAMERA] == true
    }

    LaunchedEffect(Unit) {
        if (!hasPermissions) {
            launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    if (hasPermissions) {
        CameraScreen()
    } else {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Button(onClick = { launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }) {
                Text("Grant Camera & Mic Permission")
            }
        }
    }
}

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }

    var statusText by remember { mutableStateOf("Initializing Galaxy A36...") }
    var selectedMode by remember { mutableStateOf(ProCameraMode.AUTO) }
    var useFront by remember { mutableStateOf(false) }
    var autoLighting by remember { mutableStateOf(true) }
    var useCloudAi by remember { mutableStateOf(true) }
    var zoomRatio by remember { mutableFloatStateOf(1.0f) }
    var isoValue by remember { mutableFloatStateOf(200f) }
    var capabilities by remember { mutableStateOf<A36DeviceCapabilities?>(null) }
    var showCapsDialog by remember { mutableStateOf(false) }

    val controller = remember {
        CameraController(context, lifecycleOwner, previewView) { msg ->
            statusText = msg
        }
    }

    LaunchedEffect(Unit) {
        controller.initialize { caps ->
            capabilities = caps
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp).align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = autoLighting,
                onClick = { autoLighting = !autoLighting },
                label = { Text("Auto-Light", fontSize = 11.sp) }
            )
            FilterChip(
                selected = useCloudAi,
                onClick = { useCloudAi = !useCloudAi },
                label = { Text("Cloud AI", fontSize = 11.sp) }
            )
            TextButton(onClick = { showCapsDialog = true }) {
                Text("A36 Specs", color = Color.Yellow, fontSize = 12.sp)
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Color.Black.copy(alpha = 0.6f)).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(statusText, color = Color.White, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(6.dp))

            if (selectedMode == ProCameraMode.PRO) {
                Text("ISO: ${isoValue.toInt()}", color = Color.Cyan, fontSize = 11.sp)
                Slider(
                    value = isoValue,
                    onValueChange = {
                        isoValue = it
                        controller.applyProSettings(it.toInt(), 16_000_000L, null)
                    },
                    valueRange = 50f..3200f
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.6f, 1.0f, 2.0f, 5.0f, 10.0f).forEach { z ->
                    AssistChip(
                        onClick = {
                            zoomRatio = z
                            controller.setZoomRatio(z)
                        },
                        label = { Text("${z}x", color = if (zoomRatio == z) Color.Yellow else Color.White) }
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                items(ProCameraMode.entries) { mode ->
                    Text(
                        text = mode.name,
                        color = if (selectedMode == mode) Color.Yellow else Color.LightGray,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            selectedMode = mode
                            controller.bindMode(mode, useFront, enable4kVideo = true)
                        }.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    useFront = !useFront
                    controller.bindMode(selectedMode, useFront)
                }) {
                    Text("Flip", color = Color.White)
                }

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(if (selectedMode == ProCameraMode.VIDEO) Color.Red else Color.White)
                        .clickable {
                            if (selectedMode == ProCameraMode.VIDEO) {
                                controller.toggleVideoRecording()
                            } else {
                                controller.captureAndEnhance(useCloudAi, autoLighting)
                            }
                        }
                )

                TextButton(onClick = { controller.toggleTorch(true) }) {
                    Text("Flash", color = Color.White)
                }
            }
        }

        if (showCapsDialog && capabilities != null) {
            AlertDialog(
                onDismissRequest = { showCapsDialog = false },
                confirmButton = { TextButton(onClick = { showCapsDialog = false }) { Text("Close") } },
                title = { Text("A36 Hardware Capabilities") },
                text = {
                    val info = capabilities!!
                    val summary = buildString {
                        appendLine(info.deviceModel)
                        appendLine("Extensions: ${info.supportedExtensions.joinToString()}")
                        info.lenses.forEach { l ->
                            appendLine("Cam ${l.cameraId} (${l.facing}): ${l.hardwareLevel}, RAW=${l.supportsRaw}, OIS=${l.supportsOis}, MaxZoom=${l.maxDigitalZoom}x")
                        }
                    }
                    Text(summary, fontSize = 12.sp)
                }
            )
        }
    }
}
