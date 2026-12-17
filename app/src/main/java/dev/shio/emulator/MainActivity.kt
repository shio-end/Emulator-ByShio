package dev.shio.emulator

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.*
import android.widget.*
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var report: LinearLayout
    private lateinit var pick: Button
    private lateinit var demo: Button
    private val history by lazy { getSharedPreferences("analysis", MODE_PRIVATE) }
    private val device by lazy {
        val mem = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(mem)
        val vk = packageManager.systemAvailableFeatures.orEmpty().firstOrNull {
            it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
        }?.version ?: 0
        Device("arm64-v8a" in Build.SUPPORTED_ABIS, mem.totalMem / 1048576, vk)
    }
    private val dim = "#BBC0D6"
    private val mint = "#83E6D0"
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun shape(color: String, radius: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(radius).toFloat()
    }
    private fun LinearLayout.place(v: View, top: Int = 0, width: Int = MATCH_PARENT,
                                  height: Int = WRAP_CONTENT, weight: Float = 0f) {
        addView(v, LinearLayout.LayoutParams(width, height, weight).apply { topMargin = dp(top) })
    }
    private fun LinearLayout.group(top: Int = 0, horizontal: Boolean = false, color: String? = null) =
        LinearLayout(this@MainActivity).also {
            it.orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            it.gravity = Gravity.CENTER_VERTICAL
            if (color != null) {
                it.background = shape(color, 22)
                it.setPadding(dp(18), dp(18), dp(18), dp(18))
            }
            place(it, top)
        }
    private fun LinearLayout.label(value: String, size: Int = 14, color: String = "#F6F5FF",
                                   top: Int = 0, bold: Boolean = false, weight: Float = 0f) =
        TextView(this@MainActivity).also {
            it.text = value
            it.textSize = size.toFloat()
            it.setTextColor(Color.parseColor(color))
            if (bold) it.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            place(it, top, if (weight > 0) 0 else WRAP_CONTENT, weight = weight)
        }
    private fun LinearLayout.row(key: String, value: String) = group(10, true).apply {
        label(key, color = dim, weight = 1f)
        label(value, weight = 1f).gravity = Gravity.END
    }
    private fun LinearLayout.action(title: Int, primary: Boolean = false, clicked: () -> Unit) =
        Button(this@MainActivity).also {
            it.setText(title)
            it.isAllCaps = false
            it.textSize = 16f
            it.setTextColor(Color.parseColor(if (primary) "#15112A" else "#E4DEFF"))
            val bg = shape(if (primary) "#B5A5FF" else "#34304E", 15)
            it.background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), bg, null)
            it.minimumHeight = dp(50)
            it.setOnClickListener { clicked() }
            place(it, if (primary) 18 else 10)
        }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = ScrollView(this)
        page.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 35) {
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            }
            insets
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(24))
        }
        page.addView(root, FrameLayout.LayoutParams(
            minOf(resources.displayMetrics.widthPixels, dp(600)), WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        setContentView(page)
        with(root) {
            group(horizontal = true).apply {
                place(ImageView(this@MainActivity).apply { setImageResource(R.drawable.mark) },
                    width = dp(36), height = dp(36))
                label("  Shio", 25, bold = true, weight = 1f)
                label("0.1   ALPHA", 12, mint, bold = true)
            }
            group(20, color = "#232039").apply {
                group(horizontal = true).apply {
                    label(getString(R.string.title), 23, bold = true, weight = 1f)
                    place(ImageView(this@MainActivity).apply { setImageResource(R.drawable.chip) },
                        width = dp(92), height = dp(77))
                }
                label(getString(R.string.detail), 15, "#D3CFE9", 6)
                pick = action(R.string.pick, true) {
                    val request = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                    try { startActivityForResult(request, 1) }
                    catch (_: android.content.ActivityNotFoundException) { errorMessage() }
                }
                demo = action(R.string.demo) { analyze(null) }
            }
            report = group()
            report.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            history.getString("name", null)?.let { name ->
                report.group(14, color = "#1A1D2B").apply {
                    label(getString(R.string.recent), 13, mint)
                    label(name, 17, top = 4, bold = true)
                    label(history.getString("plan", "")!!, 14, dim, 6)
                    action(R.string.clear) { clearHistory() }
                }
            }
            group(14, color = "#1A1D2B").apply {
                label(getString(R.string.device), 18, bold = true)
                row("Android " + Build.VERSION.RELEASE, Build.MODEL)
                row(getString(R.string.cpu), Build.SUPPORTED_ABIS.firstOrNull() ?: getString(R.string.none))
                row(getString(R.string.ram), "%.1f GiB".format(device.ramMiB / 1024.0))
                val vk = device.vulkan
                row("Vulkan", if (vk == 0) getString(R.string.none)
                    else "${vk ushr 22}.${(vk ushr 12) and 1023}")
            }
            label(getString(R.string.privacy), 13, dim, 18).apply {
                (layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL
            }
        }
    }

    private fun clearHistory() {
        history.edit().clear().apply()
        report.removeAllViews()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == RESULT_OK)
            data?.data?.takeIf { it.scheme == "content" }?.let { analyze(it) }
    }

    private fun errorMessage() {
        report.removeAllViews()
        report.label(getString(R.string.bad), 15, "#FFB6AA", 14)
    }

    private fun analyze(uri: Uri?) {
        pick.isEnabled = false
        demo.isEnabled = false
        report.removeAllViews()
        report.label(getString(R.string.busy), top = 14)
        worker.execute {
            val result = runCatching {
                val name = if (uri == null) "sum.exe" else {
                    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                        ?.take(96)?.filterNot { it.isISOControl() } ?: "Windows PE"
                }
                val stream = if (uri == null) assets.open("sum.pe")
                    else requireNotNull(contentResolver.openInputStream(uri))
                val bytes = stream.use {
                    val buffer = ByteArray(PeImage.MAX_BYTES)
                    var n = 0
                    while (n < buffer.size && !Thread.currentThread().isInterrupted) {
                        val read = it.read(buffer, n, buffer.size - n)
                        if (read <= 0) break
                        n += read
                    }
                    if (n == buffer.size) buffer else buffer.copyOf(n)
                }
                name to PeImage.inspect(bytes)
            }
            runOnUiThread {
                if (!isDestroyed && !isFinishing) {
                    pick.isEnabled = true
                    demo.isEnabled = true
                    report.removeAllViews()
                    result.fold({ show(it.first, it.second, uri == null) }, { errorMessage() })
                }
            }
        }
    }

    private fun show(name: String, image: PeImage, example: Boolean) {
        val plan = Profile.suggest(device, image)
        val card = report.group(14, color = "#1A1D2B")
        with(card) {
            label(getString(R.string.result), 13, mint)
            label(name, 19, top = 4, bold = true)
            label(image.machine.label + "   /   RVA 0x" + image.entryRva.toString(16), 13, dim, 4)
            if (example) label(getString(R.string.sum), top = 12)
            image.sampleCode?.let { code ->
                val output = label("", 17, mint, 8, true)
                fun test() {
                    val r = MicroCpu.run(code)
                    output.text = if (r.stop == MicroCpu.Stop.RETURN)
                        getString(R.string.done, r.eax, r.steps)
                    else getString(R.string.stop, r.offset, r.stop.name)
                }
                if (example) test() else action(R.string.experiment) { test() }
                label(getString(R.string.limited), 13, dim, 6)
            }
            if (!example) {
                if (plan.runtime != null) {
                    label(getString(R.string.profile), 15, top = 18, bold = true)
                    row(getString(R.string.runtime), plan.runtime)
                    row(getString(R.string.target), "${plan.suggestedFps} FPS")
                    plan.graphics?.let {
                        row(getString(R.string.graphics), it)
                        if (device.vulkan == 0) label(getString(R.string.need), 14, "#FFB6AA", 6)
                    }
                }
                label(getString(if (plan.runtime == null) R.string.wrong_host else R.string.pending),
                    14, dim, 12)
                val summary = listOfNotNull(image.machine.label, plan.runtime, plan.graphics)
                history.edit().putString("name", name).putString("plan", summary.joinToString(" · ")).apply()
                action(R.string.clear) { clearHistory() }
            }
        }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
