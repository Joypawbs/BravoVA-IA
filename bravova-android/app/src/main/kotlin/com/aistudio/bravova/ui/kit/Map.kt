package com.aistudio.bravova.ui.kit

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import com.aistudio.bravova.domain.DeliveryPoint
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline

/** Un punto en el mapa: la puerta, la tienda o el repartidor */
data class MapPin(val point: DeliveryPoint, val title: String, val color: Color)

/**
 * Mapa de OpenStreetMap (el de Apple Maps en iOS). Con `onTap` se puede marcar un punto tocando;
 * `route` dibuja el camino del repartidor.
 */
@Composable
fun BravoMap(
    center: DeliveryPoint,
    zoom: Double,
    pins: List<MapPin>,
    modifier: Modifier = Modifier,
    route: List<DeliveryPoint> = emptyList(),
    routeColor: Color = Brand.bravoRed,
    onTap: ((DeliveryPoint) -> Unit)? = null,
) {
    val context = LocalContext.current
    val map = remember { createMap(context) }
    DisposableEffect(map) { onDispose { map.onDetach() } }
    AndroidView({ map }, modifier) { view ->
        view.overlays.clear()
        if (route.size > 1) {
            view.overlays += Polyline(view).apply {
                setPoints(route.map { GeoPoint(it.latitude, it.longitude) })
                outlinePaint.color = routeColor.toArgb()
                outlinePaint.strokeWidth = 10f
                outlinePaint.strokeCap = Paint.Cap.ROUND
            }
        }
        pins.forEach { pin ->
            view.overlays += Marker(view).apply {
                position = GeoPoint(pin.point.latitude, pin.point.longitude)
                title = pin.title
                icon = dot(context, pin.color)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            }
        }
        if (onTap != null) {
            view.overlays += object : Overlay() {
                override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
                    val p = mapView.projection.fromPixels(e.x.toInt(), e.y.toInt())
                    onTap(DeliveryPoint(p.latitude, p.longitude))
                    return true
                }
            }
        }
        val target = GeoPoint(center.latitude, center.longitude)
        if (view.tag != center to zoom) {
            view.tag = center to zoom
            view.controller.animateTo(target, zoom, 450L)
        }
        view.invalidate()
    }
}

private fun createMap(context: Context): MapView {
    Configuration.getInstance().apply {
        userAgentValue = context.packageName
        osmdroidBasePath = context.cacheDir.resolve("osmdroid")
        osmdroidTileCache = context.cacheDir.resolve("osmdroid/tiles")
    }
    return MapView(context).apply {
        setTileSource(TileSourceFactory.MAPNIK)
        setMultiTouchControls(true)
        zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        isTilesScaledToDpi = true
        minZoomLevel = 6.0
        controller.setZoom(12.0)
    }
}

/** Punto de color con borde blanco (como los marcadores de iOS) */
private fun dot(context: Context, color: Color): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val size = (26 * density).toInt()
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
    paint.color = color.toArgb()
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 3 * density, paint)
    return BitmapDrawable(context.resources, bitmap)
}
