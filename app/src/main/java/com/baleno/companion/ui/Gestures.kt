package com.baleno.companion.ui

import android.content.Context
import android.media.AudioManager
import android.widget.Toast
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/**
 * Two-finger vertical swipe anywhere on the area: up → [onUp], down → [onDown]. One-finger touches
 * pass through untouched (taps, tab swipes, sliders keep working).
 */
fun Modifier.twoFingerSwipe(onUp: () -> Unit, onDown: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var startY: Float? = null
        var fired = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            if (pressed.size >= 2) {
                val y = pressed.map { it.position.y }.average().toFloat()
                val start = startY ?: y.also { startY = it }
                val dy = y - start
                if (!fired && abs(dy) > 90f) {
                    fired = true
                    if (dy < 0) onUp() else onDown()
                }
                pressed.forEach { it.consume() }
            }
        }
    }
}

object GestureActions {
    fun volumeUp(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        repeat(2) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0) }
        if (am.isStreamMute(AudioManager.STREAM_MUSIC)) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        Toast.makeText(context, "Volume ${am.getStreamVolume(AudioManager.STREAM_MUSIC)}", Toast.LENGTH_SHORT).show()
    }

    fun toggleMute(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0)
        Toast.makeText(context, if (am.isStreamMute(AudioManager.STREAM_MUSIC)) "Muted" else "Unmuted", Toast.LENGTH_SHORT).show()
    }
}
