package dev.shio.emulator

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Each touch and hardware key owns its own press, including when both map to one key. */
internal class GamePad(
    context: Context,
    demo: Boolean,
    private val send: (String) -> Unit,
    exit: () -> Unit,
    keyboard: () -> Unit
) : LinearLayout(context) {
    private val owners = mutableMapOf<Int, String>()
    private val keys = mutableListOf<Button>()
    private var wasd = false
    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
    private fun snapshot() {
        send(owners.values.distinct().joinToString(",", """{"type":"pad","keys":[""", "]}") { "\"$it\"" })
    }
    private fun change(id: Int, key: String?) {
        val before = owners.values.toSet()
        if (key == null) owners.remove(id) else owners[id] = key
        if (before != owners.values.toSet()) snapshot()
    }
    fun release() {
        owners.clear()
        keys.forEach { it.isPressed = false }
        snapshot()
    }

    fun hardware(event: KeyEvent): Boolean {
        val name = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> "Up"
            KeyEvent.KEYCODE_DPAD_DOWN -> "Down"
            KeyEvent.KEYCODE_DPAD_LEFT -> "Left"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "Right"
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_BUTTON_A -> "space"
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> "Escape"
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_START -> "Return"
            KeyEvent.KEYCODE_CTRL_LEFT -> "Control_L"
            KeyEvent.KEYCODE_SHIFT_LEFT -> "Shift_L"
            KeyEvent.KEYCODE_W -> "w"
            KeyEvent.KEYCODE_S -> "s"
            KeyEvent.KEYCODE_A -> "a"
            KeyEvent.KEYCODE_D -> "d"
            KeyEvent.KEYCODE_Z -> "z"
            KeyEvent.KEYCODE_X -> "x"
            KeyEvent.KEYCODE_E -> "e"
            else -> return false
        }
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) change(-event.keyCode, name)
            KeyEvent.ACTION_UP -> change(-event.keyCode, null)
        }
        return true
    }

    private fun row() = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isMotionEventSplittingEnabled = true
        this@GamePad.addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
    private fun LinearLayout.key(caption: String, weight: Float = 1f, accent: Boolean = false,
                                 action: (() -> Unit)? = null): Button {
        val button = Button(context).apply {
            text = caption
            isAllCaps = false
            textSize = if (caption.length > 3) 13f else 18f
            setPadding(0,0,0,0)
            setTextColor(if (accent) Color.rgb(19,18,44) else Color.WHITE)
            val normal = if (accent) "#84F0DC" else "#38324F"
            val shape = GradientDrawable().apply {
                cornerRadius = dp(13).toFloat()
                setColor(android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()),
                    intArrayOf(Color.parseColor("#B19DFF"), Color.parseColor(normal))))
            }
            background = shape
            if (action != null) setOnClickListener { action() }
        }
        addView(button, LayoutParams(0,dp(48),weight).apply { setMargins(dp(2),dp(2),dp(2),dp(2)) })
        return button
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun LinearLayout.hold(caption: String, name: String, weight: Float = 1f,
                                  accent: Boolean = false): Button {
        val id = keys.size + 1
        val button = key(caption, weight, accent)
        keys.add(button)
        button.setOnClickListener {
            change(id, button.tag as String)
            change(id, null)
        }
        button.tag = name
        button.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    change(id, view.tag as String)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    change(id, null)
                }
            }
            true
        }
        return button
    }

    init {
        orientation = VERTICAL
        isMotionEventSplittingEnabled = true
        setPadding(dp(5),dp(3),dp(5),dp(5))
        setBackgroundColor(Color.rgb(20,17,36))
        val top = row()
        val bottom = row()
        if (demo) {
            top.addView(TextView(context).apply {
                text = context.getString(R.string.relay_hint)
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }, LayoutParams(0,LayoutParams.WRAP_CONTENT,4f))
            top.key(context.getString(R.string.finish_app), action = exit)
            bottom.hold("◀", "Left")
            bottom.hold("▶", "Right")
            bottom.hold("SPACE", "space", 1.7f, true)
            bottom.hold("Enter", "Return")
        } else {
            val toggle = top.key("WASD", 1.35f)
            val up = top.hold("↑", "Up")
            top.hold("Esc", "Escape")
            top.hold("Enter", "Return",1.2f)
            top.key("⌨", action = keyboard).contentDescription = context.getString(R.string.keyboard)
            top.key(context.getString(R.string.finish_app), 1.1f, action = exit)
            val left = bottom.hold("←", "Left")
            val down = bottom.hold("↓", "Down")
            val right = bottom.hold("→", "Right")
            bottom.hold("Ctrl", "Control_L")
            bottom.hold("E", "e")
            bottom.hold("SPACE", "space", 1.65f,true)
            toggle.setOnClickListener {
                release()
                wasd = !wasd
                toggle.text = if (wasd) "↑↓←→" else "WASD"
                listOf(up,left,down,right).forEachIndexed { i, key ->
                    key.tag = if (wasd) "wasd"[i].toString() else listOf("Up","Left","Down","Right")[i]
                    key.text = (if (wasd) "WASD" else "↑←↓→")[i].toString()
                }
            }
        }
    }
}
