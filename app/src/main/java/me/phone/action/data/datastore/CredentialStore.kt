package me.phone.action.data.datastore

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Stores API keys and tokens in EncryptedSharedPreferences backed by Android Keystore.
 * Never logged or written to plain text storage.
 */
class CredentialStore(private val context: Context) {

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        EncryptedSharedPreferences.create(
            context,
            "secure_credentials",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun getApiKey(providerId: String): String? = prefs.getString("key_$providerId", null)?.takeIf { it.isNotBlank() }

    fun saveApiKey(providerId: String, key: String) {
        prefs.edit().putString("key_$providerId", key.trim()).apply()
    }

    fun clearApiKey(providerId: String) {
        prefs.edit().remove("key_$providerId").apply()
    }

    fun getGithubToken(): String? = prefs.getString("github_token", null)?.takeIf { it.isNotBlank() }

    fun saveGithubToken(token: String) {
        prefs.edit().putString("github_token", token.trim()).apply()
    }

    fun clearGithubToken() {
        prefs.edit().remove("github_token").apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }
}
