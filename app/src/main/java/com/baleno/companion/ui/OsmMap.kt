package com.baleno.companion.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.view.MotionEvent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.baleno.companion.BalenoApp
import com.baleno.companion.BuildConfig
import com.baleno.companion.media.NavWatcher
import com.baleno.companion.tracking.Gps
import com.baleno.companion.tracking.Live
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.util.Geo
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import java.io.File

private val INDIA_CENTER = GeoPoint(20.59, 78.96)

/** One-time osmdroid setup: identify the app to OSM's tile servers and cache tiles in app storage. */
internal object Osm {
    @Volatile private var ready = false

    fun init(context: Context) {
        if (ready) return
        val c = Configuration.getInstance()
        c.load(context, context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        c.userAgentValue = "BalenoCompanion/${BuildConfig.VERSION_NAME}"
        c.osmdroidBasePath = File(context.filesDir, "osmdroid")
        c.osmdroidTileCache = File(context.cacheDir, "osmdroid-tiles")
        c.tileFileSystemCacheMaxBytes = 200L * 1024 * 1024   // keeps your usual routes viewable offline
        c.tileFileSystemCacheTrimBytes = 160L * 1024 * 1024
        ready = true
    }
}

/** Lets the Map screen's buttons drive the map. */
class OsmControl {
    internal var map: MapView? = null
    fun zoomIn() { map?.controller?.zoomIn() }
    fun zoomOut() { map?.controller?.zoomOut() }
    fun goTo(lat: Double, lon: Double, zoom: Double = 16.0) {
        map?.controller?.animateTo(GeoPoint(lat, lon), zoom, 900L)
    }
}

/** Car arrow pointing along [bearing] (degrees clockwise from north). */
private fun arrowBitmap(context: Context, bearing: Float, active: Boolean): BitmapDrawable {
    val size = (44 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val s = size.toFloat()
    canvas.rotate(bearing, s / 2f, s / 2f)
    val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x40FF4B3E }
    canvas.drawCircle(s / 2f, s / 2f, s * 0.48f, halo)
    val path = android.graphics.Path().apply {
        moveTo(s / 2f, s * 0.12f)
        lineTo(s * 0.80f, s * 0.84f)
        lineTo(s / 2f, s * 0.68f)
        lineTo(s * 0.20f, s * 0.84f)
        close()
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (active) 0xFFFF4B3E.toInt() else 0xFF8B95A5.toInt() }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = s * 0.05f; strokeJoin = Paint.Join.ROUND
    }
    canvas.drawPath(path, fill)
    canvas.drawPath(path, stroke)
    return BitmapDrawable(context.resources, bmp)
}

/** Darkened, slightly blue-tinted tiles for night driving. */
internal val NightTiles = ColorMatrixColorFilter(
    ColorMatrix(
        floatArrayOf(
            -0.75f, 0f, 0f, 0f, 205f,
            0f, -0.75f, 0f, 0f, 210f,
            0f, 0f, -0.70f, 0f, 225f,
            0f, 0f, 0f, 1f, 0f,
        )
    ).apply { postConcat(ColorMatrix().apply { setSaturation(0.35f) }) }
)

@SuppressLint("ClickableViewAccessibility")
@Composable
fun OsmMap(
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    follow: Boolean = true,
    destination: GeoPoint? = null,
    control: OsmControl? = null,
    onUserGesture: () -> Unit = {},
) {
    val context = LocalContext.current
    val dark = LocalPalette.current.dark
    val health by Gps.health.collectAsState()
    val live by Live.status.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val gesture by rememberUpdatedState(onUserGesture)

    val mapView = remember {
        Osm.init(context)
        val start = Gps.health.value
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(interactive)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0
            maxZoomLevel = 19.0
            val lat = start.lat
            val lon = start.lon
            controller.setZoom(if (lat != null) 16.0 else 5.0)
            controller.setCenter(if (lat != null && lon != null) GeoPoint(lat, lon) else INDIA_CENTER)
            overlays.add(CopyrightOverlay(context))   // "© OpenStreetMap contributors" (required)
        }
    }
    val carMarker = remember {
        Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            setInfoWindow(null)
            setOnMarkerClickListener { _, _ -> true }
        }
    }
    val destMarker = remember {
        Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            setInfoWindow(null)
        }
    }
    LaunchedEffect(control) { control?.map = mapView }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            control?.map = null
            mapView.onDetach()
        }
    }

    DisposableEffect(interactive) {
        mapView.setOnTouchListener { _, e ->
            if (!interactive) return@setOnTouchListener true
            if (e.action == MotionEvent.ACTION_MOVE) gesture()
            false
        }
        onDispose { mapView.setOnTouchListener(null) }
    }

    LaunchedEffect(dark) {
        mapView.overlayManager.tilesOverlay.setColorFilter(if (dark) NightTiles else null)
        mapView.invalidate()
    }

    val lat = health.lat
    val lon = health.lon
    val bearing = live.bearing
    LaunchedEffect(lat, lon, bearing, follow) {
        if (lat == null || lon == null) return@LaunchedEffect
        val p = GeoPoint(lat, lon)
        carMarker.position = p
        carMarker.icon = arrowBitmap(context, bearing ?: 0f, bearing != null)
        if (!mapView.overlays.contains(carMarker)) mapView.overlays.add(carMarker)
        if (follow) mapView.controller.animateTo(p, mapView.zoomLevelDouble.coerceAtLeast(16.0), 800L)
        mapView.invalidate()
    }

    LaunchedEffect(destination) {
        if (destination != null) {
            destMarker.position = destination
            if (!mapView.overlays.contains(destMarker)) mapView.overlays.add(destMarker)
        } else {
            mapView.overlays.remove(destMarker)
        }
        mapView.invalidate()
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

/** Non-interactive OSM map behind the Home navigation board. */
@Composable
fun OsmMiniMap(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(modifier) {
        OsmMap(Modifier.fillMaxSize(), interactive = false, follow = true)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to palette.bg.copy(alpha = 0.85f),
                    0.25f to Color.Transparent,
                    0.55f to Color.Transparent,
                    1f to palette.bg.copy(alpha = 0.92f),
                )
            )
        )
    }
}

/** Full Map tab on OpenStreetMap (used when there is no Google Maps key). */
@Composable
fun OsmMapScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val health by Gps.health.collectAsState()
    val nav by NavWatcher.instruction.collectAsState()
    val settings by BalenoApp.repo.settings.collectAsState()
    val palette = LocalPalette.current
    val control = remember { OsmControl() }

    var follow by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var dest by remember { mutableStateOf<Geo.Place?>(null) }
    var searching by remember { mutableStateOf(false) }

    fun search() {
        val q = query.trim()
        if (q.isEmpty() || searching) return
        searching = true
        scope.launch {
            val place = Geo.search(context, q)
            searching = false
            if (place == null) {
                Toast.makeText(context, "Not found. Opening Google Maps search…", Toast.LENGTH_SHORT).show()
                searchNearby(context, q)
            } else {
                dest = place
                follow = false
                control.goTo(place.lat, place.lon, 15.0)
            }
        }
    }

    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))) {
        OsmMap(
            Modifier.fillMaxSize(),
            interactive = true,
            follow = follow,
            destination = dest?.let { GeoPoint(it.lat, it.lon) },
            control = control,
            onUserGesture = { follow = false },
        )

        Column(Modifier.align(Alignment.TopStart).padding(14.dp).width(400.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var typing by remember { mutableStateOf(false) }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; typing = true },
                placeholder = { Text(if (searching) "Searching…" else "Search a place or address") },
                singleLine = true,
                trailingIcon = { IconButton(onClick = { typing = false; search() }) { Icon(Icons.Filled.Search, contentDescription = "Search") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { typing = false; search() }),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.glassTop),
            )
            // Place suggestions as you type (near you first).
            val places by androidx.compose.runtime.produceState(emptyList<Geo.Place>(), query, typing) {
                value = emptyList()
                if (typing && query.trim().length >= 3) {
                    kotlinx.coroutines.delay(400)
                    value = com.baleno.companion.util.Suggest.places(query, health.lat, health.lon)
                }
            }
            SuggestionList(
                items = if (typing) places else emptyList(),
                label = { it.name },
                icon = { Icons.Filled.Place },
            ) { place ->
                typing = false
                query = place.name.substringBefore(',')
                dest = place
                follow = false
                control.goTo(place.lat, place.lon, 15.0)
            }
            nav?.let { n ->
                TurnCard(n.distance, n.instruction, n.eta, n.appName, n.arrow) { runCatching { n.open?.send() } }
            }
        }

        Column(Modifier.align(Alignment.CenterEnd).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MapFab(Icons.Filled.MyLocation, active = follow) {
                follow = true
                val lat = health.lat
                val lon = health.lon
                if (lat != null && lon != null) control.goTo(lat, lon, 16.0)
            }
            MapFab(Icons.Filled.Add) { control.zoomIn() }
            MapFab(Icons.Filled.Remove) { control.zoomOut() }
        }

        Box(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 26.dp).fillMaxWidth(0.62f)) {
            val d = dest
            if (d != null) {
                Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            BoardLabel("DESTINATION")
                            Text(d.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { dest = null }) { Icon(Icons.Filled.Close, contentDescription = "Clear") }
                    }
                    BigButton("Navigate", Icons.Filled.Navigation, Modifier.fillMaxWidth()) {
                        startSafely(context, mapsIntent(context, Uri.parse("google.navigation:q=${d.lat},${d.lon}")))
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickChip("Home", Icons.Filled.Home) { navigateTo(context, settings.homeAddress, "Home") }
                    QuickChip("Work", Icons.Filled.Work) { navigateTo(context, settings.workAddress, "Work") }
                    QuickChip("Petrol", Icons.Filled.LocalGasStation) { searchNearby(context, "petrol pump") }
                    QuickChip("Google Maps", Icons.Filled.Map) { openMapsApp(context) }
                }
            }
        }
    }
}
