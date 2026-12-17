package dev.shio.emulator

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.UUID

internal object TermuxBridge {
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"
    const val PACKAGE = "com.termux"
    const val ACTION = "com.termux.RUN_COMMAND"
    const val PREFS = "wine-jobs"
    const val SETUP = "setup"
    const val RUN = "start"

    // Termux documents absolute paths in its own installation, not Shio filesDir.
    @android.annotation.SuppressLint("SdCardPath")
    fun request(context: Context, mode: String, ticket: String? = null): Intent {
        require(mode == SETUP || mode == RUN)
        require((mode == SETUP) == (ticket == null))
        fun asset(name: String) = context.assets.open("runtime/$name").bufferedReader().use { it.readText() }
        val id = UUID.randomUUID().toString()
        val callback = Intent(context, TermuxResult::class.java).setAction(id).putExtra("job", mode)
        val flags = PendingIntent.FLAG_ONE_SHOT or
            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val result = PendingIntent.getBroadcast(context, 0, callback, flags)
        val payload = asset(if (mode == SETUP) "install.sh" else "desktop.py")
        context.getSharedPreferences(PREFS, 0).edit().putString(mode, id).remove("$mode.result").apply()
        return Intent(ACTION).apply {
            setClassName(PACKAGE, "com.termux.app.RunCommandService")
            putExtra("${ACTION}_PATH", "/data/data/com.termux/files/usr/bin/bash")
            putExtra("${ACTION}_WORKDIR", "/data/data/com.termux/files/home")
            putExtra("${ACTION}_ARGUMENTS", arrayOf("-c", asset("termux.sh"), "shio", mode, payload))
            putExtra("${ACTION}_BACKGROUND", true)
            putExtra("${ACTION}_PENDING_INTENT", result)
            if (ticket != null) putExtra("${ACTION}_STDIN", "$ticket\n")
        }
    }
}

/** Private, explicit one-shot callback. Do not persist shell output or arbitrary display text. */
class TermuxResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val job = intent.getStringExtra("job") ?: return
        if (job != TermuxBridge.SETUP && job != TermuxBridge.RUN) return
        val prefs = context.getSharedPreferences(TermuxBridge.PREFS, 0)
        if (intent.action != prefs.getString(job, "")) return
        val data = intent.getBundleExtra("result") ?: return
        val code = data.getInt("exitCode", -1)
        // Termux Errno.ERRNO_SUCCESS is Activity.RESULT_OK (-1). A zero err means cancelled.
        val ok = code == 0 && data.getInt("err", Activity.RESULT_CANCELED) == Activity.RESULT_OK &&
            (job != TermuxBridge.SETUP || data.getString("stdout").orEmpty().contains("SHIO_RUNTIME_INSTALLED"))
        prefs.edit().putInt("$job.result", if (ok) 0 else if (code == 0) -1 else code).apply()
    }
}
