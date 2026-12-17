package ru.moiassist.studio

import org.json.JSONObject

data class GeneratedPatch(val summary: String, val files: Map<String, String>)

object PatchParser {
    fun parse(text: String): GeneratedPatch? {
        val start = text.indexOf("<MOI_PATCH>")
        val end = text.indexOf("</MOI_PATCH>", startIndex = if (start >= 0) start else 0)
        if (start < 0 || end < 0) return null
        val payload = text.substring(start + "<MOI_PATCH>".length, end).trim()
        val root = JSONObject(payload)
        val summary = root.optString("summary", "Изменения проекта")
        val array = root.getJSONArray("files")
        require(array.length() in 1..40) { "Патч должен содержать от 1 до 40 файлов." }
        val files = linkedMapOf<String, String>()
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val path = item.getString("path").trim()
            val content = item.getString("content")
            require(path.isNotBlank() && !path.startsWith("/") && !path.split("/").contains("..")) { "Недопустимый путь: $path" }
            require(content.length <= 800_000) { "Файл $path слишком большой для одного изменения." }
            files[path] = content
        }
        require(files.isNotEmpty()) { "Патч не содержит файлов." }
        return GeneratedPatch(summary, files)
    }

    fun visibleText(text: String): String {
        val start = text.indexOf("<MOI_PATCH>")
        val end = text.indexOf("</MOI_PATCH>", startIndex = if (start >= 0) start else 0)
        return if (start >= 0 && end > start) text.removeRange(start, end + "</MOI_PATCH>".length).trim() else text
    }
}
