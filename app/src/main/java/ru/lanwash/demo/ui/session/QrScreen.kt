package ru.lanwash.demo.ui.session

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*

@Composable
fun QrScreen(snapshot: AppSnapshot, appointmentId: String?, onBack: () -> Unit) {
    val user = snapshot.currentUser ?: return
    val payload = if (appointmentId != null) "lanwash:booking:$appointmentId" else "lanwash:client:${user.id}"
    val bitmap by key(payload) {
        produceState<ImageBitmap?>(initialValue = null, key1 = payload) {
            value = withContext(Dispatchers.Default) {
                val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 640, 640)
                Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply {
                    val pixels = IntArray(640 * 640) { i -> if (matrix[i % 640, i / 640]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
                    setPixels(pixels, 0, 640, 0, 0, 640, 640)
                }.asImageBitmap()
            }
        }
    }
    Scaffold(topBar = { LwTopBar(stringResource(R.string.qr_title), onBack) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Spacer(Modifier.height(12.dp))
            Text(user.name, style = MaterialTheme.typography.headlineSmall)
            Surface(color = Color.White, shape = RoundedCornerShape(18.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(16.dp), contentAlignment = Alignment.Center) {
                    bitmap?.let { Image(it, stringResource(R.string.qr_title), Modifier.fillMaxSize()) }
                        ?: CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            Text(stringResource(R.string.qr_subtitle), style = MaterialTheme.typography.bodyMedium)
            Text(if (appointmentId != null) stringResource(R.string.qr_booking, appointmentId.takeLast(8)) else stringResource(R.string.qr_personal),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
