package com.example.sightbuddy.core

import android.content.Context
import com.example.sightbuddy.core.stt.SttChoice
import com.example.sightbuddy.features.vision.COCO_OBJECTS
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** One process-wide document, including the locale needed before Activity creation. */
internal class AppConfig(
    private val schema: TomlConfig,
    initial: JSONObject,
    private val persist: (String) -> Unit,
) {
    private val defaults = schema.defaults
    private var values = initial

    @Synchronized fun boolean(key: String) = values.getBoolean(key)
    @Synchronized fun string(key: String) = values.getString(key)
    @Synchronized fun number(key: String) = values.getDouble(key).toFloat()
    @Synchronized fun strings(key: String): Set<String> = values.getJSONArray(key).let { array ->
        (0 until array.length()).map { array.getString(it) }.toSet()
    }

    @Synchronized fun export(): String = schema.render(values)

    /** Supply the model with the public settings and keep app-maintained history private. */
    @Synchronized fun voiceSettings() = export().substringBefore("[history]")

    @Synchronized fun applyVoiceChanges(changes: JSONObject) {
        require(changes.keys().asSequence().all {
            it in schema.defaults.keys().asSequence() && it !in setOf(
                GUIDE, "cloud_stt_asked", "missing_voice_hints_shown", "voice_command_language",
            )
        })
        if (changes.length() > 0) applyDocument(changes.toString())
    }

    @Synchronized fun set(key: String, value: Any) {
        val next = JSONObject(values.toString())
        next.put(key, if (value is Set<*>) JSONArray(value) else value)
        if (next.toString() != values.toString()) save(next)
    }

    /** A partial document updates only the named fields. Validate before writing anything. */
    @Synchronized fun applyDocument(text: String) {
        val source = text.removePrefix("\uFEFF").trimStart()
        val patch = if (source.startsWith("{") || source.startsWith("/")) {
            readLegacyJson(source)
        } else schema.parse(source)
        require(patch.length() > 0)
        val next = JSONObject(values.toString())
        for (key in patch.keys()) {
            if (key == GUIDE) continue
            val value = patch.get(key)
            val valid = when (defaults.opt(key)) {
                is Boolean -> value is Boolean
                is Number -> value is Number && SettingsManager.TTS_RATE_OPTIONS.any { it.toDouble() == value.toDouble() }
                is String -> value is String && when (key) {
                    "app_language", "voice_command_language" -> value.isEmpty() || value in LanguageStore.SUPPORTED
                    "current_mode" -> value.isEmpty() || value in ModeNames.TAKES_INPUT + ModeNames.SCANNING
                    "openrouter_voice_model" -> value in setOf(com.example.sightbuddy.core.stt.CloudTranscriber.QWEN_AUDIO, "whisper-1")
                    "llm_model" -> SettingsManager.LLM_MODEL_OPTIONS.any { it.id == value }
                    "stt_engine" -> SttChoice.entries.any { it.key == value }
                    "stt_download_choice" -> value in setOf("", "later", "never")
                    else -> true
                }
                is JSONArray -> value is JSONArray && (0 until value.length()).all {
                    val item = value.get(it)
                    item is String && (key != "coco_hidden_objects" || item in COCO_OBJECTS)
                }
                else -> false
            }
            require(valid) { key }
            next.put(key, value)
        }
        require(listOf("text_chat_enabled", "discover_enabled", "find_enabled", "scan_light_enabled",
            "scan_colour_enabled", "image_chat_enabled").any { next.getBoolean(it) })
        save(next)
    }

    private fun save(next: JSONObject) {
        persist(schema.render(next))
        values = next
    }

    companion object {
        private const val GUIDE = "_guide"
        const val NAME = "sightbuddy.toml"
        private var instance: AppConfig? = null

        private fun readLegacyJson(text: String): JSONObject {
            val tokener = org.json.JSONTokener(withoutConfigComments(text))
            val result = tokener.nextValue() as? JSONObject ?: error("Expected a JSON object")
            require(tokener.nextClean() == '\u0000')
            return result
        }

        internal fun migrate(defaults: JSONObject, legacy: Map<String, *>): JSONObject =
            JSONObject(defaults.toString()).apply {
                for ((key, value) in legacy) {
                    if (key != GUIDE && defaults.has(key)) put(key, if (value is Set<*>) JSONArray(value) else value)
                }
            }

        @Synchronized fun open(context: Context): AppConfig = instance ?: run {
            val schema = TomlConfig(context.assets.open(NAME).bufferedReader().use { it.readText() })
            val defaults = schema.defaults
            val file = File(context.filesDir, NAME)
            val previous = File(context.filesDir, "sightbuddy.json")
            val saved = if (file.exists()) schema.parse(file.readText())
            else if (previous.exists()) readLegacyJson(previous.readText())
            else {
                val settings = context.getSharedPreferences("sight_buddy_settings", Context.MODE_PRIVATE)
                val language = context.getSharedPreferences("sight_buddy_language", Context.MODE_PRIVATE)
                migrate(defaults, settings.all + language.all).apply { remove("voice_interaction_enabled") }
            }
            // Older documents put Scan Colour in the slot now occupied by AI interaction.
            val replaceColour = !saved.has("voice_interaction_enabled")
            val initial = JSONObject(defaults.toString())
            for (key in saved.keys()) if (key != GUIDE && defaults.has(key)) initial.put(key, saved.get(key))
            if (replaceColour) initial.put("scan_colour_enabled", false)
            AppConfig(schema, initial) { text ->
                val temp = File(file.parentFile, "$NAME.tmp")
                temp.writeText(text)
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }.also {
                if (!file.exists() || replaceColour) it.save(initial)
                instance = it
            }
        }
    }
}
