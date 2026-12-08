package io.insulinriver.cairn.test.store

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import io.insulinriver.cairn.test.gmail.GmailGrantStore
import io.insulinriver.cairn.test.gmail.grantsReadonly
import io.insulinriver.cairn.test.gmail.migratedGmailGrant
import io.insulinriver.cairn.test.model.isLaunchablePackageName
import io.insulinriver.cairn.test.net.Decision
import io.insulinriver.cairn.test.net.HttpsGetTransport
import io.insulinriver.cairn.test.net.NightscoutReader
import io.insulinriver.cairn.test.net.parseOrigin

/**
 * The site address and the read token live only in encrypted preferences,
 * backed by the Android Keystore. They are not written to a log.
 * There is no plain-text fallback.
 */
class CredentialStore(context: Context) {
    private val app = context.applicationContext

    init {
        io.insulinriver.cairn.test.gmail.GmailReconnectMemory.persist = asScopeRevokeStore()
    }

    fun hasCredentials(): Boolean = load() != null

    fun siteAddress(): String? = prefs()?.getString(KEY_SITE, null)?.takeIf { it.isNotBlank() }

    fun hasToken(): Boolean = !prefs()?.getString(KEY_TOKEN, null).isNullOrBlank()

    fun load(): Pair<String, String>? {
        val sp = prefs() ?: return null
        val site = sp.getString(KEY_SITE, null) ?: return null
        val token = sp.getString(KEY_TOKEN, null) ?: return null
        if (site.isBlank() || token.isBlank()) return null
        return site to token
    }

    fun saveIfReadOnly(url: String, token: String): Decision {
        val decision = NightscoutReader(HttpsGetTransport()).check(url, token)
        if (!decision.ok) return decision
        val origin = parseOrigin(url) ?: return Decision(false, "The address has to be an https site, with no token and no extra path.")
        val sp = prefs() ?: return Decision(
            false,
            "This phone couldn't open secure storage, so the token was not saved.",
        )
        sp.edit().putString(KEY_SITE, origin.base()).putString(KEY_TOKEN, token.trim()).apply()
        return decision
    }

    fun clear() {
        prefs()?.edit()?.remove(KEY_SITE)?.remove(KEY_TOKEN)?.apply()
    }

    enum class GmailSave { Saved, NotReadOnly, StorageFailed, BadToken }

    /**
     * Records that the user granted read-only Gmail.
     * The access token is not stored. It expires in about an hour and is not the connected state.
     */
    fun saveGmailAccess(token: String, grantedScopes: List<String>): GmailSave {
        if (token.isBlank() || token.length > 4096) return GmailSave.BadToken
        if (!grantsReadonly(grantedScopes)) return GmailSave.NotReadOnly
        val sp = prefs() ?: return GmailSave.StorageFailed
        sp.edit()
            .putBoolean(KEY_GMAIL_GRANTED, true)
            .putBoolean(KEY_GMAIL_SCOPE_REVOKE, false)
            .remove(KEY_GMAIL)
            .remove(KEY_GMAIL_AT)
            .apply()
        return GmailSave.Saved
    }

    fun gmailGranted(): Boolean = prefs()?.getBoolean(KEY_GMAIL_GRANTED, false) == true

    fun setGmailGranted(granted: Boolean) {
        val editor = prefs()?.edit() ?: return
        editor.putBoolean(KEY_GMAIL_GRANTED, granted)
        if (!granted) editor.remove(KEY_GMAIL_RECONNECT_NOTE)
        editor.apply()
    }

    fun gmailReconnectNoted(): Boolean = prefs()?.getBoolean(KEY_GMAIL_RECONNECT_NOTE, false) == true

    fun setGmailReconnectNoted(value: Boolean) {
        prefs()?.edit()?.putBoolean(KEY_GMAIL_RECONNECT_NOTE, value)?.apply()
    }

    fun gmailScopeRevokeNeeded(): Boolean = prefs()?.getBoolean(KEY_GMAIL_SCOPE_REVOKE, false) == true

    fun setGmailScopeRevokeNeeded(value: Boolean) {
        prefs()?.edit()?.putBoolean(KEY_GMAIL_SCOPE_REVOKE, value)?.apply()
    }

    /** Account name only, in encrypted prefs, so revoke still works after a process restart. */
    fun gmailAccountName(): String? = prefs()?.getString(KEY_GMAIL_ACCOUNT, null)?.takeIf { it.isNotBlank() }

    fun setGmailAccountName(name: String?) {
        val editor = prefs()?.edit() ?: return
        val clean = name?.trim().orEmpty()
        val accountKey = KEY_GMAIL_ACCOUNT
        if (clean.isEmpty()) editor.remove(accountKey) else editor.putString(accountKey, clean)
        editor.apply()
    }

    /**
     * Older builds stored the access token, or set setup to needs_reconnect when that token died.
     * This keeps "user granted Gmail" and deletes the token. A disconnect left no token and did not
     * set needs_reconnect, so that case stays disconnected.
     */
    fun migrateGmailGrant(setupGmail: String) {
        val sp = prefs() ?: return
        if (!sp.contains(KEY_GMAIL_GRANTED)) {
            val hadToken = !sp.getString(KEY_GMAIL, null).isNullOrBlank()
            sp.edit().putBoolean(KEY_GMAIL_GRANTED, migratedGmailGrant(hadToken, setupGmail)).apply()
        }
        if (sp.contains(KEY_GMAIL) || sp.contains(KEY_GMAIL_AT)) {
            sp.edit().remove(KEY_GMAIL).remove(KEY_GMAIL_AT).apply()
        }
    }

    fun asGrantStore(): GmailGrantStore = object : GmailGrantStore {
        override fun isGranted(): Boolean = gmailGranted()
        override fun setGranted(value: Boolean) = setGmailGranted(value)
        override fun reconnectNoted(): Boolean = gmailReconnectNoted()
        override fun setReconnectNoted(value: Boolean) = setGmailReconnectNoted(value)
    }

    fun asScopeRevokeStore(): io.insulinriver.cairn.test.gmail.ScopeRevokeStore =
        object : io.insulinriver.cairn.test.gmail.ScopeRevokeStore {
            override fun scopeRevokeNeeded(): Boolean = gmailScopeRevokeNeeded()
            override fun setScopeRevokeNeeded(value: Boolean) = setGmailScopeRevokeNeeded(value)
            override fun gmailAccountName(): String? = this@CredentialStore.gmailAccountName()
            override fun setGmailAccountName(name: String?) = this@CredentialStore.setGmailAccountName(name)
        }

    fun clearGmail() {
        prefs()?.edit()
            ?.putBoolean(KEY_GMAIL_GRANTED, false)
            ?.remove(KEY_GMAIL)
            ?.remove(KEY_GMAIL_AT)
            ?.remove(KEY_GMAIL_RECONNECT_NOTE)
            ?.remove(KEY_GMAIL_SCOPE_REVOKE)
            ?.remove(KEY_GMAIL_ACCOUNT)
            ?.apply()
    }

    /** Package id of the AAPS app the user picked. Null means the stock id. */
    fun aapsPackage(): String? =
        prefs()?.getString(KEY_AAPS, null)?.takeIf { isLaunchablePackageName(it) }

    fun setAapsPackage(packageName: String): Boolean {
        if (!isLaunchablePackageName(packageName)) return false
        val sp = prefs() ?: return false
        sp.edit().putString(KEY_AAPS, packageName).apply()
        return true
    }

    fun clearAapsPackage() {
        prefs()?.edit()?.remove(KEY_AAPS)?.apply()
    }

    private fun prefs(): SharedPreferences? = try {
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
        const val FILE = "cairn_nightscout"
        const val KEY_SITE = "site"
        const val KEY_TOKEN = "read_token"
        const val KEY_AAPS = "aaps_package"
        const val KEY_GMAIL = "gmail_access"
        const val KEY_GMAIL_AT = "gmail_access_at"
        const val KEY_GMAIL_GRANTED = "gmail_granted"
        const val KEY_GMAIL_RECONNECT_NOTE = "gmail_reconnect_note"
        const val KEY_GMAIL_SCOPE_REVOKE = "gmail_scope_revoke_needed"
        const val KEY_GMAIL_ACCOUNT = "gmail_account_name"
    }
}
