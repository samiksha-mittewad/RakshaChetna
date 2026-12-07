package com.rakshachetna.app.ui.screens

import android.Manifest
import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rakshachetna.app.sensors.hasPermission
import java.io.File
import java.util.UUID

@Composable
internal fun EmergencyAudio(owner: String?) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val folder = remember(context, owner) { emergencyAudioFolder(context, owner) }
    val recorder = remember { PrivateAudio(context, folder) }
    var active by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    fun stop() {
        if (!active) return
        message = if (recorder.stop()) "Audio saved privately on this device." else "No usable audio was saved."
        active = false
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) stop() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); stop() }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        message = if (granted) "Permission granted. Tap Record audio to start." else "Microphone permission denied."
    }
    Text("Private audio stays on this device until deleted. Recording stops when you leave this panel or after 60 seconds.")
    TextButton(onClick = {
        if (active) stop()
        else if (!context.hasPermission(Manifest.permission.RECORD_AUDIO)) permission.launch(Manifest.permission.RECORD_AUDIO)
        else if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            active = recorder.start { stop() }
            message = if (active) "Recording audio" else "Microphone or private storage unavailable."
        }
    }) { Text(if (active) "Stop recording" else "Record audio") }
    if (!active) PrivateRecordingList(owner, allowDelete = true)
    message?.let { Text(it) }
}

internal fun emergencyAudioFolder(context: Context, owner: String?): File =
    File(context.noBackupFilesDir, "emergency-audio/" +
        (owner?.let { com.rakshachetna.app.data.repository.accountKey(it) } ?: "guest"))

private class PrivateAudio(private val context: Context, private val folder: File) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    @Suppress("DEPRECATION")
    fun start(onLimit: () -> Unit): Boolean {
        if ((!folder.isDirectory && !folder.mkdirs()) || folder.listFiles().orEmpty().size >= 20) return false
        val destination = File(folder, "${UUID.randomUUID()}.pending")
        file = destination
        return try {
            val instance = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            recorder = instance
            instance.setAudioSource(MediaRecorder.AudioSource.MIC)
            instance.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            instance.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            instance.setOutputFile(destination.absolutePath)
            instance.setMaxDuration(60_000)
            instance.setOnInfoListener { _, event, _ ->
                if (event == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onLimit()
            }
            instance.setOnErrorListener { _, _, _ -> onLimit() }
            instance.prepare()
            instance.start()
            true
        } catch (_: Exception) {
            recorder?.release()
            recorder = null
            destination.delete()
            file = null
            false
        }
    }

    fun stop(): Boolean {
        val instance = recorder ?: return false
        recorder = null
        val destination = file
        file = null
        val saved = try {
            instance.stop()
            destination != null && destination.length() > 0 &&
                destination.renameTo(File(folder, "${destination.nameWithoutExtension}.m4a"))
        } catch (_: RuntimeException) {
            false
        } finally {
            instance.release()
        }
        if (!saved) destination?.delete()
        return saved
    }
}
