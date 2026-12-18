package dev.shio.emulator

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.view.SurfaceHolder
import android.view.SurfaceView

/** Only these sizes may cross the pipe, even if the guest sends a bad header. */
internal enum class DesktopSize(val w: Int, val h: Int) {
    RELAY(640, 360), COMPACT(800, 480), NORMAL(960, 540)
}

internal class FrameDecoder(private val size: DesktopSize, lowColor: Boolean) {
    private val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    private val options = BitmapFactory.Options().apply {
        inMutable = true
        inPreferredConfig = if (lowColor) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
    }

    fun decode(data: ByteArray, length: Int): Bitmap {
        BitmapFactory.decodeByteArray(data, 0, length, bounds)
        require(bounds.outWidth == size.w && bounds.outHeight == size.h)
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(data, 0, length, options))
        options.inBitmap = bitmap
        return bitmap
    }
}

/**
 * The worker copies one mutable bitmap into a fixed-size software surface. Unlike
 * an ImageView display list, lockCanvas does not retain the bitmap after posting.
 */
internal class FrameSurface(context: Context, private val size: DesktopSize, lowColor: Boolean,
    private val frames: FrameCounter) :
    SurfaceView(context), SurfaceHolder.Callback {
    private val decoder = FrameDecoder(size, lowColor)
    private var ready = false
    private var latest: Bitmap? = null
    @Volatile var hasFrame = false
        private set

    init {
        holder.setFormat(if (lowColor) PixelFormat.RGB_565 else PixelFormat.OPAQUE)
        holder.setFixedSize(size.w, size.h)
        holder.addCallback(this)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(minOf(w, h * size.w / size.h), minOf(h, w * size.h / size.w))
    }

    @Synchronized fun show(data: ByteArray, length: Int) {
        latest = decoder.decode(data, length)
        hasFrame = true
        drawLatest()
    }

    private fun drawLatest() {
        val bitmap = latest ?: return
        if (!ready) return
        val canvas = holder.lockCanvas() ?: return
        try {
            canvas.drawBitmap(bitmap, null, canvas.clipBounds, null)
        } finally {
            holder.unlockCanvasAndPost(canvas)
            frames.present()
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit
    @Synchronized override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        ready = true
        drawLatest()
    }
    @Synchronized override fun surfaceDestroyed(holder: SurfaceHolder) { ready = false }
}
