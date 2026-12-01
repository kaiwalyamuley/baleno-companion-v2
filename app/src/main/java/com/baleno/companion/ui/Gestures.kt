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
 * Two-finger gestures anywhere on the area:
 *  swipe up / down / left / right, a two-finger tap, and a three-finger tap.
 * One-finger touches pass through untouched (taps, tab swipes, sliders keep working).
 */
fun Modifier.multiFingerGestures(
    onUp: () -> Unit,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onTwoFingerTap: () -> Unit,
    onThreeFingerTap: () -> Unit,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var startX: Float? = null
        var startY: Float? = null
        var fired = false
        var maxFingers = 1
        var moved = false
        val t0 = System.currentTimeMillis()
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            maxFingers = maxOf(maxFingers, pressed.size)
            if (pressed.size >= 2) {
                val x = pressed.map { it.position.x }.average().toFloat()
                val y = pressed.map { it.position.y }.average().toFloat()
                val sx = startX ?: x.also { startX = it }
                val sy = startY ?: y.also { startY = it }
                val dx = x - sx
                val dy = y - sy
                if (abs(dx) > 25f || abs(dy) > 25f) moved = true
                if (!fired && (abs(dx) > 110f || abs(dy) > 90f)) {
                    fired = true
                    if (abs(dy) >= abs(dx)) { if (dy < 0) onUp() else onDown() }
                    else { if (dx < 0) onLeft() else onRight() }
                }
                pressed.forEach { it.consume() }
            }
        }
        // Quick tap with several fingers and no movement.
        if (!fired && !moved && System.currentTimeMillis() - t0 < 400) {
            when {
                maxFingers >= 3 -> onThreeFingerTap()
                maxFingers == 2 -> onTwoFingerTap()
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
