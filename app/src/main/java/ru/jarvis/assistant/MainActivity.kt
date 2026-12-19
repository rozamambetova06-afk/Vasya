package ru.jarvis.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

private val Bg = Color(0xFF0D1219)
private val Panel = Color(0xFF19232E)
private val Accent = Color(0xFFA8E6C1)
private val Muted = Color(0xFF9AA9B8)
private const val MODEL = "gpt-6-3-astra"
private const val API_URL = "https://pemius.com/v1/chat/completions"

data class ChatMessage(val role: String, val content: String)
data class SavedChat(val title: String, val messages: List<ChatMessage>)

class MainActivity : ComponentActivity() {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .callTimeout(200, TimeUnit.SECONDS)
        .build()

    private val securePrefs by lazy {
        val master = MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            this, "go_ai_secure", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }
    private val dataPrefs by lazy { getSharedPreferences("go_ai_data", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GoAiApp() }
    }

    @Composable
    private fun GoAiApp() {
        var apiKey by remember { mutableStateOf(securePrefs.getString("pemius_key", "") ?: "") }
        var keyDraft by remember { mutableStateOf(apiKey) }
        var showSettings by remember { mutableStateOf(apiKey.isBlank()) }
        var section by remember { mutableStateOf("Чат") }
        var mode by remember { mutableStateOf("Универсальный") }
        var input by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var streamingAnswer by remember { mutableStateOf("") }
        var status by remember { mutableStateOf(if (apiKey.isBlank()) "Добавь API-ключ Pemius" else "Подключён профиль GPT-6.3 Astra") }
        var chats by remember { mutableStateOf(readChats()) }
        var activeMessages by remember { mutableStateOf(chats.lastOrNull()?.messages ?: emptyList()) }
        var memory by remember { mutableStateOf(readLines("memory")) }
        var projects by remember { mutableStateOf(readLines("projects")) }
        var tasks by remember { mutableStateOf(readLines("tasks")) }
        var addText by remember { mutableStateOf("") }
        val modes = listOf("Универсальный", "Бизнес-стратег", "Изобретатель", "Инженер", "Аналитик")

        fun persistChat(updated: List<ChatMessage>) {
            activeMessages = updated
            val title = updated.firstOrNull { it.role == "user" }?.content?.take(48) ?: "Новый чат"
            val all = chats.toMutableList()
            if (all.isEmpty()) all.add(SavedChat(title, updated))
            else all[all.lastIndex] = SavedChat(title, updated)
            chats = all
            writeChats(all)
        }
        fun newChat() {
            val all = chats.toMutableList()
            if (activeMessages.isNotEmpty()) {
                val title = activeMessages.firstOrNull { it.role == "user" }?.content?.take(48) ?: "Чат"
                if (all.isEmpty() || all.last().messages != activeMessages) all.add(SavedChat(title, activeMessages))
            }
            chats = all
            writeChats(all)
            activeMessages = emptyList()
        }
        fun sendMessage() {
            val prompt = input.trim()
            if (prompt.isEmpty() || busy) return
            if (apiKey.isBlank()) { keyDraft = ""; showSettings = true; status = "Сначала добавь API-ключ"; return }
            input = ""
            val updated = activeMessages + ChatMessage("user", prompt)
            persistChat(updated)
            busy = true
            streamingAnswer = ""
            status = "GPT-6.3 Astra отвечает…"
            val system = buildString {
                append("Ты GO AI — полноценный русскоязычный личный ИИ-помощник. ")
                append("Режим: $mode. Будь честным, инициативным, конкретным и внимательным к контексту. ")
                append("Не выдумывай факты, результаты интернет-поиска или выполненные действия. ")
                append("Помогай вести проекты, задачи и идеи; отделяй факты от гипотез. ")
                when (mode) {
                    "Бизнес-стратег" -> append("Ищи работающий спрос, конкурентное преимущество, юнит-экономику, первые продажи и масштабирование. Не обещай доходность.")
                    "Изобретатель" -> append("Выводи решения из физических принципов, проверяй механику, прочность, безопасность, стоимость и технологичность.")
                    "Инженер" -> append("Проверяй конструкцию, нагрузки, материалы, допуски, технологию изготовления и отказы.")
                    "Аналитик" -> append("Структурируй данные, проверяй предпосылки, показывай расчёты и неопределённость.")
                }
                if (memory.isNotEmpty()) append("\n\nПАМЯТЬ ПОЛЬЗОВАТЕЛЯ (локальные заметки):\n" + memory.joinToString("\n"))
                if (projects.isNotEmpty()) append("\n\nПРОЕКТЫ:\n" + projects.joinToString("\n"))
                if (tasks.isNotEmpty()) append("\n\nЗАДАЧИ:\n" + tasks.joinToString("\n"))
            }
            callPemius(apiKey, system, updated, onUpdate = { partial ->
                runOnUiThread { streamingAnswer = partial }
            }) { result ->
                runOnUiThread {
                    result.onSuccess { answer ->
                        persistChat(updated + ChatMessage("assistant", answer))
                        streamingAnswer = ""
                        status = "Готово · $MODEL"
                    }.onFailure { error ->
                        streamingAnswer = ""
                        status = "Ошибка API: ${error.message ?: "проверь ключ и баланс"}"
                        persistChat(updated + ChatMessage("assistant", "Не удалось получить ответ. ${error.message ?: ""}"))
                    }
                    busy = false
                }
            }
        }

        MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel)) {
            Surface(Modifier.fillMaxSize(), color = Bg) {
                Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("GO AI", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("GPT-6.3 ASTRA  ·  PEMIUS", fontSize = 10.sp, color = Accent, letterSpacing = 1.4.sp)
                        }
                        TextButton(onClick = { keyDraft = apiKey; showSettings = true }) { Text("Настройки") }
                    }
                    ScrollableTabRow(selectedTabIndex = listOf("Чат","Память","Задачи","Проекты").indexOf(section), edgePadding = 0.dp) {
                        listOf("Чат","Память","Задачи","Проекты").forEach { label ->
                            Tab(selected = section == label, onClick = { section = label }, text = { Text(label) })
                        }
                    }
                    Text(status, color = Muted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 7.dp))
                    when (section) {
                        "Чат" -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                modes.forEach { m ->
                                    FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m, fontSize = 10.sp) })
                                }
                            }
                            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                                items(activeMessages) { msg ->
                                    Surface(color = if (msg.role == "user") Color(0xFF244033) else Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(13.dp)) {
                                            Text(if (msg.role == "user") "ТЫ" else "GO AI", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            Spacer(Modifier.height(5.dp))
                                            Text(msg.content, color = Color(0xFFEAF0F5), lineHeight = 21.sp)
                                        }
                                    }
                                }
                                if (busy) item {
                                    Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                                        Text(if (streamingAnswer.isBlank()) "Astra думает…" else streamingAnswer,
                                            color = Color(0xFFEAF0F5), lineHeight = 21.sp, modifier = Modifier.padding(13.dp))
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = input, onValueChange = { input = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("Напиши сообщение…") },
                                maxLines = 5, enabled = !busy,
                                trailingIcon = { TextButton(enabled = !busy && input.isNotBlank(), onClick = { sendMessage() }) { Text("ОТПРАВИТЬ") } }
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(onClick = { newChat() }) { Text("＋ Новый чат") }
                                TextButton(onClick = { section = "Проекты" }) { Text("Проекты") }
                            }
                        }
                        "Память" -> NotesScreen("Локальная память", memory, addText, { addText = it }, { value ->
                            memory = memory + value; writeLines("memory", memory); addText = ""
                        }, { index -> memory = memory.filterIndexed { i, _ -> i != index }; writeLines("memory", memory) },
                            "Добавь важный факт, цель или предпочтение…")
                        "Задачи" -> NotesScreen("Задачи", tasks, addText, { addText = it }, { value ->
                            tasks = tasks + value; writeLines("tasks", tasks); addText = ""
                        }, { index -> tasks = tasks.filterIndexed { i, _ -> i != index }; writeLines("tasks", tasks) },
                            "Новая задача…")
                        else -> NotesScreen("Проекты", projects, addText, { addText = it }, { value ->
                            projects = projects + value; writeLines("projects", projects); addText = ""
                        }, { index -> projects = projects.filterIndexed { i, _ -> i != index }; writeLines("projects", projects) },
                            "Название и описание проекта…")
                    }
                    Text("История и заметки хранятся на устройстве", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 9.dp))
                }
            }
            if (showSettings) {
                AlertDialog(
                    onDismissRequest = { if (apiKey.isNotBlank()) showSettings = false },
                    title = { Text("Подключение Pemius") },
                    text = {
                        Column {
                            Text("Вставь только API-ключ. Адрес и модель уже настроены.", color = Muted)
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(value = keyDraft, onValueChange = { keyDraft = it }, label = { Text("API-ключ Pemius") }, singleLine = true)
                            Spacer(Modifier.height(8.dp))
                            Text("Модель: $MODEL", color = Accent, fontSize = 12.sp)
                            Text("Base URL: https://pemius.com/v1", color = Muted, fontSize = 11.sp)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            if (keyDraft.trim().isNotEmpty()) {
                                apiKey = keyDraft.trim()
                                securePrefs.edit().putString("pemius_key", apiKey).apply()
                                status = "Ключ сохранён в защищённом хранилище"
                                showSettings = false
                            }
                        }) { Text("Сохранить") }
                    },
                    dismissButton = { if (apiKey.isNotBlank()) TextButton(onClick = { showSettings = false }) { Text("Отмена") } }
                )
            }
        }
    }

    private fun callPemius(
        key: String, system: String, messages: List<ChatMessage>,
        onUpdate: (String) -> Unit, done: (Result<String>) -> Unit
    ) {
        val array = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        // Send only recent turns; the local chat history remains intact.
        messages.takeLast(20).forEach { array.put(JSONObject().put("role", it.role).put("content", it.content)) }
        val payload = JSONObject()
            .put("model", MODEL)
            .put("messages", array)
            .put("max_tokens", 2048)
            .put("temperature", 0.7)
            .put("stream", true)
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(API_URL)
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .header("Idempotency-Key", "goai-${UUID.randomUUID()}")
            .post(payload)
            .build()
        http.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = done(Result.failure(e))
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        val raw = it.body?.string().orEmpty()
                        val message = try { JSONObject(raw).optJSONObject("error")?.optString("message") ?: raw } catch (_: Exception) { raw }
                        done(Result.failure(IOException("HTTP ${it.code}: ${message.take(500)}")))
                        return
                    }
                    try {
                        val reader = it.body?.charStream()?.buffered()
                            ?: throw IOException("Пустое тело ответа API")
                        val answer = StringBuilder()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data.isEmpty() || data == "[DONE]") continue
                            val chunk = try {
                                JSONObject(data).optJSONArray("choices")
                                    ?.optJSONObject(0)?.optJSONObject("delta")?.optString("content").orEmpty()
                            } catch (_: Exception) { "" }
                            if (chunk.isNotEmpty()) {
                                answer.append(chunk)
                                onUpdate(answer.toString())
                            }
                        }
                        if (answer.isBlank()) done(Result.failure(IOException("Потоковый ответ пуст. Возможно, провайдер не поддерживает streaming.")))
                        else done(Result.success(answer.toString()))
                    } catch (e: Exception) {
                        done(Result.failure(IOException("Ошибка потокового ответа: ${e.message}")))
                    }
                }
            }
        })
    }

    private fun readLines(name: String): List<String> =
        try { val a = JSONArray(dataPrefs.getString(name, "[]")); (0 until a.length()).map { a.getString(it) } } catch (_: Exception) { emptyList() }

    private fun writeLines(name: String, values: List<String>) {
        val a = JSONArray(); values.forEach { a.put(it) }; dataPrefs.edit().putString(name, a.toString()).apply()
    }

    private fun readChats(): List<SavedChat> = try {
        val a = JSONArray(dataPrefs.getString("chats", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i); val m = o.getJSONArray("messages")
            SavedChat(o.optString("title", "Чат"), (0 until m.length()).map { j ->
                val x = m.getJSONObject(j); ChatMessage(x.getString("role"), x.getString("content"))
            })
        }
    } catch (_: Exception) { emptyList() }

    private fun writeChats(values: List<SavedChat>) {
        val a = JSONArray()
        values.takeLast(30).forEach { chat ->
            val m = JSONArray(); chat.messages.forEach { m.put(JSONObject().put("role", it.role).put("content", it.content)) }
            a.put(JSONObject().put("title", chat.title).put("messages", m))
        }
        dataPrefs.edit().putString("chats", a.toString()).apply()
    }
}

@Composable
private fun NotesScreen(
    title: String, entries: List<String>, input: String, onInput: (String) -> Unit,
    onAdd: (String) -> Unit, onDelete: (Int) -> Unit, placeholder: String
) {
    Column(Modifier.fillMaxSize()) {
        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = input, onValueChange = onInput, modifier = Modifier.weight(1f), placeholder = { Text(placeholder) }, maxLines = 3)
            TextButton(enabled = input.isNotBlank(), onClick = { onAdd(input.trim()) }) { Text("Добавить") }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entries) { entry ->
                val index = entries.indexOf(entry)
                Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(entry, color = Color.White, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onDelete(index) }) { Text("Удалить", color = Color(0xFFFF9A9A)) }
                    }
                }
            }
        }
    }
}
