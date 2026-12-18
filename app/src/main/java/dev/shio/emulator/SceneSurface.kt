package dev.shio.emulator

import android.content.Context
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Night Relay's two fixed vertex formats. No guest shaders or arbitrary GL commands. */
internal class RelayGeometry {
    var sky = 0
        private set
    var flat = 0
        private set
    var mesh = 0
        private set
    var vertices: ByteBuffer = ByteBuffer.allocateDirect(0)
        private set

    fun load(bytes: ByteArray, length: Int) {
        require(length in 12..bytes.size)
        val header = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
        val a = header.int
        val b = header.int
        val c = header.int
        require(a in 3..b && b in 3..30000 && c in 3..16000)
        require(a % 3 == 0 && b % 3 == 0 && c % 3 == 0)
        val size = b * 20 + c * 16
        require(length == 12 + size)
        if (vertices.capacity() < size) {
            vertices = ByteBuffer.allocateDirect(maxOf(size, 256 * 1024)).order(ByteOrder.nativeOrder())
        }
        vertices.clear()
        vertices.put(bytes, 12, size)
        vertices.flip()
        sky = a
        flat = b
        mesh = c
    }
}

/** An opt-in GLES renderer for Relay.exe. The game logic and input still run through Wine. */
internal class SceneSurface(context: Context, private val fail: () -> Unit) :
    GLSurfaceView(context), GLSurfaceView.Renderer {
    private val scene = RelayGeometry()
    private var program = 0
    private var mode = 0
    private var failed = false

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
        holder.setFixedSize(640, 360)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(minOf(w, h * 16 / 9), minOf(h, w * 9 / 16))
    }

    fun show(bytes: ByteArray, length: Int) {
        synchronized(scene) { scene.load(bytes, length) }
        requestRender()
    }

    private fun shader(kind: Int, code: String): Int {
        val id = glCreateShader(kind)
        glShaderSource(id, code)
        glCompileShader(id)
        val ok = IntArray(1)
        glGetShaderiv(id, GL_COMPILE_STATUS, ok, 0)
        check(ok[0] == GL_TRUE) { glGetShaderInfoLog(id) }
        return id
    }

    private fun error() {
        if (!failed) {
            failed = true
            post { fail() }
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            val vertex = shader(GL_VERTEX_SHADER, """
                attribute vec3 p;
                attribute vec4 color;
                uniform int world;
                varying lowp vec4 tint;
                void main() {
                    tint = color.bgra;
                    if (world == 1) {
                        float z = p.z + 0.20;
                        gl_Position = vec4(0.88*p.x, 1.56444*(p.y-2.9), 1.008*z-1.0, z);
                    } else {
                        gl_Position = vec4(p.x/320.0-1.0, 1.0-p.y/180.0, 0.0, 1.0);
                    }
                }
            """.trimIndent())
            val fragment = shader(GL_FRAGMENT_SHADER, """
                precision mediump float;
                varying lowp vec4 tint;
                void main() { gl_FragColor = tint; }
            """.trimIndent())
            program = glCreateProgram()
            glAttachShader(program, vertex)
            glAttachShader(program, fragment)
            glBindAttribLocation(program, 0, "p")
            glBindAttribLocation(program, 1, "color")
            glLinkProgram(program)
            glDeleteShader(vertex)
            glDeleteShader(fragment)
            val ok = IntArray(1)
            glGetProgramiv(program, GL_LINK_STATUS, ok, 0)
            check(ok[0] == GL_TRUE) { glGetProgramInfoLog(program) }
            mode = glGetUniformLocation(program, "world")
            glEnableVertexAttribArray(0)
            glEnableVertexAttribArray(1)
            glDepthFunc(GL_LEQUAL)
            glClearColor(0.063f, 0.055f, 0.161f, 1f)
            if (context.packageName.endsWith(".smoke"))
                android.util.Log.d("ShioRuntime", "Relay GL renderer " + glGetString(GL_RENDERER))
        } catch (e: RuntimeException) {
            android.util.Log.e("ShioRuntime", "Relay GL initialization failed", e)
            error()
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) = glViewport(0, 0, width, height)

    private fun draw(offset: Int, count: Int, world: Boolean) {
        if (count == 0) return
        val step = if (world) 16 else 20
        if (world) glEnable(GL_DEPTH_TEST) else glDisable(GL_DEPTH_TEST)
        glUniform1i(mode, if (world) 1 else 0)
        val data = scene.vertices
        data.position(offset)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, step, data)
        data.position(offset + step - 4)
        glVertexAttribPointer(1, 4, GL_UNSIGNED_BYTE, true, step, data)
        glDrawArrays(GL_TRIANGLES, 0, count)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (failed) return
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glUseProgram(program)
        synchronized(scene) {
            draw(0, scene.sky, false)
            draw(scene.flat * 20, scene.mesh, true)
            draw(scene.sky * 20, scene.flat - scene.sky, false)
        }
        if (glGetError() != GL_NO_ERROR) error()
    }
}
