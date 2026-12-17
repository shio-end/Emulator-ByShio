package dev.shio.emulator

/** A synchronous, bounded Win32 dialog pump. UI input resumes guest code. */
internal class WinSession(bytes: ByteArray) {
    private val image = WinImage(bytes)
    private val main = DialogCpu(image, image.entry)
    private var callback = 0
    private var end: Int? = null
    private var modal = false
    var dialog: WinDialog? = null
        private set
    var exit: Int? = null
        private set
    var beep = false
        private set
    private var budget = 64

    init { pump(main) }

    private fun click(id: Int) {
        require(control(id).type == 128)
        budget = 64
        beep = false
        if (!modal) {
            dialog = null
            main.result(id)
            pump(main)
        } else {
            dispatch(0x111, id)
        }
    }

    fun control(id: Int) = requireNotNull(dialog).controls.first { it.id == id }

    private fun dispatch(msg: Int, command: Int) {
        val cpu = DialogCpu(image, callback)
        cpu.callback(msg, command)
        pump(cpu)
    }

    private fun pump(cpu: DialogCpu) {
        while (--budget >= 0) {
            when (val fn = cpu.next()) {
                "RET" -> {
                    if (cpu === main) { exit = cpu.argResult(); dialog = null }
                    return
                }
                "GetModuleHandleW" -> cpu.result(1)
                "ExitProcess" -> {
                    exit = cpu.arg(0)
                    dialog = null
                    return
                }
                "DialogBoxIndirectParamW" -> {
                    require(cpu === main)
                    modal = true
                    dialog = image.dialog(cpu.arg(1))
                    callback = cpu.arg(3)
                    end = null
                    dispatch(0x110, 0)
                    if (end == null || exit != null) return
                    cpu.result(end!!)
                    dialog = null
                }
                "MessageBoxW", "MessageBoxA" -> {
                    require(cpu === main)
                    modal = false
                    val wide = fn.endsWith("W")
                    val title = image.string(cpu.arg(2), wide, 128)
                    val message = image.string(cpu.arg(1), wide, 1024)
                    val options = when (cpu.arg(3) and 15) {
                        0 -> listOf(1 to "OK")
                        1 -> listOf(1 to "OK", 2 to "Cancel")
                        4 -> listOf(6 to "Yes", 7 to "No")
                        else -> error("MessageBox style")
                    }
                    val body = Control(100, 130, 0, 0, 0, 160, 20, message)
                    dialog = WinDialog(title, listOf(body) + options.mapIndexed { i, (id, text) ->
                        Control(id, 128, 0, i * 80, 30, 80, 22, text)
                    })
                    return
                }
                "EndDialog" -> {
                    require(cpu !== main)
                    end = cpu.arg(1)
                    cpu.result(1)
                }
                "GetDlgItem" -> cpu.result(control(cpu.arg(1)).id)
                "GetWindowTextLengthW" -> {
                    val c = control(cpu.arg(0))
                    cpu.result(c.text.length + if (c.multiline) c.text.count { it == '\n' } else 0)
                }
                "GetDlgItemInt" -> {
                    val value = control(cpu.arg(1)).text.trim().toIntOrNull()
                    cpu.translated(cpu.arg(2), value != null)
                    cpu.result(value ?: 0)
                }
                "SetDlgItemInt", "SetDlgItemTextW" -> {
                    val c = control(cpu.arg(1))
                    c.text = if (fn == "SetDlgItemTextW") image.string(cpu.arg(2))
                        else cpu.arg(2).toString()
                    cpu.result(1)
                }
                "MessageBeep" -> { beep = true; cpu.result(1) }
                else -> error("Import")
            }
        }
        error("API limit")
    }

    fun command(id: Int) {
        click(id)
        if (modal && end != null && exit == null) {
            dialog = null
            main.result(end!!)
            pump(main)
        }
    }
}
