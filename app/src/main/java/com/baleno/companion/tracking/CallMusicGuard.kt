package com.baleno.companion.tracking

import android.content.Context
import android.media.AudioManager
import android.util.Log
import android.view.KeyEvent
import com.baleno.companion.media.NowPlaying
import com.baleno.companion.phone.PhoneLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Pauses music when a call is answered and resumes it after you hang up.
 *
 * A call is detected from either: the head unit's audio mode (Bluetooth hands-free calls put it
 * "in call"), or Phone Link showing an active call (a call notification with a hang-up button).
 * Music is resumed only if this guard paused it, so a song you stopped yourself stays stopped.
 */
object CallMusicGuard {
    private const val TAG = "CallMusicGuard"
    @Volatile private var started = false
    private var pausedByUs = false

    fun start(context: Context, scope: CoroutineScope) {
        if (started) return
        started = true
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        scope.launch {
            var inCall = false
            while (isActive) {
                val now = callActive(am)
                if (now && !inCall) {
                    inCall = true
                    if (am.isMusicActive) {
                        pause(am)
                        pausedByUs = true
                        Log.i(TAG, "Call answered: music paused")
                    }
                } else if (!now && inCall) {
                    inCall = false
                    if (pausedByUs) {
                        delay(1_500)   // let the phone audio route back first
                        play(am)
                        pausedByUs = false
                        Log.i(TAG, "Call ended: music resumed")
                    }
                }
                delay(800)
            }
        }
    }

    private fun callActive(am: AudioManager): Boolean {
        val mode = runCatching { am.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) return true
        // Phone Link: an ongoing call notification whose buttons are "hang up" (answered), not "answer" (ringing).
        return PhoneLink.notifications.value.any { n ->
            n.category == "call" && n.ongoing &&
                n.actions.any { it.contains("hang", true) || it.contains("end", true) } &&
                n.actions.none { it.contains("answer", true) || it.contains("accept", true) }
        }
    }

    private fun pause(am: AudioManager) {
        val c = NowPlaying.anyController()
        if (c != null && runCatching { c.transportControls.pause() }.isSuccess) return
        key(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
    }

    private fun play(am: AudioManager) {
        val c = NowPlaying.anyController()
        if (c != null && runCatching { c.transportControls.play() }.isSuccess) return
        key(am, KeyEvent.KEYCODE_MEDIA_PLAY)
    }

    private fun key(am: AudioManager, code: Int) = runCatching {
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}
