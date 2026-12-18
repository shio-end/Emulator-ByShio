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
    private val names = IntArray(16)
    private var textured = 0
    private var combine = 0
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
                attribute vec2 uv;
                varying mediump vec2 coord;
                uniform int world;
                varying lowp vec4 tint;
                void main() {
                    tint = color.bgra;
                    coord = uv;
                    if (world == 2) {
                        vec4 q = mvp * p;
                        gl_Position = vec4(q.xy, 2.0*q.z-q.w, q.w);
                    } else if (world == 3) {
                        vec2 xy = 2.0*p.xy/extent - 1.0;
                        gl_Position = vec4(xy.x, -xy.y, 2.0*p.z-1.0, 1.0);
                        if (p.w > 0.0) gl_Position /= p.w;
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
                varying mediump vec2 coord;
                uniform sampler2D surface;
                uniform int textured;
                uniform lowp vec4 combine;
                void main() {
                    if (textured == 0) gl_FragColor = tint;
                    else gl_FragColor = texture2D(surface, coord) * mix(vec4(1.0), tint, combine);
                }
            """.trimIndent())
            program = glCreateProgram()
            glAttachShader(program, vertex)
            glAttachShader(program, fragment)
            glBindAttribLocation(program, 0, "p")
            glBindAttribLocation(program, 1, "color")
            glBindAttribLocation(program, 2, "uv")
            glLinkProgram(program)
            glDeleteShader(vertex)
            glDeleteShader(fragment)
            val ok = IntArray(1)
            glGetProgramiv(program, GL_LINK_STATUS, ok, 0)
            check(ok[0] == GL_TRUE) { glGetProgramInfoLog(program) }
            // GL names belong to the old context after Android recreates the surface.
            names.fill(0)
            textured = glGetUniformLocation(program, "textured")
            combine = glGetUniformLocation(program, "combine")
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

    private fun bindTexture(scene: D3DFrames, binding: Int) {
        val slot = (binding and 31) - 1
        val texture = requireNotNull(scene.textures[slot])
        val fresh = names[slot] == 0
        if (fresh) glGenTextures(1, names, slot)
        glBindTexture(GL_TEXTURE_2D, names[slot])
        if (fresh || texture.dirty) {
            texture.pixels.position(0)
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, texture.width, texture.height,
                0, GL_RGBA, GL_UNSIGNED_BYTE, texture.pixels)
            texture.dirty = false
        }
        // ES 2.0 requires clamp for non-power-of-two textures.
        val npot = Integer.bitCount(texture.width) != 1 || Integer.bitCount(texture.height) != 1
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, if (npot || binding and 64 != 0) GL_CLAMP_TO_EDGE else GL_REPEAT)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, if (npot || binding and 128 != 0) GL_CLAMP_TO_EDGE else GL_REPEAT)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, if (binding and 256 == 0) GL_NEAREST else GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, if (binding and 512 == 0) GL_NEAREST else GL_LINEAR)
        val rgb = if (binding and 1024 == 0) 1f else 0f
        glUniform4f(combine, rgb, rgb, rgb, if (binding and 2048 == 0) 0f else 1f)
    }

    private fun drawImported(scene: D3DFrames) {
        val data = scene.data
        for (i in names.indices) if (names[i] != 0 && scene.textures[i] == null) {
            glDeleteTextures(1, names, i)
            names[i] = 0
        }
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
            val stride = D3DFrames.stride(flags)
            val binding = data.getInt(offset + 12)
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
            val indexed = flags and D3DFrames.INDEXED != 0
            val vertices = if (indexed) data.getInt(offset + 80) else count
            val base = offset + if (indexed) 84 else 80
            data.position(base)
            glVertexAttribPointer(0, if (flat) 4 else 3, GL_FLOAT, false, stride, data)
            if (flags and 128 == 0) {
                glEnableVertexAttribArray(1)
                data.position(base + if (flat) 16 else 12)
                glVertexAttribPointer(1, 4, GL_UNSIGNED_BYTE, true, stride, data)
            } else {
                glDisableVertexAttribArray(1)
                glVertexAttrib4f(1, 1f, 1f, 1f, 1f)
            }
            if (binding != 0) {
                glEnableVertexAttribArray(2)
                data.position(base + stride - 8)
                glVertexAttribPointer(2, 2, GL_FLOAT, false, stride, data)
                bindTexture(scene, binding)
                glUniform1i(textured, 1)
            } else {
                glDisableVertexAttribArray(2)
                glUniform1i(textured, 0)
            }
            offset = base + stride * vertices
            if (indexed) {
                data.position(offset)
                glDrawElements(primitive, count, GL_UNSIGNED_SHORT, data)
                offset += D3DFrames.indexBytes(count)
            } else glDrawArrays(primitive, 0, count)
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        if (failed) return
        glUseProgram(program)
        synchronized(scene) {
            if (d3d != null) {
                if (!d3d.ready) return
                drawImported(d3d)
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
