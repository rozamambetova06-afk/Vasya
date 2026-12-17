package ru.moiassist.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val Bg = Color(0xFF10131A)
private val Panel = Color(0xFF191E28)
private val Panel2 = Color(0xFF222A37)
private val Accent = Color(0xFF8B7CFF)
private val Muted = Color(0xFF9AA5B5)
private val White = Color(0xFFF4F6FA)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(16, 19, 26)
        window.navigationBarColor = android.graphics.Color.rgb(16, 19, 26)
        setContent { StudioApp() }
    }
}

data class ChatMessage(val text: String, val fromUser: Boolean)

@Composable
fun StudioApp() {
    var prompt by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showProjects by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf(ChatMessage("Привет! Я — твой ИИ-разработчик. Опиши приложение обычными словами. Я помогу превратить идею в техническое задание, архитектуру и рабочий код.", false)) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel, onSurface = White)) {
        Column(Modifier.fillMaxSize().background(Bg)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).background(Accent.copy(alpha = .18f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.AutoAwesome, null, tint = Accent)
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("МОЙ ИИ", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("APP STUDIO  ·  AI-разработчик", color = Muted, fontSize = 11.sp)
                }
                IconButton(onClick = { showProjects = true }) { Icon(Icons.Default.FolderOpen, "Проекты", tint = White) }
                IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Tune, "Настройки", tint = White) }
            }
            HorizontalDivider(color = Color.White.copy(alpha = .07f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip("Pemius API", "не подключён")
                StatusChip("GitHub", "не подключён")
            }
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item {
                    Text("ТВОЯ МАСТЕРСКАЯ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Spacer(Modifier.height(9.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FeatureTile("Архитектор", "План и структура", Icons.Default.AccountTree, Modifier.weight(1f))
                        FeatureTile("Разработчик", "Код приложения", Icons.Default.Code, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FeatureTile("Тестировщик", "Поиск ошибок", Icons.Default.BugReport, Modifier.weight(1f))
                        FeatureTile("Сборщик", "APK и релиз", Icons.Default.Android, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(18.dp))
                }
                items(messages) { msg -> MessageBubble(msg) }
                if (busy) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(16.dp), color = Accent, strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("Готовлю ответ…", color = Muted, fontSize = 12.sp) } }
            }
            Column(Modifier.fillMaxWidth().background(Panel).padding(12.dp)) {
                Row(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(18.dp)).padding(8.dp), verticalAlignment = Alignment.Bottom) {
                    BasicTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 11.dp), textStyle = androidx.compose.ui.text.TextStyle(color = White, fontSize = 14.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(Accent), decorationBox = { inner -> if (prompt.isEmpty()) Text("Опиши приложение или задачу…", color = Muted, fontSize = 14.sp); inner() })
                    IconButton(onClick = { if (prompt.isNotBlank() && !busy) { messages.add(ChatMessage(prompt.trim(), true)); messages.add(ChatMessage("Каркас интерфейса готов. Для работы ИИ подключи Pemius API в настройках. После подключения я смогу отправлять запросы модели; операции с GitHub и сборку APK добавим следующим этапом.", false)); prompt = ""; scope.launch { listState.animateScrollToItem(messages.size - 1) } } }) {
                        Icon(Icons.Default.Send, "Отправить", tint = if (prompt.isBlank()) Muted else Accent)
                    }
                }
                Text("Совет: начни с одной конкретной задачи. Изменения в проекте будут сохраняться отдельно от основного приложения.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(start = 5.dp, top = 7.dp))
            }
        }
        if (showSettings) SettingsDialog(onDismiss = { showSettings = false })
        if (showProjects) AlertDialog(onDismissRequest = { showProjects = false }, containerColor = Panel, title = { Text("Проекты", color = White) }, text = { Text("Здесь появится список проектов и история изменений. Хранение проектов и синхронизация с GitHub ещё не реализованы в этой стартовой версии.", color = Muted) }, confirmButton = { TextButton(onClick = { showProjects = false }) { Text("Понятно") } })
    }
}

@Composable fun StatusChip(name: String, state: String) {
    Row(Modifier.background(Panel, CircleShape).padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(Color(0xFFFFB45C), CircleShape)); Spacer(Modifier.width(6.dp)); Text(name, color = White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold); Spacer(Modifier.width(5.dp)); Text(state, color = Muted, fontSize = 10.sp)
    }
}

@Composable fun FeatureTile(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    Column(modifier.background(Panel, RoundedCornerShape(15.dp)).padding(12.dp)) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(19.dp)); Spacer(Modifier.height(9.dp)); Text(title, color = White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp); Text(subtitle, color = Muted, fontSize = 10.sp)
    }
}

@Composable fun MessageBubble(msg: ChatMessage) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (msg.fromUser) Arrangement.End else Arrangement.Start) {
        Column(Modifier.widthIn(max = 310.dp).background(if (msg.fromUser) Accent.copy(alpha = .20f) else Panel, RoundedCornerShape(16.dp)).padding(13.dp)) {
            Text(if (msg.fromUser) "ТЫ" else "МОЙ ИИ · РАЗРАБОТЧИК", color = if (msg.fromUser) Accent else Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
            Spacer(Modifier.height(5.dp)); Text(msg.text, color = White, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

@Composable fun SettingsDialog(onDismiss: () -> Unit) {
    var endpoint by remember { mutableStateOf("https://pemius.com/v1/chat/completions") }
    var model by remember { mutableStateOf("gpt-6-luna") }
    var apiKey by remember { mutableStateOf("") }
    var githubToken by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Panel, title = { Text("Подключения", color = White) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("PEMIUS API", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            SettingsField("Адрес API", endpoint, { endpoint = it })
            SettingsField("Модель", model, { model = it })
            SettingsField("API-ключ", apiKey, { apiKey = it }, secret = true)
            Spacer(Modifier.height(3.dp)); Text("GITHUB", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            SettingsField("Personal access token", githubToken, { githubToken = it }, secret = true)
            Text("Пока это поля интерфейса: сохранение ключей в Android Keystore и реальные подключения будут добавлены до выпуска рабочей версии. Не вставляй сюда настоящие ключи в этой сборке.", color = Muted, fontSize = 10.sp, lineHeight = 14.sp)
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = Accent) } })
}

@Composable fun SettingsField(label: String, value: String, onChange: (String) -> Unit, secret: Boolean = false) {
    Column {
        Text(label, color = Muted, fontSize = 10.sp); Spacer(Modifier.height(4.dp))
        BasicTextField(value, onChange, modifier = Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(9.dp)).padding(10.dp), textStyle = androidx.compose.ui.text.TextStyle(color = White, fontSize = 12.sp), singleLine = true, visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)
    }
}
