package com.example.sightbuddy.ui.screens

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import com.example.sightbuddy.R
import com.example.sightbuddy.core.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ConfigFileActions() {
    val activity = LocalActivity.current ?: return
    val scope = rememberCoroutineScope()
    val resolver = activity.contentResolver
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openInputStream(uri)).bufferedReader().use { reader ->
                        val buffer = CharArray(65537)
                        var count = 0
                        while (count < buffer.size) {
                            val read = reader.read(buffer, count, buffer.size - count)
                            if (read < 0) break
                            count += read
                        }
                        require(count < buffer.size)
                        String(buffer, 0, count)
                    }
                }
                AppConfig.open(activity).applyDocument(text)
                activity.recreate()
            } catch (e: Exception) {
                Toast.makeText(activity, R.string.config_open_error, Toast.LENGTH_LONG).show()
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch {
            try {
                val text = AppConfig.open(activity).export()
                withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(text) }
                }
            } catch (e: Exception) {
                Toast.makeText(activity, R.string.config_save_error, Toast.LENGTH_LONG).show()
            }
        }
    }
    Button(onClick = { open.launch(arrayOf("application/toml", "application/x-toml", "application/json", "application/jsonc", "text/*", "application/octet-stream")) }) {
        Text(stringResource(R.string.config_open))
    }
    Button(onClick = { export.launch(AppConfig.NAME) }) { Text(stringResource(R.string.config_save)) }
}
