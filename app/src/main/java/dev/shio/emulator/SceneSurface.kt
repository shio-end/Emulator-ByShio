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

/** Android supplies the shaders for both the bundled game and imported D3D9 geometry. */
internal class SceneSurface(context: Context, private val size: DesktopSize,
    imported: Boolean, private val frames: FrameCounter, private val fail: () -> Unit) :
    GLSurfaceView(context), GLSurfaceView.Renderer {
    private val scene = RelayGeometry()
    private val d3d = if (imported) D3DFrames() else null
    private var matrix = 0
    private var extent = 0
    private val transform = FloatArray(16)
    private var program = 0
    private var mode = 0
    private var failed = false

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
        holder.setFixedSize(size.w, size.h)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(minOf(w, h * size.w / size.h), minOf(h, w * size.h / size.w))
    }

    fun show(bytes: ByteArray, length: Int) {
        synchronized(scene) { d3d?.load(bytes, length) ?: scene.load(bytes, length) }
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
                attribute vec4 p;
                uniform mat4 mvp;
                uniform vec2 extent;
                attribute vec4 color;
                uniform int world;
                varying lowp vec4 tint;
                void main() {
                    tint = color.bgra;
                    if (world == 2) {
                        vec4 q = mvp * p;
                        gl_Position = vec4(q.xy, 2.0*q.z-q.w, q.w);
                    } else if (world == 3) {
                        vec2 xy = 2.0*p.xy/extent - 1.0;
                        gl_Position = vec4(xy.x, -xy.y, 2.0*p.z-1.0, 1.0);
                    } else if (world == 1) {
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
            matrix = glGetUniformLocation(program, "mvp")
            extent = glGetUniformLocation(program, "extent")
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

    private fun drawImported(data: ByteBuffer) {
        val color = data.getInt(12)
        glDepthMask(true)
        glClearColor((color ushr 16 and 255)/255f, (color ushr 8 and 255)/255f, (color and 255)/255f, 1f)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glUniform2f(extent, data.getInt(4).toFloat(), data.getInt(8).toFloat())
        var offset = 16
        while (offset < data.limit()) {
            val count = data.getInt(offset)
            val flags = data.getInt(offset + 4)
            val flat = flags and 1 != 0
            val stride = if (flat) 20 else 16
            val primitive = data.getInt(offset + 8)
            glUniform1i(mode, if (flat) 3 else 2)
            if (!flat) {
                // D3D row vectors become GLES column vectors with the same memory layout.
                for (i in 0..15) transform[i] = data.getFloat(offset + 16 + 4*i)
                glUniformMatrix4fv(matrix, 1, false, transform, 0)
            }
            if (flags and 2 != 0) glEnable(GL_DEPTH_TEST) else glDisable(GL_DEPTH_TEST)
            glDepthMask(flags and 4 != 0)
            if (flags and 8 != 0) {
                glEnable(GL_BLEND)
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            } else glDisable(GL_BLEND)
            if (flags and 48 != 0) {
                glEnable(GL_CULL_FACE)
                glFrontFace(if (flags and 16 != 0) GL_CCW else GL_CW)
            } else glDisable(GL_CULL_FACE)
            data.position(offset + 80)
            glVertexAttribPointer(0, if (flat) 4 else 3, GL_FLOAT, false, stride, data)
            data.position(offset + 80 + stride - 4)
            glVertexAttribPointer(1, 4, GL_UNSIGNED_BYTE, true, stride, data)
            glDrawArrays(primitive, 0, count)
            offset += 80 + stride * count
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        if (failed) return
        glUseProgram(program)
        synchronized(scene) {
            if (d3d != null) {
                if (!d3d.ready) return
                drawImported(d3d.data)
            } else {
                if (scene.mesh == 0) return
                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                draw(0, scene.sky, false)
                draw(scene.flat * 20, scene.mesh, true)
                draw(scene.sky * 20, scene.flat - scene.sky, false)
            }
        }
        if (glGetError() != GL_NO_ERROR) error() else frames.present()
    }
}
