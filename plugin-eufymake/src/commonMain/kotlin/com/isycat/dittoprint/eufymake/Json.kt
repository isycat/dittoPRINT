package com.isycat.dittoprint.eufymake

/**
 * JSON text of [value]: a map is an object with its keys in the map's order, a list an array; text, numbers, true, false
 * and null are themselves.
 */
internal fun json(value: Any?): String = StringBuilder().also { write(it, value) }.toString()

private fun write(out: StringBuilder, value: Any?) {
    when (value) {
        null -> out.append("null")
        is Boolean, is Int, is Long -> out.append(value.toString())
        is Double -> {
            require(value.isFinite()) { "JSON has no number for $value" }
            // A whole number is written without a fraction, as JavaScript writes it.
            if (value == value.toLong().toDouble()) out.append(value.toLong()) else out.append(value.toString())
        }
        is String -> text(out, value)
        is Map<*, *> -> {
            out.append('{')
            var first = true
            for ((key, held) in value) {
                if (!first) out.append(',')
                first = false
                text(out, key as String)
                out.append(':')
                write(out, held)
            }
            out.append('}')
        }
        is List<*> -> {
            out.append('[')
            value.forEachIndexed { index, held ->
                if (index > 0) out.append(',')
                write(out, held)
            }
            out.append(']')
        }
        else -> error("JSON has nothing for ${value::class.simpleName}")
    }
}

private fun text(out: StringBuilder, text: String) {
    out.append('"')
    for (c in text) {
        when {
            c == '"' -> out.append("\\\"")
            c == '\\' -> out.append("\\\\")
            c == '\n' -> out.append("\\n")
            c == '\r' -> out.append("\\r")
            c == '\t' -> out.append("\\t")
            c < ' ' -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> out.append(c)
        }
    }
    out.append('"')
}
