package ru.lanwash.ui.session

import android.graphics.Bitmap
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ru.lanwash.R
import ru.lanwash.domain.*
import ru.lanwash.ui.client.RegistrationPlate
import ru.lanwash.ui.components.*

/**
 * QR записи (`lanwash:booking:<id>`) или личный QR для кассы. Личный — суточный код с сервера [pass]:
 * загружается при открытии экрана и при возврате в приложение, обновляется к началу новых суток.
 * Пока прежний код ещё действует, сбой сети его не прячет.
 */
@Composable
fun QrScreen(snapshot: AppSnapshot, appointmentId: String?, onBack: () -> Unit, pass: ClientPass? = null,
    loadPass: suspend () -> ClientPass? = { null }) {
    val user = snapshot.currentUser ?: return
    val personal = appointmentId == null
    var passError by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    val shownPass by rememberUpdatedState(pass)
    if (personal) LaunchedEffect(owner, attempt) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                var fresh: ClientPass? = null
                passError = try {
                    fresh = loadPass()
                    null
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { failure.message.orEmpty() } // заголовок ошибки — в разметке, здесь только подробности
                val validUntil = (fresh ?: shownPass)?.validUntil ?: 0L
                // Без действующего кода ждём «Повторить»; с кодом — обновляем к его сроку (после ошибки — через минуту).
                if (passError != null && validUntil <= System.currentTimeMillis()) break
                val wait = if (passError != null) 60_000L else validUntil - System.currentTimeMillis()
                delay(wait.coerceIn(5_000L, 24 * 60 * 60_000L))
            }
        }
    }
    val now = rememberAppNow()
    // Просроченный код не показываем: кассир его не примет.
    val payload = if (!personal) "lanwash:booking:$appointmentId" else pass?.takeIf { it.validUntil > now }?.code
    val appointment = snapshot.appointments.find { it.id == appointmentId }
    val wash = snapshot.washes.find { it.id == appointment?.washId }
    val bitmap by key(payload) {
        produceState<ImageBitmap?>(initialValue = null, key1 = payload) {
            value = if (payload == null) null else withContext(Dispatchers.Default) {
                val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 640, 640)
                Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply {
                    val pixels = IntArray(640 * 640) { i -> if (matrix[i % 640, i / 640]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
                    setPixels(pixels, 0, 640, 0, 0, 640, 640)
                }.asImageBitmap()
            }
        }
    }
    // Яркость нужна только на видимом QR. При выходе и сворачивании возвращаем системную настройку.
    val activity = LocalActivity.current
    DisposableEffect(activity, owner) {
        val window = activity?.window
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> window?.let(QrBrightness::boost)
                Lifecycle.Event.ON_STOP -> window?.let(QrBrightness::restore)
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        window?.let(QrBrightness::boost)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            window?.let(QrBrightness::restore)
        }
    }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.qr_title), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(color = Color.White, shape = RoundedCornerShape(32.dp), shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                        val image = bitmap
                        when {
                            image != null -> Image(image, stringResource(R.string.qr_title), Modifier.fillMaxSize())
                            personal && passError != null -> Column(horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Rounded.WifiOff, null, Modifier.size(48.dp), tint = Color(0xFF5B6678))
                                Text(stringResource(R.string.qr_pass_error), style = MaterialTheme.typography.titleMedium,
                                    color = Color(0xFF172033), textAlign = TextAlign.Center)
                                if (!passError.isNullOrBlank()) Text(passError.orEmpty(), style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF5B6678), textAlign = TextAlign.Center)
                                LwButton(stringResource(R.string.ui_retry), { passError = null; attempt++ }, icon = Icons.Rounded.Refresh, height = 48.dp)
                            }
                            else -> CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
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
            if (personal) LwNote(stringResource(R.string.qr_pass_daily), tone = Tone.NEUTRAL, icon = Icons.Rounded.Update)
            LwNote(stringResource(R.string.qr_subtitle), tone = Tone.BRAND, icon = Icons.Rounded.Info)
            LwNote(stringResource(R.string.ui_brightness_note), tone = Tone.NEUTRAL, icon = Icons.Rounded.LightMode)
        }
    }
}
