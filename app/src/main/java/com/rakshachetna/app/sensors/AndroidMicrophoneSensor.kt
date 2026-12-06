package com.rakshachetna.app.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import com.rakshachetna.app.domain.model.AcousticFeatures
import com.rakshachetna.app.domain.model.AcousticWindow
import com.rakshachetna.app.domain.model.Reading
import com.rakshachetna.app.domain.model.Sample
import com.rakshachetna.app.domain.model.SensorStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class AndroidMicrophoneSensor(private val context: Context) {
    private val captureLock = Mutex()
    val available get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

    @SuppressLint("MissingPermission") // Permission is checked before construction and during capture.
    fun readings() = flow<Reading<AcousticFeatures>> {
        captureLock.withLock {
            if (!available) {
                emit(Reading(SensorStatus.Unavailable))
                return@withLock
            }
            if (!OptionalSensor.Microphone.granted(context)) {
                emit(Reading(SensorStatus.PermissionRequired))
                return@withLock
            }
            val format = AudioFormat.ENCODING_PCM_16BIT
            val channel = AudioFormat.CHANNEL_IN_MONO
            val sampleRate = 16_000
            val block = ShortArray(320)
            var recorder: AudioRecord? = null
            try {
                val minimum = AudioRecord.getMinBufferSize(sampleRate, channel, format)
                check(minimum > 0)
                val input = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, channel, format, maxOf(minimum, 8_000))
                recorder = input
                check(input.state == AudioRecord.STATE_INITIALIZED)
                input.startRecording()
                check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                emit(Reading(SensorStatus.Waiting))
                var window = AcousticWindow()
                var lastInput = SystemClock.elapsedRealtime()
                while (true) {
                    if (!OptionalSensor.Microphone.granted(context)) {
                        emit(Reading(SensorStatus.PermissionRequired))
                        break
                    }
                    if (Build.VERSION.SDK_INT >= 29 && input.activeRecordingConfiguration?.isClientSilenced == true) {
                        emit(Reading(SensorStatus.Disabled))
                        break
                    }
                    val count = input.read(block, 0, block.size, AudioRecord.READ_NON_BLOCKING)
                    check(count >= 0)
                    if (count > 0) {
                        lastInput = SystemClock.elapsedRealtime()
                        window.add(block, count)
                        block.fill(0)
                        if (window.count >= 4_000) {
                            window.features()?.let {
                                emit(Reading(SensorStatus.Receiving, Sample(it, SystemClock.elapsedRealtimeNanos())))
                            }
                            window = AcousticWindow()
                        }
                    } else {
                        check(SystemClock.elapsedRealtime() - lastInput < 3_000)
                    }
                    delay(15)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                emit(Reading(SensorStatus.PermissionRequired))
            } catch (_: RuntimeException) {
                emit(Reading(SensorStatus.Error))
            } finally {
                block.fill(0)
                recorder?.let { input ->
                    runCatching { input.stop() }
                    input.release()
                }
            }
        }
    }.flowOn(Dispatchers.IO)
}
