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
import kotlin.math.exp
import kotlin.math.sin

/**
 * Multi-style, ultra-low-latency game-show buzzer sound engine.
 * Pre-generates 4 distinct start tones (Classic, Laser, Whistle, Horn) + Time's Up horn
 * into cacheDir WAVs loaded into SoundPool over USAGE_MEDIA (STREAM_MUSIC).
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
    private val laserSamples: ShortArray by lazy { generateLaserSamples() }
    private val whistleSamples: ShortArray by lazy { generateWhistleSamples() }
    private val hornSamples: ShortArray by lazy { generateHornSamples() }
    private val timeUpSamples: ShortArray by lazy { generateTimeUpSamples() }

    private val soundIds = mutableMapOf<BuzzerSoundStyle, Int>()
    private val loadedFlags = mutableMapOf<Int, Boolean>()

    @Volatile
    private var timeUpSoundId: Int = 0

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                loadedFlags[sampleId] = true
            }
        }
        Thread {
            try {
                val styleSamples = mapOf(
                    BuzzerSoundStyle.CLASSIC to ("buzzer_classic_v3.wav" to classicSamples),
                    BuzzerSoundStyle.LASER to ("buzzer_laser_v3.wav" to laserSamples),
                    BuzzerSoundStyle.WHISTLE to ("buzzer_whistle_v3.wav" to whistleSamples),
                    BuzzerSoundStyle.HORN to ("buzzer_horn_v3.wav" to hornSamples)
                )
                for ((style, pair) in styleSamples) {
                    val file = writeWavToCache(pair.first, pair.second)
                    soundIds[style] = soundPool.load(file.absolutePath, 1)
                }
                val timeUpFile = writeWavToCache("buzzer_timeup_v3.wav", timeUpSamples)
                timeUpSoundId = soundPool.load(timeUpFile.absolutePath, 1)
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
            BuzzerSoundStyle.LASER -> laserSamples
            BuzzerSoundStyle.WHISTLE -> whistleSamples
            BuzzerSoundStyle.HORN -> hornSamples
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

    /** 1. Classic bright studio quiz chime (A5 -> E6) */
    private fun generateClassicSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.50).toInt()
        val out = ShortArray(totalSamples)
        val split = (SAMPLE_RATE * 0.11).toInt()

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val wave: Double
            val env: Double
            if (i < split) {
                val attack = (i.toDouble() / (SAMPLE_RATE * 0.006)).coerceAtMost(1.0)
                env = attack * exp(-t * 4.2)
                wave = 0.60 * sin(2.0 * PI * 880.0 * t) +
                    0.30 * sin(2.0 * PI * 1760.0 * t) +
                    0.10 * sin(2.0 * PI * 2640.0 * t)
            } else {
                val t2 = (i - split).toDouble() / SAMPLE_RATE
                val attack = (t2 / 0.006).coerceAtMost(1.0)
                env = attack * exp(-t2 * 4.8)
                wave = 0.52 * sin(2.0 * PI * 1318.5 * t) +
                    0.32 * sin(2.0 * PI * 1975.5 * t) +
                    0.16 * sin(2.0 * PI * 2637.0 * t)
            }
            out[i] = toSample(wave * env)
        }
        return out
    }

    /** 2. Futuristic Cosmic Laser Ping (fast sweep + crystalline ping) */
    private fun generateLaserSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.42).toInt()
        val out = ShortArray(totalSamples)
        var phase = 0.0
        for (i in 0 until totalSamples) {
            val progress = i.toDouble() / totalSamples
            val freq = if (progress < 0.35) {
                1800.0 - (progress / 0.35) * 1150.0
            } else {
                650.0 + ((progress - 0.35) / 0.65) * 1250.0
            }
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val attack = (i.toDouble() / (SAMPLE_RATE * 0.005)).coerceAtMost(1.0)
            val env = attack * exp(-progress * 3.4)
            val wave = 0.72 * sin(phase) + 0.28 * sin(phase * 2.0)
            out[i] = toSample(wave * env)
        }
        return out
    }

    /** 3. Crisp Referee Double-Whistle Chirp */
    private fun generateWhistleSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.42).toInt()
        val out = ShortArray(totalSamples)
        val pulse1 = (SAMPLE_RATE * 0.14).toInt()
        val gap = (SAMPLE_RATE * 0.19).toInt()
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val sig = when {
                i < pulse1 -> {
                    val env = (i / (SAMPLE_RATE * 0.008)).coerceAtMost(1.0) *
                        ((pulse1 - i) / (SAMPLE_RATE * 0.02)).coerceAtMost(1.0)
                    (0.8 * sin(2.0 * PI * 2150.0 * t) + 0.2 * sin(2.0 * PI * 4300.0 * t)) * env
                }
                i < gap -> 0.0
                else -> {
                    val localI = i - gap
                    val rem = totalSamples - i
                    val env = (localI / (SAMPLE_RATE * 0.008)).coerceAtMost(1.0) *
                        (rem / (SAMPLE_RATE * 0.035)).coerceAtMost(1.0)
                    (0.8 * sin(2.0 * PI * 2480.0 * t) + 0.2 * sin(2.0 * PI * 4960.0 * t)) * env
                }
            }
            out[i] = toSample(sig)
        }
        return out
    }

    /** 4. Punchy Challenge Horn Fanfare (C5 + G5 + C6 brass chord) */
    private fun generateHornSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.46).toInt()
        val out = ShortArray(totalSamples)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / totalSamples
            val attack = (i / (SAMPLE_RATE * 0.01)).coerceAtMost(1.0)
            val env = attack * (1.0 - (progress * 0.65)).coerceAtLeast(0.1) *
                ((totalSamples - i) / (SAMPLE_RATE * 0.04)).coerceAtMost(1.0)
            val wave = (
                0.45 * buzzerHornSample(523.25, t) +
                    0.35 * buzzerHornSample(783.99, t) +
                    0.20 * buzzerHornSample(1046.5, t)
                )
            out[i] = toSample(wave * env)
        }
        return out
    }

    /** Loud, unmistakable double-pulse descending buzzer horn when time expires. */
    private fun generateTimeUpSamples(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 0.64).toInt()
        val out = ShortArray(totalSamples)
        val pulse1End = (SAMPLE_RATE * 0.23).toInt()
        val gapEnd = (SAMPLE_RATE * 0.29).toInt()

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val signal = when {
                i < pulse1End -> {
                    val localT = i.toDouble() / SAMPLE_RATE
                    val env = (localT / 0.008).coerceAtMost(1.0) *
                        ((pulse1End - i).toDouble() / (SAMPLE_RATE * 0.025)).coerceAtMost(1.0)
                    buzzerHornSample(415.3, t) * env
                }
                i < gapEnd -> 0.0
                else -> {
                    val localT = (i - gapEnd).toDouble() / SAMPLE_RATE
                    val rem = (totalSamples - i).toDouble() / (SAMPLE_RATE * 0.05)
                    val env = (localT / 0.008).coerceAtMost(1.0) * rem.coerceAtMost(1.0)
                    buzzerHornSample(293.66, t) * env
                }
            }
            out[i] = toSample(signal)
        }
        return out
    }

    private fun toSample(signal: Double): Short {
        return (signal * Short.MAX_VALUE * 0.96).toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()
    }

    private fun buzzerHornSample(freq: Double, t: Double): Double {
        val f1 = sin(2.0 * PI * freq * t)
        val f2 = 0.55 * sin(2.0 * PI * (freq * 2.0) * t)
        val f3 = 0.40 * sin(2.0 * PI * (freq * 3.0) * t)
        val f4 = 0.25 * sin(2.0 * PI * (freq * 4.0) * t)
        return (f1 + f2 + f3 + f4) / 2.2
    }
}
