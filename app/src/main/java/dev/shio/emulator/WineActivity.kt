package dev.shio.emulator

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputFilter
import android.view.*
import android.view.ViewGroup.LayoutParams.*
import android.widget.*
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

class WineActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val worker = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences(TermuxBridge.PREFS, MODE_PRIVATE) }
    private var channel: WineChannel? = null
    private var requested: String? = null
    private lateinit var status: TextView
    private lateinit var screen: ImageView
    private lateinit var starting: TextView
    private val mint = Color.rgb(135, 236, 212)
    private val ink = Color.rgb(15, 16, 28)
    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
    private fun label(value: String, size: Float = 15f, color: Int = Color.WHITE) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        setPadding(dp(6), dp(9), dp(6), dp(9))
    }

    private fun button(value: String, primary: Boolean = false, action: () -> Unit) =
        Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 15f
            setTextColor(if (primary) ink else Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(if (primary) mint else Color.rgb(53, 48, 83))
            }
            setPadding(dp(14), dp(9), dp(14), dp(9))
            setOnClickListener { action() }
        }

    private fun LinearLayout.place(v: View) {
        addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(7) })
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        prefs.registerOnSharedPreferenceChangeListener(this)
        setup()
    }

    private fun setup(message: String = "") {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val page = ScrollView(this).apply { fitsSystemWindows = true }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(28))
        }
        page.addView(root, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels,
            dp(640)), WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        val arm = "arm64-v8a" in Build.SUPPORTED_ABIS
        with(root) {
            place(label("Wine 10   /   Box64", 25f, mint))
            val title = intent.getStringExtra("name") ?: getString(R.string.notepad)
            place(button(title, true) { confirm(TermuxBridge.RUN) }.apply { isEnabled = arm })
            status = label(if (arm) message else getString(R.string.wrong_host), 15f, mint)
            status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            place(status)
            place(label(getString(R.string.notice), 14f))
            place(label(getString(R.string.termux_info)).apply { setTextIsSelectable(true) })
            place(button(getString(R.string.termux_link)) {
                open(Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/")))
            })
            place(button(getString(R.string.open_settings)) {
                open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            })
            place(label(getString(R.string.risk), 14f, Color.rgb(255, 206, 151)))
            place(button(getString(R.string.prepare)) { confirm(TermuxBridge.SETUP) }.apply { isEnabled = arm })
            place(label(getString(R.string.install_cost), 14f))
        }
        setContentView(page)
        if (arm && message.isEmpty()) installationStatus()
    }

    private fun open(request: Intent) {
        try { startActivity(request) }
        catch (_: android.content.ActivityNotFoundException) { status.setText(R.string.termux_missing) }
    }

    private fun confirm(mode: String) {
        val installing = mode == TermuxBridge.SETUP
        val detail = when {
            installing -> getString(R.string.install_cost)
            intent.data != null -> getString(R.string.send_file) + "\n" + intent.getStringExtra("name")
            else -> getString(R.string.notepad)
        }
        AlertDialog.Builder(this).setTitle("Shio  ·  Termux")
            .setMessage(detail + "\n\n" + getString(R.string.risk))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.approve) { _, _ ->
                if (checkSelfPermission(TermuxBridge.PERMISSION) == PackageManager.PERMISSION_GRANTED)
                    begin(mode)
                else {
                    requested = mode
                    requestPermissions(arrayOf(TermuxBridge.PERMISSION), 40)
                }
            }.show()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        val mode = requested ?: return
        requested = null
        if (code == 40 && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) begin(mode)
        else status.setText(R.string.termux_missing)
    }

    private fun begin(mode: String) {
        if (mode == TermuxBridge.SETUP) {
            try {
                checkNotNull(startService(TermuxBridge.request(this, mode)))
                status.setText(R.string.installing)
            } catch (_: Exception) { status.setText(R.string.termux_missing) }
            return
        }
        val connection = WineChannel()
        channel = connection
        desktop()
        worker.execute {
            var temp: File? = null
            var result = R.string.wine_error
            try {
                val hash = intent.data?.let { uri ->
                    require(uri.scheme == "content")
                    val file = File.createTempFile("guest-", ".bin", cacheDir)
                    temp = file
                    requireNotNull(contentResolver.openInputStream(uri)).use {
                        WineChannel.stage(it, file, uri.toString(), requireNotNull(intent.getStringExtra("profile")))
                    }
                }
                connection.run(temp, hash, { ticket ->
                    runOnUiThread {
                        if (channel === connection && !isDestroyed && !isFinishing) {
                            try {
                                checkNotNull(startService(TermuxBridge.request(this, mode, ticket)))
                            } catch (_: Exception) { stop(getString(R.string.termux_missing)) }
                        }
                    }
                }) { bytes ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    require(bounds.outWidth == 960 && bounds.outHeight == 540)
                    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                    runOnUiThread {
                        if (channel === connection) {
                            screen.setImageBitmap(bitmap)
                            starting.visibility = View.GONE
                        }
                    }
                }
                result = R.string.finished
            } catch (_: Exception) {
                // Do not expose guest output, ticket or host paths in user messages.
            } finally {
                connection.close()
                temp?.delete()
                runOnUiThread {
                    if (channel === connection && !isDestroyed && !isFinishing) stop(getString(result))
                }
            }
        }
    }

    private fun installationStatus() {
        if (!prefs.contains("setup.result")) return
        val code = prefs.getInt("setup.result", -1)
        status.text = if (code == 0) getString(R.string.ready) else getString(R.string.install_error, code)
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        if (key == "setup.result" && channel == null) installationStatus()
        if (key == "start.result" && channel != null && prefs.contains(key)) {
            val code = prefs.getInt(key, -1)
            if (code != 0) stop(getString(R.string.install_error, code))
        }
    }

    private fun stop(message: String) {
        channel?.close()
        channel = null
        setup(message)
    }

    // Pointer coordinates are part of the guest protocol, unlike an Android button.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun desktop() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = LinearLayout(this).apply {
            fitsSystemWindows = true
            orientation = LinearLayout.VERTICAL
        }
        val panel = FrameLayout(this)
        screen = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Wine"
        }
        val gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                screen.performClick()
                return pointer(e, "tap")
            }
            override fun onDoubleTap(e: MotionEvent) = pointer(e, "double")
            override fun onLongPress(e: MotionEvent) { pointer(e, "right") }
        })
        screen.setOnTouchListener { _, event -> gestures.onTouchEvent(event) }
        panel.addView(screen, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        starting = label(getString(R.string.connecting), 16f, mint)
        panel.addView(starting, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        root.addView(panel, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        val strip = HorizontalScrollView(this)
        val row = LinearLayout(this)
        strip.addView(row)
        fun tool(title: String, action: () -> Unit) {
            row.addView(button(title, action = action), LinearLayout.LayoutParams(WRAP_CONTENT,
                WRAP_CONTENT).apply { setMargins(dp(3), dp(4), dp(3), dp(4)) })
        }
        tool(getString(R.string.finish_app)) { confirmStop() }
        tool(getString(R.string.keyboard)) { typeText() }
        for (key in listOf("Return", "BackSpace", "Escape", "Tab", "ctrl+s", "ctrl+a",
            "Left", "Right", "Up", "Down")) tool(key) {
            channel?.input(JSONObject().put("type", "key").put("key", key).toString())
        }
        root.addView(strip)
        setContentView(root)
    }

    private fun pointer(e: MotionEvent, kind: String): Boolean {
        val scale = minOf(screen.width / 960f, screen.height / 540f)
        if (scale <= 0 || screen.drawable == null) return false
        val x = (e.x - screen.width / 2f) / scale + 480
        val y = (e.y - screen.height / 2f) / scale + 270
        if (x !in 0f..959.99f || y !in 0f..539.99f) return false
        return channel?.input(JSONObject().put("type", kind).put("x", x.toInt())
            .put("y", y.toInt()).toString()) == true
    }

    private fun typeText() {
        val field = EditText(this).apply {
            filters = arrayOf(InputFilter.LengthFilter(512))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        AlertDialog.Builder(this).setTitle(R.string.input_text).setView(field)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.input_text) { _, _ ->
                channel?.input(JSONObject().put("type", "text").put("text", field.text.toString()).toString())
            }.show()
    }

    private fun confirmStop() {
        AlertDialog.Builder(this).setMessage(R.string.stop_wine)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.finish_app) { _, _ -> stop(getString(R.string.finished)) }.show()
    }

    @Deprecated("Activity back callback")
    override fun onBackPressed() {
        if (channel == null) finish() else confirmStop()
    }

    override fun onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        channel?.close()
        channel = null
        worker.shutdownNow()
        super.onDestroy()
    }
}
