package com.brickstudy.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * 背景音全部由代码实时合成，不打包任何音频文件：
 * 没有版权问题，APK 也很小。
 */
object SoundEngine {
    data class Ambient(val id: String, val name: String)

    val AMBIENTS = listOf(
        Ambient("rain", "雨声"),
        Ambient("fire", "壁炉"),
        Ambient("waves", "海浪"),
        Ambient("forest", "林间鸟鸣"),
        Ambient("night", "夏夜虫鸣"),
        Ambient("brown", "棕噪音"),
        Ambient("pink", "粉噪音"),
        Ambient("none", "关闭"),
    )

    fun nameOf(id: String) = AMBIENTS.firstOrNull { it.id == id }?.name ?: "关闭"

    private const val RATE = 22050

    @Volatile private var type = "none"
    @Volatile var volume = 0.6f
    @Volatile private var running = false
    private var thread: Thread? = null
    private val lock = Any()

    private val chimeWave: FloatArray by lazy { buildChime() }
    @Volatile private var chimePos = Int.MAX_VALUE

    val currentType: String get() = type

    /** 切换背景音；"none" 会在提示音播完后自动停下 */
    fun setAmbient(id: String, vol: Float = volume) {
        type = id
        volume = vol.coerceIn(0f, 1f)
        if (id != "none") ensureRunning()
    }

    fun stopAmbient() { type = "none" }

    /** 阶段切换 / 完成时的提示音（叮——咚） */
    fun chime() {
        chimePos = 0
        ensureRunning()
    }

    private fun ensureRunning() = synchronized(lock) {
        if (running && thread?.isAlive == true) return
        running = true
        thread = Thread({ loop() }, "ambient").apply { isDaemon = true; start() }
    }

    private fun loop() {
        val minBuf = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, 8192))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()
        if (track == null) { running = false; return }

        val gen = Generator()
        val buf = ShortArray(1024)
        var gain = 0f
        track.play()
        try {
            while (running) {
                val t = type
                val target = if (t == "none") 0f else volume
                val chime = chimeWave
                for (i in buf.indices) {
                    // 音量平滑过渡，切换时不会爆音
                    gain += (target - gain) * 0.0008f
                    var s = if (gain > 0.0005f) gen.next(t) * gain else 0f
                    val cp = chimePos
                    if (cp < chime.size) {
                        s += chime[cp] * 0.5f
                        chimePos = cp + 1
                    }
                    buf[i] = (s.coerceIn(-1f, 1f) * 30000).toInt().toShort()
                }
                track.write(buf, 0, buf.size)
                if (type == "none" && gain < 0.001f && chimePos >= chime.size) running = false
            }
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    private fun buildChime(): FloatArray {
        val n = (RATE * 3.2).toInt()
        val out = FloatArray(n)
        fun strike(startSec: Double, f: Double, amp: Double) {
            val start = (startSec * RATE).toInt()
            for (i in start until n) {
                val t = (i - start).toDouble() / RATE
                val env = exp(-t * 2.2) * minOf(1.0, t * 200)
                val v = sin(2 * PI * f * t) + 0.45 * sin(2 * PI * f * 2.01 * t) + 0.2 * sin(2 * PI * f * 3.02 * t)
                out[i] += (v * env * amp).toFloat()
            }
        }
        strike(0.0, 880.0, 0.35)
        strike(0.45, 660.0, 0.35)
        return out
    }

    /** 各种声音的合成器，状态都在这里 */
    private class Generator {
        private val rnd = Random(System.nanoTime())
        private var b0 = 0f; private var b1 = 0f; private var b2 = 0f
        private var brown = 0f
        private var lp = 0f
        private var prevWhite = 0f
        private var n = 0L

        // 雨滴 / 爆裂声
        private var dropEnv = 0f
        private var crackEnv = 0f

        // 鸟
        private var birdWait = RATE * 3
        private var birdNote = -1
        private var notePos = 0
        private var birdF0 = 3000f
        private var birdPhase = 0f

        // 虫
        private var cricketPhase = 0f
        private var cricketPhase2 = 0f

        private fun white() = rnd.nextFloat() * 2f - 1f

        fun next(type: String): Float {
            n++
            val w = white()
            // Paul Kellet 粉噪音（简化版）
            b0 = 0.99765f * b0 + w * 0.0990460f
            b1 = 0.96300f * b1 + w * 0.2965164f
            b2 = 0.57000f * b2 + w * 1.0526913f
            val pink = (b0 + b1 + b2 + w * 0.1848f) * 0.06f
            brown = (brown + 0.02f * w) / 1.02f
            val br = brown * 3.2f
            val tSec = n.toFloat() / RATE

            return when (type) {
                "rain" -> {
                    lp += 0.45f * (pink - lp)
                    if (rnd.nextFloat() < 55f / RATE) dropEnv = 0.25f + rnd.nextFloat() * 0.6f
                    dropEnv *= 0.994f
                    val hp = w - prevWhite
                    prevWhite = w
                    val swell = 0.85f + 0.15f * sin(2f * PI.toFloat() * tSec / 11f)
                    (lp * 1.6f * swell + hp * dropEnv * 0.22f + br * 0.25f)
                }
                "fire" -> {
                    if (rnd.nextFloat() < 7f / RATE) crackEnv = 0.5f + rnd.nextFloat() * 0.5f
                    if (rnd.nextFloat() < 25f / RATE) crackEnv = maxOf(crackEnv, 0.15f + rnd.nextFloat() * 0.2f)
                    crackEnv *= 0.965f
                    val flicker = 0.8f + 0.2f * sin(2f * PI.toFloat() * tSec / 3.3f)
                    br * 0.9f * flicker + w * crackEnv * 0.7f
                }
                "waves" -> {
                    val ph = (tSec / 9f) % 1f
                    val amp = ((1f - cos(2f * PI.toFloat() * ph)) / 2f).let { it * it }
                    (br * 0.55f + pink * 1.4f * amp) * (0.25f + 0.75f * amp)
                }
                "forest" -> {
                    val wind = pink * 0.9f * (0.55f + 0.45f * sin(2f * PI.toFloat() * tSec / 7f))
                    wind + bird()
                }
                "night" -> {
                    // 两只蟋蟀，节奏不同
                    val c1 = cricket(tSec, 1.3f, 4400f, 0.09f, true)
                    val c2 = cricket(tSec + 0.4f, 1.9f, 4900f, 0.05f, false)
                    br * 0.35f + c1 + c2
                }
                "brown" -> br * 1.1f
                "pink" -> pink * 2.2f
                else -> 0f
            }
        }

        private fun cricket(t: Float, cycle: Float, freq: Float, amp: Float, first: Boolean): Float {
            val pos = t % cycle
            // 每个周期叫 3 声，每声 45ms
            val on = pos < 0.27f && (pos % 0.09f) < 0.045f
            if (first) cricketPhase = (cricketPhase + freq / RATE) % 1f
            else cricketPhase2 = (cricketPhase2 + freq / RATE) % 1f
            if (!on) return 0f
            val p = if (first) cricketPhase else cricketPhase2
            val local = (pos % 0.09f) / 0.045f
            val env = sin(PI.toFloat() * local)
            return sin(2f * PI.toFloat() * p) * env * amp
        }

        private fun bird(): Float {
            if (birdNote < 0) {
                if (--birdWait <= 0) {
                    birdNote = 0; notePos = 0
                    birdF0 = 2600f + rnd.nextFloat() * 1200f
                }
                return 0f
            }
            val noteLen = (RATE * 0.075f).toInt()
            val gapLen = (RATE * 0.05f).toInt()
            val notes = 3
            val out: Float
            if (notePos < noteLen) {
                val x = notePos.toFloat() / noteLen
                val f = birdF0 * (1f + 0.45f * x) * (1f + 0.06f * birdNote)
                birdPhase = (birdPhase + f / RATE) % 1f
                out = sin(2f * PI.toFloat() * birdPhase) * sin(PI.toFloat() * x) * 0.12f
            } else out = 0f
            notePos++
            if (notePos >= noteLen + gapLen) {
                notePos = 0
                birdNote++
                if (birdNote >= notes) {
                    birdNote = -1
                    birdWait = (RATE * (2.5f + rnd.nextFloat() * 5f)).toInt()
                }
            }
            return out
        }
    }
}

/** 本地音乐：顺序循环播放用户选的音频文件 */
object MusicPlayer {
    private var mp: MediaPlayer? = null
    private var list: List<Uri> = emptyList()
    private var idx = 0
    private var failures = 0
    @Volatile var volume = 0.45f
        private set

    val playing: Boolean get() = mp != null

    fun play(ctx: Context, uris: List<String>, vol: Float) {
        stop()
        volume = vol
        list = uris.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
        if (list.isEmpty()) return
        idx = 0
        failures = 0
        startCurrent(ctx.applicationContext)
    }

    private fun startCurrent(ctx: Context) {
        val uri = list.getOrNull(idx) ?: return
        val p = MediaPlayer()
        mp = p
        runCatching {
            p.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            p.setDataSource(ctx, uri)
            p.setVolume(volume, volume)
            p.setOnPreparedListener { failures = 0; it.start() }
            p.setOnCompletionListener { next(ctx) }
            p.setOnErrorListener { _, _, _ -> failures++; next(ctx); true }
            p.prepareAsync()
        }.onFailure { failures++; next(ctx) }
    }

    private fun next(ctx: Context) {
        mp?.let { runCatching { it.release() } }
        mp = null
        if (list.isEmpty() || failures >= list.size) return
        idx = (idx + 1) % list.size
        startCurrent(ctx)
    }

    fun setVolume(v: Float) {
        volume = v
        mp?.let { runCatching { it.setVolume(v, v) } }
    }

    fun stop() {
        mp?.let { runCatching { it.stop() }; runCatching { it.release() } }
        mp = null
    }
}
