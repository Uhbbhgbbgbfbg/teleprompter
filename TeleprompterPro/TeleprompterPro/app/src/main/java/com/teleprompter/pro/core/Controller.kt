package com.teleprompter.pro.core

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.teleprompter.pro.data.ScrollMode
import kotlinx.coroutines.flow.MutableSharedFlow

enum class RemoteCmd { TOGGLE, FASTER, SLOWER, BACK, FORWARD, RESET }

/** Ses tuşları, Bluetooth klavye/kumanda ve sunum kumandalarından gelen komutlar. */
object RemoteBus {
    val events = MutableSharedFlow<RemoteCmd>(extraBufferCapacity = 16)

    @Volatile
    var active = false

    fun handleKey(code: Int): Boolean {
        if (!active) return false
        val cmd = when (code) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_DPAD_UP -> RemoteCmd.FASTER
            KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_DPAD_DOWN -> RemoteCmd.SLOWER
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> RemoteCmd.TOGGLE
            KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MEDIA_NEXT -> RemoteCmd.FORWARD
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> RemoteCmd.BACK
            KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MOVE_HOME -> RemoteCmd.RESET
            else -> return false
        }
        return events.tryEmit(cmd)
    }
}

class PrompterController(initialWpm: Int, initialMode: ScrollMode) {
    var playing by mutableStateOf(false)
    var wpm by mutableIntStateOf(initialWpm)
    var mode by mutableStateOf(initialMode)
    var voiceIndex by mutableIntStateOf(0)
    var status by mutableStateOf("")
    var resetTick by mutableIntStateOf(0)
    var jumpTick by mutableIntStateOf(0)
    var jumpDir = 0
    var carry = 0f

    fun toggle() { playing = !playing }
    fun faster(d: Int = 10) { wpm = (wpm + d).coerceIn(20, 600) }
    fun slower(d: Int = 10) = faster(-d)

    fun reset() {
        playing = false
        voiceIndex = 0
        carry = 0f
        resetTick++
    }

    fun jump(dir: Int) {
        jumpDir = dir
        jumpTick++
    }

    fun handle(c: RemoteCmd) {
        when (c) {
            RemoteCmd.TOGGLE -> toggle()
            RemoteCmd.FASTER -> faster()
            RemoteCmd.SLOWER -> slower()
            RemoteCmd.BACK -> jump(-1)
            RemoteCmd.FORWARD -> jump(1)
            RemoteCmd.RESET -> reset()
        }
    }
}
