package ru.jarvis.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF071426)
private val Panel = Color(0xFF10243D)
private val Cyan = Color(0xFF39D9FF)
private val Muted = Color(0xFF8DA8C4)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = getSharedPreferences("jarvis_local", MODE_PRIVATE)
        setContent {
            var tab by remember { mutableStateOf("Чат") }
            var input by remember { mutableStateOf("") }
            var messages by remember { mutableStateOf(store.getString("messages", "")!!.split("\\n").filter(String::isNotBlank)) }
            var tasks by remember { mutableStateOf(store.getString("tasks", "")!!.split("\\n").filter(String::isNotBlank)) }
            MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Navy, surface = Panel)) {
                Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0A1C33), Navy)))) {
                    Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).background(Brush.linearGradient(listOf(Cyan, Color(0xFF315BFF))), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.AutoAwesome, null, tint = Navy)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("JARVIS", color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                            Text("PERSONAL AI SYSTEM", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
                        }
                        Box(Modifier.size(8.dp).background(Cyan, CircleShape))
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf("Чат", "Память", "Задачи", "Проекты").forEach { label ->
                            TextButton(onClick = { tab = label }) {
                                Text(label, color = if (tab == label) Cyan else Muted, fontSize = 12.sp)
                            }
                        }
                    }
                    HorizontalDivider(color = Color(0xFF1B3858))
                    when (tab) {
                        "Чат" -> {
                            if (messages.isEmpty()) {
                                Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.Center) {
                                    Text("Добро пожаловать.", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(8.dp))
                                    Text("Записывай мысли, цели и задачи. JARVIS сохранит их на устройстве даже без подключения к ИИ.", color = Muted, lineHeight = 22.sp)
                                    Spacer(Modifier.height(16.dp))
                                    Text("ПАМЯТЬ  ·  ПЛАНЫ  ·  ПРОЕКТЫ  ·  ИДЕИ", color = Cyan, fontSize = 10.sp)
                                }
                            } else {
                                LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    items(messages) { line ->
                                        Surface(color = if (line.startsWith("Я:")) Color(0xFF123B58) else Panel, shape = RoundedCornerShape(15.dp)) {
                                            Text(line.substringAfter(": "), Modifier.padding(14.dp), color = Color.White)
                                        }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(12.dp).background(Panel, RoundedCornerShape(24.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                BasicTextField(input, { input = it }, Modifier.weight(1f).padding(10.dp), textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp), decorationBox = { inner ->
                                    if (input.isEmpty()) Text("Напиши мне…", color = Muted)
                                    inner()
                                })
                                IconButton(onClick = {
                                    val value = input.trim()
                                    if (value.isNotEmpty()) {
                                        messages = messages + "Я: $value"
                                        val taskLike = listOf("надо", "нужно", "сделать", "купить", "позвонить", "разработать", "найти").any { value.lowercase().contains(it) }
                                        if (taskLike) tasks = tasks + value
                                        messages = messages + "JARVIS: Записал локально" + if (taskLike) " и добавил в задачи." else "."
                                        store.edit().putString("messages", messages.joinToString("\\n")).putString("tasks", tasks.joinToString("\\n")).apply()
                                        input = ""
                                    }
                                }) { Icon(Icons.Default.Send, "Отправить", tint = Cyan) }
                            }
                        }
                        "Память" -> InfoScreen("Память", listOf("История сообщений хранится локально", "Подключение ИИ будет настраиваться отдельно"))
                        "Задачи" -> InfoScreen("Задачи", tasks.ifEmpty { listOf("Пока задач нет. Напиши в чате «Нужно сделать…»") })
                        else -> InfoScreen("Проекты", listOf("Здесь будут проекты и связанные задачи", "Добавляй идеи и цели через чат"))
                    }
                    Row(Modifier.fillMaxWidth().background(Color(0xFF08172A)).padding(12.dp), horizontalArrangement = Arrangement.Center) {
                        Text("ЛОКАЛЬНЫЙ РЕЖИМ  ·  API НЕ ПОДКЛЮЧЁН", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoScreen(title: String, entries: List<String>) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text(title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(16.dp))
        entries.forEach { entry ->
            Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Text(entry, color = Color.White, modifier = Modifier.padding(16.dp))
            }
        }
    }
}
