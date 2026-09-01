package com.audionovel.app.domain.model

/**
 * A Gemini prebuilt TTS voice.
 *
 * [id] is the value sent as the `voice` field of a `speech_config` entry on the
 * Interactions API. [description] is Gemini's one-word style label, shown in the
 * Import screen voice picker (M5). The list below was confirmed from the
 * speech-generation docs on 2026-09-01 — see `docs/architecture.md` §2.5.
 * [ALGENIB] is the project default.
 */
data class Voice(
    val id: String,
    val displayName: String,
    val description: String? = null,
) {
    companion object {
        val ALGENIB = Voice(id = "Algenib", displayName = "Algenib", description = "Gravelly")

        /** Project default — see CLAUDE.md. */
        val DEFAULT = ALGENIB

        /** The 30 prebuilt output voices (docs confirmed 2026-09-01). */
        val PREBUILT: List<Voice> = listOf(
            Voice("Zephyr", "Zephyr", "Bright"),
            Voice("Puck", "Puck", "Upbeat"),
            Voice("Charon", "Charon", "Informative"),
            Voice("Kore", "Kore", "Firm"),
            Voice("Fenrir", "Fenrir", "Excitable"),
            Voice("Leda", "Leda", "Youthful"),
            Voice("Orus", "Orus", "Firm"),
            Voice("Aoede", "Aoede", "Breezy"),
            Voice("Callirrhoe", "Callirrhoe", "Easy-going"),
            Voice("Autonoe", "Autonoe", "Bright"),
            Voice("Enceladus", "Enceladus", "Breathy"),
            Voice("Iapetus", "Iapetus", "Clear"),
            Voice("Umbriel", "Umbriel", "Easy-going"),
            Voice("Algieba", "Algieba", "Smooth"),
            Voice("Despina", "Despina", "Smooth"),
            Voice("Erinome", "Erinome", "Clear"),
            ALGENIB,
            Voice("Rasalgethi", "Rasalgethi", "Informative"),
            Voice("Laomedeia", "Laomedeia", "Upbeat"),
            Voice("Achernar", "Achernar", "Soft"),
            Voice("Alnilam", "Alnilam", "Firm"),
            Voice("Schedar", "Schedar", "Even"),
            Voice("Gacrux", "Gacrux", "Mature"),
            Voice("Pulcherrima", "Pulcherrima", "Forward"),
            Voice("Achird", "Achird", "Friendly"),
            Voice("Zubenelgenubi", "Zubenelgenubi", "Casual"),
            Voice("Vindemiatrix", "Vindemiatrix", "Gentle"),
            Voice("Sadachbia", "Sadachbia", "Lively"),
            Voice("Sadaltager", "Sadaltager", "Knowledgeable"),
            Voice("Sulafat", "Sulafat", "Warm"),
        )
    }
}
