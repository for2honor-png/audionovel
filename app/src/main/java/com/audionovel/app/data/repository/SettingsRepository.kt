package com.audionovel.app.data.repository

import com.audionovel.app.domain.model.TtsConfig

/**
 * The Gemini API key (encrypted at rest) and the overridable [TtsConfig] defaults.
 * M3 provides the storage; the Settings screen that edits them is M5. A book's
 * voice / style prompt are frozen at creation and are **not** affected by later
 * changes here.
 */
interface SettingsRepository {

    fun getApiKey(): String?

    fun setApiKey(value: String)

    fun clearApiKey()

    /** Current defaults — persisted overrides falling back to [TtsConfig.DEFAULT]. */
    fun ttsDefaults(): TtsConfig

    fun setTtsDefaults(config: TtsConfig)
}
