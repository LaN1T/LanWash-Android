package ru.lanwash.demo.ui.map

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import com.yandex.mapkit.user_location.UserLocationLayer
import com.yandex.mapkit.user_location.UserLocationObjectListener
import com.yandex.mapkit.user_location.UserLocationView
import com.yandex.mapkit.layers.ObjectEvent
import com.yandex.runtime.image.ImageProvider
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

data class WashMarker(val id: String, val latitude: Double, val longitude: Double, val selected: Boolean)

class WashMapController internal constructor() {
    internal var mapView: MapView? = null
    internal var userLocationLayer: UserLocationLayer? = null
    internal var locationManager: LocationManager? = null
    internal var onMarkerClick: (String) -> Unit = {}
    internal var appliedMarkers: List<WashMarker>? = null
    internal var userLocationObjectListener: UserLocationObjectListener? = null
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
        val anchored = userLocationLayer?.cameraPosition()
        if (anchored != null) {
            LastKnownLocation.update(anchored.target.latitude, anchored.target.longitude)
            map.move(CameraPosition(anchored.target, zoom, 0f, 0f), Animation(Animation.Type.SMOOTH, 0.5f), null)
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
        val anchored = userLocationLayer?.cameraPosition()
        if (anchored != null) {
            LastKnownLocation.update(anchored.target.latitude, anchored.target.longitude)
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
        val anchored = userLocationLayer?.cameraPosition()
        if (anchored != null) {
            LastKnownLocation.update(anchored.target.latitude, anchored.target.longitude)
            if (shouldMove()) map.move(CameraPosition(anchored.target, zoom, 0f, 0f), Animation(Animation.Type.SMOOTH, 0.5f), null)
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
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val mapView = remember { MapView(context).also { controller.mapView = it } }
    val markerCollection = remember(mapView) { mapView.mapWindow.map.mapObjects.addCollection() }
    val pins = remember(context.resources) {
        val options = BitmapFactory.Options().apply { inSampleSize = 16 }
        val logo = BitmapFactory.decodeResource(context.resources, R.drawable.lw_logo_white, options)
        pin(context.resources, logo, false) to pin(context.resources, logo, true)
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
    DisposableEffect(mapView) {
        val map = mapView.mapWindow.map
        map.move(CameraPosition(Point(viewport.latitude, viewport.longitude), viewport.zoom.toFloat(), 0f, 0f))
        val cameraListener = CameraListener { _, position, _, _ ->
            viewport.latitude = position.target.latitude
            viewport.longitude = position.target.longitude
            viewport.zoom = position.zoom.toDouble()
        }
        val inputListener = object : InputListener {
            override fun onMapTap(map: Map, point: Point) = currentOnMapClick()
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
    val userLocationLayer = remember(mapView) {
        MapKitFactory.getInstance().createUserLocationLayer(mapView.mapWindow).apply {
            isHeadingModeActive = false
            controller.userLocationLayer = this
        }
    }
    DisposableEffect(userLocationLayer, userLocationPin) {
        fun applyStyle(view: UserLocationView) {
            view.pin.setIcon(ImageProvider.fromBitmap(userLocationPin), IconStyle().setAnchor(PointF(0.5f, 0.5f)))
            view.arrow.setIcon(ImageProvider.fromBitmap(userLocationPin), IconStyle().setAnchor(PointF(0.5f, 0.5f)))
            view.accuracyCircle.fillColor = 0x26E4362E
            view.accuracyCircle.strokeColor = 0x59E4362E
            view.accuracyCircle.strokeWidth = 1f
        }
        val listener = object : UserLocationObjectListener {
            override fun onObjectAdded(view: UserLocationView) = applyStyle(view)
            override fun onObjectRemoved(view: UserLocationView) {}
            override fun onObjectUpdated(view: UserLocationView, event: ObjectEvent) = applyStyle(view)
        }
        userLocationLayer.setObjectListener(listener)
        controller.userLocationObjectListener = listener
        onDispose {
            userLocationLayer.setObjectListener(null)
            controller.userLocationObjectListener = null
        }
    }
    val locationManager = remember(mapView) { MapKitFactory.getInstance().createLocationManager().also { controller.locationManager = it } }
    AndroidView(factory = { mapView }, modifier = modifier, update = { view ->
        val map = view.mapWindow.map
        if (map.isNightModeEnabled != nightMode) map.isNightModeEnabled = nightMode
        controller.onMarkerClick = onMarkerClick
        if (userLocationLayer.isVisible != showUserLocation) userLocationLayer.isVisible = showUserLocation
        if (controller.appliedMarkers != markers) {
            controller.appliedMarkers = markers
            markerCollection.clear()
            markers.forEach { marker ->
                markerCollection.addPlacemark(Point(marker.latitude, marker.longitude)).apply {
                    setIcon(ImageProvider.fromBitmap(if (marker.selected) pins.second else pins.first))
                    setIconStyle(IconStyle().setAnchor(PointF(0.5f, 0.5f)))
                    zIndex = if (marker.selected) 10f else 0f
                    userData = marker.id
                    addTapListener(controller.tapListener)
                }
            }
        }
    })
}

private fun pin(resources: android.content.res.Resources, logo: Bitmap, selected: Boolean): Bitmap {
    val density = resources.displayMetrics.density
    val size = ((if (selected) 52 else 40) * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap); val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val c = size / 2f
    if (selected) { p.color = 0xff2364e4.toInt(); canvas.drawCircle(c, c, c, p) }
    p.color = android.graphics.Color.WHITE; canvas.drawCircle(c, c, c - 2 * density, p)
    p.color = 0xff2364e4.toInt(); canvas.drawCircle(c, c, c - 5 * density, p)
    val rect = android.graphics.RectF(c * .43f, c * .43f, c * 1.57f, c * 1.57f)
    canvas.drawBitmap(logo, null, rect, null)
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
