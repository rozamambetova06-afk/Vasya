package ru.chisto.cleaner

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.StatFs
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
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.max

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var selectedTree: Uri? = null
    private val found = mutableListOf<ScanItem>()
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var results: LinearLayout
    private lateinit var scanButton: Button
    private val cyan = Color.rgb(67, 224, 220)
    private val bg = Color.rgb(9, 15, 27)
    private val card = Color.rgb(20, 30, 48)

    data class ScanItem(val file: DocumentFile, val reason: String, val size: Long, var checked: Boolean)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0
        buildUi()
        savedInstanceState?.getString("tree")?.let { selectedTree = Uri.parse(it) }
        status.text = if (selectedTree == null) "Выбери папку для проверки. ЧИСТО просканирует только доступные тебе файлы." else "Папка выбрана. Можно запускать глубокую проверку."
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
        status = label("Сначала выбери папку, которую нужно проверить.", 14f, Color.WHITE, false)
        hero.addView(status, lp(0, 14))
        val choose = actionButton("ВЫБРАТЬ ПАПКУ", true) { openFolderPicker() }
        hero.addView(choose, lp(0, 12))
        scanButton = actionButton("ГЛУБОКАЯ ПРОВЕРКА", true) { startScan() }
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
        content.addView(label("Важно: Android не разрешает сторонним приложениям тайно очищать личные данные других приложений. ЧИСТО удаляет только выбранные файлы в папке, которую ты сам разрешил открыть. APK проверяются по типу и расположению, это не полноценный антивирус.", 11f, Color.rgb(166, 181, 202), false), lp(0, 18))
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

    private fun openFolderPicker() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i, 41)
    }

    @Deprecated("Legacy result API retained for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 41 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            contentResolver.takePersistableUriPermission(uri, flags)
            selectedTree = uri
            status.text = "Папка выбрана. Запускай глубокую проверку."
        }
    }

    private fun startScan() {
        val uri = selectedTree
        if (uri == null) {
            Toast.makeText(this, "Сначала выбери папку", Toast.LENGTH_SHORT).show()
            openFolderPicker()
            return
        }
        scanButton.isEnabled = false
        status.text = "Проверяю файлы, размеры и совпадения…"
        results.removeAllViews()
        worker.execute {
            val items = mutableListOf<ScanItem>()
            val hashes = HashMap<String, DocumentFile>()
            var scanned = 0
            fun walk(dir: DocumentFile, depth: Int) {
                if (depth > 12) return
                val children = try { dir.listFiles() } catch (_: Exception) { emptyArray() }
                for (f in children) {
                    if (f.isDirectory) {
                        walk(f, depth + 1)
                    } else if (f.isFile) {
                        scanned++
                        val size = f.length()
                        val name = f.name.orEmpty()
                        val ext = name.substringAfterLast('.', "").lowercase()
                        when {
                            ext == "apk" -> items.add(ScanItem(f, "Установочный APK-файл", size, true))
                            size >= 500L * 1024L * 1024L -> items.add(ScanItem(f, "Крупный файл — проверь, нужен ли он", size, false))
                            size in 1..(1024L * 1024L * 1024L) -> {
                                if (size >= 1024L * 1024L) {
                                    val hash = digest(f)
                                    if (hash != null) {
                                        val old = hashes.putIfAbsent(hash, f)
                                        if (old != null) items.add(ScanItem(f, "Возможный дубликат: ${old.name}", size, true))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            try {
                val tree = DocumentFile.fromTreeUri(this, uri)
                if (tree != null) walk(tree, 0)
            } catch (_: Exception) {}
            runOnUiThread {
                found.clear()
                found.addAll(items)
                status.text = "Проверено файлов: $scanned. Найдено кандидатов: ${items.size}."
                if (items.isEmpty()) results.addView(label("Подозрительных установщиков, крупных файлов и совпадений не найдено.", 14f, Color.WHITE, false))
                items.forEachIndexed { index, item -> addResultRow(index, item) }
                scanButton.isEnabled = true
            }
        }
    }

    private fun digest(file: DocumentFile): String? {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val input = contentResolver.openInputStream(file.uri) ?: return null
            input.use {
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

    override fun onSaveInstanceState(outState: Bundle) {
        selectedTree?.let { outState.putString("tree", it.toString()) }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
