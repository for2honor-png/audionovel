package com.audionovel.app.di

import com.audionovel.app.data.remote.FakeApiKeyStore
import com.audionovel.app.domain.model.TtsConfig
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The OkHttp client's timeouts must come from [TtsConfig], not literals — a chunk
 * failed on device with `"Network error talking to Gemini: timeout"` because the
 * client was on OkHttp's 10 s read-timeout default while a TTS synthesis call runs
 * for far longer.
 */
class NetworkModuleTest {

    private val headers = NetworkModule.provideHeadersInterceptor(FakeApiKeyStore())
    private val logging = NetworkModule.provideLoggingInterceptor()

    @Test
    fun `client applies the config's timeouts`() {
        val config = TtsConfig(
            connectTimeoutSeconds = 7,
            readTimeoutSeconds = 11,
            writeTimeoutSeconds = 13,
            callTimeoutSeconds = 17,
        )
        val client = NetworkModule.provideOkHttpClient(headers, logging, config)

        assertEquals(7_000, client.connectTimeoutMillis)
        assertEquals(11_000, client.readTimeoutMillis)
        assertEquals(13_000, client.writeTimeoutMillis)
        assertEquals(17_000, client.callTimeoutMillis)
    }

    @Test
    fun `defaults give TTS-appropriate read and call timeouts`() {
        val client = NetworkModule.provideOkHttpClient(headers, logging, TtsConfig.DEFAULT)

        assertEquals(300_000, client.readTimeoutMillis)
        assertEquals(360_000, client.callTimeoutMillis)
        // well above OkHttp's 10 s default
        assert(client.readTimeoutMillis > 10_000)
    }
}
