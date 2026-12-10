package com.example.sightbuddy.core

import android.content.Context
import android.content.res.Configuration
import com.example.sightbuddy.core.language.Languages
import java.util.Locale

/**
 * The app's display language, chosen once during onboarding and applied to the
 * whole resource stack.
 *
 * Applying the locale through [wrap] means every localised resource follows
 * automatically — `values-fi`, `values-pl` and so on for text, including the
 * spoken direction cues — without any per-call-site language branching.
 *
 * The app's languages are [Languages.ALL] (one pack each); onboarding and
 * the Settings picker show them as [SUPPORTED].
 */
class LanguageStore(context: Context) {

    private val config = AppConfig.open(context)

    /** False until the user has made the mandatory onboarding choice. */
    fun hasChosen(): Boolean = config.string(KEY_LANGUAGE).isNotEmpty()

    fun language(): String = config.string(KEY_LANGUAGE).ifEmpty { LANG_EN }

    /** Whether the on-phone models (Whisper base.en, Gemma) serve the app's language: English only. */
    fun servedByLocalModels(): Boolean = Languages.forTag(language()).localModels

    fun setLanguage(tag: String) {
        config.set(KEY_LANGUAGE, tag)
    }

    companion object {
        private const val KEY_LANGUAGE = "app_language"

        const val LANG_EN = "en"

        /** The app's languages, in the order the pickers show them ([Languages.ALL]). */
        val SUPPORTED: List<String> get() = Languages.ALL.map { it.tag }

        /** The language's name in itself ("Suomi"), as the pickers show it. */
        fun ownNameRes(tag: String): Int = Languages.forTag(tag).ownName

        /** The language's name in the app's language ("Finnish"). */
        fun languageNameRes(tag: String): Int = Languages.forTag(tag).name

        fun localeOf(tag: String): Locale = Locale.forLanguageTag(tag)

        /** Returns [base] re-configured so all resources resolve in [tag]. */
        fun wrap(base: Context, tag: String): Context {
            val locale = localeOf(tag)
            Locale.setDefault(locale)
            val config = Configuration(base.resources.configuration)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
            return base.createConfigurationContext(config)
        }
    }
}
