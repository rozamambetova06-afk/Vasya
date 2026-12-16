package com.absolute.diagnostic

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var report: TextView
    private lateinit var scanButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(10, 15, 28)
        window.navigationBarColor = android.graphics.Color.rgb(10, 15, 28)
        buildUi()
        runDiagnostics()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 28, 22, 24)
            setBackgroundColor(android.graphics.Color.rgb(10, 15, 28))
        }
        val title = TextView(this).apply {
            text = "ABSOLUTE DIAGNOSTIC"
            textSize = 23f
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "Технический анализ устройства"
            textSize = 14f
            setTextColor(0xFF9EABC4.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 20)
        }
        scanButton = Button(this).apply {
            text = "ПРОВЕСТИ ДИАГНОСТИКУ"
            setOnClickListener { runDiagnostics() }
        }
        report = TextView(this).apply {
            textSize = 15f
            setTextColor(0xFFE7ECF5.toInt())
            setPadding(4, 18, 4, 30)
        }
        root.addView(title)
        root.addView(subtitle)
        root.addView(scanButton)
        val scroll = ScrollView(this).apply { addView(report) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun runDiagnostics() {
        scanButton.isEnabled = false
        scanButton.text = "АНАЛИЗ..."
        val result = buildString {
            appendLine("ОБ УСТРОЙСТВЕ")
            appendLine("Модель: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Сборка: ${Build.DISPLAY}")
            appendLine()
            appendLine("ПАМЯТЬ")
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            appendLine("ОЗУ всего: ${mi.totalMem / 1024 / 1024} МБ")
            appendLine("ОЗУ доступно: ${mi.availMem / 1024 / 1024} МБ")
            appendLine("Низкая память: ${if (mi.lowMemory) "ДА — система испытывает нехватку" else "нет"}")
            appendLine()
            appendLine("НАКОПИТЕЛЬ")
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            val free = stat.availableBytes
            appendLine("Всего: ${formatGb(total)} ГБ")
            appendLine("Свободно: ${formatGb(free)} ГБ")
            appendLine("Занято: ${formatGb(total - free)} ГБ")
            appendLine()
            appendLine("БАТАРЕЯ")
            val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
            val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            appendLine("Заряд: ${if (level in 0..100) "$level%" else "нет данных"}")
            if (Build.VERSION.SDK_INT >= 29) {
                val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
                appendLine("Энергосбережение: ${if (pm.isPowerSaveMode) "включено" else "выключено"}")
                val thermal = pm.currentThermalStatus
                val thermalText = when (thermal) {
                    0 -> "норма"
                    1 -> "незначительная нагрузка"
                    2 -> "умеренный нагрев"
                    3 -> "сильный нагрев"
                    4 -> "критический нагрев"
                    5 -> "аварийный"
                    else -> "неизвестно"
                }
                appendLine("Тепловой статус: $thermalText")
            } else appendLine("Тепловой статус: недоступен на этой версии API")
            appendLine()
            appendLine("БЫСТРЫЕ ПРОВЕРКИ")
            appendLine(if (mi.lowMemory) "⚠ Мало свободной оперативной памяти. Закрой приложения, которыми не пользуешься." else "✓ Система сообщает, что критической нехватки ОЗУ нет.")
            val freePct = if (total > 0) free * 100 / total else 0
            appendLine(if (freePct < 10) "⚠ Свободно менее 10% накопителя. Освободи место после проверки крупных файлов." else "✓ Свободного места на накопителе достаточно для базовой работы.")
            appendLine(if (level in 0..15) "⚠ Низкий заряд батареи." else "✓ Заряд батареи не критически низкий.")
            appendLine()
            appendLine("ОГРАНИЧЕНИЯ")
            appendLine("Это первый диагностический модуль. Android не разрешает обычным приложениям читать закрытые данные других приложений, полный системный журнал и точное состояние здоровья батареи.")
            appendLine("Ничего не удалено и настройки не изменены.")
        }
        report.text = result
        scanButton.isEnabled = true
        scanButton.text = "ПОВТОРИТЬ ДИАГНОСТИКУ"
    }

    private fun formatGb(bytes: Long): String = String.format(Locale.US, "%.1f", bytes / 1024.0 / 1024.0 / 1024.0)
}
