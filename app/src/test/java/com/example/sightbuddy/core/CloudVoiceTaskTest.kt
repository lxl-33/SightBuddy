package com.example.sightbuddy.core

import com.example.sightbuddy.core.stt.CloudTranscriber
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CloudVoiceTaskTest {
    @Test fun openRouterVoiceSendsWavDirectlyToQwen() {
        val config = SettingsUpgradeTest.configFrom(emptyMap())
        var calls = 0
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            val req = chain.request()
            assertEquals("openrouter.ai", req.url.host)
            assertEquals("/api/v1/chat/completions", req.url.encodedPath)
            val buffer = Buffer()
            req.body!!.writeTo(buffer)
            val body = JSONObject(buffer.readUtf8())
            assertEquals("qwen/qwen3.8-omni-flash", body.getString("model"))
            val audio = body.getJSONArray("messages").getJSONObject(1).getJSONArray("content")
                .getJSONObject(1).getJSONObject("input_audio")
            assertEquals("wav", audio.getString("format"))
            val bytes = java.util.Base64.getDecoder().decode(audio.getString("data"))
            assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
            val reply = JSONObject().put("changes", JSONObject().put("app_language","zh-CN")).put("reply","已切换")
            val response = JSONObject().put("choices", org.json.JSONArray().put(JSONObject()
                .put("message", JSONObject().put("content", reply.toString()))))
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(response.toString().toResponseBody("application/json".toMediaType())).build()
        }.build()
        val cloud = CloudTranscriber(OpenAiTransport(apiKeyProvider = { "sk-or-test" }), http)
        val plan = cloud.voiceTask(shortArrayOf(11,22), 16000, config.voiceSettings(), "gpt-4o",
            config.string("openrouter_voice_model"))!!
        config.applyVoiceChanges(plan.getJSONObject("changes"))
        assertEquals("zh-CN", config.string("app_language"))
        assertEquals(1, calls)
    }

    @Test fun cloudAutomaticallyTranscribesThenExecutesACompoundRequest() {
        val spoken = "Please switch the UI to Chinese and turn off vibration"
        val config = SettingsUpgradeTest.configFrom(mapOf("app_language" to "fi"))
        val seen = mutableListOf<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            seen += request.url.encodedPath
            assertEquals("openrouter.ai", request.url.host)
            val response = if (request.body is MultipartBody) {
                val body = request.body as MultipartBody
                val headers = body.parts.map { it.headers.toString() }
                assertFalse(headers.any { it.contains("name=\"language\"") })
                JSONObject().put("text", spoken).toString()
            } else {
                val buffer = Buffer()
                request.body!!.writeTo(buffer)
                val body = JSONObject(buffer.readUtf8())
                assertEquals("openai/gpt-4o", body.getString("model"))
                assertEquals(spoken, body.getJSONArray("messages").getJSONObject(1).getString("content"))
                val result = """{"changes":{"app_language":"zh-CN","vibration":false},"reply":"Done."}"""
                JSONObject().put("choices", org.json.JSONArray().put(JSONObject().put("message",
                    JSONObject().put("content", result)))).toString()
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(response.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val cloud = CloudTranscriber(OpenAiTransport(apiKeyProvider = { "sk-or-unit-test" }), http)
        val transcript = cloud.transcribe(shortArrayOf(1, 2), 16000)!!
        val plan = cloud.interpret(transcript, config.voiceSettings(), "gpt-4o")
        config.applyVoiceChanges(plan.getJSONObject("changes"))
        assertEquals(listOf("/api/v1/audio/transcriptions", "/api/v1/chat/completions"), seen)
        assertEquals("zh-CN", config.string("app_language"))
        assertFalse(config.boolean("vibration"))
    }
}
