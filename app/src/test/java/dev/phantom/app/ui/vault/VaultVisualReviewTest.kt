package dev.phantom.app.ui.vault

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import dev.phantom.app.security.SecureStorageManager
import dev.phantom.app.util.ApplicationInfoWrapper
import dev.phantom.app.util.LocalStorageManager
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** Native Compose review captures, without assembling or installing an APK.
 * Seeded profile/app state is laboratory data; never a claim about a real device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "es-rMX-w390dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class VaultVisualReviewTest {
    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        LocalStorageManager.initialize(app)
        val field = SecureStorageManager::class.java.getDeclaredField("prefs")
        field.isAccessible = true
        field.set(null, app.getSharedPreferences("visual-review", Context.MODE_PRIVATE))
    }

    private fun vm(): VaultViewModel = VaultViewModel(app).also { vm ->
        setFlow(vm, "_servicesReady", true)
        setFlow(vm, "_separateWorkLock", true)
        val apps = listOf("Notas", "Archivos", "Navegador", "Mensajería").mapIndexed { index, label ->
            val info = ApplicationInfo().apply {
                packageName = "dev.example.app${index + 1}"
                nonLocalizedLabel = label
            }
            AppItem(ApplicationInfoWrapper(info).loadLabel(app.packageManager), null)
        }
        setFlow(vm, "_appsMain", apps)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> setFlow(vm: VaultViewModel, name: String, value: T) {
        val field = VaultViewModel::class.java.getDeclaredField(name)
        field.isAccessible = true
        (field.get(vm) as MutableStateFlow<T>).value = value
    }

    @Test
    fun capturePrimaryScreens() {
        for (tab in 0..3) {
            val vm = vm()
            capture(listOf("estado", "apps", "privacidad", "ajustes")[tab]) {
                PhantomTheme {
                    VaultShell(tab = tab, onTab = {}) {
                        when (tab) {
                            0 -> DashboardScreen(vm, false, {})
                            1 -> AppsScreen(vm, false)
                            2 -> PrivacyScreen(vm, false)
                            else -> SettingsScreen(vm, false)
                        }
                    }
                }
            }
        }
        capture("pin") {
            PhantomTheme {
                LockPanel(0, listOf(7, 2, 4, 1, 9, 5, 3, 8, 6, 0), false, true, {}, {}, {}, {})
            }
        }
        capture("sin-perfil") {
            val vm = VaultViewModel(app)
            PhantomTheme { VaultShell(0, {}) { DashboardScreen(vm, true, {}) } }
        }
    }

    @Test
    fun captureSettingsDialogs() {
        val vm = vm()
        capture("dialogo-pin") {
            PhantomTheme {
                VaultShell(3, {}) { SettingsScreen(vm, false) }
                PinDialog("Establecer PIN maestro", {}, { false })
            }
        }
        capture("dialogo-coaccion", 1.3f) {
            PhantomTheme {
                VaultShell(3, {}) { SettingsScreen(vm, false) }
                DuressDialog({}, { _, _ -> false })
            }
        }
    }

    @Test
    @Config(qualifiers = "es-rMX-w360dp-h800dp-xxhdpi")
    fun captureLargeText() {
        val vm = vm()
        capture("ajustes-texto-grande", 1.3f) {
            PhantomTheme { VaultShell(3, {}) { SettingsScreen(vm, false) } }
        }
        capture("pin-texto-grande", 1.3f) {
            PhantomTheme { LockPanel(6, (0..9).toList(), true, true, {}, {}, {}, {}) }
        }
    }

    @Test
    @Config(qualifiers = "es-rMX-w1024dp-h900dp-xhdpi")
    fun captureExpandedNavigation() {
        val vm = vm()
        capture("tablet") {
            PhantomTheme { VaultShell(0, {}) { DashboardScreen(vm, false, {}) } }
        }
    }

    private fun capture(name: String, fontScale: Float = 1f, content: @Composable () -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        val activity = controller.get()
        @Suppress("DEPRECATION")
        activity.resources.updateConfiguration(android.content.res.Configuration(activity.resources.configuration)
            .apply { this.fontScale = fontScale }, activity.resources.displayMetrics)
        controller.setup()
        activity.setContent(content = content)
        controller.visible()
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        val view = activity.window.decorView
        val width = activity.resources.displayMetrics.widthPixels
        val height = activity.resources.displayMetrics.heightPixels
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        // Compose dialogs own a separate Android Window, outside the activity decor.
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.let { dialog ->
            val dialogView = dialog.window!!.decorView
            dialogView.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST))
            dialogView.layout(0, 0, dialogView.measuredWidth, dialogView.measuredHeight)
            shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
            canvas.drawColor(android.graphics.Color.argb((255 * dialog.window!!.attributes.dimAmount).toInt(), 0, 0, 0))
            canvas.save()
            canvas.translate((width - dialogView.width) / 2f, (height - dialogView.height) / 2f)
            dialogView.draw(canvas)
            canvas.restore()
        }
        val sampled = HashSet<Int>()
        for (y in 0 until height step 8) for (x in 0 until width step 8) sampled.add(bitmap.getPixel(x, y))
        assertTrue("Capture must contain rendered content ($name): ${sampled.size}", sampled.size > 50)
        val directory = File("build/reports/visual-review").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        controller.pause().stop().destroy()
    }
}
