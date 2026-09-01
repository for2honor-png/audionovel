package com.audionovel.app.data.local.security

/**
 * Read/write access to the single Gemini API key. Backed by
 * [EncryptedApiKeyStore] in the app; faked in unit tests. [get] returns `null` when
 * nothing usable is stored.
 */
interface ApiKeyStore {
    fun get(): String?
    fun set(value: String)
    fun clear()
}
