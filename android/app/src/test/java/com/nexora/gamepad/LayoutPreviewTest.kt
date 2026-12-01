package com.nexora.gamepad

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.SeekBar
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


    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h360dp-land-xhdpi")
    fun profilesRestoreIndependentSettingsAndMappings() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        try {
            val preferences = activity.getSharedPreferences("nexora_settings", 0)
            preferences.edit()
                .putFloat("profile_GENERAL_sensitivity", 0.75f)
                .putFloat("profile_GENERAL_deadzone", 0.10f)
                .putString("profile_GENERAL_map_A", "X")
                .putFloat("profile_PPSSPP_sensitivity", 1.30f)
                .putFloat("profile_PPSSPP_deadzone", 0.02f)
                .putString("profile_PPSSPP_face_layout", "NINTENDO")
                .putString("profile_PPSSPP_map_A", "B")
                .putFloat("profile_ACCION_sensitivity", 0.95f)
                .putFloat("profile_ACCION_deadzone", 0.12f)
                .putFloat("profile_PERSONAL_sensitivity", 1.20f)
                .putFloat("profile_PERSONAL_deadzone", 0.15f)
                .apply()

            val buttons = readField<Map<String, Button>>(activity, "profileButtons")
            val mappings = readField<Map<String, String>>(activity, "buttonMapping")

            buttons.getValue("GENERAL").performClick()
            assertEquals("GENERAL", preferences.getString("active_profile", null))
            assertEquals(0.75f, readField<Number>(activity, "stickSensitivity").toFloat(), 0.001f)
            assertEquals(0.10f, readField<Number>(activity, "stickDeadzone").toFloat(), 0.001f)
            assertEquals("X", mappings["A"])

            buttons.getValue("PPSSPP").performClick()
            assertEquals("PPSSPP", preferences.getString("active_profile", null))
            assertEquals(1.30f, readField<Number>(activity, "stickSensitivity").toFloat(), 0.001f)
            assertEquals(0.02f, readField<Number>(activity, "stickDeadzone").toFloat(), 0.001f)
            assertEquals("NINTENDO", readField<String>(activity, "faceLayout"))
            assertEquals("B", mappings["A"])

            buttons.getValue("ACCION").performClick()
            assertEquals(0.95f, readField<Number>(activity, "stickSensitivity").toFloat(), 0.001f)
            assertEquals(0.12f, readField<Number>(activity, "stickDeadzone").toFloat(), 0.001f)

            buttons.getValue("PERSONAL").performClick()
            assertEquals("PERSONAL", preferences.getString("active_profile", null))
            assertEquals(1.20f, readField<Number>(activity, "stickSensitivity").toFloat(), 0.001f)
            assertEquals(0.15f, readField<Number>(activity, "stickDeadzone").toFloat(), 0.001f)

            val sensitivity = readField<SeekBar>(activity, "sensitivityControl")
            sensitivity.progress = 60
            assertEquals(1.10f, preferences.getFloat("profile_PERSONAL_sensitivity", 0f), 0.001f)
        } finally {
            activity.finish()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> readField(activity: MainActivity, name: String): T {
        val field = activity.javaClass.getDeclaredField(name)
        field.isAccessible = true
        return field.get(activity) as T
    }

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
