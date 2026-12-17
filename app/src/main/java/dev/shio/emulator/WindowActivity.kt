package dev.shio.emulator

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.*
import android.widget.*
import java.util.concurrent.Executors

/** Projects guest dialog controls into Android views. Guest code owns WM_COMMAND behavior. */
class WindowActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var session: WinSession
    private val views = mutableMapOf<Int, TextView>()
    private val external get() = intent.hasExtra("image") && intent.getByteArrayExtra("image") != null
    private var savedText = ""
    private var pendingText: String? = null
    private var editor: EditText? = null
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private val mint = Color.rgb(128, 231, 205)
    private val lavender = Color.rgb(181, 165, 255)
    private val panel = Color.rgb(34, 33, 55)
    private val ink = Color.rgb(17, 18, 30)
    private fun surface(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val name = intent.getStringExtra("name").orEmpty()
        try {
            val bytes = intent.getByteArrayExtra("image") ?: run {
                require(name == "Notes.exe" || name == "Calc.exe")
                assets.open(name).use { it.readBytes() }
            }
            session = WinSession(bytes)
            savedText = state?.getString("saved").orEmpty()
            pendingText = state?.getString("pending")
            session.dialog?.controls?.forEach { c ->
                c.text = state?.getString("control-${c.id}") ?: c.text
            }
            render()
        } catch (_: Exception) { fail() }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("saved", savedText)
        out.putString("pending", pendingText)
        views.forEach { (id, view) -> out.putString("control-$id", view.text.toString()) }
    }

    private fun fail() {
        Toast.makeText(this, R.string.unsupported, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun button(label: String, color: Int = panel, click: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        minimumWidth = 0
        minWidth = 0
        minimumHeight = dp(52)
        setPadding(dp(5), dp(7), dp(5), dp(7))
        setTextColor(if (color == panel) Color.WHITE else ink)
        textSize = if (label.length == 1) 24f else 15f
        background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), surface(color), null)
        setOnClickListener { click() }
    }

    private fun label(text: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        setPadding(dp(4), dp(6), dp(4), dp(6))
    }

    private fun LinearLayout.pair(view: View, weight: Float) {
        addView(view, LinearLayout.LayoutParams(0, WRAP_CONTENT, weight).apply {
            setMargins(dp(4), dp(5), dp(4), dp(5))
        })
    }

    private fun render() {
        val dialog = session.dialog
        if (dialog == null) {
            if (views.isEmpty()) Toast.makeText(this, getString(R.string.complete, session.exit ?: 0),
                Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        editor = null
        views.clear()
        val page = ScrollView(this).apply {
            isFillViewport = true
            fitsSystemWindows = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(24), dp(14), dp(24))
        }
        page.addView(root, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels,
            dp(680)), WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.pair(label("SHIO    /    WIN32    ·    x64", 13f, mint), 3f)
        bar.pair(button(getString(R.string.finish_app)) { guard { finish() } }, 1f)
        root.addView(bar)
        if (external) root.addView(label(getString(R.string.private_warning), 14f, 0xffffca91.toInt()))
        root.addView(label(dialog.title, 26f).apply { setTypeface(null, Typeface.BOLD) })
        dialog.controls.groupBy { it.y }.toSortedMap().forEach { (_, controls) ->
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            controls.sortedBy { it.x }.forEach { c ->
                val v = when (c.type) {
                    128 -> button(c.text, if (c.id == 2) panel else lavender) {
                        if (c.id == 2) guard { send(c.id) } else send(c.id)
                    }
                    129 -> EditText(this).apply {
                        setTextColor(Color.WHITE)
                        setTextSize(if (c.multiline) 18f else 23f)
                        setPadding(dp(14), dp(14), dp(14), dp(14))
                        background = surface(panel)
                        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                        inputType = if (c.multiline)
                            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        else InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
                        filters = arrayOf(InputFilter.LengthFilter(if (c.multiline) 32767 else 32))
                        setText(c.text)
                        if (c.multiline) {
                            gravity = Gravity.TOP or Gravity.START
                            minLines = 8
                            if (editor == null) editor = this
                        } else {
                            setSingleLine()
                            setSelectAllOnFocus(true)
                        }
                    }
                    else -> label(c.text, if (c.height >= 15) 23f else 16f,
                        if (c.height >= 15) mint else 0xffccc8e4.toInt()).apply {
                        setTextIsSelectable(true)
                        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                    }
                }
                v.tag = c.id
                views[c.id] = v
                row.pair(v, c.width.toFloat())
            }
            root.addView(row)
        }
        if (editor != null) {
            val files = LinearLayout(this)
            files.pair(button(getString(R.string.load_text)) { guard { filePicker(false) } }, 1f)
            files.pair(button(getString(R.string.save_text), mint) { filePicker(true) }, 1f)
            root.addView(files)
        }
        setContentView(page)
    }

    private fun send(id: Int) {
        try {
            val dialog = requireNotNull(session.dialog)
            dialog.controls.filter { it.type == 129 }.forEach {
                it.text = views.getValue(it.id).text.toString()
            }
            session.command(id)
            if (session.beep) views[id]?.playSoundEffect(android.view.SoundEffectConstants.CLICK)
            if (session.dialog !== dialog) render() else dialog.controls.forEach {
                val view = views.getValue(it.id)
                if (view.text.toString() != it.text) view.text = it.text
            }
        } catch (_: Exception) { fail() }
    }

    private fun guard(action: () -> Unit) {
        if (editor?.text?.toString().orEmpty() == savedText) action()
        else AlertDialog.Builder(this).setMessage(R.string.discard)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.discard_yes) { _, _ -> action() }.show()
    }

    @Deprecated("Activity back callback")
    override fun onBackPressed() = guard { finish() }

    private fun filePicker(save: Boolean) {
        val request = Intent(if (save) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT)
        request.addCategory(Intent.CATEGORY_OPENABLE)
        request.type = "text/plain"
        if (save) {
            pendingText = editor?.text?.toString()
            request.putExtra(Intent.EXTRA_TITLE, "Shio.txt")
        }
        try { startActivityForResult(request, if (save) 2 else 1) }
        catch (_: android.content.ActivityNotFoundException) { toast(R.string.file_error) }
    }

    private fun toast(id: Int) = Toast.makeText(this, id, Toast.LENGTH_SHORT).show()

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val draft = pendingText
        pendingText = null
        val uri = data?.data?.takeIf { it.scheme == "content" && resultCode == RESULT_OK } ?: return
        val field = editor ?: return
        field.isEnabled = false
        worker.execute {
            val result = runCatching {
                if (requestCode == 2) {
                    requireNotNull(contentResolver.openOutputStream(uri, "wt")).use {
                        it.write(requireNotNull(draft).toByteArray())
                    }
                    requireNotNull(draft)
                } else requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                    val bytes = ByteArray(131073)
                    var n = 0
                    while (n < bytes.size) {
                        val count = input.read(bytes, n, bytes.size - n)
                        if (count <= 0) break
                        n += count
                    }
                    require(n < bytes.size)
                    val text = bytes.decodeToString(0, n, throwOnInvalidSequence = true)
                        .removePrefix("\uFEFF").replace("\r\n", "\n")
                    require(text.length <= 32767 && '\u0000' !in text)
                    text
                }
            }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                field.isEnabled = true
                result.fold({
                    savedText = it
                    if (requestCode == 1) field.setText(it) else toast(R.string.file_saved)
                }, { toast(R.string.file_error) })
            }
        }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
