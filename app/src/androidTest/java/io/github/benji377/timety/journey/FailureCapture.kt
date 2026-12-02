package io.github.benji377.timety.journey

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.geometry.Offset
import androidx.core.graphics.withTranslation
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.File

/**
 * Saves what the screen showed when a journey failed, for runs nobody watched, such as CI: a
 * screenshot with the last tap ringed in red, and the screen's text. Then [cleanUp] runs, pass or
 * fail, so the screenshot is taken while the app is still open.
 *
 * Managed devices copy the files to
 * `app/build/outputs/managed_device_android_test_additional_output/`; elsewhere they stay in the
 * test app's external files folder.
 */
class FailureCapture(
    private val lastTap: () -> Offset?,
    private val screenText: () -> String,
    private val cleanUp: () -> Unit,
) : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            try {
                base.evaluate()
            } catch (failure: Throwable) {
                runCatching { save(description) }.onFailure { failure.addSuppressed(it) }
                throw failure
            } finally {
                cleanUp()
            }
        }
    }

    private fun save(description: Description) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val folder = InstrumentationRegistry.getArguments().getString(OUTPUT_DIR_ARGUMENT)?.let(::File)
            ?: instrumentation.context.getExternalFilesDir(null)
            ?: return
        folder.mkdirs()
        val name = "${description.testClass.simpleName}-${description.methodName}".replace(UNSAFE_CHARACTERS, "_")
        File(folder, "$name.txt").writeText(runCatching { screenText() }.getOrElse { "Screen not readable: $it" })
        // The test emulator's own screenshot comes out black, so the app's windows are drawn
        // one over the other instead, the first being the full screen, with a dialog's dimmed backdrop.
        val screen = drawWindows() ?: return
        val canvas = Canvas(screen)
        lastTap()?.let { tap -> markTap(canvas, tap) }
        File(folder, "$name.png").outputStream().use { screen.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
    }

    // Listing the app's windows needs Android 10; older devices get the screen's text only.
    private fun drawWindows(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        var screen: Bitmap? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val views = WindowInspector.getGlobalWindowViews().filter { it.isShown && it.width > 0 }
            val first = views.firstOrNull() ?: return@runOnMainSync
            val bitmap = Bitmap.createBitmap(first.width, first.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val at = IntArray(2)
            views.forEach { view ->
                val params = view.layoutParams as? WindowManager.LayoutParams
                if (params != null && params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                    canvas.drawColor(Color.argb((params.dimAmount * OPAQUE).toInt(), 0, 0, 0))
                }
                view.getLocationOnScreen(at)
                canvas.withTranslation(at[0].toFloat(), at[1].toFloat()) { view.draw(this) }
            }
            screen = bitmap
        }
        return screen
    }

    // A ring with a dot at its center, where the finger came down.
    private fun markTap(canvas: Canvas, at: Offset) {
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.RED
            style = Paint.Style.STROKE
            strokeWidth = RING_WIDTH
        }
        canvas.drawCircle(at.x, at.y, RING_RADIUS, ring)
        canvas.drawCircle(at.x, at.y, DOT_RADIUS, Paint(ring).apply { style = Paint.Style.FILL })
    }

    private companion object {
        // Where the test platform collects extra files from a managed device.
        const val OUTPUT_DIR_ARGUMENT = "additionalTestOutputDir"
        const val PNG_QUALITY = 100
        const val OPAQUE = 255
        const val RING_RADIUS = 48f
        const val RING_WIDTH = 8f
        const val DOT_RADIUS = 8f
        val UNSAFE_CHARACTERS = Regex("[^A-Za-z0-9_.-]")
    }
}
