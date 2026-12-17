package dev.shio.emulator

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.opengl.EGL14.*
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

object DeviceProbe {
    private fun memory(context: Context) = ActivityManager.MemoryInfo().also {
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(it)
    }

    fun health(context: Context): Health {
        val memory = memory(context)
        val status = if (Build.VERSION.SDK_INT >= 29) runCatching {
            context.getSystemService(PowerManager::class.java).currentThermalStatus
        }.getOrNull() else null
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it in -500..1000 }?.div(10f)
        return Health(memory.availMem / 1048576, memory.lowMemory, status, temp)
    }

    fun device(context: Context, renderer: String = ""): Device {
        val vk = context.packageManager.systemAvailableFeatures.orEmpty().firstOrNull {
            it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
        }?.version ?: 0
        val soc = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL.orEmpty()
            .takeUnless { it.equals("unknown", true) }.orEmpty() else ""
        val family = Family.identify(Build.MODEL, Build.DEVICE, soc, renderer)
        return Device("arm64-v8a" in Build.SUPPORTED_ABIS, memory(context).totalMem / 1048576,
            vk, family, soc, renderer)
    }

    // A dedicated worker owns this small EGL surface. Never disturb the UI thread's context.
    fun renderer(): String = runCatching {
        val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
        if (display == EGL_NO_DISPLAY || !eglInitialize(display, null, 0, null, 0)) return ""
        var surface = EGL_NO_SURFACE
        var context = EGL_NO_CONTEXT
        try {
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val attrs = intArrayOf(EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE,
                EGL_OPENGL_ES2_BIT, EGL_NONE)
            check(eglChooseConfig(display, attrs, 0, configs, 0, 1, IntArray(1), 0))
            val config = requireNotNull(configs[0])
            context = eglCreateContext(display, config, EGL_NO_CONTEXT,
                intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE), 0)
            check(context != EGL_NO_CONTEXT)
            surface = eglCreatePbufferSurface(display, config,
                intArrayOf(EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE), 0)
            check(surface != EGL_NO_SURFACE && eglMakeCurrent(display, surface, surface, context))
            GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
        } finally {
            eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)
            if (surface != EGL_NO_SURFACE) eglDestroySurface(display, surface)
            if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context)
            eglTerminate(display)
        }
    }.getOrDefault("")
}
