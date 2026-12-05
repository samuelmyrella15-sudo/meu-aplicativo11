package com.setazumbi.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Etapa 1: sons gerados no codigo (PCM 16 bits em memoria). Nao usa arquivo de audio. */
object Sounds {
    const val MOVE = 0
    const val CAPTURE = 1
    const val CHECK = 2
    const val END = 3
    const val FALL = 4

    private const val RATE = 22050
    private val tracks = arrayOfNulls<AudioTrack>(5)
    private val failed = BooleanArray(5)

    /** Sino/tom com ataque suave (evita estalo) e queda exponencial. */
    private fun tone(buf: FloatArray, startMs: Int, lenMs: Int, freq: Double, amp: Float, decay: Double) {
        val start = startMs * RATE / 1000
        val len = lenMs * RATE / 1000
        val fade = RATE * 3 / 1000
        for (i in 0 until len) {
            if (start + i >= buf.size) break
            val t = i / RATE.toDouble()
            val att = if (i < fade) i / fade.toFloat() else 1f
            buf[start + i] += (sin(2.0 * PI * freq * t) * exp(-decay * t)).toFloat() * amp * att
        }
    }

    /** Estalo de madeira: ruido suavizado que cai rapido. */
    private fun knock(buf: FloatArray, startMs: Int, lenMs: Int, amp: Float, decay: Double, seed: Long) {
        val rnd = Random(seed)
        val start = startMs * RATE / 1000
        val len = lenMs * RATE / 1000
        var lp = 0f
        for (i in 0 until len) {
            if (start + i >= buf.size) break
            val t = i / RATE.toDouble()
            lp = lp * 0.65f + (rnd.nextFloat() * 2f - 1f) * 0.35f
            buf[start + i] += lp * exp(-decay * t).toFloat() * amp
        }
    }

    private fun build(kind: Int): ShortArray {
        val ms = when (kind) {
            CAPTURE -> 220
            CHECK -> 380
            END -> 800
            FALL -> 280
            else -> 140
        }
        val buf = FloatArray(ms * RATE / 1000)
        when (kind) {
            CAPTURE -> {
                knock(buf, 0, 90, 0.9f, 55.0, 11L)
                knock(buf, 28, 90, 0.6f, 70.0, 12L)
                tone(buf, 0, 200, 150.0, 0.8f, 28.0)
                tone(buf, 0, 140, 300.0, 0.3f, 40.0)
            }
            CHECK -> {
                knock(buf, 0, 60, 0.5f, 90.0, 21L)
                tone(buf, 0, 100, 190.0, 0.5f, 45.0)
                tone(buf, 70, 140, 880.0, 0.32f, 16.0)
                tone(buf, 170, 200, 1175.0, 0.32f, 12.0)
            }
            END -> {
                knock(buf, 0, 60, 0.5f, 90.0, 31L)
                tone(buf, 0, 300, 523.25, 0.4f, 7.0)
                tone(buf, 200, 300, 392.0, 0.4f, 7.0)
                tone(buf, 400, 400, 261.63, 0.45f, 5.0)
            }
            FALL -> {
                knock(buf, 0, 90, 0.9f, 45.0, 41L)
                tone(buf, 0, 250, 90.0, 0.9f, 22.0)
                tone(buf, 0, 150, 60.0, 0.6f, 30.0)
            }
            else -> {
                knock(buf, 0, 50, 0.55f, 95.0, 1L)
                tone(buf, 0, 120, 190.0, 0.6f, 45.0)
                tone(buf, 0, 90, 380.0, 0.22f, 60.0)
            }
        }
        val out = ShortArray(buf.size)
        for (i in buf.indices) {
            out[i] = (buf[i].coerceIn(-1f, 1f) * 0.9f * 32767f).toInt().toShort()
        }
        return out
    }

    private fun make(kind: Int): AudioTrack? {
        val pcm = build(kind)
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        t.write(pcm, 0, pcm.size)
        return t
    }

    /** Toca o som. Se der qualquer erro, fica mudo (o jogo continua normal). */
    fun play(kind: Int) {
        if (kind < 0 || kind > 4 || failed[kind]) return
        try {
            var t = tracks[kind]
            if (t == null) {
                t = make(kind)
                tracks[kind] = t
            }
            if (t == null || t.state != AudioTrack.STATE_INITIALIZED) {
                failed[kind] = true
                return
            }
            t.stop()
            t.reloadStaticData()
            t.play()
        } catch (e: Exception) {
            failed[kind] = true
        }
    }
}
