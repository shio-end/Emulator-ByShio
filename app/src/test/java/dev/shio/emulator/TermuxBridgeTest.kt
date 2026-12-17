package dev.shio.emulator

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TermuxBridgeTest {
    @Test fun explicitTargetAndPrivateTicket() {
        val controller = Robolectric.buildActivity(WineActivity::class.java).setup()
        val app = controller.get()
        val request = TermuxBridge.request(app, "start", "1111:secret")
        assertEquals("com.termux.app.RunCommandService", request.component!!.className)
        assertEquals("com.termux.RUN_COMMAND", request.action)
        assertEquals("1111:secret\n", request.getStringExtra("com.termux.RUN_COMMAND_STDIN"))
        val args = request.getStringArrayExtra("com.termux.RUN_COMMAND_ARGUMENTS")!!
        assertEquals("start", args[3])
        assertFalse(args.any { it.contains("1111:secret") })
        assertTrue(args.last().contains("127.0.0.1"))
        val setup = TermuxBridge.request(app, "setup")
        val callback = setup.getParcelableExtra("com.termux.RUN_COMMAND_PENDING_INTENT", PendingIntent::class.java)!!
        val result = Intent(shadowOf(callback).savedIntent)
        result.putExtra("result", Bundle().apply {
            putInt("err", -1)
            putInt("exitCode", 0)
            putString("stdout", "SHIO_RUNTIME_INSTALLED")
        })
        val prefs = app.getSharedPreferences(TermuxBridge.PREFS, 0)
        TermuxResult().onReceive(app, result)
        assertEquals(0, prefs.getInt("setup.result", -1))
        TermuxBridge.request(app, "setup")
        TermuxResult().onReceive(app, result)
        assertFalse(prefs.contains("setup.result"))
        controller.pause().stop().destroy()
    }

    @Test fun requireBothTermuxAndShellSuccessAndSetupMarker() {
        val controller = Robolectric.buildActivity(WineActivity::class.java).setup()
        val app = controller.get()
        val prefs = app.getSharedPreferences(TermuxBridge.PREFS, 0)
        fun receive(err: Int?, code: Int, stdout: String = "SHIO_RUNTIME_INSTALLED"): Int {
            val setup = TermuxBridge.request(app, "setup")
            val callback = setup.getParcelableExtra("com.termux.RUN_COMMAND_PENDING_INTENT", PendingIntent::class.java)!!
            val result = Intent(shadowOf(callback).savedIntent)
            result.putExtra("result", Bundle().apply {
                if (err != null) putInt("err", err)
                putInt("exitCode", code)
                putString("stdout", stdout)
            })
            TermuxResult().onReceive(app, result)
            assertTrue(prefs.contains("setup.result"))
            return prefs.getInt("setup.result", 0)
        }
        assertEquals(-1, receive(0, 0))
        assertEquals(-1, receive(2, 0))
        assertEquals(-1, receive(null, 0))
        assertEquals(42, receive(-1, 42))
        assertEquals(-1, receive(-1, 0, "partial install"))
        assertEquals(0, receive(-1, 0))
        controller.pause().stop().destroy()
    }
}
