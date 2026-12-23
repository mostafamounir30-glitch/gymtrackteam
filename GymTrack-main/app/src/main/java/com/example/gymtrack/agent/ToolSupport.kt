package com.example.gymtrack.agent

//to declare tool parameter schemas -> JSON-Schema subset understood by Gemini
object Schema {
    fun obj(properties: Map<String, JsonMap> = emptyMap(), required: List<String> = emptyList()): JsonMap =
        buildMap {
            put("type", "object")
            put("properties", properties)
            if (required.isNotEmpty()) put("required", required)
        }

    fun string(description: String, enum: List<String>? = null): JsonMap = buildMap {
        put("type", "string")
        put("description", description)
        if (enum != null) put("enum", enum)
    }

    fun integer(description: String): JsonMap = mapOf("type" to "integer", "description" to description)

    fun number(description: String): JsonMap = mapOf("type" to "number", "description" to description)

    fun array(items: JsonMap, description: String): JsonMap =
        mapOf("type" to "array", "items" to items, "description" to description)
}

/** Thrown when the arguments the MODEL produced are missing or invalid. The message goes back to the model. */
class ToolArgumentException(message: String) : IllegalArgumentException(message)

// the model's arguments are untrusted input: every tool validates them before touching the app.

fun JsonMap.requireString(key: String, maxLength: Int = 200): String {
    val value = this[key]
    if (value == null || value !is String || value.isBlank()) {
        throw ToolArgumentException("'$key' is required and must be a non-empty string.")
    }
    val clean = value.trim()
    if (clean.length > maxLength) throw ToolArgumentException("'$key' must be at most $maxLength characters.")
    return clean
}

fun JsonMap.optionalString(key: String, maxLength: Int = 200): String? {
    val value = this[key] ?: return null
    if (value !is String) throw ToolArgumentException("'$key' must be a string.")
    val clean = value.trim()
    if (clean.isEmpty()) return null
    if (clean.length > maxLength) throw ToolArgumentException("'$key' must be at most $maxLength characters.")
    return clean
}

private fun Any?.asWholeNumber(key: String): Long {
    return when (this) {
        is Int -> toLong()
        is Long -> this
        is Number -> {
            val d = toDouble()
            if (d != Math.floor(d) || d.isInfinite()) throw ToolArgumentException("'$key' must be a whole number.")
            d.toLong()
        }
        is String -> trim().toLongOrNull() ?: throw ToolArgumentException("'$key' must be a whole number.")
        else -> throw ToolArgumentException("'$key' is required and must be a whole number.")
    }
}

fun JsonMap.requireLong(key: String): Long {
    val value = this[key] ?: throw ToolArgumentException("'$key' is required.")
    return value.asWholeNumber(key)
}

fun JsonMap.requireInt(key: String, range: IntRange): Int {
    val value = this[key] ?: throw ToolArgumentException("'$key' is required.")
    val number = value.asWholeNumber(key)
    if (number < range.first || number > range.last) {
        throw ToolArgumentException("'$key' must be between ${range.first} and ${range.last}.")
    }
    return number.toInt()
}

fun JsonMap.optionalInt(key: String, range: IntRange, default: Int): Int =
    if (this[key] == null) default else requireInt(key, range)

fun JsonMap.optionalDouble(key: String, min: Double, max: Double): Double? {
    val value = this[key] ?: return null
    val number = when (value) {
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        else -> null
    } ?: throw ToolArgumentException("'$key' must be a number.")
    if (number.isNaN() || number < min || number > max) {
        throw ToolArgumentException("'$key' must be between $min and $max.")
    }
    return number
}

// reads a list of JSON objects ( example the days of a plan)
@Suppress("UNCHECKED_CAST")
fun JsonMap.requireObjectList(key: String, maxSize: Int): List<JsonMap> {
    val value = this[key]
    if (value !is List<*> || value.isEmpty()) throw ToolArgumentException("'$key' must be a non-empty list.")
    if (value.size > maxSize) throw ToolArgumentException("'$key' can contain at most $maxSize items.")
    return value.map {
        it as? Map<String, Any?> ?: throw ToolArgumentException("Every item of '$key' must be an object.")
    }
}

@Suppress("UNCHECKED_CAST")
fun JsonMap.optionalObjectList(key: String, maxSize: Int): List<JsonMap> {
    val value = this[key] ?: return emptyList()
    if (value !is List<*>) throw ToolArgumentException("'$key' must be a list.")
    if (value.size > maxSize) throw ToolArgumentException("'$key' can contain at most $maxSize items.")
    return value.map {
        it as? Map<String, Any?> ?: throw ToolArgumentException("Every item of '$key' must be an object.")
    }
}

// used to detect repeated identical tool calls
fun canonicalJson(value: Any?): String = when (value) {
    null -> "null"
    is Map<*, *> -> value.entries
        .sortedBy { it.key.toString() }
        .joinToString(prefix = "{", postfix = "}", separator = ",") { "\"${it.key}\":${canonicalJson(it.value)}" }
    is Iterable<*> -> value.joinToString(prefix = "[", postfix = "]", separator = ",") { canonicalJson(it) }
    is Number -> {
        val d = value.toDouble()
        if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString() else d.toString()
    }
    is String -> "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    else -> value.toString()
}

// shortens text that comes from the database before it is shown to the model
fun String.clip(max: Int): String = if (length <= max) this else take(max - 1) + "…"
