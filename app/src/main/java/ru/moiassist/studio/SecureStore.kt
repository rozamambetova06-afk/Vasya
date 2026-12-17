package ru.moiassist.studio

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SecureStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "moi_ai_secure",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var endpoint: String
        get() = prefs.getString("endpoint", "https://pemius.com/v1/chat/completions") ?: "https://pemius.com/v1/chat/completions"
        set(value) = prefs.edit().putString("endpoint", value.trim()).apply()

    var model: String
        get() = prefs.getString("model", "gpt-6-astra") ?: "gpt-6-astra"
        set(value) = prefs.edit().putString("model", value.trim()).apply()

    var pemiusKey: String
        get() = prefs.getString("pemius_key", "") ?: ""
        set(value) = prefs.edit().putString("pemius_key", value).apply()

    var githubToken: String
        get() = prefs.getString("github_token", "") ?: ""
        set(value) = prefs.edit().putString("github_token", value).apply()
}
