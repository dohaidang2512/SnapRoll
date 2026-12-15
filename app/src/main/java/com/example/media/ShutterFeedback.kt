package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

object ShutterFeedback {

    fun triggerHapticShutter(context: Context) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Crisp mechanical shutter click + brief film-wind pulse
                val timings = longArrayOf(0, 22, 55, 16)
                val amplitudes = intArrayOf(0, 220, 0, 95)
                vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(25L)
            }
        } catch (_: Exception) {
            // Safe fallback on devices without vibrator
        }
    }

    suspend fun playMechanicalShutterSound() = withContext(Dispatchers.Default) {
        try {
            val sampleRate = 22050
            val durationMs = 210
            val totalSamples = (sampleRate * durationMs) / 1000
            val pcm = ShortArray(totalSamples)
            val rng = Random(42)

            for (i in 0 until totalSamples) {
                val t = i.toDouble() / sampleRate.toDouble()
                val sample = when {
                    // Initial crisp leaf-shutter snap (0..38ms)
                    t < 0.038 -> {
                        val env = exp(-t * 95.0)
                        val noise = (rng.nextDouble() * 2.0 - 1.0) * 0.65
                        val click = sin(2.0 * PI * 1450.0 * t) * 0.35
                        (noise + click) * env
                    }
                    // Subtle gap (38..80ms)
                    t < 0.080 -> 0.0
                    // Tactile plastic film-advance ratchet ticks (80..205ms)
                    else -> {
                        val wt = t - 0.080
                        val tickMod = if ((wt * 55.0).toInt() % 2 == 0) 1.0 else 0.18
                        val env = exp(-wt * 14.0) * tickMod * 0.35
                        val noise = (rng.nextDouble() * 2.0 - 1.0) * 0.6
                        val gear = sin(2.0 * PI * 680.0 * wt) * 0.4
                        (noise + gear) * env
                    }
                }
                pcm[i] = (sample * Short.MAX_VALUE * 0.65).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()
            kotlinx.coroutines.delay(240L)
            track.release()
        } catch (_: Exception) {
            // Audio optional on emulator/muted devices
        }
    }
}
