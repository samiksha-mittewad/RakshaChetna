package com.rakshachetna.app.ui.screens

import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

internal fun evidenceRecordingId(incidentId: String, recordingId: String): String =
    UUID.nameUUIDFromBytes("$incidentId:$recordingId".encodeToByteArray()).toString()

private data class LocalRecording(val file: File, val durationMillis: Long?)

@Composable
internal fun PrivateRecordingList(
    owner: String?,
    allowDelete: Boolean = false,
    incidentId: String? = null,
    syncedIds: Set<String> = emptySet(),
    busy: Boolean = false,
    onAttach: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val folder = remember(context, owner) { emergencyAudioFolder(context, owner) }
    var revision by remember(folder) { mutableIntStateOf(0) }
    val recordings by produceState(emptyList<LocalRecording>(), folder, revision) {
        value = withContext(Dispatchers.IO) {
            folder.listFiles().orEmpty()
                .filter { it.isFile && (it.extension == "m4a" || allowDelete && it.extension == "pending") }
                .sortedByDescending { it.lastModified() }.map { file ->
                    val duration = if (file.extension == "m4a") runCatching {
                        val reader = MediaMetadataRetriever()
                        try {
                            reader.setDataSource(file.absolutePath)
                            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                        } finally { reader.release() }
                    }.getOrNull() else null
                    LocalRecording(file, duration)
                }
        }
    }
    var player by remember(folder) { mutableStateOf<MediaPlayer?>(null) }
    var selected by remember(folder) { mutableStateOf<File?>(null) }
    var pending by remember(folder) { mutableStateOf<File?>(null) }
    var loading by remember(folder) { mutableStateOf(false) }
    var playing by remember(folder) { mutableStateOf(false) }
    var message by remember(folder) { mutableStateOf<String?>(null) }
    fun release() {
        val old = player
        player = null
        selected = null
        loading = false
        playing = false
        old?.release()
    }
    DisposableEffect(folder, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) release() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); release() }
    }

    fun toggle(file: File) {
        try {
            val existing = player
            if (existing != null && selected == file) {
                if (playing) existing.pause() else existing.start()
                playing = !playing
                return
            }
            release()
            message = null
            val next = MediaPlayer()
            player = next
            selected = file
            loading = true
            next.setOnPreparedListener {
                if (player === next) {
                    try { next.start(); loading = false; playing = true }
                    catch (_: IllegalStateException) { release(); message = "Recording could not be played." }
                }
            }
            next.setOnCompletionListener { if (player === next) release() }
            next.setOnErrorListener { _, _, _ ->
                if (player === next) { release(); message = "Recording could not be played." }
                true
            }
            next.setDataSource(file.absolutePath)
            next.prepareAsync()
        } catch (_: Exception) {
            release()
            message = "Recording could not be played."
        }
    }

    if (recordings.isEmpty()) Text("No private recordings on this device.")
    recordings.forEach { recording ->
        val file = recording.file
        val stamp = Instant.ofEpochMilli(file.lastModified()).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm:ss", java.util.Locale.ROOT))
        val seconds = recording.durationMillis?.let { (it + 999) / 1_000 }
        val complete = file.extension == "m4a"
        val synced = incidentId != null && evidenceRecordingId(incidentId, file.nameWithoutExtension) in syncedIds
        Text(if (complete) "Recording · $stamp · ${seconds?.let { "$it s" } ?: "Duration unavailable"}"
            else "Incomplete recording · $stamp")
        if (complete) {
            TextButton(enabled = !(loading && selected == file), onClick = { toggle(file) }) {
                Text(if (selected == file && playing) "Pause recording" else "Play recording")
            }
            if (onAttach != null) {
                if (synced) Text("Metadata synchronized to this SOS")
                else TextButton(enabled = !busy, onClick = { onAttach(file.nameWithoutExtension) }) {
                    Text("Attach this recording’s metadata")
                }
            }
        }
        if (allowDelete) TextButton(onClick = { pending = file }) { Text("Delete this recording") }
    }
    pending?.let { file ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Delete this recording?") },
            text = { Text("Only the selected local file is removed. Synced metadata is managed separately.") },
            confirmButton = {
                TextButton(onClick = {
                    if (selected == file) release()
                    message = if (file.delete()) "Selected recording deleted." else "Recording could not be deleted."
                    pending = null
                    revision++
                }) { Text("Delete recording") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } }
        )
    }
    message?.let { Text(it) }
}
