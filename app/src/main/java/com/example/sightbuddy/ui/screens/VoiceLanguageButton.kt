package com.example.sightbuddy.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.sightbuddy.LocalVoiceController
import com.example.sightbuddy.R
import com.example.sightbuddy.core.AppConfig
import com.example.sightbuddy.core.stt.CloudTranscriber
import com.example.sightbuddy.core.stt.VoiceCommandAudio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun VoiceLanguageButton(modifier: Modifier, color: Color, cloud: CloudTranscriber?) {
    val activity = LocalActivity.current ?: return
    val config = remember(activity) { AppConfig.open(activity) }
    val controller = LocalVoiceController.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) job?.cancel()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); job?.cancel() }
    }
    fun listenWithCloud() {
        if (cloud == null || job?.isActive == true) return
        job = scope.launch {
            try {
                controller?.apply {
                    cutAllAudio()
                    cancelMicFirst()
                    voiceInputService.discardPendingTranscript()
                    voiceCommandOpen = true
                }
                status = R.string.voice_language_listening
                val samples = VoiceCommandAudio.capture()
                status = R.string.voice_language_processing
                val result = withContext(Dispatchers.IO) {
                    cloud.voiceTask(samples, VoiceCommandAudio.RATE, config.voiceSettings(),
                        config.string("llm_model"), config.string("openrouter_voice_model"))
                }
                if (result == null) {
                    message = activity.getString(R.string.spoken_nothing_heard)
                    return@launch
                }
                val reply = result.getString("reply").trim()
                require(reply.isNotEmpty())
                val changes = result.getJSONObject("changes")
                if (result.has("open")) {
                    require(changes.length() == 0)
                    checkNotNull(controller).openCommandScreen(result.getString("open"))
                    return@launch
                }
                config.applyVoiceChanges(changes)
                if (changes.length() > 0) {
                    Toast.makeText(activity, reply, Toast.LENGTH_LONG).show()
                    activity.recreate()
                } else {
                    message = reply
                    controller?.ttsService?.speak(reply, flush = true, force = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CloudTranscriber.ServiceFailure) {
                val errors = cloud.serviceErrors
                val detail = when (e.status) {
                    401 -> errors.keyRejected
                    402 -> errors.noCredits
                    403 -> errors.refused
                    429 -> errors.rateLimited
                    else -> errors.service(e.status)
                }
                message = "${e.message} — $detail"
            } catch (e: java.io.IOException) {
                message = cloud.serviceErrors.network
            } catch (e: Exception) {
                message = activity.getString(R.string.voice_command_failed)
            } finally {
                controller?.voiceCommandOpen = false
                status = 0
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) listenWithCloud() else message = activity.getString(R.string.voice_permission_needed)
    }
    if (status != 0) {
        AlertDialog(onDismissRequest = { job?.cancel() }, text = { Text(stringResource(status)) },
            confirmButton = { TextButton(onClick = { job?.cancel() }) { Text(stringResource(android.R.string.cancel)) } })
    }
    message?.let { reply ->
        AlertDialog(onDismissRequest = { message = null }, text = { Text(reply) },
            confirmButton = { TextButton(onClick = { message = null }) { Text(stringResource(android.R.string.ok)) } })
    }
    Box(modifier.clickable(role = Role.Button) {
        if (cloud == null || !cloud.isConfigured()) {
            message = activity.getString(R.string.voice_cloud_setup)
        } else if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            listenWithCloud()
        } else permission.launch(Manifest.permission.RECORD_AUDIO)
    }, contentAlignment = Alignment.Center) {
        BasicText(stringResource(R.string.voice_language_button),
            style = TextStyle(color = color, textAlign = TextAlign.Center), maxLines = 2,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 15.sp))
    }
}
