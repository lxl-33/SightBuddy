package com.example.sightbuddy.core.stt

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Short, single-utterance capture for language commands. No audio is written to disk. */
internal object VoiceCommandAudio {
    const val RATE = 16000

    @SuppressLint("MissingPermission") // The button requests RECORD_AUDIO before calling.
    suspend fun capture(): ShortArray = withContext(Dispatchers.IO) {
        val chunk = RATE / 10
        val format = AudioFormat.ENCODING_PCM_16BIT
        val channel = AudioFormat.CHANNEL_IN_MONO
        val minimum = AudioRecord.getMinBufferSize(RATE, channel, format)
        require(minimum > 0)
        val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, channel,
            format, maxOf(minimum, chunk * 4))
        try {
            check(recorder.state == AudioRecord.STATE_INITIALIZED)
            val samples = ShortArray(RATE * 30)
            var count = 0
            var lastSpeech = 0
            recorder.startRecording()
            while (count < samples.size) {
                currentCoroutineContext().ensureActive()
                val n = recorder.read(samples, count, minOf(chunk, samples.size - count))
                check(n > 0)
                val amplitude = (count until count + n).sumOf { abs(samples[it].toInt()) } / n
                count += n
                if (amplitude >= 160) lastSpeech = count
                if (lastSpeech == 0 && count >= RATE * 6) break
                if (lastSpeech > 0 && count - lastSpeech >= RATE * 3 / 2) break
            }
            if (lastSpeech == 0) shortArrayOf() else samples.copyOf(count)
        } finally {
            runCatching { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() }
            recorder.release()
        }
    }
}
