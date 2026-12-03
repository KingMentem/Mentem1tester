package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.SoundPool
import com.example.model.BuzzerSoundStyle
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * High-impact, ultra-low-latency game-show buzzer sound engine.
 * Synthesizes 8 studio-mastered, loudness-maximized buzzer sounds + loud Time's Up horn
 * using soft-clip harmonic mastering so tones punch clearly through phone speakers.
 */
class BuzzerSoundEngine(private val context: Context) {

    companion object {
        private const val SAMPLE_RATE = 44100
    }

    private val mediaAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(mediaAttributes)
        .build()

    private val classicSamples: ShortArray by lazy { generateClassicSamples() }
    private val hornSamples: ShortArray by lazy { generateHornSamples() }
    private val sirenSamples: ShortArray by lazy { generateSirenSamples() }
    private val laserSamples: ShortArray by lazy { generateLaserSamples() }
    private val whistleSamples: ShortArray by lazy { generateWhistleSamples() }
    private val bellSamples: ShortArray by lazy { generateBellSamples() }
    private val arcadeSamples: ShortArray by lazy { generateArcadeSamples() }
    private val turboSamples: ShortArray by lazy { generateTurboSamples() }
    private val timeUpSamples: ShortArray by lazy { generateTimeUpSamples() }
    private val warningBeepSamples: ShortArray by lazy { generateCountdownWarningSamples() }

    private val soundIds = mutableMapOf<BuzzerSoundStyle, Int>()
    private val loadedFlags = mutableMapOf<Int, Boolean>()

    @Volatile
    private var timeUpSoundId: Int = 0
    @Volatile
    private var warningBeepSoundId: Int = 0

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                loadedFlags[sampleId] = true
            }
        }
        Thread {
            try {
                val styleSamples = mapOf(
                    BuzzerSoundStyle.CLASSIC to ("buzzer_classic_v4.wav" to classicSamples),
                    BuzzerSoundStyle.HORN to ("buzzer_horn_v4.wav" to hornSamples),
                    BuzzerSoundStyle.SIREN to ("buzzer_siren_v4.wav" to sirenSamples),
                    BuzzerSoundStyle.LASER to ("buzzer_laser_v4.wav" to laserSamples),
                    BuzzerSoundStyle.WHISTLE to ("buzzer_whistle_v4.wav" to whistleSamples),
                    BuzzerSoundStyle.BELL to ("buzzer_bell_v4.wav" to bellSamples),
                    BuzzerSoundStyle.ARCADE to ("buzzer_arcade_v4.wav" to arcadeSamples),
                    BuzzerSoundStyle.TURBO to ("buzzer_turbo_v4.wav" to turboSamples)
                )
                for ((style, pair) in styleSamples) {
                    val file = writeWavToCache(pair.first, pair.second)
                    soundIds[style] = soundPool.load(file.absolutePath, 1)
                }
                val timeUpFile = writeWavToCache("buzzer_timeup_v4.wav", timeUpSamples)
                timeUpSoundId = soundPool.load(timeUpFile.absolutePath, 1)
                val warnFile = writeWavToCache("buzzer_warn_v4.wav", warningBeepSamples)
                warningBeepSoundId = soundPool.load(warnFile.absolutePath, 1)
            } catch (_: Throwable) {
            }
        }.start()
    }

    fun isVolumeMutedOrVeryLow(): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false
        val musicVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxMusic = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return musicVol.toFloat() / maxMusic < 0.15f
    }

    fun playBuzzerStartSound(style: BuzzerSoundStyle = BuzzerSoundStyle.CLASSIC) {
        val id = soundIds[style] ?: 0
        if (id != 0 && loadedFlags[id] == true) {
            val streamId = soundPool.play(id, 1f, 1f, 1, 0, 1f)
            if (streamId != 0) return
        }
        val fallback = when (style) {
            BuzzerSoundStyle.CLASSIC -> classicSamples
            BuzzerSoundStyle.HORN -> hornSamples
            BuzzerSoundStyle.SIREN -> sirenSamples
            BuzzerSoundStyle.LASER -> laserSamples
            BuzzerSoundStyle.WHISTLE -> whistleSamples
            BuzzerSoundStyle.BELL -> bellSamples
            BuzzerSoundStyle.ARCADE -> arcadeSamples
            BuzzerSoundStyle.TURBO -> turboSamples
        }
        playStreamFallbackAsync(fallback)
    }

    fun playTimeUpSound() {
        val id = timeUpSoundId
        if (id != 0 && loadedFlags[id] == true) {
            val streamId = soundPool.play(id, 1f, 1f, 1, 0, 1f)
            if (streamId != 0) return
        }
        playStreamFallbackAsync(timeUpSamples)
    }

    fun playCountdownWarningBeep() {
        val id = warningBeepSoundId
        if (id != 0 && loadedFlags[id] == true) {
            val streamId = soundPool.play(id, 0.92f, 0.92f, 1, 0, 1f)
            if (streamId != 0) return
        }
        playStreamFallbackAsync(warningBeepSamples)
    }

    fun release() {
        try {
            soundPool.release()
        } catch (_: Throwable) {
        }
    }

    private fun playStreamFallbackAsync(samples: ShortArray) {
        Thread {
            var track: AudioTrack? = null
            try {
                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)
                val bufBytes = maxOf(minBuf, samples.size * 2)

                track = AudioTrack.Builder()
                    .setAudioAttributes(mediaAttributes)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.setVolume(1.0f)
                track.play()
                track.write(samples, 0, samples.size)
                val durationMs = (samples.size * 1000L) / SAMPLE_RATE
                Thread.sleep(durationMs + 80L)
            } catch (_: Throwable) {
            } finally {
                try {
                    track?.stop()
                } catch (_: Throwable) {
                }
                try {
                    track?.release()
                } catch (_: Throwable) {
                }
            }
        }.start()
    }

    private fun writeWavToCache(fileName: String, samples: ShortArray): File {
        val file = File(context.cacheDir, fileName)
        val dataSize = samples.size * 2
        val byteStream = ByteArrayOutputStream(44 + dataSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(1)
        header.putInt(SAMPLE_RATE)
        header.putInt(SAMPLE_RATE * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize)
        byteStream.write(header.array())

        val pcmBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) {
            pcmBuf.putShort(s)
        }
        byteStream.write(pcmBuf.array())

        FileOutputStream(file).use { out ->
            out.write(byteStream.toByteArray())
        }
        return file
    }

    /** 1. Classic loud studio quiz chime (A5 -> E6 with rich speaker harmonics) */
    private fun generateClassicSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.54).toInt()
        val raw = DoubleArray(totalSamples)
        val split = (SAMPLE_RATE * 0.12).toInt()

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val wave: Double
            val env: Double
            if (i < split) {
                val attack = (i.toDouble() / (SAMPLE_RATE * 0.004)).coerceAtMost(1.0)
                env = attack * exp(-t * 2.2)
                wave = 0.65 * sin(2.0 * PI * 880.0 * t) +
                    0.45 * sin(2.0 * PI * 1760.0 * t) +
                    0.28 * sin(2.0 * PI * 2640.0 * t)
            } else {
                val t2 = (i - split).toDouble() / SAMPLE_RATE
                val attack = (t2 / 0.004).coerceAtMost(1.0)
                env = attack * exp(-t2 * 2.8)
                wave = 0.60 * sin(2.0 * PI * 1318.5 * t) +
                    0.42 * sin(2.0 * PI * 1975.5 * t) +
                    0.30 * sin(2.0 * PI * 2637.0 * t)
            }
            raw[i] = wave * env
        }
        return masterLoud(raw, drive = 2.6)
    }

    /** 2. Loud Stadium Challenge Brass Fanfare */
    private fun generateHornSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.56).toInt()
        val raw = DoubleArray(totalSamples)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val attack = (i / (SAMPLE_RATE * 0.006)).coerceAtMost(1.0)
            val tail = ((totalSamples - i) / (SAMPLE_RATE * 0.045)).coerceAtMost(1.0)
            val env = attack * tail
            val wave = 0.50 * buzzerHornSample(523.25, t) +
                0.45 * buzzerHornSample(783.99, t) +
                0.40 * buzzerHornSample(1046.5, t)
            raw[i] = wave * env
        }
        return masterLoud(raw, drive = 2.9)
    }

    /** 3. High-energy Rising Competition Siren */
    private fun generateSirenSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.58).toInt()
        val raw = DoubleArray(totalSamples)
        var phase = 0.0
        for (i in 0 until totalSamples) {
            val p = i.toDouble() / totalSamples
            val freq = 620.0 + p * 1550.0 + 120.0 * sin(2.0 * PI * 16.0 * p)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val attack = (i / (SAMPLE_RATE * 0.005)).coerceAtMost(1.0)
            val tail = ((totalSamples - i) / (SAMPLE_RATE * 0.04)).coerceAtMost(1.0)
            val wave = 0.72 * sin(phase) + 0.42 * sin(phase * 2.0) + 0.25 * sin(phase * 3.0)
            raw[i] = wave * attack * tail
        }
        return masterLoud(raw, drive = 2.7)
    }

    /** 4. Punchy Cosmic Laser Ping */
    private fun generateLaserSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.48).toInt()
        val raw = DoubleArray(totalSamples)
        var phase = 0.0
        for (i in 0 until totalSamples) {
            val progress = i.toDouble() / totalSamples
            val freq = if (progress < 0.32) {
                2350.0 - (progress / 0.32) * 1500.0
            } else {
                850.0 + ((progress - 0.32) / 0.68) * 1600.0
            }
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val attack = (i.toDouble() / (SAMPLE_RATE * 0.004)).coerceAtMost(1.0)
            val env = attack * exp(-progress * 2.0)
            val wave = 0.75 * sin(phase) + 0.45 * sin(phase * 2.0)
            raw[i] = wave * env
        }
        return masterLoud(raw, drive = 2.8)
    }

    /** 5. Piercing Referee Double-Whistle Chirp */
    private fun generateWhistleSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.50).toInt()
        val raw = DoubleArray(totalSamples)
        val pulse1 = (SAMPLE_RATE * 0.17).toInt()
        val gap = (SAMPLE_RATE * 0.22).toInt()
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val trill = 1.0 + 0.03 * sin(2.0 * PI * 42.0 * t)
            raw[i] = when {
                i < pulse1 -> {
                    val env = (i / (SAMPLE_RATE * 0.006)).coerceAtMost(1.0) *
                        ((pulse1 - i) / (SAMPLE_RATE * 0.015)).coerceAtMost(1.0)
                    (0.8 * sin(2.0 * PI * 2280.0 * trill * t) + 0.45 * sin(2.0 * PI * 3420.0 * t)) * env
                }
                i < gap -> 0.0
                else -> {
                    val localI = i - gap
                    val rem = totalSamples - i
                    val env = (localI / (SAMPLE_RATE * 0.006)).coerceAtMost(1.0) *
                        (rem / (SAMPLE_RATE * 0.03)).coerceAtMost(1.0)
                    (0.8 * sin(2.0 * PI * 2640.0 * trill * t) + 0.45 * sin(2.0 * PI * 3960.0 * t)) * env
                }
            }
        }
        return masterLoud(raw, drive = 2.8)
    }

    /** 6. Metallic Boxing / Stage Ring Bell */
    private fun generateBellSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.62).toInt()
        val raw = DoubleArray(totalSamples)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val attack = (i / (SAMPLE_RATE * 0.002)).coerceAtMost(1.0)
            val env = attack * exp(-t * 3.1)
            val wave = 0.55 * sin(2.0 * PI * 1180.0 * t) +
                0.45 * sin(2.0 * PI * 2360.0 * t) +
                0.38 * sin(2.0 * PI * 3190.0 * t) +
                0.30 * sin(2.0 * PI * 4130.0 * t)
            raw[i] = wave * env
        }
        return masterLoud(raw, drive = 3.0)
    }

    /** 7. Fast Ascending 3-Note Arcade Power-Up */
    private fun generateArcadeSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.45).toInt()
        val raw = DoubleArray(totalSamples)
        val noteLen = totalSamples / 3
        val freqs = doubleArrayOf(987.77, 1318.51, 1975.53)
        for (i in 0 until totalSamples) {
            val noteIdx = (i / noteLen).coerceAtMost(2)
            val localI = i - noteIdx * noteLen
            val t = i.toDouble() / SAMPLE_RATE
            val f = freqs[noteIdx]
            val env = (localI / (SAMPLE_RATE * 0.004)).coerceAtMost(1.0) *
                ((noteLen - localI) / (SAMPLE_RATE * 0.015)).coerceAtLeast(0.25).coerceAtMost(1.0)
            val squareApprox = sin(2.0 * PI * f * t) +
                0.35 * sin(2.0 * PI * f * 3.0 * t) +
                0.20 * sin(2.0 * PI * f * 5.0 * t)
            raw[i] = squareApprox * env
        }
        return masterLoud(raw, drive = 2.6)
    }

    /** 8. Urgent Triple-Pulse Turbo Alert */
    private fun generateTurboSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.48).toInt()
        val raw = DoubleArray(totalSamples)
        val seg = totalSamples / 3
        for (i in 0 until totalSamples) {
            val local = i % seg
            val pulseEnd = (seg * 0.72).toInt()
            if (local >= pulseEnd) {
                raw[i] = 0.0
            } else {
                val t = i.toDouble() / SAMPLE_RATE
                val env = (local / (SAMPLE_RATE * 0.004)).coerceAtMost(1.0) *
                    ((pulseEnd - local) / (SAMPLE_RATE * 0.01)).coerceAtMost(1.0)
                val pitch = if (i / seg == 2) 2100.0 else 1650.0
                raw[i] = (0.75 * sin(2.0 * PI * pitch * t) + 0.45 * sin(2.0 * PI * pitch * 1.5 * t)) * env
            }
        }
        return masterLoud(raw, drive = 2.9)
    }

    /** Loud, unmistakable double-pulse descending buzzer horn when time expires. */
    private fun generateTimeUpSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.68).toInt()
        val raw = DoubleArray(totalSamples)
        val pulse1End = (SAMPLE_RATE * 0.25).toInt()
        val gapEnd = (SAMPLE_RATE * 0.31).toInt()

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            raw[i] = when {
                i < pulse1End -> {
                    val localT = i.toDouble() / SAMPLE_RATE
                    val env = (localT / 0.006).coerceAtMost(1.0) *
                        ((pulse1End - i).toDouble() / (SAMPLE_RATE * 0.02)).coerceAtMost(1.0)
                    buzzerHornSample(415.3, t) * env
                }
                i < gapEnd -> 0.0
                else -> {
                    val localT = (i - gapEnd).toDouble() / SAMPLE_RATE
                    val rem = (totalSamples - i).toDouble() / (SAMPLE_RATE * 0.045)
                    val env = (localT / 0.006).coerceAtMost(1.0) * rem.coerceAtMost(1.0)
                    buzzerHornSample(293.66, t) * env
                }
            }
        }
        return masterLoud(raw, drive = 3.0)
    }

    /** Short crisp high-clarity countdown warning tick for the final 2 seconds. */
    private fun generateCountdownWarningSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.11).toInt()
        val raw = DoubleArray(totalSamples)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val attack = (i / (SAMPLE_RATE * 0.003)).coerceAtMost(1.0)
            val env = attack * exp(-t * 24.0)
            val wave = 0.72 * sin(2.0 * PI * 1480.0 * t) + 0.35 * sin(2.0 * PI * 2960.0 * t)
            raw[i] = wave * env
        }
        return masterLoud(raw, drive = 2.4)
    }

    /**
     * Soft-clip saturating loudness maximizer + full-scale normalization.
     * Boosts perceived RMS volume significantly without harsh digital clipping.
     */
    private fun masterLoud(raw: DoubleArray, drive: Double): ShortArray {
        val shaped = DoubleArray(raw.size)
        var peak = 0.0001
        for (i in raw.indices) {
            val s = tanh(raw[i] * drive)
            shaped[i] = s
            val a = abs(s)
            if (a > peak) peak = a
        }
        val gain = (Short.MAX_VALUE * 0.99) / peak
        return ShortArray(raw.size) { idx ->
            (shaped[idx] * gain).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
    }

    private fun buzzerHornSample(freq: Double, t: Double): Double {
        val f1 = sin(2.0 * PI * freq * t)
        val f2 = 0.60 * sin(2.0 * PI * (freq * 2.0) * t)
        val f3 = 0.45 * sin(2.0 * PI * (freq * 3.0) * t)
        val f4 = 0.30 * sin(2.0 * PI * (freq * 4.0) * t)
        return (f1 + f2 + f3 + f4) / 2.2
    }
}
