package com.audionovel.app.data.repository

import android.content.Context
import androidx.core.content.edit
import com.audionovel.app.data.local.security.ApiKeyStore
import com.audionovel.app.domain.model.TtsConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [SettingsRepository] backed by the existing [ApiKeyStore] (EncryptedSharedPreferences)
 * for the key and a plain `SharedPreferences` file for the non-secret TTS defaults.
 */
@Singleton
class DefaultSettingsRepository @Inject constructor(
    private val apiKeyStore: ApiKeyStore,
    @ApplicationContext context: Context,
) : SettingsRepository {

    private val prefs = context.getSharedPreferences("audionovel_settings", Context.MODE_PRIVATE)

    override fun getApiKey(): String? = apiKeyStore.get()

    override fun setApiKey(value: String) = apiKeyStore.set(value)

    override fun clearApiKey() = apiKeyStore.clear()

    override fun ttsDefaults(): TtsConfig = TtsConfig(
        model = prefs.getString(KEY_MODEL, null) ?: TtsConfig.DEFAULT_MODEL,
        voice = prefs.getString(KEY_VOICE, null) ?: TtsConfig.DEFAULT_VOICE,
        stylePrompt = prefs.getString(KEY_STYLE, null) ?: TtsConfig.DEFAULT_STYLE_PROMPT,
        concurrency = prefs.getInt(KEY_CONCURRENCY, TtsConfig.DEFAULT_CONCURRENCY),
    )

    override fun setTtsDefaults(config: TtsConfig) {
        prefs.edit {
            putString(KEY_MODEL, config.model)
            putString(KEY_VOICE, config.voice)
            putString(KEY_STYLE, config.stylePrompt)
            putInt(KEY_CONCURRENCY, config.concurrency)
        }
    }

    private companion object {
        const val KEY_MODEL = "tts_model"
        const val KEY_VOICE = "tts_voice"
        const val KEY_STYLE = "tts_style_prompt"
        const val KEY_CONCURRENCY = "tts_concurrency"
    }
}
