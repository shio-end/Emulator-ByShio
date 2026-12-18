package dev.shio.emulator

import android.app.Activity
import android.app.AlertDialog
import java.io.File
import android.content.Intent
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
    private lateinit var page: ScrollView
    private lateinit var report: LinearLayout
    private lateinit var pick: Button
    private val games by lazy { GameStore(noBackupFilesDir) }
    private lateinit var shelf: LinearLayout
    private lateinit var addGame: Button
    private lateinit var demo: Button
    private val library by lazy { File(noBackupFilesDir, "programs") }
    private lateinit var device: Device
    private lateinit var health: Health
    private lateinit var hardware: LinearLayout
    private lateinit var autoLine: TextView
    private lateinit var available: TextView
    private lateinit var heat: TextView
    private lateinit var battery: TextView
    private lateinit var warning: TextView
    private var current: Workspace? = null
    private var exporting: Pair<Workspace, Mode>? = null
    private var example = false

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
    private fun LinearLayout.row(key: String, value: String) = group(10, true).run {
        label(key, color = dim, weight = 1f)
        label(value, weight = 1f).apply { gravity = Gravity.END }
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
        device = DeviceProbe.device(this)
        health = DeviceProbe.health(this)
        @Suppress("DEPRECATION", "UNCHECKED_CAST")
        val retained = lastNonConfigurationInstance as? Triple<Workspace?, Boolean, Pair<Workspace, Mode>?>
        current = retained?.first
        example = retained?.second ?: false
        exporting = retained?.third
        page = ScrollView(this)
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
                label("1.0   ALPHA", 12, mint, bold = true)
            }
            group(20, color = "#232039").apply {
                group(horizontal = true).apply {
                    label(getString(R.string.title), 23, bold = true, weight = 1f)
                    place(ImageView(this@MainActivity).apply { setImageResource(R.drawable.chip) },
                        width = dp(92), height = dp(77))
                }
                autoLine = label("", 15, mint, 4, true)
                label(getString(R.string.detail), 15, "#D3CFE9", 6)
                action(R.string.relay_gl, true) {
                    startActivity(Intent(this@MainActivity, WineActivity::class.java)
                        .putExtra("demo", true).putExtra("gl", true).putExtra("name", "Night Relay"))
                }
                action(R.string.relay) {
                    startActivity(Intent(this@MainActivity, WineActivity::class.java)
                        .putExtra("demo", true).putExtra("name", "Night Relay"))
                }
                val prefs = getSharedPreferences("games", MODE_PRIVATE)
                val modes = resources.getStringArray(R.array.memory_modes)
                val memory = action(R.string.memory_title) {}
                fun selected() = GameMemory.read(prefs.getString(GameMemory.KEY, null)).ordinal
                fun updateMemory() { memory.text = getString(R.string.memory_choice, modes[selected()]) }
                updateMemory()
                memory.setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(R.string.memory_title)
                        .setSingleChoiceItems(modes, selected()) { dialog, which ->
                            prefs.edit().putString(GameMemory.KEY, GameMemory.entries[which].name).apply()
                            updateMemory()
                            dialog.dismiss()
                        }.setNegativeButton(android.R.string.cancel, null).show()
                }
                label(getString(R.string.memory_note), 13, dim, 8)
                addGame = action(R.string.add_game) {
                    try {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 3)
                    } catch (_: android.content.ActivityNotFoundException) { toast(R.string.game_error) }
                }
                shelf = group()
                refreshGames()
                pick = action(R.string.pick) {
                    val request = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                    try { startActivityForResult(request, 1) }
                    catch (_: android.content.ActivityNotFoundException) { errorMessage() }
                }
                action(R.string.wine) { startActivity(Intent(this@MainActivity, WineActivity::class.java)) }
                action(R.string.notes) { launch("Notes.exe") }
                action(R.string.calc) { launch("Calc.exe") }
                demo = action(R.string.demo) { analyze(null) }
            }
            report = group()
            report.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            // Keep the last 0.1 analysis visible and removable on upgrade.
            val legacy = getSharedPreferences("analysis", MODE_PRIVATE)
            legacy.getString("name", null)?.let { name ->
                val previous = group(14, color = "#1A1D2B")
                previous.label(getString(R.string.recent) + " · 0.1", 13, mint)
                previous.label(name, 16, top = 4)
                previous.action(R.string.clear) {
                    legacy.edit().clear().apply()
                    previous.visibility = View.GONE
                }
            }
            hardware = group(14, color = "#1A1D2B")
            drawDevice()
            action(R.string.manage) { manage() }
            label(getString(R.string.privacy), 13, dim, 18).apply {
                (layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        current?.let { show(it) }
        worker.execute {
            val renderer = DeviceProbe.renderer()
            val detected = DeviceProbe.device(this, renderer)
            runOnUiThread {
                if (!isDestroyed && !isFinishing && device != detected) {
                    device = detected
                    drawDevice()
                    current?.let { show(it) }
                }
            }
        }
    }

    override fun onRetainNonConfigurationInstance() = Triple(current, example, exporting)

    private fun drawDevice() = with(hardware) {
        removeAllViews()
        label(getString(R.string.device), 18, bold = true)
        val family = device.family
        row("Android " + Build.VERSION.RELEASE, family.title.ifEmpty { Build.MODEL })
        row(getString(R.string.cpu), Build.SUPPORTED_ABIS.firstOrNull() ?: getString(R.string.none))
        row("SoC", listOf(family.chip, device.soc).filter(String::isNotBlank).distinct()
            .joinToString(" · ").ifEmpty { getString(R.string.none) })
        row("GPU", device.gpu.ifEmpty { getString(R.string.none) })
        if (family != Family.OTHER && device.renderer.isEmpty())
            label(getString(R.string.fallback), 12, dim, 2)
        val vk = device.vulkan
        row("Vulkan", if (vk == 0) getString(R.string.none)
            else "${vk ushr 22}.${(vk ushr 12) and 1023}")
        if (vk != 0) row(getString(R.string.driver),
            getString(if (device.turnipCandidate) R.string.candidate else R.string.systemvk))
        row(getString(R.string.ram), "%.1f GiB".format(device.ramMiB / 1024.0))
        available = row(getString(R.string.available), "")
        heat = row(getString(R.string.heat), "")
        battery = row(getString(R.string.battery), "")
        warning = label(getString(R.string.pressure), 13, "#FFCB9C", 10)
        refresh()
    }

    private fun refresh() {
        val old = health
        health = DeviceProbe.health(this)
        val mode = device.auto(health)
        autoLine.text = getString(R.string.summary, mode.title(), mode.resolution, mode.fps)
        available.text = getString(R.string.gib, health.availableMiB / 1024.0)
        heat.text = getString(R.string.thermal_names).split('|').getOrNull(health.thermal ?: -1)
            ?: getString(R.string.none)
        battery.text = health.batteryC?.let { "%.1f °C".format(it) } ?: getString(R.string.none)
        warning.visibility = if (health.pressure) View.VISIBLE else View.GONE
        if (old.pressure != health.pressure) current?.let { show(it) }
    }

    private val monitor = object : Runnable {
        override fun run() {
            refresh()
            hardware.postDelayed(this, 5000)
        }
    }

    override fun onStart() {
        super.onStart()
        hardware.post(monitor)
    }

    override fun onStop() {
        hardware.removeCallbacks(monitor)
        super.onStop()
    }

    private fun manage() {
        worker.execute {
            val folders = Workspace.list(library)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (folders.isEmpty()) return@runOnUiThread toast(R.string.empty)
                AlertDialog.Builder(this).setTitle(R.string.library)
                    .setItems(folders.map { it.second }.toTypedArray()) { _, index ->
                        val dir = folders[index].first
                        AlertDialog.Builder(this).setMessage(R.string.remove)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.delete) { _, _ ->
                                worker.execute {
                                    val ok = dir.deleteRecursively()
                                    runOnUiThread {
                                        if (!ok) toast(R.string.storage)
                                        else if (current?.dir == dir) {
                                            report.removeAllViews()
                                            current = null
                                        }
                                    }
                                }
                            }.show()
                    }.show()
            }
        }
    }

    private fun toast(id: Int) = Toast.makeText(this, id, Toast.LENGTH_SHORT).show()

    private fun refreshGames() {
        worker.execute {
            val entries = games.list()
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                shelf.removeAllViews()
                for (install in entries) shelf.group(6, true).apply {
                    val play = action(R.string.approve) { chooseGame(install) }
                    play.text = "▶  " + install.label
                    play.layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
                    val remove = action(R.string.delete) {
                        AlertDialog.Builder(this@MainActivity).setTitle(install.label)
                            .setMessage(R.string.game_remove)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.delete) { _, _ ->
                                worker.execute {
                                    val ok = runCatching { games.remove(install.id) }.isSuccess
                                    runOnUiThread {
                                        if (!isDestroyed && !isFinishing) {
                                            if (!ok) toast(R.string.storage)
                                            refreshGames()
                                        }
                                    }
                                }
                            }.show()
                    }
                    remove.text = "×"
                    remove.contentDescription = getString(R.string.delete) + " " + install.label
                    remove.layoutParams = LinearLayout.LayoutParams(dp(48), dp(50)).apply { leftMargin = dp(6) }
                }
            }
        }
    }

    private fun chooseGame(install: GameStore.Install) {
        fun launchFile(path: String) {
            startActivity(Intent(this, WineActivity::class.java).putExtra("gameId", install.id)
                .putExtra("entry", path).putExtra("name", path.substringAfterLast('/')))
        }
        if (install.choices.size == 1) launchFile(install.choices.single())
        else AlertDialog.Builder(this).setTitle(R.string.game_file)
            .setItems(install.choices.toTypedArray()) { _, index -> launchFile(install.choices[index]) }.show()
    }

    private fun importGame(uri: Uri) {
        addGame.isEnabled = false
        addGame.text = getString(R.string.import_game, 0L)
        worker.execute {
            val entry = runCatching {
                val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Game"
                if (packageName.endsWith(".smoke"))
                    android.util.Log.d("ShioRuntime", "Picker returned $name, free bytes ${noBackupFilesDir.usableSpace}")
                requireNotNull(contentResolver.openInputStream(uri)).use { stream ->
                    games.add(stream, name) { mib ->
                        runOnUiThread { addGame.text = getString(R.string.import_game, mib) }
                    }
                }
            }.onFailure {
                if (packageName.endsWith(".smoke")) android.util.Log.e("ShioRuntime", "Game import failed", it)
            }.getOrNull()
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                addGame.isEnabled = true
                addGame.setText(R.string.add_game)
                if (entry == null) {
                    AlertDialog.Builder(this).setMessage(R.string.game_error)
                        .setPositiveButton(android.R.string.ok, null).show()
                } else {
                    refreshGames()
                    chooseGame(entry)
                }
            }
        }
    }

    private fun export(ws: Workspace) {
        exporting = ws to ws.mode(device, health)
        val request = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "Shio-${ws.badge}.zip")
        }
        try { startActivityForResult(request, 2) }
        catch (_: android.content.ActivityNotFoundException) { toast(R.string.storage) }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data?.takeIf { it.scheme == "content" && resultCode == RESULT_OK }
        if (requestCode == 1 && uri != null) analyze(uri)
        if (requestCode == 3 && uri != null) importGame(uri)
        if (requestCode == 2) {
            val (ws, mode) = exporting ?: return
            exporting = null
            if (uri == null) return
            worker.execute {
                val success = runCatching {
                    val script = assets.open("run.sh").use { it.readBytes() }
                    val sample = assets.open("sum.pe").use { it.readBytes() }
                    requireNotNull(contentResolver.openOutputStream(uri, "wt")).use {
                        ws.export(it, mode, script, sample)
                    }
                }.isSuccess
                runOnUiThread { toast(if (success) R.string.saved else R.string.storage) }
            }
        }
    }

    private fun errorMessage() {
        report.removeAllViews()
        report.label(getString(R.string.bad), 15, "#FFB6AA", 14)
    }

    private fun launch(name: String, bytes: ByteArray? = null) {
        startActivity(Intent(this, WindowActivity::class.java)
            .putExtra("name", name).putExtra("image", bytes))
    }

    private fun analyze(uri: Uri?) {
        current = null
        example = uri == null
        val snapshot = health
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
                check(!Thread.currentThread().isInterrupted)
                Workspace.prepare(library, uri?.toString() ?: "sample:sum", name, bytes, device, snapshot)
            }
            runOnUiThread {
                if (!isDestroyed && !isFinishing) {
                    pick.isEnabled = true
                    demo.isEnabled = true
                    report.removeAllViews()
                    result.fold({ show(it) }, { errorMessage() })
                    page.post { page.smoothScrollTo(0, report.top) }
                }
            }
        }
    }

    private fun Mode.title() = name.lowercase().replaceFirstChar { it.uppercase() }

    private fun choose(ws: Workspace) {
        val choices = listOf(null) + Mode.entries
        AlertDialog.Builder(this).setTitle(R.string.advanced).setSingleChoiceItems(
            choices.map { it?.title() ?: "Auto" }.toTypedArray(),
            choices.indexOf(ws.override)
        ) { dialog, index ->
            dialog.dismiss()
            val snapshot = health
            worker.execute {
                val saved = runCatching { ws.save(device, snapshot, choices[index]) }.isSuccess
                runOnUiThread {
                    if (!saved) toast(R.string.storage)
                    else if (!isDestroyed && current === ws) show(ws)
                }
            }
        }.show()
    }

    private fun show(ws: Workspace) {
        current = ws
        report.removeAllViews()
        val image = ws.image
        val name = ws.name
        val mode = ws.mode(device, health)
        val plan = Profile.suggest(device, image, mode)
        val card = report.group(14, color = "#1A1D2B")
        with(card) {
            label(getString(R.string.result), 13, mint)
            label(name, 19, top = 4, bold = true)
            label(image.machine.label + "   /   RVA 0x" + image.entryRva.toString(16), 13, dim, 4)
            if (!example && image.machine != Machine.ARM64 && ws.source.startsWith("content://")) {
                action(R.string.with_wine, true) {
                    startActivity(Intent(this@MainActivity, WineActivity::class.java)
                        .setData(Uri.parse(ws.source)).putExtra("profile", ws.id)
                        .putExtra("name", ws.name))
                }
            }
            ws.windowsFile?.let { bytes ->
                action(R.string.try_exe, true) { launch(ws.name, bytes) }
            }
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
            if (example) {
                label(getString(R.string.factorial), top = 10)
                val code = assets.open("factorial.pe").use { PeImage.inspect(it.readBytes()).sampleCode!! }
                val result = MicroCpu.run(code)
                label(getString(R.string.done, result.eax, result.steps), 17, mint, 6, true)
            }
            label(getString(R.string.profile), 15, top = 18, bold = true)
            row(getString(R.string.workspace), ws.badge)
            row(ws.override?.title() ?: "Auto", mode.title())
            row(getString(R.string.resolution), mode.resolution)
            row(getString(R.string.target), "${plan.suggestedFps} FPS")
            plan.runtime?.let { row(getString(R.string.runtime), it) }
            plan.graphics?.let {
                row(getString(R.string.graphics), it)
                if (device.vulkan == 0 && it != "WineD3D")
                    label(getString(R.string.need), 14, "#FFB6AA", 6)
            }
            label(getString(if (plan.runtime == null) R.string.wrong_host else R.string.pending),
                14, dim, 12)
            action(R.string.advanced) { choose(ws) }
            if (image.machine != Machine.ARM64) {
                action(R.string.export) { export(ws) }
                label(getString(R.string.explain), 13, dim, 8)
            }
        }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
