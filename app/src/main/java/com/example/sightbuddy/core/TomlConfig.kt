package com.example.sightbuddy.core

import org.json.JSONArray
import org.json.JSONObject
import org.tomlj.Toml
import org.tomlj.TomlArray
import org.tomlj.TomlTable

/** The shipped template defines field ownership, order, defaults and user-facing comments. */
internal class TomlConfig(private val template: String) {
    private val sections = mutableMapOf<String, String>()
    val defaults = flatten(template, definingSchema = true)

    fun parse(text: String) = flatten(text, definingSchema = false)

    private fun flatten(text: String, definingSchema: Boolean): JSONObject {
        val document = Toml.parse(text)
        require(!document.hasErrors()) { document.errors().joinToString() }
        val result = JSONObject()
        for (section in document.keySet()) {
            val table = document.get(listOf(section)) as? TomlTable ?: error("Expected [$section]")
            require(definingSchema || section in sections.values) { section }
            for (field in table.keySet()) {
                if (definingSchema) require(sections.put(field, section) == null)
                else require(sections[field] == section) { "$section.$field" }
                val value = table.get(listOf(field))
                result.put(field, if (value is TomlArray) JSONArray(value.toList()) else value)
            }
        }
        return result
    }

    fun render(values: JSONObject): String = template.lineSequence().joinToString("\n") { line ->
        // Template assignments occupy one line. Imported documents may use multiline TOML.
        if (line.isBlank() || line.startsWith('#') || line.startsWith('[')) line
        else {
            val key = line.substringBefore('=').trim()
            "$key = ${literal(values.get(key))}"
        }
    }

    private fun literal(value: Any): String = when (value) {
        is String -> JSONObject.quote(value).replace("\\/", "/").replace("\u007f", "\\u007f")
        is JSONArray -> (0 until value.length()).joinToString(", ", "[", "]") { literal(value.get(it)) }
        is Boolean, is Number -> value.toString()
        else -> error("Unsupported configuration value")
    }
}
