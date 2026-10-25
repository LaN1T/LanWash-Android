package ru.lanwash.demo.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.Wash

fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val earthRadiusKm = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * earthRadiusKm * asin(sqrt(a))
}

object LastKnownLocation {
    var point by mutableStateOf<Pair<Double, Double>?>(null)
        private set

    fun update(latitude: Double, longitude: Double) {
        point = latitude to longitude
    }
}

fun washDistanceKm(wash: Wash): Double {
    val point = LastKnownLocation.point ?: return wash.distanceKm
    return distanceKm(point.first, point.second, wash.latitude, wash.longitude)
}

/** Расстояние для подписи. Сервер не знает, где пользователь, поэтому без геолокации подписи нет (в demo — расстояние из демо-данных). */
fun shownDistanceKm(wash: Wash): Double? = if (LastKnownLocation.point != null || wash.distanceKm > 0) washDistanceKm(wash) else null

@Composable
fun distanceLabel(km: Double): String =
    String.format(java.util.Locale.forLanguageTag("ru-RU"), stringResource(if (km < 10) R.string.map_distance else R.string.map_distance_far), km)
