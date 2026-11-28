package io.whowrites.util

import io.whowrites.core.JsonRpcCodec
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Pure JSON key-value helpers for client-side UI preferences (`~/.config/who-writes/ui.json`).
 */
object UiPreferences {
    private val json = JsonRpcCodec.DefaultJson

    fun readValue(rawJson: String?, key: String): String? {
        val obj = parseObject(rawJson) ?: return null
        val elem = obj[key] ?: return null
        return when (elem) {
            is JsonPrimitive -> if (elem.isString) elem.content else elem.toString()
            else -> json.encodeToString(JsonElement.serializer(), elem)
        }
    }

    fun writeValue(rawJson: String?, key: String, value: String?): String {
        val current = parseObject(rawJson)?.toMutableMap() ?: mutableMapOf()
        if (value == null) {
            current.remove(key)
        } else {
            val trimmed = value.trimStart()
            val elem = if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                runCatching { json.parseToJsonElement(value) }.getOrElse { JsonPrimitive(value) }
            } else {
                JsonPrimitive(value)
            }
            current[key] = elem
        }
        return json.encodeToString(JsonObject.serializer(), JsonObject(current))
    }

    private fun parseObject(rawJson: String?): JsonObject? {
        if (rawJson.isNullOrBlank()) return null
        return runCatching {
            json.parseToJsonElement(rawJson).jsonObject
        }.getOrElse { buildJsonObject {} }
    }
}
