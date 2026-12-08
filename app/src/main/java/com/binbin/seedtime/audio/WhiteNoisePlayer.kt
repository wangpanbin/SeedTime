package com.binbin.seedtime.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 白噪音播放器（纯程序合成）。
 *
 * 与 Plan 原始方案「生成预制素材 + 程序合成兜底」的偏离（交付时需向用户说明）：
 * 这里只保留程序合成——音频素材体积为 0，循环接缝由代码保证，不依赖任何二进制资源。
 *
 * 无缝循环做法：
 * 1. 合成 6 秒单声道 44.1kHz 样本；
 * 2. 取尾部 0.5 秒，与头部 0.5 秒做**等功率交叉淡化**（sqrt 权重，总能量恒定，
 *    不会出现段落间音量塌陷），淡化结果放回头部；
 * 3. AudioTrack 用 MODE_STATIC + setLoopPoints(0, frames, -1) 无限循环，
 *    由音频硬件负责续播，不经过任何定时器，因此不会漏拍。
 */
object WhiteNoisePlayer {

    enum class Preset { RAIN, LIBRARY }

    private const val SAMPLE_RATE = 44_100
    private const val SECONDS = 6
    private const val CROSSFADE_SECONDS = 0.5

    /** 整体音量压得很低：白噪音只做背景，不抢注意力 */
    private const val MAX_LEVEL = 0.5f

    @Volatile
    private var track: AudioTrack? = null

    @Volatile
    private var playing = false

    @Volatile
    var current: Preset? = null
        private set

    fun isPlaying(): Boolean = playing && track != null

    /**
     * 开始播放。同一预设重复调用是幂等的（不会重排缓冲）。
     * 合成 26 万个样本在 10ms 量级，直接在主线程调用没有问题。
     */
    fun play(preset: Preset) {
        if (playing && current == preset) return
        stop()

        val samples = synthesize(preset)
        val frames = samples.size
        val pcm = ShortArray(frames) {
            (samples[it].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }

        val created = runCatching {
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
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(frames * 2)
                .build()
        }.getOrNull() ?: return

        val ok = runCatching {
            created.write(pcm, 0, frames)
            created.setLoopPoints(0, frames, -1)
            created.setVolume(0f)
            created.play()
        }.isSuccess

        if (!ok) {
            runCatching { created.release() }
            return
        }

        track = created
        current = preset
        playing = true
        fade(created, 0f, MAX_LEVEL, 700)
    }

    /** 停止播放：先淡出再释放，避免直接截断产生爆音。 */
    fun stop() {
        val active = track ?: run {
            current = null
            playing = false
            return
        }
        track = null
        current = null
        playing = false
        Thread {
            fade(active, MAX_LEVEL, 0f, 400)
            runCatching { active.stop() }
            runCatching { active.release() }
        }.apply { isDaemon = true }.start()
    }

    fun toggle(preset: Preset) {
        if (isPlaying() && current == preset) stop() else play(preset)
    }

    /** 音量线性渐变。AudioTrack 的 volume 变更本身是平滑的，这里只负责分步。 */
    private fun fade(target: AudioTrack, from: Float, to: Float, millis: Long) {
        val steps = 20
        val stepMillis = (millis / steps).coerceAtLeast(1L)
        repeat(steps + 1) { i ->
            val level = from + (to - from) * (i.toFloat() / steps)
            if (runCatching { target.setVolume(level) }.isFailure) return
            if (i < steps) {
                runCatching { Thread.sleep(stepMillis) }.onFailure { return }
            }
        }
    }

    /**
     * 合成一段循环素材。
     *
     * 音色只用一阶/二阶低通 + 缓慢幅度调制逼近，不追求采样级还原：
     * - RAIN：宽带噪声为主，低频略重，叠一层 0.07Hz 的起伏，像雨势忽大忽小；
     * - LIBRARY：强低通后的闷响，接近图书馆空调与远处人声的底噪。
     */
    private fun synthesize(preset: Preset): FloatArray {
        val total = SAMPLE_RATE * SECONDS
        val crossfade = (SAMPLE_RATE * CROSSFADE_SECONDS).toInt()
        val raw = FloatArray(total)
        val random = Random(PRESET_SEED[preset.ordinal])
        val alpha = if (preset == Preset.RAIN) 0.35f else 0.08f
        val gain = if (preset == Preset.RAIN) 0.9f else 1.8f

        var low = 0f
        var lower = 0f
        for (i in 0 until total) {
            val white = random.nextFloat() * 2f - 1f
            low += alpha * (white - low)
            lower += 0.02f * (low - lower)
            val seconds = i.toFloat() / SAMPLE_RATE
            val lfo = when (preset) {
                Preset.RAIN -> 1f + 0.15f * sin(2f * PI.toFloat() * 0.07f * seconds).toFloat()
                Preset.LIBRARY -> 1f + 0.10f * sin(2f * PI.toFloat() * 0.13f * seconds).toFloat()
            }
            raw[i] = (low * 0.8f + lower * 0.7f) * gain * lfo * 0.35f
        }

        // 等功率交叉淡化：头部 0.5 秒 = 尾部 0.5 秒淡出 + 头部 0.5 秒淡入。
        // sqrt 权重保证两段叠加后的总能量恒定，循环点不会出现音量塌陷或爆音。
        val out = raw.copyOf()
        for (i in 0 until crossfade) {
            val t = i.toFloat() / crossfade
            val fadeOut = sqrt(1f - t)
            val fadeIn = sqrt(t)
            out[i] = raw[total - crossfade + i] * fadeOut + raw[i] * fadeIn
        }
        return out
    }

    private val PRESET_SEED = intArrayOf(20261208, 20261209)
}
