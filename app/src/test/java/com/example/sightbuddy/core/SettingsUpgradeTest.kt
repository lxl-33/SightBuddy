package com.example.sightbuddy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An update must keep every setting a user chose. Each test starts
 * [SettingsManager] on the preferences an earlier version left behind, exactly
 * as that version wrote them (same keys, same types), and checks what the new
 * version reads from them.
 *
 * Renaming a key, changing its type or changing a default all show up here.
 * A deliberate change of default belongs in [untouchedSettingsFollowTheDefaults].
 */
class SettingsUpgradeTest {

    /** Everything 2.2.0 (versionCode 13) can store, each set away from its 2.2.0 default. */
    private fun changedIn220(): Map<String, Any> = mapOf(
        "text_preview_enabled" to false,
        "text_chat_enabled" to false,
        "discover_enabled" to false,
        "find_enabled" to false,
        "scan_light_enabled" to false,
        "scan_colour_enabled" to false,
        "image_chat_enabled" to false,
        "llm_chat_enabled" to false,
        "high_contrast_enabled" to true,
        "white_mode_enabled" to true,
        "loop_carousel" to true,
        "cloud_stt" to true,
        "cloud_stt_asked" to true,
        "pitch_feedback" to true,
        "hold_to_speak_enabled" to true,
        "auto_capture_enabled" to false,
        "crash_reporting_enabled" to false,
        "llm_model" to SettingsManager.MODEL_SMART,
        "tts_speech_rate" to 1.5f,
        "stt_download_choice" to SettingsManager.STT_CHOICE_NEVER,
        "coco_hidden_objects" to setOf("toaster", "kite", "zebra"),
        // Retired since 2.2.0; nothing reads them any more.
        "button_nav_enabled" to false,
        "feature_activation_announcements_enabled" to false,
    )

    @Test
    fun everyChoiceMadeIn220Survives() {
        val settings = SettingsManager(configFrom(changedIn220()))

        assertFalse(settings.textPreviewEnabled.value)
        assertFalse(settings.textChatEnabled.value)
        assertFalse(settings.discoverEnabled.value)
        assertFalse(settings.findEnabled.value)
        assertFalse(settings.scanLightEnabled.value)
        assertFalse(settings.scanColourEnabled.value)
        assertFalse(settings.imageChatEnabled.value)
        assertFalse(settings.llmChatEnabled.value)
        assertTrue(settings.highContrastEnabled.value)
        assertTrue(settings.whiteModeEnabled.value)
        assertTrue(settings.loopCarousel.value)
        assertTrue(settings.cloudStt.value)
        assertTrue(settings.cloudSttAsked.value)
        assertTrue(settings.pitchFeedback.value)
        assertFalse(settings.autoCaptureEnabled.value)
        assertFalse(settings.crashReportingEnabled.value)
        assertEquals(SettingsManager.MODEL_SMART, settings.llmModel.value)
        assertEquals(1.5f, settings.ttsSpeechRate.value)
        assertEquals(SettingsManager.STT_CHOICE_NEVER, settings.sttDownloadChoice.value)
        assertEquals(setOf("toaster", "kite", "zebra"), settings.hiddenCocoObjects.value)
    }

    @Test
    fun retiredKeysAreRemovedAndNothingElse() {
        val prefs = configFrom(changedIn220())
        SettingsManager(prefs)

        assertFalse(schema.parse(prefs.export()).has("button_nav_enabled"))
        assertFalse(schema.parse(prefs.export()).has("feature_activation_announcements_enabled"))
        assertFalse(schema.parse(prefs.export()).has("hold_to_speak_enabled"))

    }

    /**
     * A 2.2.0 user who never touched a setting has no stored value, so they get
     * the new version's default. Each line here is a decision about existing
     * users, not only new ones.
     */
    @Test
    fun untouchedSettingsFollowTheDefaults() {
        val settings = SettingsManager(configFrom(emptyMap()))

        // Unchanged since 2.2.0.
        assertTrue(settings.textChatEnabled.value)
        assertTrue(settings.discoverEnabled.value)
        assertTrue(settings.findEnabled.value)
        assertTrue(settings.scanLightEnabled.value)
        assertFalse(settings.scanColourEnabled.value)
        assertTrue(settings.imageChatEnabled.value)
        assertFalse(settings.highContrastEnabled.value)
        assertFalse(settings.cloudStt.value)
        assertTrue(settings.crashReportingEnabled.value)
        assertEquals(SettingsManager.MODEL_BALANCED, settings.llmModel.value)
        assertEquals(1.0f, settings.ttsSpeechRate.value)
        assertEquals("", settings.sttDownloadChoice.value)

        // Changed on purpose in 2.3.0.
        assertTrue(settings.loopCarousel.value)

        // New in 2.3.0.
        assertTrue(settings.useApi.value)
        assertTrue(settings.useLocalChat.value)
        assertEquals("whisper", settings.sttChoice.value)
        assertTrue(settings.cameraPreview.value)
        assertFalse(settings.liveText.value)
        assertFalse(settings.startFeaturesMuted.value)

        // New in 2.4.0: off, so nothing about the phone goes out unasked.
        assertFalse(settings.feedbackDetails.value)
        // Off, too, so the volume keys stay the volume until asked.
        assertFalse(settings.volumeKeys.value)
        // Off: the app speaks with its own voice until the user chooses the
        // screen reader (issue #15).
        assertFalse(settings.speakWithScreenReader.value)
        // On, both: the cues are heard and felt.
        assertTrue(settings.soundEffects.value)
        assertTrue(settings.vibration.value)
        // On: Text chat's Ask before any page finds the page, as Find page does.
        assertTrue(settings.askFindsPage.value)
    }

    @Test
    fun askFindsPageIsKept() {
        val prefs = configFrom(emptyMap())
        SettingsManager(prefs).setAskFindsPage(false)

        assertFalse(SettingsManager(prefs).askFindsPage.value)
    }

    /**
     * 2.3.0's Haptic feedback gave vibration instead of sound. Sound effects
     * and Vibration replaced it, each on its own; the old choice is not carried
     * over, and its key is cleared.
     */
    @Test
    fun hapticFeedbackFrom230IsRetiredAndBothNewSwitchesStartOn() {
        val prefs = configFrom(mapOf("haptic_feedback" to false, "pitch_feedback" to true))
        val settings = SettingsManager(prefs)

        assertFalse(schema.parse(prefs.export()).has("haptic_feedback"))
        assertTrue(schema.parse(prefs.export()).has("pitch_feedback"))
        assertTrue(settings.soundEffects.value)
        assertTrue(settings.vibration.value)
    }

    /**
     * Text scanning guidance (2.3.0) is gone: Find page is its own button in
     * Text chat, and Capture always takes the picture at once. Its key is cleared.
     */
    @Test
    fun textScanGuidanceIsRetired() {
        val prefs = configFrom(mapOf("text_scan_guidance" to false, "live_text" to true))
        SettingsManager(prefs)

        assertFalse(schema.parse(prefs.export()).has("text_scan_guidance"))
        assertTrue(schema.parse(prefs.export()).has("live_text"))
    }

    @Test
    fun holdToSpeakIsRetired() {
        val prefs = configFrom(mapOf("hold_to_speak_enabled" to true, "auto_capture_enabled" to false))
        SettingsManager(prefs)

        assertFalse(schema.parse(prefs.export()).has("hold_to_speak_enabled"))
        assertTrue(schema.parse(prefs.export()).has("auto_capture_enabled"))
    }

    @Test
    fun soundEffectsAndVibrationAreKeptSeparately() {
        val prefs = configFrom(emptyMap())
        SettingsManager(prefs).apply {
            setSoundEffects(false)
            setVibration(true)
        }
        val reopened = SettingsManager(prefs)

        assertFalse(reopened.soundEffects.value)
        assertTrue(reopened.vibration.value)
    }

    @Test
    fun partialConfigUpdatesModeAndPreservesUnspecifiedSettings() {
        val config = configFrom(mapOf("vibration" to false))
        config.applyDocument("""{"current_mode":"Find objects","high_contrast_enabled":true}""")
        val restored = configFrom(emptyMap())
        restored.applyDocument(config.export())
        val settings = SettingsManager(restored)
        assertEquals(ModeNames.FIND_OBJECTS, settings.currentMode)
        assertTrue(settings.highContrastEnabled.value)
        assertFalse(settings.vibration.value)
    }

    @Test
    fun invalidConfigLeavesAllFieldsUntouched() {
        val config = configFrom(emptyMap())
        val before = config.export()
        for (invalid in listOf(
            """{"vibration":false,"current_mode":"missing"}""",
            """{"vibration":"false"}""",
            """{"new_field":1}""",
            """{"coco_hidden_objects":[1]}""",
            """{"vibration":false} trailing""",
        )) {
            assertTrue(runCatching { config.applyDocument(invalid) }.isFailure)
            assertEquals(before, config.export())
        }
    }

    @Test
    fun tomlGuideCoversEverySettingAndLegacyDocumentsStillOpen() {
        val config = configFrom(emptyMap())
        val text = config.export()
        val keys = schema.parse(text).keys().asSequence().toList()
        assertFalse("_guide" in keys)
        val lines = text.lines()
        for (key in keys) {
            val index = lines.indexOfFirst { it.startsWith("$key = ") }
            assertTrue(key, index >= 2 && lines[index - 2].startsWith("# ") && lines[index - 2].length > 2)
            val comment = lines[index - 1]
            assertTrue(key, comment.startsWith("# Default: "))
            val literal = comment.removePrefix("# Default: ").substringBefore(" (")
            val section = lines.take(index).last { it.startsWith("[") }
            val documented = schema.parse("$section\n$key = $literal").get(key)
            assertEquals(key, schema.defaults.get(key).toString(), documented.toString())
        }
        config.applyDocument("[feedback]\nvibration = false")
        assertTrue(config.export().contains("# Default: true (enabled)\nvibration = false"))
        config.applyDocument("""{/* old metadata */ "_guide":{}, "vibration":false}""")
        assertFalse(config.boolean("vibration"))
        assertEquals(""""a//b/*c*/" """, withoutConfigComments(""""a//b/*c*/"// end"""))
        assertTrue(runCatching { config.applyDocument("""{"vibration":true} /*""") }.isFailure)
        assertFalse(config.boolean("vibration"))
    }

    @Test
    fun tomlPatchAcceptsSectionsAndRejectsMisplacedOrDuplicateFields() {
        val config = configFrom(emptyMap())
        config.applyDocument("""
            [feedback]
            vibration = false # Keep sound effects enabled
            [features]
            current_mode = 'Find objects'
            coco_hidden_objects = [
                "kite",
                "boat",
            ]
        """.trimIndent())
        assertFalse(config.boolean("vibration"))
        assertTrue(config.boolean("sound_effects"))
        assertEquals(setOf("kite", "boat"), config.strings("coco_hidden_objects"))
        assertEquals("Find objects", config.string("current_mode"))
        val before = config.export()
        for (bad in listOf("[features]\nvibration = true", "[feedback]\nvibration=true\nvibration=false")) {
            assertTrue(runCatching { config.applyDocument(bad) }.isFailure)
            assertEquals(before, config.export())
        }
    }

    @Test
    fun voiceChangesApplyTogetherAndCannotModifyHistoryOrUnknownFields() {
        val config = configFrom(emptyMap())
        config.applyVoiceChanges(org.json.JSONObject("""{"app_language":"en","vibration":false}"""))
        assertEquals("en", config.string("app_language"))
        assertFalse(config.boolean("vibration"))
        for (field in listOf("missing_voice_hints_shown", "unknown", "app_language")) {
            assertTrue(runCatching {
                config.applyVoiceChanges(org.json.JSONObject().put("vibration", true).put(field, "invalid"))
            }.isFailure)
            assertFalse(config.boolean("vibration"))
        }
    }

    companion object {
        private val schema by lazy {
            val path = listOf("src/main/assets/sightbuddy.toml", "app/src/main/assets/sightbuddy.toml")
                .map { java.io.File(it) }.first { it.exists() }
            TomlConfig(path.readText())
        }

        internal fun configFrom(legacy: Map<String, Any>): AppConfig =
            AppConfig(schema, AppConfig.migrate(schema.defaults, legacy)) {}
    }
}
