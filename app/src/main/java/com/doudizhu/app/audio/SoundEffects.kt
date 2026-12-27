package com.doudizhu.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * 100% offline procedural PCM sound effects using Android's AudioTrack.
 * Never depends on external audio assets or network resources.
 */
class SoundEffects {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var enabled: Boolean = true

    fun playCardSelect() {
        if (!enabled) return
        playTone(startFreq = 880.0, endFreq = 1040.0, durationMs = 35, volume = 0.25)
    }

    fun playCardOut() {
        if (!enabled) return
        playTone(startFreq = 520.0, endFreq = 780.0, durationMs = 70, volume = 0.35)
    }

    fun playPass() {
        if (!enabled) return
        playTone(startFreq = 420.0, endFreq = 260.0, durationMs = 95, volume = 0.25)
    }

    fun playBid(score: Int) {
        if (!enabled) return
        when (score) {
            1 -> playNotes(listOf(523.25), noteMs = 90, volume = 0.3)
            2 -> playNotes(listOf(523.25, 659.25), noteMs = 80, volume = 0.32)
            3 -> playNotes(listOf(523.25, 659.25, 783.99), noteMs = 80, volume = 0.36)
            else -> playPass()
        }
    }

    fun playBomb() {
        if (!enabled) return
        playTone(startFreq = 220.0, endFreq = 58.0, durationMs = 280, volume = 0.55)
    }

    fun playRocket() {
        if (!enabled) return
        scope.launch {
            playPcmSync(synthesizeSweep(320.0, 1280.0, 160, 0.4))
            playPcmSync(synthesizeSweep(260.0, 52.0, 220, 0.55))
        }
    }

    fun playWarning() {
        if (!enabled) return
        playNotes(listOf(987.77, 987.77), noteMs = 90, gapMs = 45, volume = 0.35)
    }

    fun playWin() {
        if (!enabled) return
        playNotes(listOf(523.25, 659.25, 783.99, 1046.50), noteMs = 100, gapMs = 20, volume = 0.38)
    }

    fun playLose() {
        if (!enabled) return
        playNotes(listOf(440.0, 392.0, 329.63), noteMs = 130, gapMs = 30, volume = 0.32)
    }

    fun release() {
        scope.cancel()
    }

    private fun playTone(startFreq: Double, endFreq: Double, durationMs: Int, volume: Double) {
        scope.launch {
            playPcmSync(synthesizeSweep(startFreq, endFreq, durationMs, volume))
        }
    }

    private fun playNotes(
        freqs: List<Double>,
        noteMs: Int,
        gapMs: Int = 15,
        volume: Double
    ) {
        scope.launch {
            for (freq in freqs) {
                playPcmSync(synthesizeSweep(freq, freq * 1.01, noteMs, volume))
                if (gapMs > 0) delay(gapMs.toLong())
            }
        }
    }

    private fun synthesizeSweep(
        startFreq: Double,
        endFreq: Double,
        durationMs: Int,
        volume: Double
    ): ShortArray {
        val sampleCount = (SAMPLE_RATE * durationMs / 1000).coerceAtLeast(1)
        val buffer = ShortArray(sampleCount)
        var phase = 0.0
        for (i in 0 until sampleCount) {
            val t = i.toDouble() / sampleCount
            val freq = startFreq + (endFreq - startFreq) * t
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val attack = (i / (SAMPLE_RATE * 0.005)).coerceAtMost(1.0)
            val decay = exp(-3.5 * t)
            val sample = (sin(phase) * volume * attack * decay * Short.MAX_VALUE).toInt()
            buffer[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return buffer
    }

    private fun playPcmSync(samples: ShortArray) {
        runCatching {
            val byteSize = samples.size * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(byteSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(samples, 0, samples.size)
            track.play()
            val sleepMs = (samples.size * 1000L / SAMPLE_RATE) + 40L
            Thread.sleep(sleepMs)
            track.stop()
            track.release()
        }
    }

    companion object {
        private const val SAMPLE_RATE = 22_050
    }
}
