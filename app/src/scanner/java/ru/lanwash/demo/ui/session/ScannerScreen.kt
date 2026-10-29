package ru.lanwash.demo.ui.session

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun ScannerScreen(snapshot: AppSnapshot, onBack: () -> Unit, onCode: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var permitted by remember { mutableStateOf(granted()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = it }
    // Разрешение могли выдать в системных настройках — перепроверяем при возврате на экран.
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) permitted = granted() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) { if (!permitted) permission.launch(Manifest.permission.CAMERA) }
    var code by remember { mutableStateOf("") }
    val user = snapshot.currentUser
    // Подставить QR ближайшей записи можно только в LanWash Demo — в рабочих приложениях клиента сканируют по-настоящему.
    val demo = if (ru.lanwash.demo.BuildConfig.DEMO) AppointmentSelection.nearestToday(snapshot.appointments, user?.washId.orEmpty()) else null
    Box(Modifier.fillMaxSize().background(Color(0xFF0B1220))) {
        if (permitted) CameraScanner(Modifier.fillMaxSize(), onCode)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LwIconButton(Icons.Rounded.Close, stringResource(R.string.close), onBack, container = Color.White.copy(alpha = .16f), tint = Color.White)
                Text(stringResource(R.string.ui_scanner_title), style = MaterialTheme.typography.titleLarge, color = Color.White)
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Box(Modifier.size(250.dp).border(4.dp, Color.White.copy(alpha = .92f), RoundedCornerShape(36.dp)), contentAlignment = Alignment.Center) {
                        if (!permitted) Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(72.dp), tint = Color.White.copy(alpha = .7f))
                    }
                    Text(stringResource(R.string.ui_scanner_hint), Modifier.padding(horizontal = 32.dp), style = MaterialTheme.typography.titleMedium,
                        color = Color.White, textAlign = TextAlign.Center)
                    if (!permitted) LwButton(stringResource(R.string.scanner_camera), { permission.launch(Manifest.permission.CAMERA) }, style = LwButtonStyle.ON_HERO,
                        icon = Icons.Rounded.PhotoCamera)
                }
            }
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.ui_scanner_manual), style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LwTextField(code, { code = it }, stringResource(R.string.scanner_enter_code), Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
                        LwButton(stringResource(R.string.ui_find), { onCode(code.trim()) }, enabled = code.isNotBlank(), height = 56.dp)
                    }
                    if (demo != null) LwButton(stringResource(R.string.scanner_demo_client), { onCode("lanwash:booking:${demo.id}") }, Modifier.fillMaxWidth(),
                        LwButtonStyle.SECONDARY, icon = Icons.Rounded.QrCode2, height = 48.dp)
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
private fun CameraScanner(modifier: Modifier, onCode: (String) -> Unit) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val currentCallback by rememberUpdatedState(onCode)
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    DisposableEffect(owner) {
        val executor = Executors.newSingleThreadExecutor()
        val scanner = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        val preview = Preview.Builder().build().apply { surfaceProvider = previewView.surfaceProvider }
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        var lastCode: String? = null
        val active = AtomicBoolean(true)
        analysis.setAnalyzer(executor) { proxy ->
            if (!active.get()) {
                proxy.close()
                return@setAnalyzer
            }
            val frame = proxy.image
            if (frame == null) proxy.close() else {
                try {
                    scanner.process(InputImage.fromMediaImage(frame, proxy.imageInfo.rotationDegrees))
                        .addOnSuccessListener(mainExecutor) { values ->
                            val value = values.firstOrNull()?.rawValue
                            if (active.get() && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                                if (value == null) lastCode = null
                                else if (value != lastCode) {
                                    lastCode = value
                                    currentCallback(value)
                                }
                            }
                        }.addOnCompleteListener { proxy.close() }
                } catch (_: Exception) {
                    proxy.close()
                }
            }
        }
        val listener = Runnable {
            if (active.get()) runCatching { future.get().bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) }
        }
        future.addListener(listener, mainExecutor)
        onDispose {
            active.set(false)
            if (future.isDone) runCatching { future.get().unbind(preview, analysis) }
            analysis.clearAnalyzer(); scanner.close(); executor.shutdown()
        }
    }
    AndroidView(factory = { previewView }, modifier = modifier.background(Color.Black))
}
