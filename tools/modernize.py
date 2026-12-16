from pathlib import Path
p=Path("app/src/main/java/ru/vasya/lifeos/data/LocalData.kt")
s=p.read_text()
s=s.replace('@Entity(tableName = "messages")', '@Entity(tableName = "tasks")\ndata class Task(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val done: Boolean = false, val createdAt: Long = System.currentTimeMillis())\n\n@Entity(tableName = "messages")')
s=s.replace('    @Query("SELECT * FROM messages ORDER BY createdAt ASC")', '    @Query("SELECT * FROM tasks ORDER BY done ASC, createdAt DESC") fun tasks(): Flow<List<Task>>\n    @Insert suspend fun addTask(task: Task)\n    @Update suspend fun updateTask(task: Task)\n    @Delete suspend fun deleteTask(task: Task)\n    @Query("SELECT * FROM messages ORDER BY createdAt ASC")')
s=s.replace('entities = [Goal::class, Memory::class, ChatMessage::class], version = 1', 'entities = [Goal::class, Memory::class, ChatMessage::class, Task::class], version = 2')
s=s.replace('Room.databaseBuilder(context.applicationContext, VasyaDatabase::class.java, "vasya.db").build()', 'Room.databaseBuilder(context.applicationContext, VasyaDatabase::class.java, "vasya.db").addMigrations(MIGRATION_1_2).build()')
s=s.replace('        @Volatile private var instance:', '        private val MIGRATION_1_2 = object : Migration(1, 2) { override fun migrate(db: SupportSQLiteDatabase) { db.execSQL("CREATE TABLE IF NOT EXISTS tasks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, done INTEGER NOT NULL, createdAt INTEGER NOT NULL)") } }\n        @Volatile private var instance:')
s=s.replace('import androidx.room.*', 'import androidx.room.*\nimport androidx.room.migration.Migration\nimport androidx.sqlite.db.SupportSQLiteDatabase')
p.write_text(s)

p=Path("app/src/main/java/ru/vasya/lifeos/MainActivity.kt")
s=p.read_text()
s=s.replace('else -> speak("Я услышал команду: $raw. Пока умею открывать YouTube, карты, настройки и экран будильника. Остальные действия добавим.")', 'else -> speak("Пока не умею выполнить это действие. Могу открыть YouTube, карты, настройки или будильник. Задачи и цели сохраняются в приложении.")')
s=s.replace('val messages by dao.messages().collectAsStateWithLifecycle(emptyList())', 'val messages by dao.messages().collectAsStateWithLifecycle(emptyList())\n    val tasks by dao.tasks().collectAsStateWithLifecycle(emptyList())')
s=s.replace('            onCommand(phrase)\n            scope.launch { dao.addMessage(ChatMessage(text = phrase, fromUser = true)) }', '''            val normalized = phrase.lowercase(Locale("ru", "RU"))
            scope.launch {
                dao.addMessage(ChatMessage(text = phrase, fromUser = true))
                if (normalized.startsWith("добавь задачу") || normalized.startsWith("запиши задачу")) {
                    val title = phrase.substringAfter("задачу", "").trim().trimStart(':', '-', ' ')
                    if (title.isNotBlank()) { dao.addTask(Task(title = title)); dao.addMessage(ChatMessage(text = "Добавил задачу: $title", fromUser = false)); onSpeak("Добавил задачу") }
                    else onSpeak("Скажи: добавь задачу, затем название")
                } else if (normalized.startsWith("запомни")) {
                    val note = phrase.substringAfter("запомни").trim().trimStart(':', '-', ' ')
                    if (note.isNotBlank()) { dao.addMemory(Memory(text = note)); dao.addMessage(ChatMessage(text = "Сохранил в памяти.", fromUser = false)); onSpeak("Сохранил в памяти.") }
                    else onSpeak("Скажи, что именно запомнить.")
                } else if (listOf("youtube", "карты", "навигатор", "будильник", "настройки", "позвони").any { normalized.contains(it) }) {
                    onCommand(phrase)
                } else {
                    val answer = try {
                        GeminiApi.ask(context, phrase, messages.takeLast(12).map { (if (it.fromUser) "Пользователь: " else "Вася: ") + it.text },
                            memories.takeLast(20).map { it.text }, tasks.filter { !it.done }.take(30).map { it.title })
                    } catch (e: Exception) {
                        "Не удалось получить ответ от Gemini: " + (e.message ?: "проверь интернет и API-ключ")
                    }
                    dao.addMessage(ChatMessage(text = answer, fromUser = false))
                    onSpeak(answer)
                }
            }''')
s=s.replace('listOf("Домой", "Цели", "Память", "Диалог").forEachIndexed', 'listOf("Домой", "Цели", "Память", "Задачи", "Диалог", "Помощь").forEachIndexed')
s=s.replace('listOf(Icons.Default.Home, Icons.Default.Flag, Icons.Default.Book, Icons.Default.Chat)[i]', 'listOf(Icons.Default.Home, Icons.Default.Flag, Icons.Default.Book, Icons.Default.CheckCircle, Icons.Default.Chat, Icons.Default.Help)[i]')
s=s.replace('                    2 -> MemoriesPage(memories, { text -> scope.launch { dao.addMemory(Memory(text = text)) } },\n                        { item -> scope.launch { dao.deleteMemory(item) } })\n                    else -> ChatPage(messages, { text ->', '''                    2 -> MemoriesPage(memories, { text -> scope.launch { dao.addMemory(Memory(text = text)) } },
                        { item -> scope.launch { dao.deleteMemory(item) } })
                    3 -> TasksPage(tasks, { title -> scope.launch { dao.addTask(Task(title = title)) } },
                        { task -> scope.launch { dao.updateTask(task.copy(done = !task.done)) } },
                        { task -> scope.launch { dao.deleteTask(task) } })
                    4 -> ChatPage(messages, { text ->''')
s=s.replace('                            val answer = "Я сохранил это в истории. Подключение полноценной ИИ-модели — следующий этап."\n                            dao.addMessage(ChatMessage(answer, false))\n                            onSpeak(answer)', '''                            val clean = text.trim()
                            val lower = clean.lowercase(Locale("ru", "RU"))
                            val answer = when {
                                lower.startsWith("добавь задачу") || lower.startsWith("запиши задачу") -> {
                                    val title = clean.substringAfter("задачу", "").trim().trimStart(':', '-', ' ')
                                    if (title.isNotBlank()) { dao.addTask(Task(title = title)); "Задача добавлена: $title" } else "Напиши название задачи после слов «добавь задачу»."
                                }
                                lower.startsWith("запомни") -> {
                                    val note = clean.substringAfter("запомни").trim().trimStart(':', '-', ' ')
                                    if (note.isNotBlank()) { dao.addMemory(Memory(text = note)); "Сохранил в памяти." } else "Скажи, что именно запомнить."
                                }
                                lower.contains("мои задачи") || lower.contains("список задач") -> if (tasks.isEmpty()) "Список задач пока пуст." else "Твои задачи: " + tasks.filter { !it.done }.joinToString("; ") { it.title }
                                else -> "Сохранил сообщение в истории. Я могу вести цели, задачи и память, а также выполнять базовые команды телефона. Для свободного ИИ-диалога нужен отдельный ИИ-сервис и ключ доступа."
                            }
                            dao.addMessage(ChatMessage(text = answer, fromUser = false))
                            onSpeak(answer)''')
s=s.replace('                    })\n                }', '                    })\n                    5 -> GuidePage()\n                }')
# Add pages before Home composable
marker='@Composable\nprivate fun Home('
insert='''@Composable
private fun TasksPage(tasks: List<Task>, add: (String) -> Unit, toggle: (Task) -> Unit, delete: (Task) -> Unit) {
    var value by remember { mutableStateOf("") }
    Text("МОИ ЗАДАЧИ", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    Text("Список сохраняется на телефоне.", color = Soft)
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value, { value = it }, modifier = Modifier.weight(1f), label = { Text("Новая задача") }, singleLine = true)
        IconButton(onClick = { if (value.isNotBlank()) { add(value.trim()); value = "" } }) { Icon(Icons.Default.Add, null, tint = Blue) }
    }
    LazyColumn { items(tasks, key = { it.id }) { task ->
        ListItem(headlineContent = { Text(task.title) }, leadingContent = { Checkbox(task.done, { toggle(task) }) },
            trailingContent = { IconButton(onClick = { delete(task) }) { Icon(Icons.Default.Delete, null) } },
            colors = ListItemDefaults.colors(containerColor = Card))
    } }
}

@Composable
private fun GuidePage() {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("КАК ПОЛЬЗОВАТЬСЯ ВАСЕЙ", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold) }
        item { GuideCard("Голос", "Нажми круглую кнопку микрофона и произнеси команду. Фраза «Васёк» сама по себе пока не пробуждает приложение.") }
        item { GuideCard("Задачи", "Скажи или напиши: «Добавь задачу купить детали». Открой вкладку «Задачи», чтобы отметить выполнение.") }
        item { GuideCard("Память", "Скажи в диалоге: «Запомни …» или добавь запись во вкладке «Память». Записи хранятся локально на телефоне.") }
        item { GuideCard("Цели", "Добавляй долгосрочные цели и отмечай их выполнение во вкладке «Цели».") }
        item { GuideCard("Команды телефона", "Доступны базовые команды: открыть YouTube, карты, настройки и экран будильника. Для звонков требуется отдельное подтверждение и выбор контакта.") }
        item { GuideCard("Ограничения", "Фоновое пробуждение по слову «Васёк» и полноценный свободный ИИ-диалог пока не включены. Для ИИ нужен сервер или ключ API; постоянно слушать микрофон без разрешений Android не позволит.") }
    }
}
@Composable
private fun GuideCard(title: String, body: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Card), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(15.dp)) {
            Text(title, color = Blue, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(5.dp))
            Text(body, color = Color.White)
        }
    }
}

'''
s=s.replace(marker,insert+marker)
p.write_text(s)


# Gemini API integration: encrypted local key storage, settings page and AI chat.
from pathlib import Path
p=Path("app/src/main/java/ru/vasya/lifeos/MainActivity.kt")
s=p.read_text()
s=s.replace('import android.Manifest', 'import android.Manifest\nimport android.content.Context')
s=s.replace('import kotlinx.coroutines.launch', 'import kotlinx.coroutines.launch\nimport kotlinx.coroutines.Dispatchers\nimport kotlinx.coroutines.withContext')
s=s.replace('setContent { VasyaApp(dao, onSpeak = { speak(it) }, onCommand = { runCommand(it) }) }',
            'setContent { VasyaApp(dao, context = this, onSpeak = { speak(it) }, onCommand = { runCommand(it) }) }')
s=s.replace('private fun VasyaApp(dao: VasyaDao, onSpeak: (String) -> Unit, onCommand: (String) -> Unit)',
            'private fun VasyaApp(dao: VasyaDao, context: Context, onSpeak: (String) -> Unit, onCommand: (String) -> Unit)')
s=s.replace('listOf("Домой", "Цели", "Память", "Задачи", "Диалог", "Помощь")',
            'listOf("Домой", "Цели", "Память", "Задачи", "Диалог", "Помощь", "ИИ")')
s=s.replace('Icons.Default.Help)[i]', 'Icons.Default.Help, Icons.Default.Settings)[i]')
s=s.replace('                    5 -> GuidePage()', '                    5 -> GuidePage()\n                    6 -> AiSettingsPage(context)')
s=s.replace('else -> "Сохранил сообщение в истории. Я могу вести цели, задачи и память, а также выполнять базовые команды телефона. Для свободного ИИ-диалога нужен отдельный ИИ-сервис и ключ доступа."',
'''else -> try {
                                    GeminiApi.ask(context, clean, messages.takeLast(12).map { (if (it.fromUser) "Пользователь: " else "Вася: ") + it.text },
                                        memories.takeLast(20).map { it.text },
                                        tasks.filter { !it.done }.take(30).map { it.title })
                                } catch (e: Exception) {
                                    "Не удалось получить ответ от Gemini: " + (e.message ?: "проверь интернет и API-ключ")
                                }''')
# Replace stale chat subtitle with the actual connection behavior.
s=s.replace('Пока доступен локальный режим истории. Онлайн-мозг подключается отдельно.',
            'ИИ подключается через бесплатный Google Gemini API. Добавь ключ во вкладке «ИИ».')
p.write_text(s)

manifest=Path("app/src/main/AndroidManifest.xml")
m=manifest.read_text()
if 'android.permission.INTERNET' not in m:
    m=m.replace('<manifest', '<manifest')
    m=m.replace('<application', '    <uses-permission android:name="android.permission.INTERNET" />\n    <application', 1)
manifest.write_text(m)

api=Path("app/src/main/java/ru/vasya/lifeos/GeminiApi.kt")
api.write_text(r'''package ru.vasya.lifeos

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

object GeminiKeyStore {
    private const val ALIAS = "vasya_gemini_key_v1"
    private const val PREFS = "vasya_secure_settings"
    private const val FIELD = "gemini_api_key"

    private fun secretKey(): java.security.Key {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(ALIAS, null)
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    fun save(context: Context, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.trim().toByteArray(StandardCharsets.UTF_8))
        val packed = cipher.iv + encrypted
        val encoded = Base64.encodeToString(packed, Base64.NO_WRAP)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(FIELD, encoded).apply()
    }

    fun read(context: Context): String {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(FIELD, null) ?: return ""
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        if (packed.size < 13) return ""
        val iv = packed.copyOfRange(0, 12)
        val data = packed.copyOfRange(12, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(data), StandardCharsets.UTF_8)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(FIELD).apply()
    }

    fun configured(context: Context): Boolean = read(context).isNotBlank()
}

object GeminiApi {
    private const val MODEL = "gemini-3.8-flash"

    suspend fun ask(context: Context, prompt: String, history: List<String>,
                    memories: List<String>, tasks: List<String>): String = withContext(Dispatchers.IO) {
        val key = GeminiKeyStore.read(context)
        require(key.isNotBlank()) { "сначала добавь API-ключ во вкладке «ИИ»" }

        val instruction = buildString {
            append("Ты Вася — личный помощник пользователя. Отвечай естественно, по-русски, ясно и по делу. ")
            append("Помогай планировать жизнь, цели, задачи, анализировать решения и инженерные идеи. ")
            append("Не утверждай, что выполнил действие на телефоне, если приложение этого не сделало. ")
            if (memories.isNotEmpty()) append("\nПАМЯТЬ ПОЛЬЗОВАТЕЛЯ:\n" + memories.joinToString("\n"))
            if (tasks.isNotEmpty()) append("\nНЕВЫПОЛНЕННЫЕ ЗАДАЧИ:\n" + tasks.joinToString("\n"))
        }

        val contents = JSONArray()
        history.takeLast(12).forEach { line ->
            val isUser = line.startsWith("Пользователь:")
            val text = line.substringAfter(": ").ifBlank { line }
            contents.put(JSONObject().put("role", if (isUser) "user" else "model")
                .put("parts", JSONArray().put(JSONObject().put("text", text))))
        }
        contents.put(JSONObject().put("role", "user")
            .put("parts", JSONArray().put(JSONObject().put("text", prompt))))

        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instruction))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("maxOutputTokens", 1200))

        val connection = (URL("https://generativelanguage.googleapis.com/v1beta/models/" + MODEL + ":generateContent")
            .openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 45000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("x-goog-api-key", key)
            connection.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (status !in 200..299) {
                val detail = try { JSONObject(response).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                throw IllegalStateException(detail ?: "ошибка API HTTP " + status)
            }
            val root = JSONObject(response)
            val candidates = root.optJSONArray("candidates")
            val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            val answer = parts?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("text") }
                    .filter { it.isNotBlank() }.joinToString("\n")
            }.orEmpty()
            if (answer.isBlank()) "Gemini не вернула текстовый ответ. Попробуй ещё раз." else answer
        } finally {
            connection.disconnect()
        }
    }
}
''')

settings=r'''@Composable
private fun AiSettingsPage(context: Context) {
    var key by remember { mutableStateOf(GeminiKeyStore.read(context)) }
    var saved by remember { mutableStateOf(GeminiKeyStore.configured(context)) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("ПОДКЛЮЧЕНИЕ ИИ", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("Google Gemini 2.5 Flash · бесплатный тариф с ограничениями", color = Soft)
        Text("1. Открой Google AI Studio и создай API-ключ.", color = Color.White)
        Text("2. Вставь ключ сюда и нажми «Сохранить».", color = Color.White)
        OutlinedTextField(value = key, onValueChange = { key = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text("Gemini API key") }, singleLine = true)
        Button(onClick = {
            if (key.isNotBlank()) {
                try { GeminiKeyStore.save(context, key); saved = true }
                catch (_: Exception) { saved = false }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Сохранить ключ на телефоне") }
        OutlinedButton(onClick = {
            GeminiKeyStore.clear(context); key = ""; saved = false
        }, modifier = Modifier.fillMaxWidth()) { Text("Удалить ключ") }
        Text(if (saved) "Ключ сохранён в зашифрованном виде на этом телефоне." else "Ключ пока не сохранён.",
            color = if (saved) Color(0xFF65D7AA) else Soft)
        Text("Получить ключ: https://aistudio.google.com/apikey", color = Blue)
        Text("Важно: бесплатный тариф имеет ограничения. Не отправляй ключ другим людям. Запросы и сохранённый контекст передаются Google для ответа; на бесплатном тарифе Google может использовать данные для улучшения своих продуктов.",
            color = Soft, fontSize = 12.sp)
    }
}
'''
s=s.replace('@Composable\nprivate fun GuidePage() {', settings+'\n@Composable\nprivate fun GuidePage() {')
p.write_text(s)
