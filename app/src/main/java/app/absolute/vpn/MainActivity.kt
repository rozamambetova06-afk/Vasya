package app.absolute.vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var backend: GoBackend
    private lateinit var status: TextView
    private lateinit var ping: TextView
    private lateinit var connect: Button
    private lateinit var importButton: Button
    private lateinit var serverPicker: Spinner
    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val profiles = mutableListOf<File>()
    private var activeProfile: File? = null
    private var tunnelUp = false

    private val tunnel = object : Tunnel {
        override fun getName() = "absolute-vpn"
        override fun onStateChange(newState: Tunnel.State) {
            runOnUiThread {
                tunnelUp = newState == Tunnel.State.UP
                status.text = if (tunnelUp) "ЗАЩИЩЁННОЕ СОЕДИНЕНИЕ" else "НЕ ПОДКЛЮЧЕНО"
                connect.text = if (tunnelUp) "ОТКЛЮЧИТЬ" else "ПОДКЛЮЧИТЬ"
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) connectUsingProfile()
        else status.text = "Разрешение VPN не предоставлено"
    }

    private val filePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val input = contentResolver.openInputStream(uri) ?: error("Не удалось открыть файл")
                val target = File(filesDir, "profile-${System.currentTimeMillis()}.conf")
                input.use { source -> target.outputStream().use { source.copyTo(it) } }
                // Validate before exposing the profile in the UI.
                target.inputStream().use { Config.parse(it) }
                profiles.add(target)
                refreshProfiles()
                status.text = "Конфигурация добавлена. Можно подключаться."
            } catch (e: Exception) {
                status.text = "Не удалось прочитать конфигурацию WireGuard"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        backend = GoBackend(this)
        buildUi()
        loadProfiles()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 42, 28, 28)
            setBackgroundColor(0xFF0B1220.toInt())
        }
        fun label(text: String, size: Float, color: Int = 0xFFFFFFFF.toInt()) =
            TextView(this).apply { this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER }
        root.addView(label("ABSOLUTE VPN", 27f))
        root.addView(label("ЛИЧНОЕ ЗАЩИЩЁННОЕ СОЕДИНЕНИЕ", 11f, 0xFF9FB0C8.toInt()))
        status = label("НЕ ПОДКЛЮЧЕНО", 16f, 0xFF52D6A0.toInt())
        val statusParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 36; bottomMargin = 20 }
        root.addView(status, statusParams)

        serverPicker = Spinner(this)
        root.addView(serverPicker, LinearLayout.LayoutParams(-1, 54))
        connect = Button(this).apply {
            text = "ПОДКЛЮЧИТЬ"
            setOnClickListener { if (tunnelUp) disconnect() else requestConnect() }
        }
        root.addView(connect, LinearLayout.LayoutParams(-1, 58).apply { topMargin = 24 })
        importButton = Button(this).apply {
            text = "ДОБАВИТЬ КОНФИГУРАЦИЮ СЕРВЕРА"
            setOnClickListener { filePicker.launch(arrayOf("application/octet-stream", "text/plain", "*/*")) }
        }
        root.addView(importButton, LinearLayout.LayoutParams(-1, 54).apply { topMargin = 12 })
        ping = label("Пинг: —", 15f, 0xFF9FB0C8.toInt())
        root.addView(ping, LinearLayout.LayoutParams(-1, 48).apply { topMargin = 24 })
        root.addView(label("Пинг проверяется каждые 10 секунд после добавления сервера. Для подключения требуется действующая конфигурация WireGuard.", 12f, 0xFF8292AA.toInt()))
        setContentView(root)
    }

    private fun loadProfiles() {
        profiles.clear()
        profiles.addAll(filesDir.listFiles()?.filter { it.extension == "conf" } ?: emptyList())
        refreshProfiles()
    }

    private fun refreshProfiles() {
        val names = if (profiles.isEmpty()) listOf("Серверы ещё не добавлены") else profiles.mapIndexed { i, f ->
            val country = when {
                f.name.contains("ams", true) || f.name.contains("amsterdam", true) -> "🇳🇱 Амстердам"
                f.name.contains("mad", true) || f.name.contains("madrid", true) -> "🇪🇸 Мадрид"
                else -> "Сервер ${i + 1}"
            }
            country
        }
        serverPicker.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        activeProfile = profiles.getOrNull(serverPicker.selectedItemPosition)
        serverPicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) { activeProfile = null }
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                activeProfile = profiles.getOrNull(position)
                updatePing()
            }
        }
    }

    private fun requestConnect() {
        val profile = activeProfile
        if (profile == null) {
            status.text = "Сначала добавь конфигурацию VPN-сервера"
            return
        }
        val intent = VpnService.prepare(this)
        if (intent != null) permissionLauncher.launch(intent) else connectUsingProfile()
    }

    private fun connectUsingProfile() {
        val profile = activeProfile ?: return
        try {
            val config = profile.inputStream().use { Config.parse(it) }
            backend.setState(tunnel, Tunnel.State.UP, config)
        } catch (e: Exception) {
            status.text = "Подключение не удалось: проверь конфигурацию сервера"
        }
    }

    private fun disconnect() {
        try { backend.setState(tunnel, Tunnel.State.DOWN, null) }
        catch (_: Exception) { status.text = "Не удалось отключить туннель" }
    }

    private fun updatePing() {
        val profile = activeProfile ?: run { ping.text = "Пинг: —"; return }
        worker.execute {
            val endpoint = Regex("(?m)^Endpoint\\s*=\\s*([^\\s#]+)").find(profile.readText())?.groupValues?.get(1)
            val hostPort = endpoint?.substringAfter("@", endpoint)
            val host = hostPort?.substringBeforeLast(":")
            val port = hostPort?.substringAfterLast(":")?.toIntOrNull()
            val started = System.nanoTime()
            val value = if (host != null && port != null) try {
                Socket().use { it.connect(InetSocketAddress(host.trim('[', ']'), port), 2500) }
                ((System.nanoTime() - started) / 1_000_000).toInt().toString() + " мс"
            } catch (_: Exception) { "недоступен" } else "нет Endpoint"
            runOnUiThread { ping.text = "Пинг сервера: $value" }
        }
        handler.removeCallbacks(pingLoop)
        handler.postDelayed(pingLoop, 10_000)
    }

    private val pingLoop = object : Runnable {
        override fun run() { updatePing() }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
