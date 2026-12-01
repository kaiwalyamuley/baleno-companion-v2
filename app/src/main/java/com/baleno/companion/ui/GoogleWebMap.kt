package com.baleno.companion.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.baleno.companion.tracking.Gps

private const val MAPS_HOME = "https://www.google.com/maps"

/**
 * Google Maps inside the app without an API key: the Google Maps website in a web view.
 * Search, directions, traffic and your location all work; turn-by-turn voice guidance needs the
 * Google Maps app (the "Navigate" buttons elsewhere open it).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleWebMap() {
    val context = LocalContext.current
    val web = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.setGeolocationEnabled(true)
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            webChromeClient = object : WebChromeClient() {
                // The app already holds location permission; share it with the map page.
                override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
                    callback?.invoke(origin, true, false)
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url
                    return when (url.scheme) {
                        "http", "https" -> false
                        // "Open in app" / navigation links: hand them to the Google Maps app if installed.
                        "intent", "google.navigation", "geo" -> {
                            runCatching {
                                val i = if (url.scheme == "intent") Intent.parseUri(url.toString(), Intent.URI_INTENT_SCHEME)
                                else Intent(Intent.ACTION_VIEW, url)
                                i.addCategory(Intent.CATEGORY_BROWSABLE).setComponent(null).selector = null
                                context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                            true
                        }
                        else -> true
                    }
                }
            }
            val h = Gps.health.value
            val start = if (h.lat != null && h.lon != null) "$MAPS_HOME/@${h.lat},${h.lon},15z" else MAPS_HOME
            loadUrl(start)
        }
    }
    DisposableEffect(Unit) {
        web.onResume()
        onDispose { web.onPause() }
    }
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))) {
        AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.BottomEnd).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MapFab(Icons.AutoMirrored.Filled.ArrowBack) { if (web.canGoBack()) web.goBack() }
            MapFab(Icons.Filled.MyLocation) {
                val h = Gps.health.value
                web.loadUrl(if (h.lat != null && h.lon != null) "$MAPS_HOME/@${h.lat},${h.lon},16z" else MAPS_HOME)
            }
            MapFab(Icons.Filled.Refresh) { web.reload() }
        }
    }
}
