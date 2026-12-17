package dev.shio.emulator

import android.app.Activity
import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.view.*
import android.view.ViewGroup.LayoutParams.*
import android.widget.*
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

class WineActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var channel: WineChannel? = null
    private lateinit var progress: ProgressBar
    private lateinit var screen: ImageView
    private lateinit var starting: TextView
    private val demo by lazy { intent.getBooleanExtra("demo", false) }
    private val gameId by lazy { intent.getStringExtra("gameId") }
    private val game get() = demo || gameId != null
    private var controls: GamePad? = null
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

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) {
            finish() // Never relaunch a guest on process restoration.
            return
        }
        if (intent.data == null && gameId == null) begin()
        else AlertDialog.Builder(this).setTitle(intent.getStringExtra("name"))
            .setMessage(if (game) R.string.game_risk else R.string.risk)
            .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .setPositiveButton(R.string.approve) { _, _ -> begin() }.show()
    }

    private fun begin() {
        val entry = intent.getStringExtra("entry")
        val request = gameId?.let { JSONObject().put("app", "library").put("id", it)
            .put("path", entry).toString() }
        val delay = if (game && DeviceProbe.device(this).auto(DeviceProbe.health(this)) == Mode.ECO) 50L else 33L
        val connection = WineChannel(demo, request, delay)
        channel = connection
        desktop()
        worker.execute {
            var temp: File? = null
            var result = R.string.wine_error
            try {
                val gameDir = gameId?.let { GameStore(noBackupFilesDir).folder(it, requireNotNull(entry)) }
                val hash = if (demo) {
                    val file = File.createTempFile("relay-", ".exe", cacheDir)
                    temp = file
                    val bytes = assets.open("Relay.exe").use { it.readBytes() }
                    file.writeBytes(bytes)
                    java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                        .joinToString("") { "%02x".format(it) }
                } else intent.data?.let { uri ->
                    require(uri.scheme == "content")
                    val file = File.createTempFile("guest-", ".bin", cacheDir)
                    temp = file
                    requireNotNull(contentResolver.openInputStream(uri)).use {
                        WineChannel.stage(it, file, uri.toString(), requireNotNull(intent.getStringExtra("profile")))
                    }
                }
                val root = OfflineRuntime.prepare(this) { percent ->
                    if (channel !== connection) throw java.io.InterruptedIOException()
                    runOnUiThread {
                        if (channel === connection) {
                            progress.visibility = View.VISIBLE
                            progress.progress = percent
                            starting.text = getString(R.string.installing, percent)
                        }
                    }
                }
                if (channel !== connection) return@execute
                runOnUiThread {
                    progress.visibility = View.GONE
                    starting.setText(R.string.connecting)
                }
                connection.run(temp, hash, OfflineRuntime.start(this, root, gameDir)) { bytes ->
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
            } catch (_: OfflineRuntime.NoSpace) {
                result = R.string.no_space
            } catch (_: OfflineRuntime.Missing) {
                result = R.string.no_runtime
            } catch (e: Exception) {
                if (packageName.endsWith(".smoke")) android.util.Log.e("ShioRuntime", "Launch failed", e)
            } finally {
                connection.close()
                temp?.delete()
                runOnUiThread {
                    if (channel === connection && !isDestroyed && !isFinishing) {
                        if (result == R.string.finished) stop(getString(result))
                        else {
                            channel = null
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            AlertDialog.Builder(this).setTitle(intent.getStringExtra("name") ?: "Wine")
                                .setMessage(result)
                                .setPositiveButton(android.R.string.ok) { _, _ -> finish() }
                                .setOnCancelListener { finish() }.show()
                        }
                    }
                }
            }
        }
    }

    private fun stop(message: String) {
        channel?.close()
        channel = null
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        finish()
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
        starting.gravity = Gravity.CENTER
        panel.addView(starting, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
        }
        panel.addView(progress, FrameLayout.LayoutParams(MATCH_PARENT, dp(12), Gravity.BOTTOM))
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
        if (game) {
            controls = GamePad(this, demo, { state -> channel?.pad(state) },
                { confirmStop() }, { typeText() })
            root.addView(controls, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        } else root.addView(strip)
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
        controls?.release()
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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (controls?.hardware(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        controls?.release()
        super.onPause()
    }

    private fun confirmStop() {
        controls?.release()
        AlertDialog.Builder(this).setMessage(R.string.stop_wine)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.finish_app) { _, _ -> stop(getString(R.string.finished)) }.show()
    }

    @Deprecated("Activity back callback")
    override fun onBackPressed() {
        if (channel == null) finish() else confirmStop()
    }

    override fun onDestroy() {
        channel?.close()
        channel = null
        worker.shutdownNow()
        super.onDestroy()
    }
}
