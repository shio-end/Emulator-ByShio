package dev.shio.emulator

import android.app.Activity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GamePadTest {
    @Test fun multiTouchCancelAndHardware() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        val events = mutableListOf<String>()
        val pad = GamePad(activity.get(), true, { events.add(it) }, {}, {})
        val buttons = pad.getChildAt(1) as ViewGroup
        fun press(index: Int, action: Int) {
            val event = MotionEvent.obtain(0, 0, action, 1f, 1f, 0)
            buttons.getChildAt(index).dispatchTouchEvent(event)
            event.recycle()
        }
        fun keys(): Set<String> {
            val array = JSONObject(events.last()).getJSONArray("keys")
            return (0 until array.length()).map { array.getString(it) }.toSet()
        }
        press(0, MotionEvent.ACTION_DOWN)
        press(2, MotionEvent.ACTION_DOWN)
        assertEquals(setOf("Left", "space"), keys())
        pad.hardware(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SPACE))
        press(2, MotionEvent.ACTION_UP)
        assertEquals(setOf("Left", "space"), keys())
        press(0, MotionEvent.ACTION_CANCEL)
        assertEquals(setOf("space"), keys())
        pad.hardware(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SPACE))
        assertTrue(keys().isEmpty())
        press(1, MotionEvent.ACTION_DOWN)
        pad.release()
        assertTrue(keys().isEmpty())
        assertFalse(pad.hardware(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)))
        activity.pause().stop().destroy()
    }
}
