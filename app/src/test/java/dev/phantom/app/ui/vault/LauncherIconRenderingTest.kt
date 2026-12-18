package dev.phantom.app.ui.vault

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import dev.phantom.app.R
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconRenderingTest {
    @Test
    fun originalLogoKeepsTransparentMarginsAndWholeShieldAtLauncherSizes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val output = File("build/reports/visual-review/icons").apply { mkdirs() }
        for (dp in listOf(32, 48, 64, 96)) {
            val px = (dp * context.resources.displayMetrics.density).toInt()
            val icon = context.getDrawable(R.mipmap.ic_launcher_phantom)!!
            assertFalse("A forced opaque adaptive backing must not be reintroduced", icon is AdaptiveIconDrawable)
            val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            icon.setBounds(0, 0, px, px)
            icon.draw(Canvas(bitmap))
            File(output, "launcher-${dp}dp.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            assertEquals("No black backdrop below the shield at ${dp}dp", 0,
                Color.alpha(bitmap.getPixel(px / 2, px - 2)))
            var top = px
            var bottom = -1
            for (y in 0 until px) for (x in 0 until px) {
                if (Color.alpha(bitmap.getPixel(x, y)) >= 128) {
                    top = minOf(top, y)
                    bottom = maxOf(bottom, y)
                }
            }
            val fraction = (bottom - top + 1).toFloat() / px
            assertTrue("Shield must fill its safe area at ${dp}dp: $fraction", fraction in 0.80f..0.96f)
            assertTrue("Shield must have breathing room at ${dp}dp", top > 0 && bottom < px - 1)
            val preview = Bitmap.createBitmap(px + 48, px + 48, Bitmap.Config.ARGB_8888)
            Canvas(preview).apply {
                drawColor(Color.rgb(232, 234, 240))
                drawBitmap(bitmap, 24f, 24f, null)
            }
            File(output, "launcher-${dp}dp-light.png").outputStream().use {
                preview.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            preview.recycle()
            bitmap.recycle()
        }
    }
}
