package com.audionovel.app.domain.model

/**
 * A Gemini prebuilt TTS voice.
 *
 * [id] is the value sent as `prebuiltVoiceConfig.voiceName`. The authoritative list
 * is confirmed from the speech-generation docs in M2; [PREBUILT] here is a starter
 * set so the UI and config have something real to reference, with [ALGENIB] as the
 * project default.
 */
data class Voice(
    val id: String,
    val displayName: String,
) {
    companion object {
        val ALGENIB = Voice(id = "Algenib", displayName = "Algenib")

        /** Project default — see CLAUDE.md. */
        val DEFAULT = ALGENIB

        /** Provisional list; replaced by the documented set in M2. */
        val PREBUILT: List<Voice> = listOf(
            ALGENIB,
            Voice("Achernar", "Achernar"),
            Voice("Kore", "Kore"),
            Voice("Puck", "Puck"),
            Voice("Charon", "Charon"),
            Voice("Fenrir", "Fenrir"),
        )
    }
}
