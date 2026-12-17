package ru.moiassist.studio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ApiMessage(val role: String, val content: String)

class PemiusClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun complete(
        endpoint: String,
        model: String,
        apiKey: String,
        messages: List<ApiMessage>
    ): String = withContext(Dispatchers.IO) {
        require(endpoint.startsWith("https://")) { "Адрес API должен начинаться с https://" }
        require(model.isNotBlank()) { "Укажи название модели в настройках." }
        require(apiKey.isNotBlank()) { "Сначала добавь API-ключ Pemius в настройках." }

        val messageArray = JSONArray()
        messages.forEach { message ->
            messageArray.put(JSONObject().put("role", message.role).put("content", message.content))
        }
        val payload = JSONObject()
            .put("model", model)
            .put("messages", messageArray)
            .put("stream", false)

        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                throw IllegalStateException("Pemius вернул HTTP ${response.code}: ${detail?.takeIf { !it.isNullOrBlank() } ?: body.take(500)}")
            }
            val json = JSONObject(body)
            val content = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
            if (content.isNullOrBlank()) throw IllegalStateException("API ответил, но текст ответа не найден. Проверь выбранную модель и формат API.")
            content
        }
    }
}
