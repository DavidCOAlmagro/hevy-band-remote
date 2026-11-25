package io.github.davidcoalmagro.hevybandremote.hevysource

import android.os.Bundle
import java.lang.reflect.Array
import org.json.JSONArray
import org.json.JSONObject

internal const val MAX_TEXT_LENGTH = 1024
private const val MAX_EXTRA_DEPTH = 6
private const val MAX_EXTRA_VALUES = 256
private object UnreadableExtra

@Suppress("DEPRECATION") // Generic reads preserve the runtime type of arbitrary Bundle values.
internal fun Bundle.readExtra(key: String): Any? = try {
    get(key)
} catch (_: RuntimeException) {
    UnreadableExtra
}

internal class ExtrasJson {
    private var valuesLeft = MAX_EXTRA_VALUES

    fun encode(value: Any?, depth: Int = 0): JSONObject {
        valuesLeft--
        if (value === UnreadableExtra) return JSONObject().put("status", "unreadable")

        val entry = JSONObject().put("type", value?.javaClass?.name ?: JSONObject.NULL)
        return try {
            when (value) {
                null -> entry.put("value", JSONObject.NULL)
                is CharSequence -> entry.put("value", value.take(MAX_TEXT_LENGTH).toString()).apply {
                    if (value.length > MAX_TEXT_LENGTH) put("status", "truncated")
                }
                is Char -> entry.put("value", value.toString())
                is Boolean, is Byte, is Short, is Int, is Long -> entry.put("value", value)
                is Float -> encodeFloatingPoint(entry, value.toDouble())
                is Double -> encodeFloatingPoint(entry, value)
                is Bundle -> encodeObject(entry, depth, value.keySet()) { value.readExtra(it) }
                is Map<*, *> -> encodeObject(entry, depth, value.keys.filterIsInstance<String>()) { value[it] }
                is List<*> -> encodeArray(entry, depth, value.size) { value[it] }
                else -> if (value.javaClass.isArray) {
                    encodeArray(entry, depth, Array.getLength(value)) { Array.get(value, it) }
                } else {
                    entry.put("status", "unsupported")
                }
            }
        } catch (_: RuntimeException) {
            entry.put("status", "unreadable")
        }
    }

    private fun encodeFloatingPoint(entry: JSONObject, value: Double): JSONObject =
        if (value.isFinite()) entry.put("value", value) else entry.put("status", "nonFinite")

    private fun encodeObject(
        entry: JSONObject,
        depth: Int,
        keys: Iterable<String>,
        read: (String) -> Any?,
    ): JSONObject {
        if (depth >= MAX_EXTRA_DEPTH) return entry.put("status", "truncated")
        val result = JSONObject()
        for (key in keys) {
            if (valuesLeft == 0) {
                entry.put("status", "truncated")
                break
            }
            if (key.length > MAX_TEXT_LENGTH) {
                entry.put("status", "truncated")
                continue
            }
            result.put(key, encode(read(key), depth + 1))
        }
        return entry.put("value", result)
    }

    private fun encodeArray(
        entry: JSONObject,
        depth: Int,
        size: Int,
        read: (Int) -> Any?,
    ): JSONObject {
        if (depth >= MAX_EXTRA_DEPTH) return entry.put("status", "truncated")
        val result = JSONArray()
        for (index in 0 until size) {
            if (valuesLeft == 0) {
                entry.put("status", "truncated")
                break
            }
            result.put(encode(read(index), depth + 1))
        }
        return entry.put("value", result)
    }
}
