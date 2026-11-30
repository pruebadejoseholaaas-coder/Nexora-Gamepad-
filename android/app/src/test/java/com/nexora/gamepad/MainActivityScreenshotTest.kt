package com.nexora.gamepad

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

private fun ViewGroup.childrenForDiagnostics(out: StringBuilder, prefix: String = "") {
    for (index in 0 until childCount) {
        val child = getChildAt(index)
        out.appendLine("${prefix}[${index}] ${child.javaClass.simpleName} ${child.left},${child.top}-${child.right},${child.bottom} size=${child.width}x${child.height} visibility=${child.visibility}")
        if (child is ViewGroup) child.childrenForDiagnostics(out, prefix + "  ")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "land")
class MainActivityScreenshotTest {
    @Test
    fun renderControllerAt1200x720() {
        val application = RuntimeEnvironment.getApplication()
        application.getSharedPreferences("nexora_settings", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("connection_setup_completed", true)
            .apply()

        // Match the requested 1200x720 display at 240 dpi (800x480 dp).
        val appMetrics = application.resources.displayMetrics
        appMetrics.widthPixels = 1200
        appMetrics.heightPixels = 720
        appMetrics.density = 1.5f
        appMetrics.densityDpi = 240
        appMetrics.scaledDensity = 1.5f

        val activityController = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val activity = activityController.get()
        val metrics = activity.resources.displayMetrics
        metrics.widthPixels = 1200
        metrics.heightPixels = 720
        metrics.density = 1.5f
        metrics.densityDpi = 240
        metrics.scaledDensity = 1.5f

        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        assertEquals("La actividad debe contener la vista principal", 1, content.childCount)
        val controllerRoot = content.getChildAt(0)
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY)
        controllerRoot.measure(widthSpec, heightSpec)
        controllerRoot.layout(0, 0, 1200, 720)
        controllerRoot.requestLayout()
        controllerRoot.forceLayout()

        val bitmap = Bitmap.createBitmap(1200, 720, Bitmap.Config.ARGB_8888)
        activity.window.decorView.measure(widthSpec, heightSpec)
        activity.window.decorView.layout(0, 0, 1200, 720)
        activity.window.decorView.draw(Canvas(bitmap))

        val output = File("build/reports/nexora-layout-1200x720.png")
        output.parentFile?.mkdirs()
        output.outputStream().use { stream ->
            assertTrue("No se pudo guardar la captura PNG", bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }

        assertEquals(1200, bitmap.width)
        assertEquals(720, bitmap.height)
        assertTrue("La captura parece estar vacía", output.length() > 10_000)
        val sampledColors = mutableSetOf<Int>()
        for (y in 0 until 720 step 4) {
            for (x in 0 until 1200 step 4) {
                sampledColors.add(bitmap.getPixel(x, y))
            }
        }
        val diagnostic = buildString {
            appendLine("root=${controllerRoot.javaClass.name} ${controllerRoot.width}x${controllerRoot.height} children=${(controllerRoot as? ViewGroup)?.childCount}")
            appendLine("content=${content.width}x${content.height}")
            if (controllerRoot is ViewGroup) controllerRoot.childrenForDiagnostics(this)
            appendLine("sampledColors=${sampledColors.size}")
        }
        File("build/reports/nexora-layout-diagnostic.txt").apply {
            parentFile?.mkdirs()
            writeText(diagnostic)
        }
        println(diagnostic)
        assertTrue("La captura solo contiene un color; los controles no se dibujaron (colores=${sampledColors.size})", sampledColors.size > 1)

        bitmap.recycle()
        activityController.pause().stop().destroy()
    }
}
