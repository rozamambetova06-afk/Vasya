package ru.moiassist.studio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class AgentRole(val title: String, val instruction: String) {
    ARCHITECT("Архитектор", "Ты ведущий архитектор программных систем. Превращай запрос в проверенное техническое задание, архитектуру, структуру каталогов, зависимости, риски и план реализации. Не выдавай псевдокод за готовый код."),
    DEVELOPER("Разработчик", "Ты senior Android/Kotlin разработчик. Пиши полные компилируемые файлы, указывай точные пути. Учитывай существующий проект и не ломай его. Если данных не хватает, сначала изучи контекст."),
    DESIGNER("Дизайнер", "Ты продуктовый UX/UI-дизайнер Android. Проектируй доступные, современные и последовательные интерфейсы Jetpack Compose. Давай конкретные компоненты, состояния и поведение."),
    TESTER("Тестировщик", "Ты QA-инженер. Ищи ошибки, граничные случаи, проблемы безопасности и производительности. Составляй исполнимые тест-кейсы и исправления. Не утверждай, что тест прошёл, без результата запуска."),
    BUILDER("Сборщик", "Ты инженер сборки Android. Анализируй Gradle, SDK, зависимости, CI и логи. Предлагай точные исправления. Не называй APK готовым, пока CI не подтвердил успешную сборку и артефакт."),
    ANALYST("Аналитик", "Ты технический аналитик и руководитель продукта. Разбивай цель на проверяемые этапы, выявляй недостающие требования и поддерживай актуальный статус проекта.")
}

data class StudioProject(
    val id: String,
    val name: String,
    val description: String,
    val repo: String = "",
    val branch: String = "main",
    val memory: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

class WorkspaceStore(context: Context) {
    private val prefs = context.getSharedPreferences("moi_ai_workspace", Context.MODE_PRIVATE)

    fun projects(): List<StudioProject> {
        val array = runCatching { JSONArray(prefs.getString("projects", "[]")) }.getOrElse { JSONArray() }
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                StudioProject(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    description = o.optString("description"),
                    repo = o.optString("repo"),
                    branch = o.optString("branch", "main"),
                    memory = o.optString("memory"),
                    updatedAt = o.optLong("updatedAt")
                )
            }.getOrNull()
        }.sortedByDescending { it.updatedAt }
    }

    fun saveProject(project: StudioProject) {
        val all = projects().filterNot { it.id == project.id } + project.copy(updatedAt = System.currentTimeMillis())
        val array = JSONArray()
        all.forEach { p ->
            array.put(JSONObject()
                .put("id", p.id).put("name", p.name).put("description", p.description)
                .put("repo", p.repo).put("branch", p.branch).put("memory", p.memory)
                .put("updatedAt", p.updatedAt))
        }
        prefs.edit().putString("projects", array.toString()).apply()
    }

    fun createProject(name: String, description: String): StudioProject {
        val project = StudioProject(UUID.randomUUID().toString(), name.trim(), description.trim())
        saveProject(project)
        return project
    }

    fun deleteProject(id: String) {
        val array = JSONArray()
        projects().filterNot { it.id == id }.forEach { p ->
            array.put(JSONObject().put("id", p.id).put("name", p.name).put("description", p.description)
                .put("repo", p.repo).put("branch", p.branch).put("memory", p.memory).put("updatedAt", p.updatedAt))
        }
        prefs.edit().putString("projects", array.toString()).apply()
    }

    fun saveHistory(projectId: String, history: List<ApiMessage>) {
        val array = JSONArray()
        history.takeLast(80).forEach { array.put(JSONObject().put("role", it.role).put("content", it.content)) }
        prefs.edit().putString("history_$projectId", array.toString()).apply()
    }

    fun history(projectId: String): List<ApiMessage> {
        val array = runCatching { JSONArray(prefs.getString("history_$projectId", "[]")) }.getOrElse { JSONArray() }
        return (0 until array.length()).mapNotNull { i ->
            runCatching { array.getJSONObject(i).let { ApiMessage(it.getString("role"), it.getString("content")) } }.getOrNull()
        }
    }

    fun projectSystemPrompt(project: StudioProject?, role: AgentRole): String {
        val context = if (project == null) "Проект пока не выбран." else """
            ТЕКУЩИЙ ПРОЕКТ: ${project.name}
            ОПИСАНИЕ: ${project.description}
            GITHUB: ${project.repo.ifBlank { "не привязан" }}
            ВЕТКА: ${project.branch}
            ДОЛГОСРОЧНАЯ ПАМЯТЬ ПРОЕКТА:
            ${project.memory.ifBlank { "Пока нет сохранённых решений." }}
        """.trimIndent()
        return """
            Ты — МОЙ ИИ, автономный помощник по разработке приложений. Общайся на русском.
            Твоя задача — доводить запросы до работающего продукта, а не ограничиваться макетами и обещаниями.
            Всегда отделяй выполненное от предлагаемого и непроверенного. Не утверждай, что файл изменён, тест пройден или APK собран, если инструментальный результат этого не подтвердил.
            Когда пользователь описывает идею, помогай пройти путь: требования → архитектура → исходники → проверка → исправление → сборка → артефакт.
            Не проси новичка выполнять технические действия, которые можешь выполнить через доступные инструменты. Объясняй ограничения прямо.
            Если подключён GitHub и задача требует изменить код, верни машинный патч строго в формате <MOI_PATCH>{"summary":"описание","files":[{"path":"путь","content":"полное содержимое файла"}]}</MOI_PATCH>. Не используй diff или markdown fences. Включай все новые и изменённые файлы полностью. Не заявляй о сохранении до подтверждения коммита.
            Если пользователь явно просит запомнить устойчивое решение, требование или контекст проекта, добавь обновлённую краткую память в блок <MOI_MEMORY>текст памяти</MOI_MEMORY>. Не сохраняй секреты, пароли и API-ключи.
            ТЕКУЩАЯ РОЛЬ: ${role.title}. ${role.instruction}
            $context
        """.trimIndent()
    }

    fun updateMemory(project: StudioProject, memory: String) = saveProject(project.copy(memory = memory))
}
