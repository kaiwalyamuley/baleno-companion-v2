package com.baleno.companion.ui

import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.baleno.companion.BalenoApp
import com.baleno.companion.BuildConfig
import com.baleno.companion.media.NavWatcher
import com.baleno.companion.tracking.Gps
import com.baleno.companion.tracking.Live
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** Dark map style used at night (matches the cockpit theme). */
private const val NIGHT_MAP_STYLE = """
[{"elementType":"geometry","stylers":[{"color":"#1b212b"}]},
 {"elementType":"labels.text.fill","stylers":[{"color":"#8b95a5"}]},
 {"elementType":"labels.text.stroke","stylers":[{"color":"#0b0f14"}]},
 {"featureType":"road","elementType":"geometry","stylers":[{"color":"#2b3340"}]},
 {"featureType":"road.arterial","elementType":"geometry","stylers":[{"color":"#333c4b"}]},
 {"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"#4a3a35"}]},
 {"featureType":"water","elementType":"geometry","stylers":[{"color":"#0d1524"}]},
 {"featureType":"poi","elementType":"geometry","stylers":[{"color":"#1f2733"}]},
 {"featureType":"poi.park","elementType":"geometry","stylers":[{"color":"#17241d"}]},
 {"featureType":"transit","stylers":[{"visibility":"off"}]}]
"""

private val INDIA = LatLng(20.59, 78.96)

private fun followCamera(lat: Double, lon: Double, bearing: Float?, zoom: Float) =
    CameraUpdateFactory.newCameraPosition(
        CameraPosition.Builder()
            .target(LatLng(lat, lon))
            .zoom(zoom)
            .bearing(bearing ?: 0f)
            .tilt(if (bearing != null) 50f else 0f)
            .build()
    )

@Composable
private fun rememberStartCamera(): CameraPositionState {
    val h = Gps.health.value
    val lat = h.lat
    val lon = h.lon
    return rememberCameraPositionState {
        position = if (lat != null && lon != null) CameraPosition.fromLatLngZoom(LatLng(lat, lon), 15f)
        else CameraPosition.fromLatLngZoom(INDIA, 4.5f)
    }
}

/** Small non-interactive live map behind the Home navigation board. */
@Composable
fun LiveMiniMap(modifier: Modifier = Modifier) {
    val health by Gps.health.collectAsState()
    val live by Live.status.collectAsState()
    val palette = LocalPalette.current
    val hasPermission = rememberLocationPermission()
    val camera = rememberStartCamera()
    val lat = health.lat
    val lon = health.lon
    LaunchedEffect(lat, lon, live.bearing) {
        if (lat != null && lon != null) runCatching { camera.animate(followCamera(lat, lon, live.bearing, 16f), 900) }
    }
    Box(modifier) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = camera,
            properties = MapProperties(
                isMyLocationEnabled = hasPermission,
                isTrafficEnabled = true,
                mapStyleOptions = if (palette.dark) MapStyleOptions(NIGHT_MAP_STYLE) else null,
            ),
            uiSettings = MapUiSettings(
                compassEnabled = false, myLocationButtonEnabled = false, zoomControlsEnabled = false,
                mapToolbarEnabled = false, scrollGesturesEnabled = false, zoomGesturesEnabled = false,
                rotationGesturesEnabled = false, tiltGesturesEnabled = false, indoorLevelPickerEnabled = false,
            ),
        )
        // Fade top and bottom into the panel so text and buttons stay readable.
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

/** Full-screen in-app map. */
@Composable
fun MapScreen() {
    val engine = BalenoApp.repo.settings.collectAsState().value.mapEngine
    when {
        // Google Maps website inside the app: no API key or billing needed.
        engine == "web" -> { GoogleWebMap(); return }
        // No Google key (e.g. billing couldn't be set up), or OSM chosen: OpenStreetMap.
        engine == "osm" || !BuildConfig.HAS_MAPS_KEY -> { OsmMapScreen(); return }
    }
    GoogleSdkMapScreen()
}

@Composable
private fun GoogleSdkMapScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val health by Gps.health.collectAsState()
    val live by Live.status.collectAsState()
    val nav by NavWatcher.instruction.collectAsState()
    val settings by BalenoApp.repo.settings.collectAsState()
    val palette = LocalPalette.current
    val hasPermission = rememberLocationPermission()
    val camera = rememberStartCamera()

    var follow by rememberSaveable { mutableStateOf(true) }
    var traffic by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var dest by remember { mutableStateOf<LatLng?>(null) }
    var destName by remember { mutableStateOf("") }

    val lat = health.lat
    val lon = health.lon
    LaunchedEffect(lat, lon, live.bearing, follow) {
        if (follow && lat != null && lon != null) runCatching { camera.animate(followCamera(lat, lon, live.bearing, 17f), 800) }
    }
    // Dragging the map stops following until you tap "my location".
    LaunchedEffect(camera.isMoving) {
        if (camera.isMoving && camera.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE) follow = false
    }

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        scope.launch {
            val found = geocode(context, q)
            if (found == null) {
                Toast.makeText(context, "Opening Google Maps search…", Toast.LENGTH_SHORT).show()
                searchNearby(context, q)
            } else {
                dest = found.first
                destName = found.second
                follow = false
                runCatching { camera.animate(CameraUpdateFactory.newLatLngZoom(found.first, 15f), 900) }
            }
        }
    }

    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = camera,
            properties = MapProperties(
                isMyLocationEnabled = hasPermission,
                isTrafficEnabled = traffic,
                mapStyleOptions = if (palette.dark) MapStyleOptions(NIGHT_MAP_STYLE) else null,
            ),
            uiSettings = MapUiSettings(myLocationButtonEnabled = false, zoomControlsEnabled = false, mapToolbarEnabled = false),
        ) {
            dest?.let { d -> Marker(state = remember(d) { MarkerState(d) }, title = destName) }
        }

        // Search + turn-by-turn
        Column(Modifier.align(Alignment.TopStart).padding(14.dp).width(400.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var typing by remember { mutableStateOf(false) }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; typing = true },
                placeholder = { Text("Search a place or address") },
                singleLine = true,
                trailingIcon = { IconButton(onClick = { typing = false; search() }) { Icon(Icons.Filled.Search, contentDescription = "Search") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { typing = false; search() }),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.glassTop),
            )
            val places by androidx.compose.runtime.produceState(emptyList<com.baleno.companion.util.Geo.Place>(), query, typing) {
                value = emptyList()
                if (typing && query.trim().length >= 3) {
                    kotlinx.coroutines.delay(400)
                    value = com.baleno.companion.util.Suggest.places(query, health.lat, health.lon)
                }
            }
            SuggestionList(
                items = if (typing) places else emptyList(),
                label = { it.name },
                icon = { androidx.compose.material.icons.Icons.Filled.Search },
            ) { place ->
                typing = false
                query = place.name.substringBefore(',')
                dest = LatLng(place.lat, place.lon)
                destName = place.name
                follow = false
                scope.launch { runCatching { camera.animate(CameraUpdateFactory.newLatLngZoom(LatLng(place.lat, place.lon), 15f), 900) } }
            }
            nav?.let { n ->
                TurnCard(n.distance, n.instruction, n.eta, n.appName, n.arrow) { openNavigation(context, n) }
            }
        }

        // Map controls
        Column(Modifier.align(Alignment.CenterEnd).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MapFab(Icons.Filled.MyLocation, active = follow) { follow = true }
            MapFab(Icons.Filled.Traffic, active = traffic) { traffic = !traffic }
            MapFab(Icons.Filled.Add) { scope.launch { runCatching { camera.animate(CameraUpdateFactory.zoomIn(), 300) } } }
            MapFab(Icons.Filled.Remove) { scope.launch { runCatching { camera.animate(CameraUpdateFactory.zoomOut(), 300) } } }
        }

        // Bottom: destination card or quick destinations
        Box(Modifier.align(Alignment.BottomStart).padding(14.dp).fillMaxWidth(0.62f)) {
            val d = dest
            if (d != null) {
                Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            BoardLabel("DESTINATION")
                            Text(destName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { dest = null }) { Icon(Icons.Filled.Close, contentDescription = "Clear") }
                    }
                    BigButton("Navigate", Icons.Filled.Navigation, Modifier.fillMaxWidth()) {
                        startSafely(context, mapsIntent(context, Uri.parse("google.navigation:q=${d.latitude},${d.longitude}")))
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

@Composable
fun MapFab(icon: ImageVector, active: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier
            .pressable(onClick)
            .size(52.dp)
            .clip(CircleShape)
            .then(if (active) Modifier.background(AccentBrush) else Modifier.background(p.glassTop))
            .border(1.dp, GlassBorder, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (active) com.baleno.companion.ui.theme.OnAccent else p.text, modifier = Modifier.size(24.dp))
    }
}

@Composable
fun QuickChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .pressable(onClick)
            .clip(RoundedCornerShape(16.dp))
            .background(LocalPalette.current.glassTop)
            .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = com.baleno.companion.ui.theme.Accent2, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

private suspend fun geocode(context: Context, query: String): Pair<LatLng, String>? = withContext(Dispatchers.IO) {
    if (!Geocoder.isPresent()) return@withContext null
    runCatching {
        @Suppress("DEPRECATION")
        Geocoder(context).getFromLocationName(query, 1)?.firstOrNull()?.let { a ->
            LatLng(a.latitude, a.longitude) to (a.getAddressLine(0) ?: query)
        }
    }.getOrNull()
}

/** Google Maps setup steps (kept for when billing works; reachable from Settings). */
@Composable
fun MapSetup() {
    val context = LocalContext.current
    val sha1 = remember { signingSha1(context) }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Panel(Modifier.weight(1.4f).verticalScroll(rememberScrollState()), spacing = 10.dp) {
            Text("Set up Google Maps", style = MaterialTheme.typography.headlineSmall)
            Text(
                "The in-app map needs your own free Google Maps API key. Google needs a billing account on the project, " +
                    "but map views in Android apps are currently free.",
                color = Muted,
            )
            Text(
                "No key yet? Settings → Map: choose \"Google (web)\" for Google Maps in the app right now. " +
                    "Full step-by-step guide: kaiwalyamuley.github.io/baleno-companion/maps-setup.html",
                style = MaterialTheme.typography.labelMedium, color = com.baleno.companion.ui.theme.Accent2,
            )
            SetupStep(
                "0",
                "Billing first (fixes OR_BACR2_59): console.cloud.google.com/billing → Create account → Individual, " +
                    "address exactly as on the card. Use a Visa/Mastercard credit card with online + international/recurring " +
                    "payments switched on in your bank app. If it still fails, open Billing → Support and send the error code.",
            )
            SetupStep("1", "Create a project (e.g. \"Baleno\"), link it to the billing account, then APIs & Services → Library → enable \"Maps SDK for Android\".")
            SetupStep("2", "Go to APIs & Services → Credentials → Create credentials → API key.")
            SetupStep(
                "3",
                "Restrict the key: Application restrictions → Android apps → Add → package name " +
                    "com.baleno.companion and this SHA-1 fingerprint:\n${sha1 ?: "(couldn't read)"}",
            )
            SetupStep(
                "4",
                "On GitHub: your baleno-companion repo → Settings → Secrets and variables → Actions → " +
                    "New repository secret. Name: MAPS_API_KEY, value: your key.",
            )
            SetupStep("5", "Run the \"Build APK\" workflow again (Actions tab), or wait for the next update. Then reinstall from the download page.")
        }
        Panel(Modifier.weight(1f), spacing = 12.dp) {
            BoardLabel("MEANWHILE")
            Text("Google Maps app, Home/Work/Petrol shortcuts and turn-by-turn on the Home board all work without a key.", color = Muted)
            BigButton("Open Google Maps", Icons.Filled.Map, Modifier.fillMaxWidth()) { openMapsApp(context) }
            OutlinedButton(onClick = { searchNearby(context, "petrol pump") }, modifier = Modifier.fillMaxWidth()) { Text("Petrol pumps nearby") }
        }
    }
}

@Composable
private fun SetupStep(n: String, text: String) {
    Row {
        Box(Modifier.size(28.dp).clip(CircleShape).background(AccentBrush), contentAlignment = Alignment.Center) {
            Text(n, color = com.baleno.companion.ui.theme.OnAccent, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 3.dp))
    }
}

/** SHA-1 of the certificate this APK is signed with (public; used to restrict the Maps key). */
@Suppress("DEPRECATION")
fun signingSha1(context: Context): String? = runCatching {
    val pm = context.packageManager
    val sig = if (Build.VERSION.SDK_INT >= 28) {
        pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.firstOrNull()
    } else {
        pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
    } ?: return@runCatching null
    MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString(":") { "%02X".format(it) }
}.getOrNull()
