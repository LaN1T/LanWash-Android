package ru.lanwash.demo.ui.session

import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.client.RegistrationPlate
import ru.lanwash.demo.ui.components.*

@Composable
fun QrScreen(snapshot: AppSnapshot, appointmentId: String?, onBack: () -> Unit) {
    val user = snapshot.currentUser ?: return
    val payload = if (appointmentId != null) "lanwash:booking:$appointmentId" else "lanwash:client:${user.id}"
    val appointment = snapshot.appointments.find { it.id == appointmentId }
    val wash = snapshot.washes.find { it.id == appointment?.washId }
    val now = rememberAppNow()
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
    // Кассиру проще считать код с яркого экрана: поднимаем яркость, пока QR открыт.
    val activity = LocalActivity.current
    DisposableEffect(activity) {
        val window = activity?.window
        val previous = window?.attributes?.screenBrightness
        window?.let { it.attributes = it.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL } }
        onDispose {
            window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = previous ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
        }
    }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.qr_title), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(color = Color.White, shape = RoundedCornerShape(32.dp), shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                        bitmap?.let { Image(it, stringResource(R.string.qr_title), Modifier.fillMaxSize()) }
                            ?: CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                    Text(if (appointment != null) relativeDayTime(appointment.startAt) else user.name,
                        style = MaterialTheme.typography.headlineSmall, color = Color(0xFF172033), textAlign = TextAlign.Center)
                    Text(if (appointment != null) wash?.name.orEmpty() else stringResource(R.string.qr_personal),
                        style = MaterialTheme.typography.bodyMedium, color = Color(0xFF5B6678), textAlign = TextAlign.Center)
                }
            }
            if (appointment != null) {
                val quote = if (appointment.status == AppointmentStatus.EXPECTED) snapshot.paymentQuote(appointment, now) else null
                LwCard(Modifier.fillMaxWidth(), spacing = 10.dp) {
                    if (appointment.carPlate.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(appointment.carTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                        RegistrationPlate(appointment.carPlate, appointment.carRegion, compact = true)
                    }
                    LwKeyValue(stringResource(R.string.client_pay_at_wash),
                        if (appointment.subscriptionId != null) stringResource(R.string.client_subscription_paid) else money(quote?.moneyPaid ?: appointment.moneyPaid), emphasized = true)
                }
            }
            LwNote(stringResource(R.string.qr_subtitle), tone = Tone.BRAND, icon = Icons.Rounded.Info)
            LwNote(stringResource(R.string.ui_brightness_note), tone = Tone.NEUTRAL, icon = Icons.Rounded.LightMode)
        }
    }
}
