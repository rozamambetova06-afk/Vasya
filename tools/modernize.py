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
                } else onCommand(phrase)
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
