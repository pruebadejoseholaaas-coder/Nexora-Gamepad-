package com.nexora.gamepad

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayoutPreviewTest {

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h360dp-land-xhdpi")
    fun captures1600x720() = capture(1600, 720, "nexora-1600x720.png")

    @Test
    @Config(sdk = [35], qualifiers = "w640dp-h360dp-land-xhdpi")
    fun captures1280x720() = capture(1280, 720, "nexora-1280x720.png")

    @Test
    @Config(sdk = [35], qualifiers = "w600dp-h360dp-land-xhdpi")
    fun captures1200x720() = capture(1200, 720, "nexora-1200x720.png")


    private fun collectLabels(view: View, labels: MutableMap<String, Int>) {
        if (view is android.widget.TextView) {
            labels[view.text.toString()] = view.height
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                collectLabels(view.getChildAt(index), labels)
            }
        }
    }

    private fun capture(widthPx: Int, heightPx: Int, filename: String) {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        try {
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            assertTrue("La actividad debe mostrar la vista principal del mando", content.childCount > 0)
            val controllerView: View = content.getChildAt(0)

            // Medir y colocar explícitamente la vista principal en píxeles exactos.
            val widthSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
            controllerView.measure(widthSpec, heightSpec)
            controllerView.layout(0, 0, widthPx, heightPx)
            assertEquals(widthPx, controllerView.width)
            assertEquals(heightPx, controllerView.height)

            val visibleLabels = linkedMapOf<String, Int>()
            collectLabels(controllerView, visibleLabels)
            val requiredLabels = setOf(
                "NEXORA GAMEPAD", "CONECTAR", "AJUSTES",
                "LT", "LB", "SELECT", "START", "RB", "RT",
                "L3", "R3", "A", "B", "X", "Y",
                "MAPEAR", "DESCONECTAR"
            )
            assertTrue(
                "Faltan etiquetas de controles: ${requiredLabels - visibleLabels.keys}",
                visibleLabels.keys.containsAll(requiredLabels)
            )
            assertTrue(
                "El título sigue teniendo una altura insuficiente",
                (visibleLabels["NEXORA GAMEPAD"] ?: 0) >= 30
            )

            // Dibujar la vista del mando (no la ventana ni el decor view) sobre un Bitmap.
            val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            controllerView.draw(Canvas(bitmap))

            // Evita aceptar una captura vacía o con únicamente el color de fondo.
            val colors = HashSet<Int>()
            var y = 0
            while (y < heightPx) {
                var x = 0
                while (x < widthPx) {
                    colors.add(bitmap.getPixel(x, y))
                    x += 4
                }
                y += 4
            }
            assertTrue(
                "La captura $filename parece contener solo el fondo: ${colors.size} colores",
                colors.size > 20
            )

            val outputDirectory = File(
                System.getProperty("nexora.preview.dir") ?: "build/outputs/layout-preview"
            )
            assertTrue("No se pudo crear el directorio de capturas", outputDirectory.mkdirs() || outputDirectory.isDirectory)
            val output = File(outputDirectory, filename)
            output.outputStream().use { stream ->
                assertTrue("No se pudo codificar $filename", bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
            }
            assertTrue("La captura $filename está vacía", output.length() > 10_000)
            bitmap.recycle()
        } finally {
            activity.finish()
        }
    }
}
