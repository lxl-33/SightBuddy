package com.example.sightbuddy.core

/** Replace JSONC comments with whitespace so tokens on either side cannot merge. */
internal fun withoutConfigComments(source: String): String = buildString(source.length) {
    var index = 0
    var inString = false
    while (index < source.length) {
        val ch = source[index++]
        when {
            inString -> {
                append(ch)
                if (ch == '\\' && index < source.length) append(source[index++])
                else if (ch == '"') inString = false
            }
            ch == '"' -> {
                inString = true
                append(ch)
            }
            ch == '/' && source.getOrNull(index) == '/' -> {
                append(' ')
                while (index < source.length && source[index] != '\n' && source[index] != '\r') index++
            }
            ch == '/' && source.getOrNull(index) == '*' -> {
                val end = source.indexOf("*/", index + 1)
                require(end >= 0) { "Unclosed block comment" }
                append(' ')
                index = end + 2
            }
            else -> append(ch)
        }
    }
}
