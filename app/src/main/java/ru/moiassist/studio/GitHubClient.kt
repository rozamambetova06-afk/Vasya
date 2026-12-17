package ru.moiassist.studio

import android.content.Context
import android.util.Base64
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class GitHubRepo(val fullName: String, val defaultBranch: String, val private: Boolean)
data class GitHubFile(val path: String, val sha: String, val content: String)
data class GitHubTreeFile(val path: String, val sha: String, val size: Long)
data class GitHubRun(val id: Long, val status: String, val conclusion: String, val url: String, val headSha: String)
data class GitHubArtifact(val id: Long, val name: String, val expired: Boolean, val size: Long)

class GitHubClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun request(url: String, token: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("Authorization", "Bearer $token")

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("GitHub HTTP ${response.code}: ${body.take(700)}")
            body
        }
    }

    private fun api(repo: String, suffix: String) = "https://api.github.com/repos/$repo/$suffix"
    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    suspend fun createPrivateRepository(token: String, name: String, description: String): GitHubRepo {
        require(token.isNotBlank()) { "Добавь GitHub token в настройках." }
        val safeName = name.trim().lowercase()
            .replace(Regex("[^a-z0-9._-]+"), "-").trim('-', '.', '_')
            .take(80).ifBlank { "moi-ai-project" }
        val payload = JSONObject()
            .put("name", safeName)
            .put("description", description.take(350))
            .put("private", true)
            .put("auto_init", true)
        val created = JSONObject(execute(request("https://api.github.com/user/repos", token)
            .post(payload.toString().toRequestBody(jsonType)).build()))
        return GitHubRepo(
            created.getString("full_name"),
            created.optString("default_branch", "main"),
            created.optBoolean("private", true)
        )
    }

    suspend fun listRepositories(token: String): List<GitHubRepo> {
        require(token.isNotBlank()) { "Добавь GitHub token в настройках." }
        val body = execute(request("https://api.github.com/user/repos?sort=updated&per_page=100", token).build())
        val array = JSONArray(body)
        return (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            GitHubRepo(item.optString("full_name"), item.optString("default_branch", "main"), item.optBoolean("private"))
        }
    }

    suspend fun listFiles(token: String, repo: String, branch: String): List<GitHubTreeFile> {
        val ref = JSONObject(execute(request(api(repo, "git/ref/heads/${enc(branch)}"), token).build()))
        val commitSha = ref.getJSONObject("object").getString("sha")
        val commit = JSONObject(execute(request(api(repo, "git/commits/$commitSha"), token).build()))
        val treeSha = commit.getJSONObject("tree").getString("sha")
        val tree = JSONObject(execute(request(api(repo, "git/trees/$treeSha?recursive=1"), token).build()))
        val entries = tree.optJSONArray("tree") ?: JSONArray()
        return (0 until entries.length()).mapNotNull { i ->
            val item = entries.getJSONObject(i)
            if (item.optString("type") == "blob") GitHubTreeFile(item.optString("path"), item.optString("sha"), item.optLong("size")) else null
        }
    }

    suspend fun readFile(token: String, repo: String, path: String, ref: String): GitHubFile {
        val url = api(repo, "contents/${path.split("/").joinToString("/") { enc(it) }}?ref=${enc(ref)}")
        val item = JSONObject(execute(request(url, token).build()))
        val encoded = item.optString("content").replace("\n", "")
        val content = String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
        return GitHubFile(item.optString("path"), item.optString("sha"), content)
    }

    // One Git data transaction creates a single commit containing all generated/updated files.
    suspend fun commitFiles(token: String, repo: String, branch: String, files: Map<String, String>, message: String): String {
        require(token.isNotBlank()) { "Добавь GitHub token в настройках." }
        require(files.isNotEmpty()) { "Нет файлов для записи." }
        files.keys.forEach { path ->
            require(path.isNotBlank() && !path.startsWith("/") && !path.split("/").contains("..")) { "Недопустимый путь файла: $path" }
            require(!path.startsWith(".git/")) { "Запись в .git запрещена." }
        }
        val refUrl = api(repo, "git/ref/heads/${enc(branch)}")
        val ref = JSONObject(execute(request(refUrl, token).build()))
        val parentSha = ref.getJSONObject("object").getString("sha")
        val parent = JSONObject(execute(request(api(repo, "git/commits/$parentSha"), token).build()))
        val baseTree = parent.getJSONObject("tree").getString("sha")
        val treeItems = JSONArray()
        for ((path, content) in files) {
            val blobPayload = JSONObject().put("content", content).put("encoding", "utf-8")
            val blob = JSONObject(execute(request(api(repo, "git/blobs"), token)
                .post(blobPayload.toString().toRequestBody(jsonType)).build()))
            treeItems.put(JSONObject().put("path", path).put("mode", "100644").put("type", "blob").put("sha", blob.getString("sha")))
        }
        val treePayload = JSONObject().put("base_tree", baseTree).put("tree", treeItems)
        val tree = JSONObject(execute(request(api(repo, "git/trees"), token)
            .post(treePayload.toString().toRequestBody(jsonType)).build()))
        val commitPayload = JSONObject().put("message", message)
            .put("tree", tree.getString("sha")).put("parents", JSONArray().put(parentSha))
        val commit = JSONObject(execute(request(api(repo, "git/commits"), token)
            .post(commitPayload.toString().toRequestBody(jsonType)).build()))
        val commitSha = commit.getString("sha")
        val updateRef = JSONObject().put("sha", commitSha).put("force", false)
        execute(request(refUrl, token).patch(updateRef.toString().toRequestBody(jsonType)).build())
        return "https://github.com/$repo/commit/$commitSha"
    }

    suspend fun ensureBranchFromDefault(token: String, repo: String, newBranch: String): String {
        val repository = JSONObject(execute(request("https://api.github.com/repos/$repo", token).build()))
        val defaultBranch = repository.optString("default_branch").ifBlank { "main" }
        return ensureBranch(token, repo, defaultBranch, newBranch)
    }

    suspend fun ensureBranch(token: String, repo: String, baseBranch: String, newBranch: String): String {
        val url = api(repo, "git/ref/heads/${enc(newBranch)}")
        val existing = runCatching { execute(request(url, token).build()) }.getOrNull()
        if (existing != null) return newBranch
        val base = JSONObject(execute(request(api(repo, "git/ref/heads/${enc(baseBranch)}"), token).build()))
        val payload = JSONObject().put("ref", "refs/heads/$newBranch").put("sha", base.getJSONObject("object").getString("sha"))
        execute(request(api(repo, "git/refs"), token).post(payload.toString().toRequestBody(jsonType)).build())
        return newBranch
    }

    suspend fun ensureAndroidBuildWorkflow(token: String, repo: String, branch: String): Boolean {
        val workflowPath = ".github/workflows/moi-ai-android-build.yml"
        val files = listFiles(token, repo, branch)
        if (files.any { it.path == workflowPath }) return false
        val workflow = """
            name: МОЙ ИИ — Android build
            on:
              push:
                branches: ['**']
              workflow_dispatch:
            permissions:
              contents: read
              actions: read
            jobs:
              android:
                runs-on: ubuntu-latest
                steps:
                  - uses: actions/checkout@v4
                  - uses: actions/setup-java@v4
                    with:
                      distribution: temurin
                      java-version: '17'
                  - uses: android-actions/setup-android@v3
                    with:
                      packages: 'platform-tools platforms;android-35 build-tools;35.0.0'
                  - uses: gradle/actions/setup-gradle@v4
                    with:
                      gradle-version: '8.9'
                  - name: Run unit tests
                    run: gradle testDebugUnitTest
                  - name: Run lint
                    run: gradle lintDebug
                  - name: Build APK
                    run: gradle assembleDebug
                  - uses: actions/upload-artifact@v4
                    with:
                      name: moi-ai-apk
                      path: app/build/outputs/apk/debug/*.apk
                      if-no-files-found: error
        """.trimIndent()
        commitFiles(token, repo, branch, mapOf(workflowPath to workflow), "Add МОЙ ИИ Android build and test workflow")
        return true
    }

    suspend fun listRuns(token: String, repo: String, branch: String): List<GitHubRun> {
        val json = JSONObject(execute(request(api(repo, "actions/runs?branch=${enc(branch)}&per_page=10"), token).build()))
        val array = json.optJSONArray("workflow_runs") ?: JSONArray()
        return (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            GitHubRun(item.optLong("id"), item.optString("status"), item.optString("conclusion"), item.optString("html_url"), item.optString("head_sha"))
        }
    }

    suspend fun failureLogs(token: String, repo: String, runId: Long): String = withContext(Dispatchers.IO) {
        val jobsJson = JSONObject(execute(request(api(repo, "actions/runs/$runId/jobs?per_page=30"), token).build()))
        val jobs = jobsJson.optJSONArray("jobs") ?: JSONArray()
        val out = StringBuilder()
        for (i in 0 until jobs.length()) {
            val job = jobs.getJSONObject(i)
            if (job.optString("conclusion") !in listOf("failure", "timed_out", "cancelled")) continue
            val jobId = job.optLong("id")
            val logRequest = request(api(repo, "actions/jobs/$jobId/logs"), token).build()
            http.newCall(logRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    out.append("\nJOB $jobId log download HTTP ${response.code}\n")
                } else {
                    val bytes = response.body?.bytes() ?: byteArrayOf()
                    val text = runCatching {
                        ZipInputStream(bytes.inputStream()).use { zip ->
                            val buffer = StringBuilder()
                            var entry = zip.nextEntry
                            while (entry != null) {
                                if (!entry.isDirectory) {
                                    val content = zip.readBytes().toString(Charsets.UTF_8)
                                    buffer.append(content.takeLast(25000)).append("\n")
                                }
                                zip.closeEntry()
                                entry = zip.nextEntry
                            }
                            buffer.toString()
                        }
                    }.getOrElse { bytes.toString(Charsets.UTF_8) }
                    out.append("\nFAILED JOB: ${job.optString("name")}\n").append(text)
                }
            }
        }
        out.toString().takeLast(60000).ifBlank { "GitHub Actions не вернул журналы ошибок для этой сборки." }
    }

    suspend fun listArtifacts(token: String, repo: String, runId: Long): List<GitHubArtifact> {
        val json = JSONObject(execute(request(api(repo, "actions/runs/$runId/artifacts"), token).build()))
        val array = json.optJSONArray("artifacts") ?: JSONArray()
        return (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            GitHubArtifact(item.optLong("id"), item.optString("name"), item.optBoolean("expired"), item.optLong("size_in_bytes"))
        }
    }

    suspend fun downloadApkArtifact(context: Context, token: String, repo: String, artifactId: Long): File =
        withContext(Dispatchers.IO) {
            val url = api(repo, "actions/artifacts/$artifactId/zip")
            val request = request(url, token).build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("Не удалось скачать APK-артефакт: HTTP ${response.code}")
                val zip = File(context.cacheDir, "moi-ai-artifact-$artifactId.zip")
                response.body?.byteStream()?.use { input -> zip.outputStream().use { input.copyTo(it) } }
                    ?: throw IllegalStateException("GitHub вернул пустой архив.")
                val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "moi-ai-builds").apply { mkdirs() }
                var apk: File? = null
                ZipInputStream(zip.inputStream()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && entry.name.endsWith(".apk", true)) {
                            val out = File(outDir, "moi-ai-${artifactId}.apk")
                            FileOutputStream(out).use { zis.copyTo(it) }
                            apk = out
                            break
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                zip.delete()
                apk ?: throw IllegalStateException("В артефакте нет APK-файла.")
            }
        }
}
