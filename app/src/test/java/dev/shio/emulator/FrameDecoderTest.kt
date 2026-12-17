package dev.shio.emulator

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FrameDecoderTest {
    private fun encode(size: DesktopSize, color: Int, type: Bitmap.CompressFormat): ByteArray {
        val pixels = Bitmap.createBitmap(size.w, size.h, Bitmap.Config.ARGB_8888)
        pixels.eraseColor(color)
        return ByteArrayOutputStream().also { assertTrue(pixels.compress(type, 85, it)) }.toByteArray()
    }

    @Test fun gameReusesPixelsAcrossFramesAndSupportsEco() {
        for (size in DesktopSize.values()) {
            val red = encode(size, Color.RED, Bitmap.CompressFormat.JPEG)
            val blue = encode(size, Color.BLUE, Bitmap.CompressFormat.JPEG)
            for (eco in listOf(true, false)) {
                val decoder = FrameDecoder(size, eco)
                val image = decoder.decode(red, red.size)
                assertTrue(Color.red(image.getPixel(5, 5)) > 200)
                assertSame(image, decoder.decode(blue, blue.size))
                assertTrue(Color.blue(image.getPixel(5, 5)) > 200)
                assertEquals(size.w * size.h * (if (eco) 2 else 4), image.byteCount)
            }
        }
    }

    @Test fun desktopUsesFullColorAndRejectsBadSizes() {
        val decoder = FrameDecoder(DesktopSize.NORMAL, false)
        val png = encode(DesktopSize.NORMAL, Color.YELLOW, Bitmap.CompressFormat.PNG)
        val first = decoder.decode(png, png.size)
        assertSame(first, decoder.decode(png, png.size))
        assertEquals(Color.YELLOW, first.getPixel(0, 0))
        val small = encode(DesktopSize.RELAY, Color.BLACK, Bitmap.CompressFormat.JPEG)
        assertThrows(IllegalArgumentException::class.java) { decoder.decode(small, small.size) }
        assertThrows(IllegalArgumentException::class.java) { decoder.decode(png, 3) }
    }
}
