package com.rakshachetna.app.ai.detection

import android.content.Context
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.zip.ZipInputStream

internal class OfflineSpeech(context: Context) : AutoCloseable {
    private val model = Model(stage(context).absolutePath)
    private val recognizer = try {
        Recognizer(model, 16_000f)
    } catch (failure: Throwable) {
        model.close()
        throw failure
    }

    fun accept(samples: ShortArray, count: Int): String? =
        if (recognizer.acceptWaveForm(samples, count)) text(recognizer.result) else null

    fun finish(): String? = text(recognizer.finalResult)
    fun reset() = recognizer.reset()

    private fun text(json: String): String? = JSONObject(json).optString("text").takeIf { it.isNotBlank() }

    override fun close() {
        try { recognizer.close() } finally { model.close() }
    }

    private companion object {
        @Synchronized
        fun stage(context: Context): File {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            val root = context.noBackupFilesDir
            val name = "vosk-model-small-en-us-0.15"
            val model = File(root, name)
            if (File(model, "conf/model.conf").isFile) return model
            val staging = File(root, "$name-staging")
            staging.deleteRecursively()
            check(staging.mkdirs())
            try {
                ZipInputStream(context.assets.open("vosk-en.zip")).use { zip ->
                    for (entry in generateSequence { zip.nextEntry }) {
                        val relative = entry.name.removePrefix("$name/")
                        val file = File(staging, relative).canonicalFile
                        if (relative.isEmpty()) continue
                        check(file.path.startsWith(staging.canonicalPath + File.separator))
                        if (entry.isDirectory) file.mkdirs() else {
                            file.parentFile?.mkdirs()
                            file.outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
                check(File(staging, "conf/model.conf").isFile)
                check(staging.renameTo(model))
                return model
            } finally {
                staging.deleteRecursively()
            }
        }
    }
}
