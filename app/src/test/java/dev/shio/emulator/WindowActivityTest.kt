package dev.shio.emulator

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "th-rTH")
class WindowActivityTest {
    private fun View.findLabel(text: String): TextView? {
        if (this is TextView && this.text.toString() == text) return this
        if (this is ViewGroup) for (i in 0 until childCount)
            getChildAt(i).findLabel(text)?.let { return it }
        return null
    }

    @Test fun launchFromHomeAndUseCalculator() {
        val host = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = host.get()
        home.window.decorView.findLabel(home.getString(R.string.calc))!!.performClick()
        val intent = shadowOf(home).nextStartedActivity
        assertEquals("Calc.exe", intent.getStringExtra("name"))
        val app = Robolectric.buildActivity(WindowActivity::class.java, intent).setup()
        val root = app.get().window.decorView
        root.findViewWithTag<EditText>(101).setText("23")
        root.findViewWithTag<EditText>(102).setText("4")
        root.findViewWithTag<View>(203).performClick()
        assertEquals("92", root.findViewWithTag<TextView>(103).text.toString())
        root.findViewWithTag<View>(2).performClick()
        assertTrue(app.get().isFinishing)
        app.pause().stop().destroy()
        host.pause().stop().destroy()
    }

    @Test fun externalFileAndUtf8Picker() {
        val bytes = java.io.File("src/main/assets/Notes.exe").readBytes()
        val intent = Intent().putExtra("name", "renamed.exe").putExtra("image", bytes)
        val app = Robolectric.buildActivity(WindowActivity::class.java, intent).setup()
        val root = app.get().window.decorView
        root.findViewWithTag<EditText>(101).setText("สวัสดี")
        root.findViewWithTag<View>(201).performClick()
        assertEquals("6", root.findViewWithTag<TextView>(103).text.toString())
        root.findLabel("บันทึก TXT")!!.performClick()
        val picker = shadowOf(app.get()).nextStartedActivityForResult.intent
        assertEquals("text/plain", picker.type)
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.action)
        app.pause().stop().destroy()
    }
}
