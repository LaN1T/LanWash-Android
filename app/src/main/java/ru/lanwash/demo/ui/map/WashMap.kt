package ru.lanwash.demo.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yandex.mapkit.Animation
import com.yandex.mapkit.MapKitFactory
import com.yandex.mapkit.geometry.Point
import com.yandex.mapkit.location.Location
import com.yandex.mapkit.location.LocationListener
import com.yandex.mapkit.location.LocationManager
import com.yandex.mapkit.location.LocationStatus
import com.yandex.mapkit.location.Purpose
import com.yandex.mapkit.location.SubscriptionSettings
import com.yandex.mapkit.location.UseInBackground
import com.yandex.mapkit.map.CameraListener
import com.yandex.mapkit.map.CameraPosition
import com.yandex.mapkit.map.IconStyle
import com.yandex.mapkit.map.InputListener
import com.yandex.mapkit.map.Map
import com.yandex.mapkit.map.MapObjectTapListener
import com.yandex.mapkit.mapview.MapView
import com.yandex.runtime.image.ImageProvider
import kotlinx.coroutines.withContext
import ru.lanwash.demo.R

const val MOSCOW_LATITUDE = 55.7650
const val MOSCOW_LONGITUDE = 37.6040
const val DEFAULT_ZOOM = 15.0
const val WASH_ZOOM = 16f

class MapViewport(var latitude: Double = MOSCOW_LATITUDE, var longitude: Double = MOSCOW_LONGITUDE, var zoom: Double = DEFAULT_ZOOM) {
    companion object {
        val Saver = listSaver<MapViewport, Double>(
            save = { listOf(it.latitude, it.longitude, it.zoom) },
            restore = { MapViewport(it[0], it[1], it[2]) },
        )
    }
}

data class WashMarker(val id: String, val latitude: Double, val longitude: Double, val selected: Boolean,
    val logoPath: String? = null, val favorite: Boolean = false)

class WashMapController internal constructor() {
    internal var mapView: MapView? = null
    /** Последняя точка клиента от LocationManager; рисуется своей меткой (см. [WashMap]). */
    internal var userPoint: Point? = null
    internal var locationManager: LocationManager? = null
    internal var onMarkerClick: (String) -> Unit = {}
    internal var appliedMarkers: List<WashMarker>? = null
    internal var appliedLogos: kotlin.collections.Map<String, Bitmap> = emptyMap()
    /** MapKit держит слушателей слабыми ссылками — храним свой, пока карта на экране. */
    internal var userLocationListener: LocationListener? = null
    internal val tapListener = MapObjectTapListener { mapObject, _ ->
        val id = mapObject.userData as? String
        if (id != null) { onMarkerClick(id); true } else false
    }

    fun zoomIn() = zoomBy(1f)
    fun zoomOut() = zoomBy(-1f)

    fun moveTo(latitude: Double, longitude: Double, zoom: Float) {
        val map = mapView?.mapWindow?.map ?: return
        map.move(CameraPosition(Point(latitude, longitude), zoom, 0f, 0f), Animation(Animation.Type.SMOOTH, 0.5f), null)
    }

    fun moveToUserLocation(zoom: Float = WASH_ZOOM) {
        val map = mapView?.mapWindow?.map ?: return
        val anchored = userPoint
        if (anchored != null) {
            LastKnownLocation.update(anchored.latitude, anchored.longitude)
            map.move(CameraPosition(anchored, zoom, 0f, 0f), Animation(Animation.Type.SMOOTH, 0.5f), null)
            return
        }
        val manager = locationManager
        if (manager == null) {
            moveTo(MOSCOW_LATITUDE, MOSCOW_LONGITUDE, DEFAULT_ZOOM.toFloat())
            return
        }
        manager.requestSingleUpdate(object : LocationListener {
            override fun onLocationUpdated(location: Location) {
                LastKnownLocation.update(location.position.latitude, location.position.longitude)
                map.move(CameraPosition(location.position, zoom, 0f, 0f), Animation(Animation.Type.SMOOTH, 0.5f), null)
            }
            override fun onLocationStatusUpdated(status: LocationStatus) {
                if (status == LocationStatus.NOT_AVAILABLE) moveTo(MOSCOW_LATITUDE, MOSCOW_LONGITUDE, DEFAULT_ZOOM.toFloat())
            }
        })
    }

    fun refreshUserLocation() {
        val anchored = userPoint
        if (anchored != null) {
            LastKnownLocation.update(anchored.latitude, anchored.longitude)
            return
        }
        locationManager?.requestSingleUpdate(object : LocationListener {
            override fun onLocationUpdated(location: Location) {
                LastKnownLocation.update(location.position.latitude, location.position.longitude)
            }
            override fun onLocationStatusUpdated(status: LocationStatus) {}
        })
    }

    private var autoCenterListener: LocationListener? = null

    fun cancelAutoCenter() {
        autoCenterListener?.let { locationManager?.unsubscribe(it) }
        autoCenterListener = null
    }

    fun moveToUserLocationReliably(zoom: Float = WASH_ZOOM, shouldMove: () -> Boolean = { true }, onResult: (Boolean) -> Unit = {}) {
        val map = mapView?.mapWindow?.map ?: return
        val anchored = userPoint
        if (anchored != null) {
            LastKnownLocation.update(anchored.latitude, anchored.longitude)
            if (shouldMove()) map.move(CameraPosition(anchored, zoom, 0f, 0f), Animation(Animation.Type.SMOOTH, 0.5f), null)
            onResult(true)
            return
        }
        val manager = locationManager ?: run { onResult(false); return }
        cancelAutoCenter()
        val listener = object : LocationListener {
            override fun onLocationUpdated(location: Location) {
                cancelAutoCenter()
                LastKnownLocation.update(location.position.latitude, location.position.longitude)
                if (shouldMove()) {
                    map.move(CameraPosition(location.position, zoom, 0f, 0f), Animation(Animation.Type.SMOOTH, 0.5f), null)
                }
                onResult(true)
            }
            override fun onLocationStatusUpdated(status: LocationStatus) {}
        }
        autoCenterListener = listener
        manager.subscribeForLocationUpdates(SubscriptionSettings(UseInBackground.DISALLOW, Purpose.GENERAL), listener)
    }

    private fun zoomBy(delta: Float) {
        val map = mapView?.mapWindow?.map ?: return
        val position = map.cameraPosition
        map.move(
            CameraPosition(position.target, position.zoom + delta, position.azimuth, position.tilt),
            Animation(Animation.Type.SMOOTH, 0.3f), null)
    }
}

@Composable
fun WashMap(
    markers: List<WashMarker>,
    viewport: MapViewport,
    controller: WashMapController,
    nightMode: Boolean,
    showUserLocation: Boolean,
    onMarkerClick: (String) -> Unit,
    onMapClick: () -> Unit,
    modifier: Modifier = Modifier,
    onMapTap: ((Double, Double) -> Unit)? = null,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val mapView = remember { MapView(context).also { controller.mapView = it } }
    val markerCollection = remember(mapView) { mapView.mapWindow.map.mapObjects.addCollection() }
    val pins = remember(context.resources) {
        (0..2).map { variant -> pin(context.resources, variant) }
    }
    DisposableEffect(mapView, owner) {
        var started = false
        fun start() {
            mapView.visibility = android.view.View.VISIBLE
            if (!started) { started = true; MapKitFactory.getInstance().onStart(); mapView.onStart() }
        }
        fun stop() {
            mapView.visibility = android.view.View.GONE
            if (started) { started = false; mapView.onStop(); MapKitFactory.getInstance().onStop() }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> start()
                Lifecycle.Event.ON_PAUSE -> stop()
                else -> {}
            }
        }
        owner.lifecycle.addObserver(observer)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) start()
        onDispose {
            owner.lifecycle.removeObserver(observer)
            stop()
        }
    }
    val currentOnMapClick by rememberUpdatedState(onMapClick)
    val currentOnMapTap by rememberUpdatedState(onMapTap)
    DisposableEffect(mapView) {
        val map = mapView.mapWindow.map
        map.move(CameraPosition(Point(viewport.latitude, viewport.longitude), viewport.zoom.toFloat(), 0f, 0f))
        val cameraListener = CameraListener { _, position, _, _ ->
            viewport.latitude = position.target.latitude
            viewport.longitude = position.target.longitude
            viewport.zoom = position.zoom.toDouble()
        }
        val inputListener = object : InputListener {
            override fun onMapTap(map: Map, point: Point) {
                val tap = currentOnMapTap
                if (tap != null) tap(point.latitude, point.longitude) else currentOnMapClick()
            }
            override fun onMapLongTap(map: Map, point: Point) {}
        }
        map.addCameraListener(cameraListener)
        map.addInputListener(inputListener)
        onDispose {
            map.removeCameraListener(cameraListener)
            map.removeInputListener(inputListener)
        }
    }
    val userLocationPin = remember(context.resources) { userPin(context.resources) }
    // Своя метка вместо слоя MapKit: слой сам переключается на стрелку направления и синий круг точности,
    // а клиенту нужна всегда одна и та же красная точка, как в Яндекс Картах.
    val userCollection = remember(mapView) { mapView.mapWindow.map.mapObjects.addCollection() }
    val userMark = remember(userCollection, userLocationPin) {
        userCollection.addPlacemark(Point(MOSCOW_LATITUDE, MOSCOW_LONGITUDE)).apply {
            setIcon(ImageProvider.fromBitmap(userLocationPin))
            setIconStyle(IconStyle().setAnchor(PointF(0.5f, 0.5f)))
            zIndex = 20f
            isVisible = false
        }
    }
    val locationManager = remember(mapView) { MapKitFactory.getInstance().createLocationManager().also { controller.locationManager = it } }
    DisposableEffect(locationManager, userMark, showUserLocation) {
        if (!showUserLocation) {
            userMark.isVisible = false
            return@DisposableEffect onDispose {}
        }
        val listener = object : LocationListener {
            override fun onLocationUpdated(location: Location) {
                userMark.geometry = location.position
                userMark.isVisible = true
                controller.userPoint = location.position
                LastKnownLocation.update(location.position.latitude, location.position.longitude)
            }
            override fun onLocationStatusUpdated(status: LocationStatus) {}
        }
        controller.userLocationListener = listener
        locationManager.subscribeForLocationUpdates(SubscriptionSettings(UseInBackground.DISALLOW, Purpose.GENERAL), listener)
        onDispose {
            locationManager.unsubscribe(listener)
            if (controller.userLocationListener === listener) controller.userLocationListener = null
        }
    }
    val logoPaths = markers.mapNotNull { it.logoPath }.distinct()
    val logos by produceState(emptyMap<String, Bitmap>(), logoPaths) {
        value = withContext(kotlinx.coroutines.Dispatchers.IO) {
            logoPaths.mapNotNull { path ->
                ru.lanwash.demo.ui.components.MediaFiles.localPath(path)?.let(::decodeLogo)?.let { path to it }
            }.toMap()
        }
    }
    val logoPins = remember { mutableMapOf<String, Bitmap>() }
    AndroidView(factory = { mapView }, modifier = modifier, update = { view ->
        val map = view.mapWindow.map
        if (map.isNightModeEnabled != nightMode) map.isNightModeEnabled = nightMode
        controller.onMarkerClick = onMarkerClick
        if (controller.appliedMarkers != markers || controller.appliedLogos != logos) {
            controller.appliedMarkers = markers
            controller.appliedLogos = logos
            markerCollection.clear()
            markers.forEach { marker ->
                val logo = marker.logoPath?.let { logos[it] }
                val sizeDp = when { marker.selected -> 40; marker.favorite -> 36; else -> 30 }
                val icon = if (logo == null) pins[if (marker.selected) 2 else if (marker.favorite) 1 else 0] else logoPins.getOrPut("${marker.logoPath}:${marker.selected}:${marker.favorite}") {
                    washLogoPin(logo, sizeDp, context.resources.displayMetrics.density, marker.selected)
                }
                markerCollection.addPlacemark(Point(marker.latitude, marker.longitude)).apply {
                    setIcon(ImageProvider.fromBitmap(icon))
                    setIconStyle(IconStyle().setAnchor(PointF(0.5f, 0.5f)))
                    zIndex = if (marker.selected) 10f else 0f
                    userData = marker.id
                    addTapListener(controller.tapListener)
                }
            }
        }
    })
}

private fun decodeLogo(path: String): Bitmap? {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth < 1 || bounds.outHeight < 1) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 96) sample *= 2
    return android.graphics.BitmapFactory.decodeFile(path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
}

/** Shared with the application form's "pin preview". Transparency is painted white before the crop. */
fun washLogoPin(logo: Bitmap, sizeDp: Int, density: Float, selected: Boolean = false): Bitmap {
    val size = (sizeDp * density).toInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val c = size / 2f
    if (selected) { paint.color = 0x552364e4; canvas.drawCircle(c, c, c, paint) }
    val whiteRadius = c - (if (selected) 2f else 1f) * density
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(c, c, whiteRadius, paint)
    val logoRadius = whiteRadius * 0.85f
    canvas.save()
    canvas.clipPath(android.graphics.Path().apply { addCircle(c, c, logoRadius, android.graphics.Path.Direction.CW) })
    canvas.drawCircle(c, c, logoRadius, paint)
    val scale = maxOf(logoRadius * 2 / logo.width, logoRadius * 2 / logo.height)
    val width = logo.width * scale
    val height = logo.height * scale
    canvas.drawBitmap(logo, null, android.graphics.RectF(c - width / 2, c - height / 2, c + width / 2, c + height / 2), paint)
    canvas.restore()
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1.5f * density
    paint.color = 0xff2364e4.toInt()
    canvas.drawCircle(c, c, whiteRadius - paint.strokeWidth / 2, paint)
    return bitmap
}

private fun pin(resources: android.content.res.Resources, variant: Int): Bitmap {
    val density = resources.displayMetrics.density
    val size = ((when (variant) { 2 -> 40; 1 -> 36; else -> 30 }) * density).toInt()
    val selected = variant == 2
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap); val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val c = size / 2f
    if (selected) { p.color = 0x552364e4; canvas.drawCircle(c, c, c, p) }
    p.color = android.graphics.Color.WHITE; canvas.drawCircle(c, c, c - 2 * density, p)
    p.color = 0xff2364e4.toInt(); canvas.drawCircle(c, c, c - 5 * density, p)
    return bitmap
}

private const val LOCATION_COLOR = 0xffe4362e.toInt()

private fun userPin(resources: android.content.res.Resources): Bitmap {
    val density = resources.displayMetrics.density
    val size = (30 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap); val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val c = size / 2f
    p.color = 0x33e4362e; canvas.drawCircle(c, c, c, p)
    p.color = android.graphics.Color.WHITE; canvas.drawCircle(c, c, c * .62f, p)
    p.color = LOCATION_COLOR; canvas.drawCircle(c, c, c * .45f, p)
    return bitmap
}
