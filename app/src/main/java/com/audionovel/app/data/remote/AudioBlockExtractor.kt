package com.audionovel.app.data.remote

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Pulls the generated audio out of an Interaction's `steps` tree.
 *
 * The exact `Step` nesting around the audio block is not pinned by the (Beta) docs, so
 * this does a depth-first search for the first JSON object anywhere in the tree that has
 * `type == "audio"` and a non-blank `data` string. If the schema tightens later this is
 * the only place that needs to change.
 */
object AudioBlockExtractor {

    data class AudioBlock(
        val data: String,
        val mimeType: String?,
        val sampleRate: Int?,
        val channels: Int?,
    )

    fun find(steps: JsonElement?): AudioBlock? = steps?.let(::search)

    private fun search(element: JsonElement): AudioBlock? = when (element) {
        is JsonObject ->
            fromObject(element) ?: element.values.firstNotNullOfOrNull(::search)
        is JsonArray ->
            element.firstNotNullOfOrNull(::search)
        else -> null
    }

    private fun fromObject(obj: JsonObject): AudioBlock? {
        val type = (obj["type"] as? JsonPrimitive)?.contentOrNull
        if (!type.equals("audio", ignoreCase = true)) return null
        val data = (obj["data"] as? JsonPrimitive)?.contentOrNull
        if (data.isNullOrBlank()) return null
        return AudioBlock(
            data = data,
            mimeType = (obj["mime_type"] as? JsonPrimitive)?.contentOrNull,
            sampleRate = (obj["sample_rate"] as? JsonPrimitive)?.intOrNull,
            channels = (obj["channels"] as? JsonPrimitive)?.intOrNull,
        )
    }
}
