package com.baleno.phonelink

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/** Baleno Cloud web app: live location, trips, fuel and service, signed in with your account. */
const val CLOUD_URL = "https://kaiwalyamuley.github.io/baleno-companion/cloud/"

/** Two tabs: Car (cloud) and Link (Bluetooth notifications to the head unit). */
@Composable
fun Root() {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().background(Color(0xFF07090D))) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> CarTab()
                1 -> AlertsTab()
                else -> LinkScreen()
            }
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF0B0F14)).navigationBarsPadding()) {
            listOf("Car", "Alerts", "Phone Link").forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).clickable { tab = i }.padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, fontSize = 15.sp, fontWeight = if (tab == i) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (tab == i) Color(0xFF4FC3F7) else Color(0xFF8A93A3),
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CarTab() {
    val context = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    BackHandler(enabled = canGoBack) { web?.goBack() }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(0xFF0B0F14.toInt())
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true      // keeps you signed in
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val host = request.url.host.orEmpty()
                        // The web app stays here; Google Maps directions and other links open in their own apps.
                        if (host == "kaiwalyamuley.github.io" || host.endsWith(".supabase.co")) return false
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(request.url.toString()))) }
                        return true
                    }
                    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                        canGoBack = view.canGoBack()
                    }
                }
                loadUrl(CLOUD_URL)
                web = this
            }
        },
    )
}
