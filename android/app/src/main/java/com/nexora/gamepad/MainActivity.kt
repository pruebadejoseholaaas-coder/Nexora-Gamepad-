package com.nexora.gamepad

import android.app.Activity
import android.app.AlertDialog
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.graphics.Canvas
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.ScrollView
import android.widget.ArrayAdapter
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val port = 26760
    @Volatile private var host = "192.168.1.100"
    @Volatile private var hostAddress: InetAddress? = null
    @Volatile private var connected = false
    @Volatile private var lastResponseAt = 0L
    @Volatile private var lastHelloAt = 0L
    @Volatile private var pairingStartedAt = 0L
    @Volatile private var connectionWarningShown = false
    @Volatile private var lastRumbleAt = 0L
    @Volatile private var rejectedByServer = false
    @Volatile private var pairingCode = ""
    @Volatile private var running = false
    private var socket: DatagramSocket? = null
    private var sender: ScheduledExecutorService? = null
    private val lock = Any()
    private val pressed = mutableSetOf<String>()
    private val axes = mutableMapOf("leftX" to 0.0, "leftY" to 0.0, "rightX" to 0.0, "rightY" to 0.0, "leftTrigger" to 0.0, "rightTrigger" to 0.0)
    private lateinit var status: TextView
    private lateinit var ipField: EditText
    private lateinit var codeField: EditText
    private lateinit var connectionMessage: TextView
    private lateinit var connectButton: Button
    private var connectionDialog: AlertDialog? = null
    private var haptics = true
    private var vibrationAvailable = false
    private var stickSensitivity = 1.0f
    private var stickDeadzone = 0.08f
    private var transport = "WIFI"
    private lateinit var transportHelp: TextView
    private val transportButtons = mutableMapOf<String, Button>()
    private val profileButtons = mutableMapOf<String, Button>()
    private var activeProfile = "GENERAL"
    private var faceLayout = "XBOX"
    private lateinit var faceLayoutButton: Button
    private val faceButtons = mutableMapOf<String, Button>()
    private val controlButtons = mutableMapOf<String, Pair<String, Button>>()
    private val buttonMapping = mutableMapOf<String, String>()
    private lateinit var sensitivityControl: SeekBar
    private lateinit var deadzoneControl: SeekBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.decorView.systemUiVisibility = 5894 or 1024 or 512 or 4096
        val preferences = getSharedPreferences("nexora_settings", MODE_PRIVATE)
        host = preferences.getString("pc_ip", host) ?: host
        vibrationAvailable = deviceVibrator() != null
        haptics = preferences.getBoolean("haptics", true) && vibrationAvailable
        transport = preferences.getString("transport", "WIFI") ?: "WIFI"
        activeProfile = (preferences.getString("active_profile", "GENERAL") ?: "GENERAL")
            .takeIf { it in setOf("GENERAL", "PPSSPP", "ACCION", "PERSONAL") } ?: "GENERAL"
        faceLayout = (preferences.getString("profile_${activeProfile}_face_layout", "XBOX") ?: "XBOX")
            .takeIf { it in setOf("XBOX", "NINTENDO") } ?: "XBOX"
        loadButtonMapping()
        val profileDefaults = profileValues(activeProfile)
        stickSensitivity = preferences.getFloat("profile_${activeProfile}_sensitivity", profileDefaults.first).coerceIn(0.5f, 1.5f)
        stickDeadzone = preferences.getFloat("profile_${activeProfile}_deadzone", profileDefaults.second).coerceIn(0.0f, 0.25f)
        buildInterface()
        // Mostrar la configuración hasta que se complete el primer emparejamiento.
        // Si el usuario cierra el diálogo o la conexión falla, volverá a aparecer al abrir la app.
        window.decorView.post {
            val prefs = getSharedPreferences("nexora_settings", MODE_PRIVATE)
            if (!prefs.getBoolean("connection_setup_completed", false) && !isFinishing) {
                showConnectionDialog()
            }
        }
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setBackgroundColor(Color.rgb(7, 21, 46))
            // Mantener todos los controles dentro del área segura en teléfonos con notch o esquinas curvas.
            setOnApplyWindowInsetsListener { view, insets ->
                val cutoutSafeInsets = if (Build.VERSION.SDK_INT >= 28) {
                    val cutout = insets.displayCutout
                    intArrayOf(
                        cutout?.safeInsetLeft ?: 0,
                        cutout?.safeInsetTop ?: 0,
                        cutout?.safeInsetRight ?: 0,
                        cutout?.safeInsetBottom ?: 0
                    )
                } else intArrayOf(0, 0, 0, 0)
                val safeLeft = maxOf(insets.systemWindowInsetLeft, cutoutSafeInsets[0])
                val safeTop = maxOf(insets.systemWindowInsetTop, cutoutSafeInsets[1])
                val safeRight = maxOf(insets.systemWindowInsetRight, cutoutSafeInsets[2])
                val safeBottom = maxOf(insets.systemWindowInsetBottom, cutoutSafeInsets[3])
                val roundedTopLeft = if (Build.VERSION.SDK_INT >= 31) insets.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0 else 0
                val roundedTopRight = if (Build.VERSION.SDK_INT >= 31) insets.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0 else 0
                val roundedBottomLeft = if (Build.VERSION.SDK_INT >= 31) insets.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0 else 0
                val roundedBottomRight = if (Build.VERSION.SDK_INT >= 31) insets.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0 else 0
                view.setPadding(
                    dp(10) + maxOf(safeLeft, roundedTopLeft, roundedBottomLeft),
                    dp(5) + maxOf(safeTop, roundedTopLeft, roundedTopRight),
                    dp(10) + maxOf(safeRight, roundedTopRight, roundedBottomRight),
                    dp(5) + maxOf(safeBottom, roundedBottomLeft, roundedBottomRight)
                )
                insets
            }
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply { text = "NEXORA GAMEPAD"; textSize = 16f; setTextColor(Color.WHITE); setTypeface(null, android.graphics.Typeface.BOLD) }, LinearLayout.LayoutParams(0, -2, 1f))
        status = TextView(this).apply { text = "● SIN CONEXIÓN"; textSize = 12f; setTextColor(Color.rgb(255, 190, 90)) }
        header.addView(status)
        val headerConnectButton = Button(this).apply {
            text = "CONECTAR"; textSize = 9f; minHeight = 0
            setPadding(dp(7), 0, dp(7), 0); setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.rgb(25, 113, 194))
            setOnClickListener { showConnectionDialog() }
        }
        header.addView(headerConnectButton)
        val settingsButton = Button(this).apply {
            text = "AJUSTES"; textSize = 9f; minHeight = 0
            setPadding(dp(8), 0, dp(8), 0); setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.rgb(17, 59, 105))
        }
        header.addView(settingsButton)
        root.addView(header)

        val profileRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        listOf("GENERAL" to "GENERAL", "PPSSPP" to "PPSSPP", "ACCION" to "ACCIÓN", "PERSONAL" to "PERSONAL").forEach { (key, label) ->
            val profileButton = Button(this).apply {
                text = label
                textSize = 8f
                minHeight = 0
                minWidth = 0
                setPadding(2, 0, 2, 0)
                setOnClickListener { applyProfile(key) }
            }
            profileButtons[key] = profileButton
            profileRow.addView(profileButton, LinearLayout.LayoutParams(0, 24, 1f))
        }
        

        val tuning = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val sensitivityLabel = TextView(this).apply { text = "Sensibilidad"; textSize = 11f; setTextColor(Color.WHITE) }
        tuning.addView(sensitivityLabel)
        sensitivityControl = SeekBar(this).apply {
            max = 100
            progress = ((stickSensitivity - 0.5f) * 100f).roundToInt().coerceIn(0,100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        stickSensitivity = 0.5f + progress / 100f
                        getSharedPreferences("nexora_settings", MODE_PRIVATE).edit().putFloat("profile_${activeProfile}_sensitivity", stickSensitivity).apply()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        tuning.addView(sensitivityControl, LinearLayout.LayoutParams(0, 24, 1f))
        val deadzoneLabel = TextView(this).apply { text = "Zona muerta"; textSize = 11f; setTextColor(Color.WHITE) }
        tuning.addView(deadzoneLabel)
        deadzoneControl = SeekBar(this).apply {
            max = 25
            progress = (stickDeadzone * 100f).roundToInt().coerceIn(0,25)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        stickDeadzone = progress / 100f
                        getSharedPreferences("nexora_settings", MODE_PRIVATE).edit().putFloat("profile_${activeProfile}_deadzone", stickDeadzone).apply()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        tuning.addView(deadzoneControl, LinearLayout.LayoutParams(0, 24, 1f))
        

        // Ajustar el mando al espacio lógico real. La referencia visual es 1600x720
        // en horizontal a 320 dpi (800x360 dp); otras resoluciones usan la misma
        // distribución proporcional para conservar controles visibles y táctiles.
        val density = resources.displayMetrics.density
        val screenHeightDp = (resources.displayMetrics.heightPixels / density).toInt()
        val screenWidthDp = (resources.displayMetrics.widthPixels / density).toInt()
        val safeWidthDp = (screenWidthDp - 20).coerceAtLeast(1)
        val controlColumnDp = safeWidthDp / 4.2f
        val stickSizeDp = minOf(screenHeightDp * 0.40f, controlColumnDp * 0.94f)
            .toInt().coerceIn(76, 168)
        val stickSize = dp(stickSizeDp)
        val shoulderScale = (screenHeightDp / 400f).coerceIn(0.62f, 1f)
        val shoulderRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        val shoulderSpecs = listOf(
            Triple("LT", "LT", (76 * shoulderScale).toInt()), Triple("LB", "LB", (66 * shoulderScale).toInt()),
            Triple("SELECT", "BACK", (60 * shoulderScale).toInt()), Triple("START", "START", (60 * shoulderScale).toInt()),
            Triple("RB", "RB", (66 * shoulderScale).toInt()), Triple("RT", "RT", (76 * shoulderScale).toInt())
        )
        shoulderSpecs.forEach { (label, key, diameter) ->
            val slot = LinearLayout(this).apply { gravity = Gravity.CENTER }
            slot.addView(roundControlButton(label, key, diameter), LinearLayout.LayoutParams(dp(diameter), dp(diameter)))
            shoulderRow.addView(slot, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(shoulderRow, LinearLayout.LayoutParams(-1, -2))

        val game = LinearLayout(this).apply { gravity = Gravity.CENTER; clipChildren = false }
        val directionPad = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        directionPad.addView(dpad(), LinearLayout.LayoutParams(stickSize, stickSize))
        game.addView(directionPad, LinearLayout.LayoutParams(0, -1, 1.05f))

        val leftStick = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        leftStick.addView(JoystickView("leftX", "leftY"), LinearLayout.LayoutParams(stickSize, stickSize))
        leftStick.addView(roundControlButton("L3", "LS", 30), LinearLayout.LayoutParams(dp(30), dp(30)))
        game.addView(leftStick, LinearLayout.LayoutParams(0, -1, 1.1f))

        val rightStick = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        rightStick.addView(JoystickView("rightX", "rightY"), LinearLayout.LayoutParams(stickSize, stickSize))
        rightStick.addView(roundControlButton("R3", "RS", 30), LinearLayout.LayoutParams(dp(30), dp(30)))
        game.addView(rightStick, LinearLayout.LayoutParams(0, -1, 1.1f))

        val face = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; clipChildren = false }
        val faceSizeDp = minOf(screenHeightDp * 0.16f, controlColumnDp * 0.34f).toInt().coerceIn(36, 62)
        val faceSize = dp(faceSizeDp)
        val row1 = LinearLayout(this).apply { gravity = Gravity.CENTER }; row1.addView(faceButton("Y", faceSizeDp), LinearLayout.LayoutParams(faceSize,faceSize))
        val row2 = LinearLayout(this).apply { gravity = Gravity.CENTER }; row2.addView(faceButton("X", faceSizeDp), LinearLayout.LayoutParams(faceSize,faceSize)); row2.addView(faceButton("B", faceSizeDp), LinearLayout.LayoutParams(faceSize,faceSize))
        val row3 = LinearLayout(this).apply { gravity = Gravity.CENTER }; row3.addView(faceButton("A", faceSizeDp), LinearLayout.LayoutParams(faceSize,faceSize))
        face.addView(row1); face.addView(row2); face.addView(row3)
        game.addView(face, LinearLayout.LayoutParams(0,-1,1f))
        root.addView(game, LinearLayout.LayoutParams(-1,0,1f))

        val footer = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun footerButton(label: String, action: () -> Unit): Button = Button(this).apply {
            text = label
            textSize = 10f
            minHeight = dp(36)
            setPadding(dp(9), dp(2), dp(9), dp(2))
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.rgb(17, 59, 105))
            setOnClickListener { action() }
        }
        faceLayoutButton = footerButton("", ::toggleFaceLayout)
        footer.addView(faceLayoutButton)
        footer.addView(footerButton("MAPEAR", ::showButtonMappingEditor))
        lateinit var vibrationButton: Button
        vibrationButton = footerButton(
            if (vibrationAvailable) {
                if (haptics) "VIBRACIÓN: ACTIVADA" else "VIBRACIÓN: DESACTIVADA"
            } else {
                "VIBRACIÓN: NO DISPONIBLE"
            }
        ) {
            if (!vibrationAvailable) return@footerButton
            haptics = !haptics
            if (!haptics) stopRumble()
            getSharedPreferences("nexora_settings", MODE_PRIVATE).edit().putBoolean("haptics", haptics).apply()
            vibrationButton.text = if (haptics) "VIBRACIÓN: ACTIVADA" else "VIBRACIÓN: DESACTIVADA"
        }
        vibrationButton.isEnabled = vibrationAvailable
        footer.addView(vibrationButton)
        footer.addView(footerButton("DESCONECTAR") { disconnect("Desconectado") })
        root.addView(footer, LinearLayout.LayoutParams(-1, dp(44)))
        settingsButton.setOnClickListener {
            val settingsPanel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(4))
            }
            settingsPanel.addView(profileRow, LinearLayout.LayoutParams(-1, 44))
            settingsPanel.addView(tuning, LinearLayout.LayoutParams(-1, 48))
            val settingsDialog = AlertDialog.Builder(this).setTitle("Perfiles y sensibilidad")
                .setView(settingsPanel).setPositiveButton("Listo", null).create()
            settingsDialog.setOnDismissListener { settingsPanel.removeAllViews() }
            settingsDialog.show()
        }
        setContentView(root)
        applyProfile(activeProfile)

    }

    private fun showConnectionDialog() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 8, 22, 4)
        }
        panel.addView(TextView(this).apply {
            text = "1. Abre Nexora Gamepad en Windows y pulsa «Iniciar conexión».\n2. Windows mostrará la dirección IPv4 y generará el código de seis dígitos.\n3. Escribe aquí esos datos y pulsa «Conectar»."
            textSize = 14f
            setTextColor(Color.DKGRAY)
        })
        connectionMessage = TextView(this).apply {
            text = "Introduce la IP y el código que aparecen en Windows."
            textSize = 12f
            setTextColor(Color.rgb(35, 100, 170))
            setPadding(0, 8, 0, 8)
        }
        panel.addView(connectionMessage)
        ipField = EditText(this).apply {
            setSingleLine(true); setText(host); hint = "Dirección IPv4 de la PC (ej. 192.168.1.10)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        panel.addView(ipField, LinearLayout.LayoutParams(-1, 52))
        codeField = EditText(this).apply {
            setSingleLine(true); hint = "Código que aparece en Windows (6 números)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        panel.addView(codeField, LinearLayout.LayoutParams(-1, 52))
        panel.addView(TextView(this).apply {
            text = "TIPO DE CONEXIÓN"
            textSize = 12f; setTextColor(Color.DKGRAY)
        })
        transportButtons.clear()
        val transportRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val transportOptions = listOf("WIFI" to "WI-FI", "USB" to "USB", "BLUETOOTH" to "BLUETOOTH")
        transportOptions.forEach { (key, label) ->
            val option = Button(this).apply {
                text = label; textSize = 10f
                setOnClickListener {
                    transport = key
                    getSharedPreferences("nexora_settings", MODE_PRIVATE).edit().putString("transport", transport).apply()
                    updateTransportHelp()
                }
            }
            transportButtons[key] = option
            transportRow.addView(option, LinearLayout.LayoutParams(0, 42, 1f))
        }
        panel.addView(transportRow)
        transportHelp = TextView(this).apply { textSize = 11f; setTextColor(Color.DKGRAY); gravity = Gravity.CENTER }
        panel.addView(transportHelp, LinearLayout.LayoutParams(-1, 58))
        updateTransportHelp()
        val dialog = AlertDialog.Builder(this)
            .setTitle("Conectar teléfono con PC")
            .setView(ScrollView(this).apply { addView(panel) })
            .setNegativeButton("Cerrar", null)
            .setPositiveButton("Conectar", null)
            .create()
        connectionDialog = dialog
        dialog.setOnShowListener {
            connectButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            connectButton.setOnClickListener {
                if (connectToPc()) {
                    connectButton.isEnabled = false
                    connectButton.text = "BUSCANDO..."
                }
            }
        }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.white)
    }

    private fun profileValues(profile: String): Pair<Float, Float> = when (profile) {
        "PPSSPP" -> Pair(1.15f, 0.05f)
        "ACCION" -> Pair(0.95f, 0.12f)
        "PERSONAL" -> Pair(1.0f, 0.08f)
        else -> Pair(1.0f, 0.08f)
    }

    private fun applyProfile(profile: String) {
        activeProfile = profile
        val preferences = getSharedPreferences("nexora_settings", MODE_PRIVATE)
        val defaults = profileValues(profile)
        stickSensitivity = preferences.getFloat("profile_${profile}_sensitivity", defaults.first).coerceIn(0.5f, 1.5f)
        stickDeadzone = preferences.getFloat("profile_${profile}_deadzone", defaults.second).coerceIn(0.0f, 0.25f)
        preferences.edit().putString("active_profile", profile).apply()
        if (::sensitivityControl.isInitialized) sensitivityControl.progress = ((stickSensitivity - 0.5f) * 100f).roundToInt().coerceIn(0, 100)
        if (::deadzoneControl.isInitialized) deadzoneControl.progress = (stickDeadzone * 100f).roundToInt().coerceIn(0, 25)
        faceLayout = (preferences.getString("profile_${profile}_face_layout", "XBOX") ?: "XBOX")
            .takeIf { it in setOf("XBOX", "NINTENDO") } ?: "XBOX"
        loadButtonMapping()
        updateFaceLayout()
        profileButtons.forEach { (key, button) ->
            val selected = key == profile
            button.backgroundTintList = ColorStateList.valueOf(
                if (selected) Color.rgb(30, 115, 170) else Color.rgb(45, 53, 68)
            )
            button.setTextColor(Color.WHITE)
            button.alpha = if (selected) 1.0f else 0.78f
        }
    }

    private fun mappedButton(position: String): String = buttonMapping[position] ?: position

    private fun faceButton(position: String, diameterDp: Int): Button {
        val button = roundControlButton(position, position, diameterDp)
        button.text = mappedButton(position)
        faceButtons[position] = button
        return button
    }

    private val mappableButtons = listOf("A", "B", "X", "Y", "UP", "DOWN", "LEFT", "RIGHT", "LB", "RB", "BACK", "START", "LS", "RS")

    private fun defaultButtonMapping(): Map<String, String> {
        val defaults = mappableButtons.associateWith { it }.toMutableMap()
        if (faceLayout == "NINTENDO") {
            defaults["A"] = "B"
            defaults["B"] = "A"
            defaults["X"] = "Y"
            defaults["Y"] = "X"
        }
        return defaults
    }

    private fun loadButtonMapping() {
        val prefs = getSharedPreferences("nexora_settings", MODE_PRIVATE)
        val defaults = defaultButtonMapping()
        synchronized(lock) {
            buttonMapping.clear()
            mappableButtons.forEach { position ->
                val saved = prefs.getString("profile_${activeProfile}_map_$position", defaults[position])
                buttonMapping[position] = saved?.takeIf { it in mappableButtons } ?: defaults.getValue(position)
            }
        }
    }

    private fun updateFaceLayout() {
        controlButtons.forEach { (key, entry) ->
            val (label, button) = entry
            val mapped = buttonMapping[key] ?: key
            button.text = if (mapped == key) label else "$label -> $mapped"
        }
        if (::faceLayoutButton.isInitialized) faceLayoutButton.text = if (faceLayout == "NINTENDO") "DISEÑO: NINTENDO" else "DISEÑO: XBOX"
    }

    private fun toggleFaceLayout() {
        synchronized(lock) { pressed.removeAll(setOf("A", "B", "X", "Y")) }
        faceLayout = if (faceLayout == "XBOX") "NINTENDO" else "XBOX"
        getSharedPreferences("nexora_settings", MODE_PRIVATE).edit().putString("profile_${activeProfile}_face_layout", faceLayout).apply()
        loadButtonMapping()
        updateFaceLayout()
    }

    private fun showButtonMappingEditor() {
        val choices = mappableButtons
        val spinners = linkedMapOf<String, Spinner>()
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 12, 24, 4) }
        choices.forEach { position ->
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply {
                text = "Botón $position"
                setTextColor(Color.BLACK)
                textSize = 15f
            }, LinearLayout.LayoutParams(0, 48, 1f))
            val spinner = Spinner(this)
            spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices)
            spinner.setSelection(choices.indexOf(buttonMapping[position]).coerceAtLeast(0))
            spinners[position] = spinner
            row.addView(spinner, LinearLayout.LayoutParams(120, 48))
            panel.addView(row)
        }
        val scroll = ScrollView(this).apply { addView(panel) }
        AlertDialog.Builder(this)
            .setTitle("Personalizar controles")
            .setMessage("Cambia la función de los botones, la cruceta y las pulsaciones de los sticks. Se guarda en el perfil actual.")
            .setView(scroll)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar") { _, _ ->
                val editor = getSharedPreferences("nexora_settings", MODE_PRIVATE).edit()
                synchronized(lock) {
                    pressed.removeAll(mappableButtons.toSet())
                    spinners.forEach { (position, spinner) ->
                        val mapped = spinner.selectedItem.toString()
                        buttonMapping[position] = mapped
                        editor.putString("profile_${activeProfile}_map_$position", mapped)
                    }
                }
                editor.apply()
                updateFaceLayout()
            }
            .show()
    }

    private fun updateTransportHelp() {
        if (!::transportHelp.isInitialized) return
        transportHelp.text = when (transport) {
            "USB" -> "USB: conecta el cable, activa «Anclaje USB» y usa la IPv4 del adaptador USB que aparece en Windows."
            "BLUETOOTH" -> "Bluetooth: empareja los equipos, activa «Anclaje Bluetooth» y conecta Windows a la red PAN."
            else -> "Wi-Fi: conecta el teléfono y la PC a la misma red. Es la opción recomendada para empezar."
        }
        transportButtons.forEach { (key, button) ->
            val selected = key == transport
            button.backgroundTintList = ColorStateList.valueOf(
                if (selected) Color.rgb(30, 115, 170) else Color.rgb(45, 53, 68)
            )
            button.setTextColor(Color.WHITE)
            button.alpha = if (selected) 1.0f else 0.78f
        }
    }
    private fun dpad(): View = DpadView()

    private inner class DpadView : View(this@MainActivity) {
        private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(151, 0, 10) }
        private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(92, 0, 8); style = Paint.Style.STROKE
            strokeWidth = dp(5).toFloat()
        }
        private val arrows = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 218, 213); textAlign = Paint.Align.CENTER
            textSize = dp(31).toFloat(); typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        private var activeDirection: String? = null
        private var pointerId = -1

        override fun onDraw(canvas: Canvas) {
            val radius = min(width, height) * 0.47f
            val cx = width / 2f
            val cy = height / 2f
            canvas.drawCircle(cx, cy, radius, disc)
            canvas.drawCircle(cx, cy, radius, outline)
            val offset = radius * 0.57f
            val baseline = - (arrows.ascent() + arrows.descent()) / 2f
            canvas.drawText("⌃", cx, cy - offset + baseline, arrows)
            canvas.drawText("‹", cx - offset, cy + baseline, arrows)
            canvas.drawText("⌄", cx, cy + offset + baseline, arrows)
            canvas.drawText("›", cx + offset, cy + baseline, arrows)
        }

        private fun updateDirection(x: Float, y: Float) {
            val dx = x - width / 2f
            val dy = y - height / 2f
            val next = if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                if (dx < 0) "LEFT" else "RIGHT"
            } else {
                if (dy < 0) "UP" else "DOWN"
            }
            synchronized(lock) {
                activeDirection?.let { pressed.remove(it) }
                activeDirection = next
                pressed.add(next)
            }
        }

        private fun releaseDirection() {
            synchronized(lock) { activeDirection?.let { pressed.remove(it) } }
            activeDirection = null
            pointerId = -1
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointerId = event.getPointerId(0)
                    updateDirection(event.x, event.y)
                    vibrateTap()
                }
                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(pointerId)
                    if (index >= 0) updateDirection(event.getX(index), event.getY(index))
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.getPointerId(event.actionIndex) == pointerId) releaseDirection()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> releaseDirection()
            }
            return true
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun roundControlButton(label: String, key: String, diameterDp: Int): Button = controlButton(label, key).apply {
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(Color.rgb(174, 0, 12))
            setStroke((3 * resources.displayMetrics.density).toInt().coerceAtLeast(1), Color.rgb(105, 0, 8))
        }
        minWidth = 0
        minHeight = 0
        setPadding(0, 0, 0, 0)
        textSize = when { label == "SELECT" || label == "START" -> 12f; diameterDp >= 80 -> 16f; else -> 18f }
    }

    private fun controlButton(label: String, key: String) = Button(this).apply {
        text = label; textSize = 13f
        backgroundTintList = ColorStateList.valueOf(Color.rgb(174, 0, 12))
        setTextColor(Color.WHITE)
        if (key in mappableButtons) controlButtons[key] = Pair(label, this)
        var activePointerId = -1
        fun setPressedState(isPressed: Boolean) {
            synchronized(lock) {
                if (key == "LT") axes["leftTrigger"] = if (isPressed) 1.0 else 0.0
                else if (key == "RT") axes["rightTrigger"] = if (isPressed) 1.0 else 0.0
                else if (isPressed) pressed.add(key) else pressed.remove(key)
            }
        }
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointerId = event.getPointerId(0)
                    setPressedState(true)
                    vibrateTap()
                    true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.getPointerId(event.actionIndex) == activePointerId) {
                        setPressedState(false)
                        activePointerId = -1
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (activePointerId != -1) setPressedState(false)
                    activePointerId = -1
                    true
                }
                else -> true
            }
        }
    }

    private inner class JoystickView(private val xName: String, private val yName: String) : View(this@MainActivity) {
        private val base = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(151, 0, 10) }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(92, 0, 8); style = Paint.Style.STROKE; strokeWidth = 6f }
        private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 218, 213) }
        private var nx = 0f; private var ny = 0f
        private var activePointerId = -1
        private fun updateFromPointer(event: MotionEvent, pointerIndex: Int) {
            val cx = width / 2f; val cy = height / 2f; val r = min(width, height) * 0.39f
            val rawX = ((event.getX(pointerIndex) - cx) / r).coerceIn(-1f, 1f)
            val rawY = ((event.getY(pointerIndex) - cy) / r).coerceIn(-1f, 1f)
            fun tune(value: Float): Float {
                val magnitude = kotlin.math.abs(value)
                if (magnitude <= stickDeadzone) return 0f
                val adjusted = ((magnitude - stickDeadzone) / (1f - stickDeadzone)).coerceIn(0f, 1f)
                return (kotlin.math.sign(value) * adjusted * stickSensitivity).coerceIn(-1f, 1f)
            }
            nx = tune(rawX); ny = tune(rawY)
            synchronized(lock) { axes[xName] = nx.toDouble(); axes[yName] = ny.toDouble() }
            invalidate()
        }
        private fun resetStick() {
            activePointerId = -1
            nx = 0f; ny = 0f
            synchronized(lock) { axes[xName] = 0.0; axes[yName] = 0.0 }
            invalidate()
        }
        override fun onDraw(canvas: Canvas) {
            val cx = width/2f; val cy = height/2f; val r = min(width,height)*0.39f
            canvas.drawCircle(cx,cy,r,base); canvas.drawCircle(cx,cy,r,ring)
            canvas.drawCircle(cx+nx*r*0.42f,cy+ny*r*0.42f,r*0.52f,knob)
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointerId = event.getPointerId(0)
                    updateFromPointer(event, 0)
                }
                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(activePointerId)
                    if (index >= 0) updateFromPointer(event, index)
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.getPointerId(event.actionIndex) == activePointerId) resetStick()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> resetStick()
            }
            return true
        }
    }

    private fun parseIpv4(value: String): InetAddress? {
        val parts = value.split(".")
        if (parts.size != 4) return null
        val octets = parts.map { part ->
            if (part.isEmpty() || part.any { it !in '0'..'9' }) return null
            part.toIntOrNull()?.takeIf { it in 0..255 } ?: return null
        }
        return try {
            InetAddress.getByAddress(octets.map { it.toByte() }.toByteArray())
        } catch (_: Exception) {
            null
        }
    }

    private fun findSelectedNetwork(): Network? {
        val connectivity = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val requiredTransport = when (transport) {
            "USB" -> NetworkCapabilities.TRANSPORT_ETHERNET
            "BLUETOOTH" -> NetworkCapabilities.TRANSPORT_BLUETOOTH
            else -> NetworkCapabilities.TRANSPORT_WIFI
        }
        return connectivity.allNetworks.firstOrNull { network ->
            val capabilities = connectivity.getNetworkCapabilities(network)
            capabilities != null &&
                capabilities.hasTransport(requiredTransport) &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    private fun openControllerSocket(network: Network?): DatagramSocket {
        val controllerSocket = DatagramSocket(null)
        try {
            if (network != null) network.bindSocket(controllerSocket)
            controllerSocket.bind(InetSocketAddress(0))
            controllerSocket.soTimeout = 500
            return controllerSocket
        } catch (error: Exception) {
            controllerSocket.close()
            throw error
        }
    }

    private fun showConnectionError(message: String) {
        status.text = message
        status.setTextColor(Color.rgb(255, 170, 90))
        if (::connectionMessage.isInitialized) connectionMessage.text = message
    }

    private fun connectToPc(): Boolean {
        val candidate=ipField.text.toString().trim()
        val resolvedAddress = parseIpv4(candidate)
        if (resolvedAddress == null) { showConnectionError("● INTRODUCE UNA IPv4 VÁLIDA"); connectButton.isEnabled = true; connectButton.text = "CONECTAR"; return false }
        val enteredCode = codeField.text.toString().trim()
        if (!enteredCode.matches(Regex("\\d{6}"))) { showConnectionError("● INTRODUCE EL CÓDIGO DE 6 DÍGITOS"); connectButton.isEnabled = true; connectButton.text = "CONECTAR"; return false }
        val selectedNetwork = try { findSelectedNetwork() } catch (_: Exception) { null }
        if (selectedNetwork == null && transport == "WIFI") {
            showConnectionError("● CONÉCTATE A UNA RED WI-FI")
            connectButton.isEnabled = true
            connectButton.text = "REINTENTAR"
            return false
        }
        disconnect(null); host=candidate; hostAddress=resolvedAddress; pairingCode=enteredCode
        getSharedPreferences("nexora_settings", MODE_PRIVATE).edit().putString("pc_ip", host).apply()
        running=true
        rejectedByServer=false
        lastHelloAt=0L
        pairingStartedAt=System.currentTimeMillis()
        connectionWarningShown=false
        var usedSystemRoute = selectedNetwork == null
        try {
            socket = try {
                openControllerSocket(selectedNetwork)
            } catch (networkError: Exception) {
                if (transport == "WIFI") throw networkError
                // Some Android builds do not expose tethering interfaces through ConnectivityManager.
                // Let the OS route to the explicitly entered local PC address as a compatibility fallback.
                usedSystemRoute = true
                openControllerSocket(null)
            }
        } catch (_: Exception) {
            running = false
            showConnectionError("● NO SE PUDO ABRIR LA CONEXIÓN")
            connectButton.isEnabled = true
            connectButton.text = "REINTENTAR"
            return false
        }
        status.text = if (usedSystemRoute) "● BUSCANDO PC (RUTA DEL SISTEMA)..." else "● BUSCANDO PC..."
        connectButton.text="BUSCANDO..."
        val activeSocket = socket ?: run {
            running = false
            showConnectionError("● NO SE PUDO ABRIR LA CONEXIÓN")
            connectButton.isEnabled = true
            connectButton.text = "REINTENTAR"
            return false
        }
        thread(name="Nexora-Receiver") {
            val buffer=ByteArray(1024)
            while (running && socket === activeSocket) {
                try {
                    val packet=DatagramPacket(buffer,buffer.size); activeSocket.receive(packet)
                    val response=JSONObject(String(packet.data,0,packet.length,Charsets.UTF_8))
                    if (packet.address == hostAddress && packet.port == port) {
                        when (response.optString("type")) {
                            "busy" -> {
                                rejectedByServer = true
                                connected = false
                                runOnUiThread {
                                    showConnectionError("● LÍMITE DE TELÉFONOS ALCANZADO")
                                    status.setTextColor(Color.rgb(255, 150, 90))
                                    connectButton.isEnabled = true
                                    connectButton.text = "REINTENTAR"
                                }
                            }
                            "hello_ack", "input_ack" -> {
                                connected = true
                                connectionWarningShown = false
                                if (response.optString("type") == "hello_ack") {
                                    getSharedPreferences("nexora_settings", MODE_PRIVATE)
                                        .edit().putBoolean("connection_setup_completed", true).apply()
                                    runOnUiThread {
                                        connectionDialog?.dismiss()
                                        connectionDialog = null
                                    }
                                }
                                lastResponseAt = System.currentTimeMillis()
                                val peer = packet.address.hostAddress ?: host
                                runOnUiThread {
                                    status.text = "● CONECTADO A " + peer
                                    status.setTextColor(Color.rgb(90, 220, 145))
                                    connectButton.text = "CONECTADO"
                                }
                            }
                            "rumble" -> {
                                if (connected && response.optString("code") == pairingCode) {
                                    val now = System.currentTimeMillis()
                                    val rawStrength = response.optDouble("strength", 0.0)
                                    val strength = if (rawStrength.isFinite()) rawStrength.coerceIn(0.0, 1.0) else 0.0
                                    val duration = response.optLong("durationMs", 0L).coerceIn(0L, 500L)
                                    // Stop events bypass the rate limit so a game can cancel vibration immediately.
                                    if (strength <= 0.0) {
                                        lastRumbleAt = now
                                        stopRumble()
                                    } else if (now - lastRumbleAt >= 100L && duration > 0L) {
                                        lastRumbleAt = now
                                        vibrateRumble(duration, strength)
                                    }
                                }
                            }
                        }
                    }
                } catch (_: SocketTimeoutException) { } catch (_: Exception) { if (running && socket === activeSocket) runOnUiThread { showConnectionError("● ERROR DE RED") } }
            }
        }
        sender=Executors.newSingleThreadScheduledExecutor()
        sender?.scheduleAtFixedRate({
            if (running && socket === activeSocket) {
                if (connected && System.currentTimeMillis() - lastResponseAt > 2500) {
                    connected = false
                    runOnUiThread { stopRumble(); status.text = "● PC SIN RESPUESTA"; status.setTextColor(Color.rgb(255,190,90)); connectButton.text = "REINTENTANDO..." }
                }
                if (connected) {
                    sendState(activeSocket)
                } else if (!rejectedByServer) {
                    val now = System.currentTimeMillis()
                    if (!connectionWarningShown && pairingStartedAt > 0L && now - pairingStartedAt >= 15_000L) {
                        connectionWarningShown = true
                        runOnUiThread {
                            if (!isFinishing) {
                                showConnectionError("● SIN RESPUESTA: REVISA IP, CÓDIGO Y RED")
                                status.setTextColor(Color.rgb(255, 170, 90))
                                if (::connectButton.isInitialized) {
                                    connectButton.isEnabled = true
                                    connectButton.text = "REINTENTAR"
                                }
                            }
                        }
                    }
                    if (now - lastHelloAt >= 700) { lastHelloAt = now; sendHello(activeSocket) }
                }
            }
        },0,33,TimeUnit.MILLISECONDS)
        return true
    }

    private fun sendHello(targetSocket: DatagramSocket? = socket) = sendJson(JSONObject().put("type","hello").put("version",1).put("code",pairingCode), targetSocket)
    private fun sendState(targetSocket: DatagramSocket? = socket) {
        val b: List<String>; val a: Map<String,Double>
        synchronized(lock) {
            b = pressed.map { physical -> buttonMapping[physical] ?: physical }.distinct()
            a = axes.toMap()
        }
        val aj=JSONObject(); a.forEach { (k,v)->aj.put(k,v) }
        sendJson(JSONObject().put("type","input").put("version",1).put("buttons",JSONArray(b)).put("axes",aj).put("code",pairingCode), targetSocket)
    }
    private fun sendJson(json: JSONObject, targetSocket: DatagramSocket? = socket) {
        val bytes=json.toString().toByteArray(Charsets.UTF_8)
        try { hostAddress?.let { address -> targetSocket?.takeIf { !it.isClosed }?.send(DatagramPacket(bytes,bytes.size,address,port)) } } catch (_: Exception) { }
    }
    private fun disconnect(message: String?) {
        val activeSocket = socket
        running = false
        sender?.shutdownNow()
        sender = null
        synchronized(lock) {
            pressed.clear()
            axes.keys.forEach { axes[it] = 0.0 }
        }
        // Send one final neutral state before closing UDP so Windows releases
        // every held button/axis immediately instead of waiting for timeout.
        if (activeSocket != null && !activeSocket.isClosed && connected) sendState(activeSocket)
        connected = false
        rejectedByServer = false
        stopRumble()
        activeSocket?.close()
        socket = null
        if (message != null && ::status.isInitialized) {
            status.text = "● " + message
            status.setTextColor(Color.rgb(255, 190, 90))
            if (::connectButton.isInitialized) connectButton.text = "CONECTAR"
        }
    }
    @Suppress("DEPRECATION")
    private fun deviceVibrator(): Vibrator? {
        return try {
            val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                getSystemService(VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.takeIf { it.hasVibrator() }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateRumble(durationMs: Long, strength: Double) {
        if (!haptics || !vibrationAvailable) return
        val vibrator = deviceVibrator() ?: return
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val amplitude = (strength * 255.0).toInt().coerceIn(1, 255)
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                vibrator.vibrate(durationMs)
            }
        } catch (_: Exception) { }
    }

    private fun stopRumble() {
        deviceVibrator()?.cancel()
    }

    @Suppress("DEPRECATION")
    private fun vibrateTap() {
        if (!haptics || !vibrationAvailable) return
        val vibrator = deviceVibrator() ?: return
        try {
            if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(18, 65)) else vibrator.vibrate(18)
        } catch (_: Exception) { }
    }
    override fun onStop() {
        // If Android sends the app to the background, release all controls and
        // close the session. The user can reconnect from the visible button.
        if (!isChangingConfigurations && !isFinishing) disconnect("PAUSADO")
        super.onStop()
    }

    override fun onDestroy() {
        disconnect(null)
        super.onDestroy()
    }
}
