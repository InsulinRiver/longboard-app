package io.insulinriver.cairn.test.gmail

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

/** Optional Gemini key. Encrypted on the phone. Never written to a log. */
class GeminiKeyStore(context: Context) {
    private val app = context.applicationContext

    fun read(): String? = prefs()?.getString(KEY, null)?.takeIf { it.isNotBlank() }

    fun save(value: String): Boolean {
        val sp = prefs() ?: return false
        val editor = sp.edit()
        if (value.isBlank()) editor.remove(KEY) else editor.putString(KEY, value.trim())
        editor.apply()
        return true
    }

    private fun prefs() = try {
        val alias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        EncryptedSharedPreferences.create(
            FILE,
            alias,
            app,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val FILE = "longboard_gemini"
        const val KEY = "gemini_api_key"
    }
}
