package dev.shio.emulator

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.fakes.BaseCursor
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    private fun View.findText(value: String): TextView? {
        if (this is TextView && text.toString() == value) return this
        if (this is ViewGroup) for (i in 0 until childCount) {
            getChildAt(i).findText(value)?.let { return it }
        }
        return null
    }

    @Test @Config(sdk = [35], qualifiers = "th-rTH")
    fun nightRelayRoutesAreSeparate() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        try {
            for (gl in listOf(true, false)) {
                val title = if (gl) R.string.relay_gl else R.string.relay
                activity.window.decorView.findText(activity.getString(title))!!.performClick()
                val intent = shadowOf(activity).nextStartedActivity
                assertEquals(WineActivity::class.java.name, intent.component!!.className)
                assertTrue(intent.getBooleanExtra("demo", false))
                assertEquals(gl, intent.getBooleanExtra("gl", false))
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test @Config(sdk = [35], qualifiers = "th-rTH")
    fun thaiDemoAndPicker() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.window.decorView
        try {
            assertEquals("ลองทดสอบ CPU", activity.getString(R.string.demo))
            root.findText("ลองทดสอบ CPU")!!.performClick()
            val expected = activity.getString(R.string.done, 55, 33)
            val deadline = System.nanoTime() + 5_000_000_000L
            while (root.findText(expected) == null && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
            assertNotNull(root.findText(expected))
            assertNotNull(root.findText(activity.getString(R.string.done, 720, 21)))
            root.findText(activity.getString(R.string.export))!!.performClick()
            val export = shadowOf(activity).nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, export.action)
            assertEquals("application/zip", export.type)
            root.findText("เลือกไฟล์ .exe")!!.performClick()
            val request = shadowOf(activity).nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, request.action)
            assertTrue(request.hasCategory(Intent.CATEGORY_OPENABLE))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test @Config(sdk = [35], qualifiers = "th-rTH")
    fun importDocumentPreservesExeAndOffersGpuOptIn() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val file = File("../tools/d3d9/SunCatcher-x86_64.exe")
        val uri = Uri.parse("content://shio.test/document/SunCatcher.exe")
        val shadow = shadowOf(activity)
        try {
            val resolver = shadowOf(activity.contentResolver)
            resolver.registerInputStreamSupplier(uri) { file.inputStream() }
            resolver.setCursor(uri, object : BaseCursor() {
                override fun moveToFirst() = true
                override fun close() {}
                override fun getString(columnIndex: Int) = "SunCatcher.exe"
            })
            activity.window.decorView.findText(activity.getString(R.string.add_game))!!.performClick()
            val request = shadow.nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, request.action)
            assertEquals("*/*", request.type)
            shadow.receiveResult(request, Activity.RESULT_OK, Intent().setData(uri))
            val deadline = System.nanoTime() + 5_000_000_000L
            var launch: Intent? = null
            while (launch == null && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                launch = shadow.nextStartedActivity?.takeUnless { it.action == Intent.ACTION_OPEN_DOCUMENT }
                if (launch == null) Thread.sleep(10)
            }
            val intent = requireNotNull(launch)
            assertEquals(WineActivity::class.java.name, intent.component!!.className)
            assertEquals("SunCatcher.exe", intent.getStringExtra("entry"))
            val id = requireNotNull(intent.getStringExtra("gameId"))
            val games = GameStore(activity.noBackupFilesDir)
            val copy = File(games.folder(id, "SunCatcher.exe"), "SunCatcher.exe")
            assertArrayEquals(file.readBytes(), copy.readBytes())
            val wine = Robolectric.buildActivity(WineActivity::class.java, intent).setup()
            try {
                val dialog = ShadowAlertDialog.getLatestAlertDialog()
                val option = dialog.window!!.decorView.findText(activity.getString(R.string.gpu_option)) as CheckBox
                assertFalse(option.isChecked)
                option.performClick()
                assertTrue(option.isChecked)
                dialog.cancel()
            } finally {
                wine.pause().stop().destroy()
                games.remove(id)
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
