package com.audionovel.app.data.local.security

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores the Gemini API key in an [EncryptedSharedPreferences] file — values encrypted
 * with AES-256-GCM under a master key held by the Android Keystore. Entered once in
 * Settings (M5); never hardcoded, never logged, never committed.
 *
 * `security-crypto` 1.1.0 marks these classes `@Deprecated`, but `EncryptedSharedPreferences`
 * is still the mechanism the brief and CLAUDE.md name, so the deprecation is suppressed
 * deliberately. Behavioural verification needs the Keystore, so it is an instrumented
 * test — deferred to the instrumented-test infrastructure that lands with M3/M6.
 */
@Suppress("DEPRECATION")
@Singleton
class EncryptedApiKeyStore @Inject constructor(
    @ApplicationContext context: Context,
) : ApiKeyStore {

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    override fun get(): String? = prefs.getString(KEY, null)?.takeIf { it.isNotBlank() }

    override fun set(value: String) {
        prefs.edit { putString(KEY, value.trim()) }
    }

    override fun clear() {
        prefs.edit { remove(KEY) }
    }

    private companion object {
        const val FILE_NAME = "gemini_secure_prefs"
        const val KEY = "gemini_api_key"
    }
}
