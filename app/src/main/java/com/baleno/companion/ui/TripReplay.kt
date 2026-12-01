package com.baleno.companion.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.baleno.companion.data.TrackPoint
import com.baleno.companion.data.TripEvent
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.OnAccent
import kotlinx.coroutines.launch
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import kotlin.math.sqrt

private val SpeedBands = listOf(
    30.0 to Color(0xFF22C38E),      // < 30 km/h
    60.0 to Color(0xFF6EA8FE),      // 30–60
    90.0 to Color(0xFFF5A524),      // 60–90
    Double.MAX_VALUE to Color(0xFFFF4B5C), // 90+
)

private fun bandOf(kmh: Double) = SpeedBands.indexOfFirst { kmh < it.first }.coerceAtLeast(0)

private fun dot(context: Context, color: Int, sizeDp: Int, ring: Boolean = true): BitmapDrawable {
    val px = (sizeDp * context.resources.displayMetrics.density).toInt().coerceAtLeast(12)
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val r = px / 2f
    if (ring) c.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0xFFFFFFFF.toInt() })
    c.drawCircle(r, r, r * (if (ring) 0.72f else 1f), Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    return BitmapDrawable(context.resources, bmp)
}

/** Indices [from, to) of the ~1 km stretch with the steadiest speed (best eco driving). */
private fun smoothestKm(points: List<TrackPoint>): Pair<Int, Int>? {
    if (points.size < 6) return null
    val dist = FloatArray(1)
    var best: Pair<Int, Int>? = null
    var bestScore = Double.MAX_VALUE
    var j = 0
    var meters = 0.0
    for (i in points.indices) {
        while (j < points.size - 1 && meters < 1_000) {
            android.location.Location.distanceBetween(points[j].lat, points[j].lon, points[j + 1].lat, points[j + 1].lon, dist)
            meters += dist[0]; j++
        }
        if (meters < 900) break
        val window = points.subList(i, j + 1).map { it.speedKmh }
        val mean = window.average()
        if (mean > 15) {
            val sd = sqrt(window.sumOf { (it - mean) * (it - mean) } / window.size)
            if (sd < bestScore) { bestScore = sd; best = i to j + 1 }
        }
        if (i + 1 < points.size) {
            android.location.Location.distanceBetween(points[i].lat, points[i].lon, points[i + 1].lat, points[i + 1].lon, dist)
            meters -= dist[0]
        }
    }
    return best
}

/** A finished trip on the map: speed-coloured route, harsh events, the smoothest km, and a replay. */
@Composable
fun TripReplayMap(points: List<TrackPoint>, events: List<TripEvent>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val progress = remember(points) { Animatable(1f) }
    var playing by remember(points) { mutableStateOf(false) }
    val map = remember {
        Osm.init(context)
        MapView(context).apply {
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
        }
    }
    val carMarker = remember { Marker(map).apply { icon = dot(context, Accent.toArgb(), 22); setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER); setInfoWindow(null) } }

    DisposableEffect(Unit) {
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }

    // Build the overlays whenever the trip changes.
    LaunchedEffect(points, events, palette.dark) {
        map.overlays.clear()
        map.overlayManager.tilesOverlay.setColorFilter(if (palette.dark) NightTiles else null)
        if (points.size < 2) { map.invalidate(); return@LaunchedEffect }
        val geo = points.map { GeoPoint(it.lat, it.lon) }
        smoothestKm(points)?.let { (a, b) ->
            map.overlays.add(Polyline(map).apply {
                setPoints(geo.subList(a, b))
                outlinePaint.color = 0x5522C38E
                outlinePaint.strokeWidth = 26f
                outlinePaint.strokeCap = Paint.Cap.ROUND
                setOnClickListener { _, _, _ -> true }
            })
            map.overlays.add(Marker(map).apply {
                position = geo[(a + b) / 2]
                icon = dot(context, 0xFF22C38E.toInt(), 14)
                title = "Smoothest km"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            })
        }
        // Speed-coloured route: one polyline per run of the same speed band.
        var start = 0
        for (i in 1..points.size) {
            val endRun = i == points.size || bandOf(points[i].speedKmh) != bandOf(points[start].speedKmh)
            if (endRun) {
                val seg = geo.subList(start, minOf(i + 1, geo.size))
                if (seg.size >= 2) map.overlays.add(Polyline(map).apply {
                    setPoints(seg)
                    outlinePaint.color = SpeedBands[bandOf(points[start].speedKmh)].second.toArgb()
                    outlinePaint.strokeWidth = 11f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    setOnClickListener { _, _, _ -> true }
                })
                start = i
            }
        }
        events.forEach { e ->
            map.overlays.add(Marker(map).apply {
                position = GeoPoint(e.lat, e.lon)
                icon = dot(context, if (e.type == "brake") 0xFFFF4B5C.toInt() else 0xFFF5A524.toInt(), 16)
                title = if (e.type == "brake") "Harsh braking" else "Hard acceleration"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            })
        }
        map.overlays.add(Marker(map).apply { position = geo.first(); icon = dot(context, 0xFF22C38E.toInt(), 18); title = "Start"; setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER) })
        map.overlays.add(Marker(map).apply { position = geo.last(); icon = dot(context, 0xFFFFFFFF.toInt(), 18); title = "End"; setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER) })
        carMarker.position = geo.last()
        map.overlays.add(carMarker)
        val box = BoundingBox.fromGeoPointsSafe(geo)
        map.post { runCatching { map.zoomToBoundingBox(box.increaseByScale(1.25f), false) } }
        map.invalidate()
    }

    // Move the replay marker.
    LaunchedEffect(progress.value, points) {
        if (points.size >= 2) {
            val idx = (progress.value * (points.size - 1)).toInt().coerceIn(0, points.size - 1)
            carMarker.position = GeoPoint(points[idx].lat, points[idx].lon)
            map.invalidate()
        }
    }

    Column(modifier) {
        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp))) {
            AndroidView(factory = { map }, modifier = Modifier.fillMaxSize())
            if (points.size < 2) {
                Text("No route recorded for this trip", color = Muted, modifier = Modifier.align(Alignment.Center))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Accent).pressable {
                    if (points.size < 2) return@pressable
                    if (playing) { playing = false; scope.launch { progress.stop() } }
                    else {
                        playing = true
                        scope.launch {
                            if (progress.value >= 0.999f) progress.snapTo(0f)
                            progress.animateTo(1f, tween(((1f - progress.value) * 14_000).toInt().coerceAtLeast(300), easing = LinearEasing))
                            playing = false
                        }
                    }
                },
                contentAlignment = Alignment.Center,
            ) { Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = if (playing) "Pause replay" else "Replay trip", tint = OnAccent) }
            Spacer(Modifier.width(10.dp))
            Slider(
                value = progress.value,
                onValueChange = { v -> playing = false; scope.launch { progress.stop(); progress.snapTo(v) } },
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Legend(SpeedBands[0].second, "<30")
            Legend(SpeedBands[1].second, "30–60")
            Legend(SpeedBands[2].second, "60–90")
            Legend(SpeedBands[3].second, "90+")
            Legend(Color(0xFFFF4B5C), "brake", dotOnly = true)
            Legend(Color(0xFF22C38E).copy(alpha = 0.5f), "smoothest km")
        }
    }
}

@Composable
private fun Legend(color: Color, label: String, dotOnly: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = if (dotOnly) 8.dp else 16.dp, height = 8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Muted)
    }
}
