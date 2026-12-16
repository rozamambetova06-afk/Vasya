package ru.chisto.cleaner

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.StatFs
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.max

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val found = mutableListOf<ScanItem>()
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var results: LinearLayout
    private lateinit var scanButton: Button
    private val cyan = Color.rgb(67, 224, 220)
    private val bg = Color.rgb(9, 15, 27)
    private val card = Color.rgb(20, 30, 48)

    data class ScanItem(val file: File, val reason: String, val size: Long, var checked: Boolean)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0
        buildUi()
        refreshAccessStatus()
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(bg, Color.rgb(15, 28, 48)))
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val header = TextView(this).apply {
            text = "ЧИСТО"
            textSize = 30f
            letterSpacing = .16f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        }
        content.addView(header)
        content.addView(label("УМНАЯ ОЧИСТКА УСТРОЙСТВА", 11f, cyan, true), lp(0, 8))
        val hero = panel()
        hero.addView(label("Порядок начинается\nс точной проверки", 22f, Color.WHITE, true))
        hero.addView(label("Без рекламы • без аккаунта • без облака • без ИИ", 12f, Color.LTGRAY, false), lp(0, 10))
        status = label("Для полного сканирования разреши доступ ко всем файлам.", 14f, Color.WHITE, false)
        hero.addView(status, lp(0, 14))
        val choose = actionButton("РАЗРЕШИТЬ ДОСТУП К ПАМЯТИ", true) { requestAllFilesAccess() }
        hero.addView(choose, lp(0, 12))
        scanButton = actionButton("СКАНИРОВАТЬ ВСЮ ПАМЯТЬ", true) { startScan() }
        hero.addView(scanButton, lp(0, 9))
        content.addView(hero, lp(0, 20))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(infoCard("ХРАНИЛИЩЕ", storageText(), 1f), LinearLayout.LayoutParams(0, dp(88), 1f).apply { marginEnd = dp(7) })
        row.addView(infoCard("ПРИЛОЖЕНИЯ", "Список и системное управление", 1f).apply {
            setOnClickListener { startActivity(Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)) }
        }, LinearLayout.LayoutParams(0, dp(88), 1f).apply { marginStart = dp(7) })
        content.addView(row)
        content.addView(label("РЕЗУЛЬТАТЫ ПРОВЕРКИ", 12f, cyan, true), lp(0, 22))
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(results, lp(0, 10))
        val clean = actionButton("УДАЛИТЬ ОТМЕЧЕННОЕ", false) { cleanSelected() }
        content.addView(clean, lp(0, 14))
        content.addView(label("ЧИСТО проверяет доступные файлы внутренней памяти и SD-карты. Android всё равно закрывает часть системных папок и личные данные других приложений. Удаление выполняется только после твоего подтверждения. Это не полноценный антивирус.", 11f, Color.rgb(166, 181, 202), false), lp(0, 18))
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun panel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(18), dp(17), dp(17))
        background = rounded(card, 22)
    }

    private fun infoCard(title: String, value: String, weight: Float) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(13), dp(12), dp(13), dp(12))
        background = rounded(card, 17)
        addView(label(title, 10f, cyan, true))
        addView(label(value, 12f, Color.WHITE, false), lp(0, 7))
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }

    private fun actionButton(text: String, primary: Boolean, click: () -> Unit) = Button(this).apply {
        this.text = text
        textSize = 12f
        isAllCaps = false
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (primary) bg else cyan)
        background = rounded(if (primary) cyan else card, 15)
        setPadding(dp(10), dp(7), dp(10), dp(7))
        setOnClickListener { click() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (color == card) setStroke(dp(1), Color.rgb(38, 57, 82))
    }

    private fun lp(top: Int, bottom: Int) = LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = dp(top); bottomMargin = dp(bottom)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun storageText(): String = try {
        val s = StatFs(android.os.Environment.getDataDirectory().path)
        val total = s.totalBytes / (1024L * 1024L * 1024L)
        val free = s.availableBytes / (1024L * 1024L * 1024L)
        "$free ГБ свободно из $total ГБ"
    } catch (_: Exception) { "Данные недоступны" }

    private fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    private fun refreshAccessStatus() {
        status.text = if (hasAllFilesAccess())
            "Доступ к памяти разрешён. Можно сканировать доступные хранилища."
        else
            "Нужно один раз разрешить ЧИСТО доступ ко всем файлам."
        scanButton.isEnabled = hasAllFilesAccess()
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else refreshAccessStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized && ::scanButton.isInitialized) refreshAccessStatus()
    }

    private fun startScan() {
        if (!hasAllFilesAccess()) {
            Toast.makeText(this, "Сначала разреши доступ ко всем файлам", Toast.LENGTH_LONG).show()
            requestAllFilesAccess()
            return
        }
        scanButton.isEnabled = false
        status.text = "Сканирую все доступные хранилища. Это может занять время…"
        results.removeAllViews()
        worker.execute {
            val items = mutableListOf<ScanItem>()
            val hashes = HashMap<String, File>()
            var scanned = 0
            var inaccessible = 0
            val visited = HashSet<String>()
            fun walk(dir: File, depth: Int) {
                if (depth > 40 || !visited.add(dir.absolutePath)) return
                val children = try { dir.listFiles() } catch (_: Exception) { null }
                if (children == null) { inaccessible++; return }
                for (f in children) {
                    try {
                        if (f.isDirectory) {
                            if (!f.name.equals("Android", true) || depth < 1) walk(f, depth + 1)
                        } else if (f.isFile && f.canRead()) {
                            scanned++
                            val size = f.length()
                            val ext = f.name.substringAfterLast('.', "").lowercase()
                            when {
                                ext == "apk" -> items.add(ScanItem(f, "Установочный APK-файл", size, true))
                                size >= 500L * 1024L * 1024L -> items.add(ScanItem(f, "Крупный файл — проверь, нужен ли он", size, false))
                                size in (1024L * 1024L)..(1024L * 1024L * 1024L) -> {
                                    val hash = digest(f)
                                    if (hash != null) {
                                        val old = hashes.putIfAbsent(hash, f)
                                        if (old != null) items.add(ScanItem(f, "Возможный дубликат: ${old.name}", size, true))
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) { inaccessible++ }
                }
            }
            val roots = try {
                if (Build.VERSION.SDK_INT >= 30) getSystemService(StorageManager::class.java).storageVolumes.mapNotNull { it.directory }
                else listOf(Environment.getExternalStorageDirectory())
            } catch (_: Exception) { listOf(Environment.getExternalStorageDirectory()) }
            roots.distinctBy { it.absolutePath }.forEach { walk(it, 0) }
            runOnUiThread {
                found.clear()
                found.addAll(items)
                status.text = "Проверено файлов: $scanned. Найдено: ${items.size}. Недоступных папок: $inaccessible."
                if (items.isEmpty()) results.addView(label("Кандидатов на проверку не найдено.", 14f, Color.WHITE, false))
                items.forEachIndexed { index, item -> addResultRow(index, item) }
                scanButton.isEnabled = true
            }
        }
    }

    private fun digest(file: File): String? {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use {
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = it.read(buffer)
                    if (n <= 0) break
                    md.update(buffer, 0, n)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) { null }
    }

    private fun addResultRow(index: Int, item: ScanItem) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(7), dp(9), dp(7))
            background = rounded(card, 13)
        }
        val check = CheckBox(this).apply {
            buttonTintList = android.content.res.ColorStateList.valueOf(cyan)
            isChecked = item.checked
            setOnCheckedChangeListener { _, checked -> found.getOrNull(index)?.checked = checked }
        }
        row.addView(check)
        val text = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        text.addView(label(item.file.name ?: "Без имени", 13f, Color.WHITE, true))
        text.addView(label("${item.reason} • ${formatSize(item.size)}", 11f, Color.LTGRAY, false))
        row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        results.addView(row, lp(0, 7))
    }

    private fun cleanSelected() {
        val chosen = found.filter { it.checked }
        if (chosen.isEmpty()) {
            Toast.makeText(this, "Ничего не отмечено", Toast.LENGTH_SHORT).show()
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Подтвердить удаление")
            .setMessage("Будет удалено файлов: ${chosen.size}. Убедись, что они тебе не нужны.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Удалить") { _, _ ->
                var deleted = 0
                chosen.forEach { if (it.file.delete()) deleted++ }
                found.removeAll(chosen.toSet())
                results.removeAllViews()
                found.forEachIndexed { i, item -> addResultRow(i, item) }
                status.text = "Удалено файлов: $deleted из ${chosen.size}."
            }.show()
    }

    private fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> "%.2f ГБ".format(bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> "%.1f МБ".format(bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "%.0f КБ".format(bytes / 1024.0)
        else -> "$bytes Б"
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
