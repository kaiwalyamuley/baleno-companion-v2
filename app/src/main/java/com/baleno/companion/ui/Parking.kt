package com.baleno.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.baleno.companion.ui.theme.Muted
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import java.util.Locale

/** Google Maps link for a spot; opens in Maps on any phone. */
fun parkingLink(lat: Double, lon: Double): String =
    "https://maps.google.com/?q=%.6f,%.6f".format(Locale.US, lat, lon)

/** Black-on-white QR code drawn directly (no bitmap). */
@Composable
fun QrCode(text: String, size: Dp, modifier: Modifier = Modifier) {
    val matrix: BitMatrix? = remember(text) {
        runCatching { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 1)) }.getOrNull()
    }
    Canvas(modifier.size(size).clip(RoundedCornerShape(8.dp)).background(Color.White)) {
        val m = matrix ?: return@Canvas
        val cell = this.size.minDimension / m.width
        for (y in 0 until m.height) for (x in 0 until m.width) {
            if (m[x, y]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}

/** "Scan with your phone to find the car later". */
@Composable
fun ParkingCard(lat: Double, lon: Double, title: String, modifier: Modifier = Modifier, qr: Dp = 88.dp) {
    Panel(modifier, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QrCode(parkingLink(lat, lon), qr)
            Spacer(Modifier.width(14.dp))
            Column {
                BoardLabel("WHERE I PARKED")
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text("Scan with your phone camera: it opens this spot in Google Maps.", style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}
