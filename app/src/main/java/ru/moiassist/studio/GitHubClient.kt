package ru.moiassist.studio

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GitHubRepo(val fullName: String, val defaultBranch: String, val private: Boolean)
data class GitHubFile(val path: String, val sha: String, val content: String)

class GitHubClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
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
            if (!response.isSuccessful) throw IllegalStateException("GitHub HTTP ${response.code}: ${body.take(450)}")
            body
        }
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

    suspend fun readFile(token: String, repo: String, path: String, ref: String): GitHubFile {
        val url = "https://api.github.com/repos/$repo/contents/${path.split("/").joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8") }}?ref=$ref"
        val item = JSONObject(execute(request(url, token).build()))
        val encoded = item.optString("content").replace("\n", "")
        val content = String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
        return GitHubFile(item.optString("path"), item.optString("sha"), content)
    }

    suspend fun writeFile(token: String, repo: String, path: String, content: String, message: String, branch: String, existingSha: String? = null): String {
        require(token.isNotBlank()) { "Добавь GitHub token в настройках." }
        val payload = JSONObject()
            .put("message", message)
            .put("content", Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            .put("branch", branch)
        if (!existingSha.isNullOrBlank()) payload.put("sha", existingSha)
        val url = "https://api.github.com/repos/$repo/contents/$path"
        val body = execute(request(url, token).put(payload.toString().toRequestBody(jsonType)).build())
        return JSONObject(body).optJSONObject("commit")?.optString("html_url").orEmpty()
    }
}
