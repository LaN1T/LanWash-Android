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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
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
fun ScannerScreen(snapshot: AppSnapshot, washId: String?, onBack: () -> Unit, onCode: (String) -> Unit) {
    val context = LocalContext.current
    val now = rememberAppNow()
    var permitted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = it }
    var code by remember { mutableStateOf("") }
    Scaffold(topBar = { LwTopBar(stringResource(R.string.scanner_title), onBack) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(stringResource(R.string.scanner_instruction), style = MaterialTheme.typography.bodyMedium)
            if (permitted) CameraScanner(Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(18.dp)), onCode)
            else Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().height(230.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Outlined.QrCodeScanner, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(18.dp)); LwPrimaryButton(stringResource(R.string.scanner_camera), { permission.launch(Manifest.permission.CAMERA) })
                }
            }
            OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.scanner_enter_code)) }, singleLine = true, shape = RoundedCornerShape(12.dp))
            LwPrimaryButton(stringResource(R.string.scanner_scan), { onCode(code.trim()) }, Modifier.fillMaxWidth(), enabled = code.isNotBlank())
            HorizontalDivider()
            Text(stringResource(R.string.session_demo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (washId != null) {
                val wash = snapshot.washes.find { it.id == washId }
                val availablePosts = if (wash == null) emptyList() else (1..wash.posts).filter { snapshot.selfServicePostAvailable(wash, it, now) }
                availablePosts.take(4).forEach { post ->
                    OutlinedButton({ onCode("lanwash:post:$washId:$post") }, Modifier.fillMaxWidth().height(48.dp)) { Text(stringResource(R.string.scanner_demo_post, post)) }
                }
                if (availablePosts.isEmpty()) Text(stringResource(R.string.scanner_no_post))
            } else {
                val user = snapshot.currentUser
                val appointment = AppointmentSelection.nearestToday(snapshot.appointments, user?.washId.orEmpty())
                if (appointment != null) OutlinedButton({ onCode("lanwash:booking:${appointment.id}") }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.scanner_demo_client)) }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
private fun CameraScanner(modifier: Modifier, onCode: (String) -> Unit) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val currentCallback by rememberUpdatedState(onCode)
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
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
