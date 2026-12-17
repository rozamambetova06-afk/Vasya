package ru.moiassist.studio

import android.content.Context
import kotlinx.coroutines.delay

data class DevelopmentResult(
    val message: String,
    val commitUrl: String? = null,
    val apkPath: String? = null,
    val successfulRunId: Long? = null
)

/** App-owned orchestration: Pemius reasons; this engine operates tools and verifies outcomes. */
class DevelopmentEngine(
    private val ai: PemiusClient,
    private val github: GitHubClient,
    private val context: Context
) {
    suspend fun execute(
        project: StudioProject,
        store: SecureStore,
        systemPrompt: String,
        userRequest: String,
        onProgress: (String) -> Unit
    ): DevelopmentResult {
        require(project.repo.isNotBlank()) { "Для автономной разработки привяжи GitHub-репозиторий." }
        require(store.githubToken.isNotBlank()) { "Добавь GitHub token с правами Contents: Read and write и Actions: Read." }

        onProgress("Проверяю и при необходимости создаю отдельную рабочую ветку…")
        val baseBranch = project.branch.substringBeforeLast("/", "main").let { candidate ->
            if (candidate == project.branch) "main" else candidate
        }
        // Branch creation is retried here after the repo has already been persisted locally.
        github.ensureBranch(store.githubToken, project.repo, baseBranch, project.branch)
        onProgress("Проверяю конвейер сборки…")
        github.ensureAndroidBuildWorkflow(store.githubToken, project.repo, project.branch)

        onProgress("Передаю задачу Pemius вместе с архитектурой проекта…")
        val sourceFiles = github.listFiles(store.githubToken, project.repo, project.branch)
        val sourceContext = buildString {
            appendLine("ДЕРЕВО ПРОЕКТА:")
            sourceFiles.take(180).forEach { appendLine("${it.path} (${it.size} bytes)") }
            appendLine("\nОСНОВНЫЕ ИСХОДНИКИ:")
            sourceFiles.asSequence()
                .filter { it.path.endsWith(".kt") || it.path.endsWith(".kts") || it.path.endsWith(".xml") }
                .filter { it.size in 1..22000 }
                .take(10)
                .forEach { file ->
                    val content = runCatching {
                        github.readFile(store.githubToken, project.repo, file.path, project.branch).content
                    }.getOrNull()
                    if (content != null) {
                        appendLine("\n--- FILE: ${file.path} ---")
                        appendLine(content)
                    }
                }
        }.take(70000)

        val firstAnswer = ai.complete(
            store.endpoint, store.model, store.pemiusKey,
            listOf(
                ApiMessage("system", systemPrompt + """
                    Ты работаешь внутри автономного движка разработки.
                    Для изменения кода верни полный набор файлов строго в <MOI_PATCH>JSON</MOI_PATCH>.
                    Не делай вид, что запускал тесты: их запускает движок отдельно.
                    Если задачу нельзя безопасно выполнить, объясни почему и не создавай патч.
                """.trimIndent()),
                ApiMessage("user", "$userRequest\n\n$sourceContext")
            )
        )
        val memory = PatchParser.memory(firstAnswer)
        val patch = PatchParser.parse(firstAnswer)
            ?: return DevelopmentResult(PatchParser.visibleText(firstAnswer).ifBlank { "Pemius не подготовил применимый патч." })
        require(patch.files.size <= 40) { "Слишком много файлов в одном патче. Разбей работу на несколько этапов." }

        onProgress("Записываю ${patch.files.size} файлов одним коммитом в отдельную ветку…")
        var commitUrl = github.commitFiles(store.githubToken, project.repo, project.branch, patch.files, patch.summary)
        var commitSha = commitUrl.substringAfterLast("/")
        if (memory != null) onProgress("Обновлена память проекта.")

        var attempt = 0
        while (attempt <= 2) {
            onProgress(if (attempt == 0) "Ожидаю автоматические unit-тесты, Android Lint и сборку APK…" else "Проверяю повторную сборку после исправления №$attempt…")
            val run = awaitRunForCommit(store.githubToken, project, commitSha, onProgress)
                ?: return DevelopmentResult(
                    "Изменения отправлены, но GitHub Actions не создал сборку для коммита $commitSha. Проверь доступность Actions и настройки репозитория.\n$commitUrl",
                    commitUrl = commitUrl
                )

            if (run.conclusion == "success") {
                onProgress("Проверки пройдены. Получаю APK-артефакт…")
                val artifact = github.listArtifacts(store.githubToken, project.repo, run.id)
                    .firstOrNull { !it.expired && it.name.contains("apk", true) }
                    ?: return DevelopmentResult(
                        "Сборка прошла успешно, но GitHub не вернул APK-артефакт.\n$commitUrl",
                        commitUrl = commitUrl, successfulRunId = run.id
                    )
                val apk = github.downloadApkArtifact(context, store.githubToken, project.repo, artifact.id)
                return DevelopmentResult(
                    "Готово: изменения записаны, автоматические проверки и сборка прошли успешно. APK получен.\nКоммит: $commitUrl",
                    commitUrl, apk.absolutePath, run.id
                )
            }

            if (attempt == 2) {
                return DevelopmentResult(
                    "ИИ сделал две попытки исправления, но проверка всё ещё не прошла. Последняя ошибка: ${run.conclusion}.\nКоммит: $commitUrl",
                    commitUrl = commitUrl, successfulRunId = run.id
                )
            }

            onProgress("Сборка завершилась с ошибкой. Читаю журналы и передаю их Pemius для исправления…")
            val logs = github.failureLogs(store.githubToken, project.repo, run.id)
            val repair = ai.complete(
                store.endpoint, store.model, store.pemiusKey,
                listOf(
                    ApiMessage("system", systemPrompt + """
                        Ты инженер исправления CI. Проанализируй реальные журналы и подготовь минимальный корректный патч.
                        Верни полные файлы в <MOI_PATCH>JSON</MOI_PATCH>. Не утверждай, что исправление проверено.
                    """.trimIndent()),
                    ApiMessage("user", "Первоначальный запрос: $userRequest\n\nИзменённые файлы: ${patch.files.keys.joinToString()}\n\nЛоги CI:\n$logs")
                )
            )
            val repairPatch = PatchParser.parse(repair)
                ?: return DevelopmentResult("Pemius не смог подготовить машинно-применимое исправление.\n" + PatchParser.visibleText(repair), commitUrl = commitUrl)
            onProgress("Применяю исправление CI: ${repairPatch.summary}…")
            commitUrl = github.commitFiles(store.githubToken, project.repo, project.branch, repairPatch.files, "Fix CI: ${repairPatch.summary}")
            commitSha = commitUrl.substringAfterLast("/")
            attempt++
        }
        return DevelopmentResult("Работа завершена без подтверждённой сборки.", commitUrl = commitUrl)
    }

    private suspend fun awaitRunForCommit(
        token: String,
        project: StudioProject,
        commitSha: String,
        onProgress: (String) -> Unit
    ): GitHubRun? {
        repeat(36) { index ->
            val run = github.listRuns(token, project.repo, project.branch).firstOrNull { it.headSha == commitSha }
            if (run != null && run.status == "completed") return run
            if (run != null) onProgress("GitHub Actions выполняется: ${run.status}…")
            else if (index % 3 == 0) onProgress("Ожидаю, пока GitHub запустит сборку…")
            delay(10_000)
        }
        return null
    }
}
