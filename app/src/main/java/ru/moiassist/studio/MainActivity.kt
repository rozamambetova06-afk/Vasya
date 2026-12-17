package ru.moiassist.studio

import android.Manifest
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import android.os.Bundle
import android.os.Build
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import java.util.Locale

private val Bg = Color(0xFF10131A)
private val Panel = Color(0xFF191E28)
private val Panel2 = Color(0xFF222A37)
private val Accent = Color(0xFF8B7CFF)
private val Muted = Color(0xFF9AA5B5)
private val White = Color(0xFFF4F6FA)
private const val SELF_SOURCE_REPO = "rozamambetova06-afk/Vasya"
private const val SELF_SOURCE_BRANCH = "moi-ai-studio-build"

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
    val context = LocalContext.current
    val store = remember { SecureStore(context) }
    val workspace = remember { WorkspaceStore(context) }
    val client = remember { PemiusClient() }
    val github = remember { GitHubClient() }
    val prefs = remember { context.getSharedPreferences("moi_ai_workspace", 0) }
    var selectedProject by remember {
        mutableStateOf(workspace.projects().firstOrNull { it.id == prefs.getString("active_project", null) }
            ?: workspace.projects().firstOrNull())
    }
    var role by remember { mutableStateOf(AgentRole.DEVELOPER) }
    var prompt by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showProjects by remember { mutableStateOf(false) }
    var showCreateProject by remember { mutableStateOf(false) }
    var showRepositories by remember { mutableStateOf(false) }
    var showSource by remember { mutableStateOf(false) }
    var sourceFiles by remember { mutableStateOf<List<GitHubTreeFile>>(emptyList()) }
    var sourcePath by remember { mutableStateOf("") }
    var sourceContent by remember { mutableStateOf("") }
    var sourceError by remember { mutableStateOf("") }
    var sourceLoading by remember { mutableStateOf(false) }
    var showBuilds by remember { mutableStateOf(false) }
    var buildRuns by remember { mutableStateOf<List<GitHubRun>>(emptyList()) }
    var buildError by remember { mutableStateOf("") }
    var downloadedApk by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var repositories by remember { mutableStateOf<List<GitHubRepo>>(emptyList()) }
    var githubError by remember { mutableStateOf("") }
    var connectionLabel by remember { mutableStateOf(if (store.pemiusKey.isBlank()) "не подключён" else "ключ сохранён") }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    val apiHistory = remember { mutableStateListOf<ApiMessage>() }
    val scope = rememberCoroutineScope()
    var roleMenu by remember { mutableStateOf(false) }
    var projectName by remember { mutableStateOf("") }
    var projectDescription by remember { mutableStateOf("") }
    var voiceError by remember { mutableStateOf("") }
    val tts = remember {
        lateinit var engine: TextToSpeech
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) engine.language = Locale("ru", "RU")
        }
        engine
    }
    DisposableEffect(tts) { onDispose { tts.shutdown() } }

    fun loadProject(project: StudioProject?) {
        selectedProject = project
        messages.clear()
        apiHistory.clear()
        if (project != null) {
            prefs.edit().putString("active_project", project.id).apply()
            apiHistory.addAll(workspace.history(project.id))
            apiHistory.forEach { messages.add(ChatMessage(it.content, it.role == "user")) }
            if (messages.isEmpty()) messages.add(ChatMessage("Проект «${project.name}» открыт. Я работаю в роли «${role.title}». Опиши задачу: сначала уточним результат, затем подготовим изменения и проверим сборку.", false))
        } else {
            prefs.edit().remove("active_project").apply()
            messages.add(ChatMessage("Привет! Я — МОЙ ИИ, помощник по созданию приложений. Создай проект, подключи Pemius API и опиши, что нужно разработать.", false))
        }
    }

    LaunchedEffect(Unit) { loadProject(selectedProject) }

    fun sendMessage(voiceText: String? = null) {
        val text = voiceText?.trim()?.takeIf { it.isNotBlank() } ?: prompt.trim()
        if (text.isEmpty() || busy) return
        messages.add(ChatMessage(text, true))
        apiHistory.add(ApiMessage("user", text))
        prompt = ""
        busy = true
        scope.launch {
            try {
                val project = selectedProject ?: workspace.createProject(
                    text.take(42).replace(Regex("[^\\p{L}\\p{N} -]"), "").trim().ifBlank { "Новый проект" }, text
                ).also {
                    selectedProject = it
                    prefs.edit().putString("active_project", it.id).apply()
                }
                if (project.repo.isBlank() && store.githubToken.isNotBlank()) {
                    connectionLabel = "создаю проект GitHub…"
                    val slug = project.name.lowercase()
                        .replace(Regex("[^a-z0-9._-]+"), "-").trim('-', '.', '_')
                        .take(60).ifBlank { "moi-ai-project" }
                    val createdRepo = github.createPrivateRepository(store.githubToken, slug, project.description)
                    val workBranch = "moi-ai/" + project.id.take(8)
                    // Persist the repo and intended branch before any permission-sensitive API call.
                    val linked = project.copy(repo = createdRepo.fullName, branch = workBranch)
                    workspace.saveProject(linked)
                    selectedProject = linked
                    github.ensureBranch(store.githubToken, createdRepo.fullName, createdRepo.defaultBranch, workBranch)
                }
                val activeProject = selectedProject ?: project
                val visibleAnswer: String
                if (activeProject.repo.isNotBlank()) {
                    val engine = DevelopmentEngine(client, github, context)
                    val result = engine.execute(
                        project = activeProject,
                        store = store,
                        systemPrompt = workspace.projectSystemPrompt(activeProject, role),
                        userRequest = text,
                        onProgress = { stage -> connectionLabel = stage }
                    )
                    visibleAnswer = result.message
                    if (!result.apkPath.isNullOrBlank()) {
                        downloadedApk = result.apkPath
                        showBuilds = true
                    }
                } else {
                    require(store.githubToken.isNotBlank()) { "Для автоматического создания проекта добавь GitHub token в настройках. ZIP и ручное создание репозитория не нужны." }
                    val system = ApiMessage("system", workspace.projectSystemPrompt(activeProject, role))
                    val answer = client.complete(store.endpoint, store.model, store.pemiusKey, listOf(system) + apiHistory.toList())
                    val memory = PatchParser.memory(answer)
                    if (memory != null) workspace.updateMemory(activeProject, memory)
                    visibleAnswer = PatchParser.visibleText(answer) +
                        if (PatchParser.parse(answer) != null) "\\n\\nИИ подготовил код, но для его автоматической записи и сборки сначала привяжи GitHub-репозиторий к проекту." else ""
                }
                apiHistory.add(ApiMessage("assistant", visibleAnswer))
                messages.add(ChatMessage(visibleAnswer, false))
                tts.speak(visibleAnswer, TextToSpeech.QUEUE_FLUSH, null, "moi-ai-answer")
                workspace.saveHistory(activeProject.id, apiHistory.toList())
                connectionLabel = "задача завершена"
            } catch (e: Exception) {
                val reason = e.message ?: "Неизвестная ошибка соединения"
                val isGitHub = reason.contains("GitHub HTTP", ignoreCase = true)
                if (reason.contains("GitHub HTTP 403", ignoreCase = true) && selectedProject?.repo.isNullOrBlank()) {
                    // Repository creation may be blocked for fine-grained or under-scoped tokens.
                    // Fall back to a repository the user already owns instead of stopping at POST /user/repos.
                    val available = runCatching { github.listRepositories(store.githubToken) }.getOrDefault(emptyList())
                    if (available.isNotEmpty()) {
                        if (messages.lastOrNull()?.fromUser == true) messages.removeAt(messages.lastIndex)
                        if (apiHistory.lastOrNull()?.role == "user") apiHistory.removeAt(apiHistory.lastIndex)
                        prompt = text
                        repositories = available
                        githubError = "Токен не разрешает создавать новый репозиторий. Выбери свой существующий репозиторий — МОЙ ИИ создаст в нём отдельную рабочую ветку и продолжит задачу. Твой исходный проект не будет перезаписан."
                        showRepositories = true
                        connectionLabel = "нужен выбор GitHub"
                    } else {
                        messages.add(ChatMessage("GitHub запретил создание нового репозитория (HTTP 403), и не удалось получить список доступных репозиториев. Нужен токен с доступом к репозиториям. Текущий проект сохранён на телефоне. $reason", false))
                        connectionLabel = "ошибка GitHub"
                    }
                } else {
                    val userMessage = when {
                        reason.contains("GitHub HTTP 403", ignoreCase = true) ->
                            "GitHub отказал в доступе (HTTP 403). Проверь тип токена и разрешения repo и workflow. $reason"
                        reason.contains("GitHub HTTP 401", ignoreCase = true) ->
                            "GitHub не принял токен (HTTP 401). Проверь его и сохрани заново в настройках."
                        isGitHub -> "Ошибка GitHub. Проект сохранён на телефоне. $reason"
                        else -> "Не удалось выполнить запрос к Pemius или обработать ответ. $reason"
                    }
                    messages.add(ChatMessage(userMessage, false))
                    connectionLabel = if (isGitHub) "ошибка GitHub" else "ошибка Pemius"
                }
            } finally { busy = false }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            voiceError = ""
            sendMessage(spoken)
        } else voiceError = "Не удалось распознать речь. Попробуй ещё раз."
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Скажи, какое приложение нужно создать")
            }
            runCatching { speechLauncher.launch(intent) }.onFailure { voiceError = "Голосовой ввод недоступен на этом устройстве." }
        } else voiceError = "Для голосового ввода нужно разрешить доступ к микрофону."
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel, onSurface = White)) {
        Column(Modifier.fillMaxSize().background(Bg)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).background(Accent.copy(alpha = .18f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.AutoAwesome, null, tint = Accent)
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("МОЙ ИИ", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(selectedProject?.name ?: "APP STUDIO · новый проект", color = Muted, fontSize = 11.sp, maxLines = 1)
                }
                IconButton(onClick = { showProjects = true }) { Icon(Icons.Default.FolderOpen, "Проекты", tint = White) }
                IconButton(onClick = {
                    showBuilds = true; buildError = ""; downloadedApk = ""
                    val p = selectedProject
                    if (p == null || p.repo.isBlank()) buildError = "Сначала привяжи GitHub-репозиторий к проекту."
                    else scope.launch {
                        try { buildRuns = github.listRuns(store.githubToken, p.repo, p.branch) }
                        catch (e: Exception) { buildError = e.message ?: "Не удалось получить сборки" }
                    }
                }) { Icon(Icons.Default.CloudDownload, "Сборки и APK", tint = White) }
                IconButton(onClick = { showRepositories = true; githubError = ""; scope.launch {
                    try { repositories = github.listRepositories(store.githubToken) }
                    catch (e: Exception) { githubError = e.message ?: "Ошибка GitHub" }
                } }) { Icon(Icons.Default.Code, "GitHub", tint = White) }
                IconButton(onClick = {
                    showSource = true; sourceError = ""; sourcePath = ""; sourceContent = ""; sourceLoading = true
                    scope.launch {
                        try {
                            require(store.githubToken.isNotBlank()) { "Добавь GitHub token в настройках, чтобы читать исходный код." }
                            sourceFiles = github.listFiles(store.githubToken, SELF_SOURCE_REPO, SELF_SOURCE_BRANCH)
                                .filter { it.path.endsWith(".kt") || it.path.endsWith(".kts") || it.path.endsWith(".xml") || it.path.endsWith(".yml") || it.path.endsWith(".properties") || it.path.endsWith(".toml") }
                                .sortedBy { it.path }
                        } catch (e: Exception) { sourceError = e.message ?: "Не удалось прочитать исходный код" }
                        finally { sourceLoading = false }
                    }
                }) { Icon(Icons.Default.Terminal, "Мой исходный код", tint = Accent) }
                IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Tune, "Настройки", tint = White) }
            }
            HorizontalDivider(color = Color.White.copy(alpha = .07f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    TextButton(onClick = { roleMenu = true }) {
                        Icon(Icons.Default.Groups, null, tint = Accent, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(role.title, color = White, fontSize = 12.sp)
                        Icon(Icons.Default.ExpandMore, null, tint = Muted)
                    }
                    DropdownMenu(expanded = roleMenu, onDismissRequest = { roleMenu = false }, modifier = Modifier.background(Panel)) {
                        AgentRole.values().forEach { item ->
                            DropdownMenuItem(text = { Text(item.title, color = White) }, onClick = { role = item; roleMenu = false })
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                StatusChip("Pemius", connectionLabel)
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Text("РАБОЧЕЕ ПРОСТРАНСТВО", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Spacer(Modifier.height(9.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FeatureTile("Архитектор", "ТЗ и структура", Icons.Default.AccountTree, Modifier.weight(1f)) { role = AgentRole.ARCHITECT }
                        FeatureTile("Разработчик", "Исходный код", Icons.Default.Code, Modifier.weight(1f)) { role = AgentRole.DEVELOPER }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FeatureTile("Тестировщик", "Проверка ошибок", Icons.Default.BugReport, Modifier.weight(1f)) { role = AgentRole.TESTER }
                        FeatureTile("Сборщик", "Gradle и APK", Icons.Default.Android, Modifier.weight(1f)) { role = AgentRole.BUILDER }
                    }
                    Spacer(Modifier.height(15.dp))
                }
                items(messages) { msg -> MessageBubble(msg, onSpeak = {
                    if (!msg.fromUser) tts.speak(msg.text, TextToSpeech.QUEUE_FLUSH, null, "moi-ai-answer")
                }, onCopy = {
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Текст сообщения", msg.text))
                    Toast.makeText(context, "Текст скопирован", Toast.LENGTH_SHORT).show()
                }) }
                if (busy) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(16.dp), color = Accent, strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("Модель обрабатывает задачу…", color = Muted, fontSize = 12.sp) } }
            }
            Column(Modifier.fillMaxWidth().background(Panel).padding(12.dp)) {
                if (voiceError.isNotBlank()) Text(voiceError, color = Color(0xFFFFB45C), fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))
                Row(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(18.dp)).padding(8.dp), verticalAlignment = Alignment.Bottom) {
                    BasicTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 11.dp), textStyle = androidx.compose.ui.text.TextStyle(color = White, fontSize = 14.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(Accent), decorationBox = { inner -> if (prompt.isEmpty()) Text("Нажми микрофон и скажи, что создать…", color = Muted, fontSize = 14.sp); inner() })
                    IconButton(onClick = { voiceError = ""; permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }) { Icon(Icons.Default.Mic, "Голосовой ввод", tint = Accent) }
                    IconButton(onClick = { sendMessage() }, enabled = !busy && prompt.isNotBlank()) {
                        Icon(Icons.Default.Send, "Отправить", tint = if (prompt.isBlank() || busy) Muted else Accent)
                    }
                }
                Text("Скажи задачу голосом — я отправлю её автоматически. Ответ озвучу вслух.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(start = 5.dp, top = 7.dp))
            }
        }
        if (showSettings) SettingsDialog(store, { showSettings = false }) {
            connectionLabel = if (store.pemiusKey.isBlank()) "не подключён" else "ключ сохранён"
        }
        if (showProjects) ProjectsDialog(
            projects = workspace.projects(),
            selectedId = selectedProject?.id,
            onCreate = { showProjects = false; showCreateProject = true },
            onDismiss = { showProjects = false },
            onSelect = { loadProject(it); showProjects = false },
            onDelete = { workspace.deleteProject(it); if (selectedProject?.id == it) loadProject(workspace.projects().firstOrNull { p -> p.id != it }) }
        )
        if (showCreateProject) CreateProjectDialog(
            name = projectName, description = projectDescription,
            onName = { projectName = it }, onDescription = { projectDescription = it },
            onDismiss = { showCreateProject = false },
            onCreate = {
                if (projectName.isNotBlank()) {
                    val p = workspace.createProject(projectName, projectDescription)
                    projectName = ""; projectDescription = ""; showCreateProject = false; loadProject(p)
                }
            }
        )
        if (showBuilds) BuildsDialog(
            runs = buildRuns, error = buildError, downloadedApk = downloadedApk,
            onDismiss = { showBuilds = false },
            onInstall = {
                val file = java.io.File(downloadedApk)
                if (file.exists()) {
                    if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                        val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        context.startActivity(settingsIntent)
                    } else {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        val installIntent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(installIntent)
                    }
                }
            },
            onRepair = { run ->
                val p = selectedProject
                if (p != null && !busy) scope.launch {
                    busy = true
                    try {
                        val logs = github.failureLogs(store.githubToken, p.repo, run.id)
                        val repairPrompt = "Исправь ошибки CI сборки Android. Ниже логи. Изучи причины, верни полные исправленные файлы в формате <MOI_PATCH>{\"summary\":\"...\",\"files\":[{\"path\":\"...\",\"content\":\"...\"}]}</MOI_PATCH>. Не выдумывай успешную проверку.\n\n$logs"
                        val repair = client.complete(store.endpoint, store.model, store.pemiusKey, listOf(
                            ApiMessage("system", workspace.projectSystemPrompt(p, AgentRole.BUILDER)),
                            ApiMessage("user", repairPrompt)
                        ))
                        val patch = PatchParser.parse(repair) ?: throw IllegalStateException("ИИ не вернул исправление в машиночитаемом формате.")
                        val commit = github.commitFiles(store.githubToken, p.repo, p.branch, patch.files, "Fix CI: ${patch.summary}")
                        messages.add(ChatMessage("Подготовлено исправление по логам CI. Изменено файлов: ${patch.files.size}. Коммит: $commit. GitHub Actions запустит повторную проверку.", false))
                    } catch (e: Exception) {
                        messages.add(ChatMessage("Не удалось автоматически исправить сборку: ${e.message}", false))
                    } finally { busy = false; showBuilds = false }
                }
            },
            onRefresh = {
                val p = selectedProject
                if (p != null && p.repo.isNotBlank()) scope.launch {
                    try { buildRuns = github.listRuns(store.githubToken, p.repo, p.branch); buildError = "" }
                    catch (e: Exception) { buildError = e.message ?: "Ошибка проверки сборок" }
                }
            },
            onDownload = { run ->
                val p = selectedProject
                if (p != null) scope.launch {
                    try {
                        buildError = "Скачиваю APK…"
                        val artifacts = github.listArtifacts(store.githubToken, p.repo, run.id)
                        val artifact = artifacts.firstOrNull { !it.expired && it.name.contains("apk", true) }
                            ?: throw IllegalStateException("В этой сборке нет доступного APK-артефакта.")
                        val file = github.downloadApkArtifact(context, store.githubToken, p.repo, artifact.id)
                        downloadedApk = file.absolutePath
                        buildError = ""
                    } catch (e: Exception) { buildError = e.message ?: "Не удалось скачать APK" }
                }
            }
        )
        if (showSource) SourceCodeDialog(
            files = sourceFiles, selectedPath = sourcePath, content = sourceContent,
            loading = sourceLoading, error = sourceError,
            onOpen = { file ->
                sourcePath = file.path; sourceLoading = true; sourceError = ""
                scope.launch {
                    try { sourceContent = github.readFile(store.githubToken, SELF_SOURCE_REPO, file.path, SELF_SOURCE_BRANCH).content }
                    catch (e: Exception) { sourceError = e.message ?: "Не удалось открыть файл" }
                    finally { sourceLoading = false }
                }
            },
            onBack = { sourcePath = ""; sourceContent = ""; sourceError = "" },
            onDismiss = { showSource = false }
        )
        if (showRepositories) RepositoriesDialog(
            repositories = repositories, error = githubError, onDismiss = { showRepositories = false },
            onSelect = { repo ->
                val project = selectedProject
                if (project != null) scope.launch {
                    val safeName = project.name.lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-').take(24).ifBlank { "project" }
                    val branch = "moi-ai/$safeName-${project.id.take(8)}"
                    // Save selection first, so a 403 cannot send the user back to this chooser.
                    val updated = project.copy(repo = repo.fullName, branch = branch)
                    workspace.saveProject(updated)
                    loadProject(updated)
                    githubError = "Репозиторий выбран. Создаю отдельную ветку…"
                    try {
                        github.ensureBranch(store.githubToken, repo.fullName, repo.defaultBranch, branch)
                        github.ensureAndroidBuildWorkflow(store.githubToken, repo.fullName, branch)
                        githubError = ""
                        showRepositories = false
                        connectionLabel = "GitHub подключён"
                    } catch (e: Exception) {
                        val reason = e.message ?: "не удалось настроить GitHub"
                        showRepositories = false
                        githubError = ""
                        connectionLabel = "нужны права GitHub"
                        messages.add(ChatMessage(
                            "Репозиторий ${repo.fullName} сохранён в проекте. GitHub пока не разрешил создать отдельную рабочую ветку (HTTP 403). Я не буду записывать изменения в main. Обнови права токена: для Classic — repo и workflow; для Fine-grained — Contents: Read and write и Workflows: Read and write. После этого просто отправь задачу ещё раз. Ошибка: $reason",
                            false
                        ))
                    }
                }
            }
        )
    }
}

@Composable fun BuildsDialog(
    runs: List<GitHubRun>, error: String, downloadedApk: String,
    onDismiss: () -> Unit, onRefresh: () -> Unit, onInstall: () -> Unit, onRepair: (GitHubRun) -> Unit, onDownload: (GitHubRun) -> Unit
) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Panel,
        title = { Text("Сборки Android", color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (error.isNotBlank()) Text(error, color = if (error.startsWith("Скачиваю")) Accent else Color(0xFFFFB45C), fontSize = 11.sp)
            if (downloadedApk.isNotBlank()) {
                Text("APK скачан в папку приложения Downloads.", color = Color(0xFF54D69A), fontSize = 11.sp)
                TextButton(onClick = onInstall) { Icon(Icons.Default.Android, null, tint = Accent); Spacer(Modifier.width(5.dp)); Text("Установить APK", color = Accent) }
            }
            if (runs.isEmpty()) Text("Сборки не найдены. После коммита GitHub Actions должен запустить проверку.", color = Muted, fontSize = 12.sp)
            runs.take(8).forEach { run ->
                Column(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                    Text("Сборка #${run.id}", color = White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Text("${run.status} · ${run.conclusion.ifBlank { "выполняется" }}", color = Muted, fontSize = 10.sp)
                    if (run.status == "completed" && run.conclusion == "failure") {
                        TextButton(onClick = { onRepair(run) }) { Icon(Icons.Default.Build, null, tint = Color(0xFFFFB45C)); Spacer(Modifier.width(5.dp)); Text("Исправить по логам", color = Color(0xFFFFB45C)) }
                    }
                    if (run.status == "completed" && run.conclusion == "success") {
                        TextButton(onClick = { onDownload(run) }) { Icon(Icons.Default.Download, null, tint = Accent); Spacer(Modifier.width(5.dp)); Text("Скачать APK", color = Accent) }
                    }
                }
            }
        } },
        confirmButton = { TextButton(onClick = onRefresh) { Text("Обновить", color = Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = Muted) } }
    )
}

@Composable fun StatusChip(name: String, state: String) {
    Row(Modifier.background(Panel, CircleShape).padding(horizontal = 9.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(if (state.contains("ответ")) Color(0xFF54D69A) else Color(0xFFFFB45C), CircleShape))
        Spacer(Modifier.width(6.dp)); Text(name, color = White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(5.dp)); Text(state, color = Muted, fontSize = 10.sp)
    }
}

@Composable fun FeatureTile(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, color = Panel, shape = RoundedCornerShape(15.dp)) {
        Column(Modifier.padding(12.dp)) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(19.dp)); Spacer(Modifier.height(9.dp))
            Text(title, color = White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp); Text(subtitle, color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable fun MessageBubble(msg: ChatMessage, onSpeak: () -> Unit, onCopy: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (msg.fromUser) Arrangement.End else Arrangement.Start) {
        Column(Modifier.widthIn(max = 320.dp).background(if (msg.fromUser) Accent.copy(alpha = .20f) else Panel, RoundedCornerShape(16.dp)).padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (msg.fromUser) "ТЫ" else "МОЙ ИИ", color = if (msg.fromUser) Accent else Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onCopy, modifier = Modifier.size(25.dp)) {
                    Icon(Icons.Default.ContentCopy, "Копировать текст", tint = Muted, modifier = Modifier.size(15.dp))
                }
                if (!msg.fromUser) { IconButton(onClick = onSpeak, modifier = Modifier.size(25.dp)) { Icon(Icons.Default.VolumeUp, "Озвучить", tint = Muted, modifier = Modifier.size(16.dp)) } }
            }
            Spacer(Modifier.height(5.dp)); Text(msg.text, color = White, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

@Composable fun ProjectsDialog(projects: List<StudioProject>, selectedId: String?, onCreate: () -> Unit, onDismiss: () -> Unit, onSelect: (StudioProject) -> Unit, onDelete: (String) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Panel,
        title = { Text("Мои проекты", color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (projects.isEmpty()) Text("Пока нет проектов. Создай первый — его переписка и память будут храниться отдельно.", color = Muted)
            projects.forEach { p ->
                Row(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(10.dp)).padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = White, fontWeight = FontWeight.SemiBold)
                        Text(if (p.repo.isBlank()) "GitHub не привязан" else p.repo, color = Muted, fontSize = 10.sp)
                    }
                    if (p.id == selectedId) Icon(Icons.Default.CheckCircle, null, tint = Accent)
                    TextButton(onClick = { onSelect(p) }) { Text("Открыть", color = Accent) }
                    IconButton(onClick = { onDelete(p.id) }) { Icon(Icons.Default.DeleteOutline, null, tint = Muted) }
                }
            }
        } },
        confirmButton = { TextButton(onClick = onCreate) { Text("Новый проект", color = Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = Muted) } }
    )
}

@Composable fun CreateProjectDialog(name: String, description: String, onName: (String) -> Unit, onDescription: (String) -> Unit, onDismiss: () -> Unit, onCreate: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Panel,
        title = { Text("Новый проект", color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsField("Название", name, onName)
            SettingsField("Что создаём?", description, onDescription)
        } },
        confirmButton = { TextButton(onClick = onCreate, enabled = name.isNotBlank()) { Text("Создать", color = Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Muted) } }
    )
}

@Composable fun RepositoriesDialog(repositories: List<GitHubRepo>, error: String, onDismiss: () -> Unit, onSelect: (GitHubRepo) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Panel,
        title = { Text("Репозитории GitHub", color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (error.isNotBlank()) Text(error, color = Color(0xFFFFB45C), fontSize = 12.sp)
            if (repositories.isEmpty() && error.isBlank()) Text("Загружаю список… или репозитории не найдены.", color = Muted)
            repositories.forEach { repo ->
                Surface(onClick = { onSelect(repo) }, color = Panel2, shape = RoundedCornerShape(9.dp)) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Code, null, tint = Accent)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) { Text(repo.fullName, color = White, fontSize = 12.sp); Text("Ветка: ${repo.defaultBranch}", color = Muted, fontSize = 10.sp) }
                        if (repo.private) Text("PRIVATE", color = Muted, fontSize = 8.sp)
                    }
                }
            }
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = Accent) } }
    )
}

@Composable fun SettingsDialog(store: SecureStore, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var endpoint by remember { mutableStateOf(store.endpoint) }
    var model by remember { mutableStateOf(store.model) }
    var apiKey by remember { mutableStateOf(store.pemiusKey) }
    var githubToken by remember { mutableStateOf(store.githubToken) }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Panel,
        title = { Text("Подключения", color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("PEMIUS API", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            SettingsField("Адрес API", endpoint, { endpoint = it })
            SettingsField("ID модели из каталога Pemius", model, { model = it })
            SettingsField("API-ключ", apiKey, { apiKey = it }, secret = true)
            Text("GITHUB", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            SettingsField("Personal access token", githubToken, { githubToken = it }, secret = true)
            Text("Секреты хранятся в зашифрованном хранилище Android. Для автоматического создания приватных репозиториев и записи workflow нужен GitHub Personal Access Token (classic) с правами repo и workflow. Токен не отправляется в историю чата.", color = Muted, fontSize = 10.sp, lineHeight = 14.sp)
        } },
        confirmButton = { TextButton(onClick = {
            store.endpoint = endpoint; store.model = model; store.pemiusKey = apiKey; store.githubToken = githubToken
            onSaved(); onDismiss()
        }) { Text("Сохранить", color = Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Muted) } }
    )
}

@Composable fun SettingsField(label: String, value: String, onChange: (String) -> Unit, secret: Boolean = false) {
    Column {
        Text(label, color = Muted, fontSize = 10.sp); Spacer(Modifier.height(4.dp))
        BasicTextField(value, onChange, modifier = Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(9.dp)).padding(10.dp),
            textStyle = androidx.compose.ui.text.TextStyle(color = White, fontSize = 12.sp), singleLine = true,
            visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)
    }
}


@Composable fun SourceCodeDialog(
    files: List<GitHubTreeFile>, selectedPath: String, content: String,
    loading: Boolean, error: String, onOpen: (GitHubTreeFile) -> Unit, onBack: () -> Unit, onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("Исходный код МОЙ ИИ", color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 520.dp)) {
                Text("Источник: $SELF_SOURCE_REPO · $SELF_SOURCE_BRANCH", color = Muted, fontSize = 9.sp)
                if (error.isNotBlank()) Text(error, color = Color(0xFFFFB45C), fontSize = 11.sp)
                if (loading) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(7.dp)); Text("Читаю GitHub…", color = Muted, fontSize = 11.sp)
                }
                if (selectedPath.isBlank()) {
                    Text("Файлы исходного кода", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        items(files) { file ->
                            TextButton(onClick = { onOpen(file) }, modifier = Modifier.fillMaxWidth()) {
                                Text(file.path, color = White, fontSize = 10.sp, maxLines = 2)
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onBack) { Text("← Файлы", color = Accent) }
                        Text(selectedPath, color = Muted, fontSize = 9.sp, maxLines = 2)
                    }
                    Text(content, color = White, fontSize = 9.sp, lineHeight = 12.sp,
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = Accent) } }
    )
}
