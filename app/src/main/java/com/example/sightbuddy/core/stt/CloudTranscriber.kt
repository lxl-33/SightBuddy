package com.example.sightbuddy.core.stt

import android.util.Log
import com.example.sightbuddy.core.ApiService
import com.example.sightbuddy.core.OpenAiTransport
import org.json.JSONArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Base64
import java.io.IOException
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import com.example.sightbuddy.core.PrivateLog

/**
 * Transcribes a recording with OpenAI, using the user's own API key.
 *
 * This exists because neither on-device option serves every user. The platform
 * recogniser decides for itself when someone has stopped talking, which cuts
 * questions in half and cannot be configured. The bundled Whisper model is
 * English-only. Sending the audio instead means the app owns the recording from
 * beginning to end in any language, at a fraction of a penny per minute on the
 * user's own account.
 *
 * The cost of that is plain and must stay plain: the audio leaves the device.
 * Nothing here runs unless the user has turned it on and been told so.
 */
class CloudTranscriber(
    private val transport: OpenAiTransport,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        // Generous: a minute of audio has to upload before anything comes back.
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build(),
) {
    /** Both services accept WAV uploads. Each key is used only with its own endpoint. */
    internal val serviceErrors get() = transport.errors

    fun isConfigured(): Boolean = transport.canTranscribe()

    /**
     * Blocking. [pcm] is signed 16-bit mono at [sampleRate]; [language] is an
     * ISO-639-1 code, which is a hint that markedly improves short utterances.
     *
     * Returns null on any failure, so the caller can fall back rather than
     * announcing an error the user cannot act on.
     */
    fun transcribe(pcm: ShortArray, sampleRate: Int, language: String? = null): String? {
        return try {
            transcribeRequest(pcm, sampleRate, language)
        } catch (e: Exception) {
            Log.w(TAG, "Transcription request failed", e)
            null
        }
    }

    private fun transcribeRequest(pcm: ShortArray, sampleRate: Int, language: String?): String? {
        val key = transport.apiKey()
        if (key.isBlank()) return null
        val service = ApiService.forKey(key)
        if (pcm.isEmpty()) return null
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                "speech.wav",
                wav(pcm, sampleRate).toRequestBody("audio/wav".toMediaType()),
            )
            .addFormDataPart("model", service.model(MODEL))
            .apply { if (language != null) addFormDataPart("language", language) }
            // Plain text back: no timestamps or segments to parse.
            .addFormDataPart("response_format", "json")
            .build()
        val request = Request.Builder()
            .url(service.transcriptionUrl)
            .addHeader("Authorization", "Bearer $key")
            .post(body)
            .build()
        return httpClient.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ServiceFailure(service.model(MODEL), response.code)
            }
            JSONObject(payload).optString("text", "").trim().ifBlank { null }
        }
    }

    internal class ServiceFailure(val model: String, val status: Int) : IOException("$model (HTTP $status)")

    internal fun voiceTask(pcm: ShortArray, rate: Int, configuration: String, chatModel: String,
                           routerModel: String): JSONObject? {
        if (pcm.isEmpty()) return null
        if (transport.service() == ApiService.OPENROUTER && routerModel == QWEN_AUDIO) {
            val encoded = Base64.getEncoder().encodeToString(wav(pcm, rate))
            val audio = JSONObject().put("type", "input_audio").put("input_audio",
                JSONObject().put("data", encoded).put("format", "wav"))
            val content = JSONArray().put(JSONObject().put("type", "text")
                .put("text", "Carry out the spoken request. Return only the JSON object.")).put(audio)
            return interpretContent(content, configuration, QWEN_AUDIO)
        }
        val words = transcribeRequest(pcm, rate, null) ?: return null
        return interpret(words, configuration, chatModel)
    }

    internal fun interpret(words: String, configuration: String, model: String): JSONObject =
        interpretContent(words, configuration, model)

    private fun interpretContent(content: Any, configuration: String, model: String): JSONObject {
        val instructions = """
            You operate Sight Buddy. Understand the user's spoken language independently of the UI language.
            Reply with a JSON object containing "changes" (a flat object) and "reply" (brief text in the
            spoken language). For requested settings or mode changes include only the requested fields
            and necessary feature switches. Use exact field names, types and mode identifiers from the
            configuration. You may also open Settings, saved chats, or help for the current feature:
            for navigation return "open" with value "settings", "memories", or "help", with changes empty.
            Otherwise omit "open". The spoken language alone is never a request to change app_language.
            For a question, translation or other text task, answer in reply and leave changes empty.
            For an ambiguous request ask for clarification. For actions requiring unavailable capabilities
            explain the limitation. You have no access to the camera, contacts, files or other apps here.
            Never claim an external action was performed.
            Current settings:
        """.trimIndent() + "\n" + configuration
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", instructions))
            .put(JSONObject().put("role", "user").put("content", content))
        val body = JSONObject().put("model", model).put("messages", messages)
            .apply { if (model != QWEN_AUDIO) put("response_format", JSONObject().put("type", "json_object")) }
        val request = transport.buildChatCompletionsRequest(body, allowVisionOverride = false)
        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ServiceFailure(model, response.code)
            val content = JSONObject(response.body?.string().orEmpty()).getJSONArray("choices")
                .getJSONObject(0).getJSONObject("message").getString("content")
            JSONObject(content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
        }
    }

    /**
     * Wraps raw samples in a WAV header. The endpoint needs a container, and a
     * WAV header is 44 bytes of arithmetic against pulling in an encoder.
     */
    private fun wav(pcm: ShortArray, sampleRate: Int): ByteArray {
        val dataBytes = pcm.size * 2
        val out = ByteArrayOutputStream(44 + dataBytes)

        fun ascii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun int32(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF)
        }
        fun int16(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
        }

        ascii("RIFF"); int32(36 + dataBytes); ascii("WAVE")
        ascii("fmt "); int32(16)
        int16(1)                      // PCM, uncompressed
        int16(1)                      // mono
        int32(sampleRate)
        int32(sampleRate * 2)         // byte rate: mono, two bytes per sample
        int16(2)                      // block align
        int16(16)                     // bits per sample
        ascii("data"); int32(dataBytes)
        for (sample in pcm) int16(sample.toInt())
        return out.toByteArray()
    }

    companion object {
        private const val TAG = "CloudTranscriber"

        /** The cheapest transcription model, and ample for single spoken questions. */
        internal const val QWEN_AUDIO = "qwen/qwen3.8-omni-flash"
        private const val MODEL = "whisper-1"
    }
}
