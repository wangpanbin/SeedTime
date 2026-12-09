package com.binbin.seedtime.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.binbin.seedtime.R
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 白噪音播放器：**预制素材优先，程序合成兜底**（Plan 原始方案）。
 *
 * 素材：res/raw 下的两段 mp3，已在制作阶段做过处理——
 * 1. 尾部与头部交叉淡化（acrossfade），让循环点首尾是源信号的相邻样本；
 * 2. 响度归一到 EBU R128 的 -20 LUFS，避免两条素材一个响一个轻；
 * 3. 单声道 44.1kHz 64kbps，体积 149KB + 383KB。
 *
 * 播放路径：MediaExtractor + MediaCodec 解码成 PCM，再用 AudioTrack 流式写入。
 * 不用 MediaPlayer.setLooping——它每次循环要回卷重播，接缝会听出来；
 * 也不用 AudioTrack 静态模式——静态缓冲在小内存设备上有上限，长素材会分配失败。
 *
 * 兜底：素材缺失或解码失败时退回程序合成，保证白噪音功能不中断。
 */
object WhiteNoisePlayer {

    /** 三个预制素材：雨声 / 图书馆 / 空灵（AI 生成） */
    enum class Preset { RAIN, LIBRARY, AMBIENT }

    private const val SAMPLE_RATE = 44_100
    private const val CHANNEL_OUT = AudioFormat.CHANNEL_OUT_MONO

    /** 整体音量压低：白噪音只做背景，不抢注意力 */
    private const val MAX_LEVEL = 0.35f

    /** 写入块大小：足够小，写线程能一直跑在播放前面，块与块之间不留缝 */
    private const val CHUNK_SAMPLES = 8192

    @Volatile
    private var track: AudioTrack? = null

    @Volatile
    private var playing = false

    @Volatile
    var current: Preset? = null
        private set

    /** 代际计数：切预设时让上一轮的解码线程自然作废 */
    private val generation = AtomicInteger(0)

    fun isPlaying(): Boolean = playing && track != null

    /**
     * 开始播放。同一预设重复调用是幂等的（不会重排缓冲）。
     * 解码在后台线程做，首次播放有几百毫秒延迟。
     */
    fun play(context: Context, preset: Preset) {
        if (playing && current == preset) return
        stop()
        val gen = generation.incrementAndGet()
        current = preset
        playing = true

        val app = context.applicationContext
        Thread({
            val pcm = decodeAsset(app, preset)
            if (gen != generation.get()) return@Thread
            val samples = pcm ?: synthesize(preset).toPcm()
            if (gen != generation.get()) return@Thread
            startStream(samples, gen)
        }, "seedtime-noise").apply { isDaemon = true }.start()
    }

    /** 停止播放：先淡出再释放，避免直接截断产生爆音。 */
    fun stop() {
        generation.incrementAndGet()
        val active = track
        track = null
        current = null
        playing = false
        if (active == null) return
        Thread({
            fade(active, MAX_LEVEL, 0f, 300)
            runCatching { active.stop() }
            runCatching { active.release() }
        }, "seedtime-noise-stop").apply { isDaemon = true }.start()
    }

    fun toggle(context: Context, preset: Preset) {
        if (isPlaying() && current == preset) stop() else play(context, preset)
    }

    // ---- 素材解码 ----

    private fun assetResId(preset: Preset): Int = when (preset) {
        Preset.RAIN -> R.raw.seedtime_rain
        Preset.LIBRARY -> R.raw.seedtime_library
        Preset.AMBIENT -> R.raw.seedtime_ambient
    }

    /**
     * 解码 res/raw 里的 mp3 为单声道 16bit PCM。
     * 素材被压缩进 APK 时 openRawResourceFd 会返回 null，
     * 那就落到「复制到缓存再按文件路径读」的分支。
     */
    private fun decodeAsset(context: Context, preset: Preset): ShortArray? {
        val resId = assetResId(preset)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var tempFile: File? = null
        try {
            val afd = runCatching { context.resources.openRawResourceFd(resId) }.getOrNull()
            if (afd != null) {
                extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            } else {
                val cache = File(context.cacheDir, "noise_" + preset.name.lowercase() + ".mp3")
                context.resources.openRawResource(resId).use { input ->
                    FileOutputStream(cache).use { output -> input.copyTo(output) }
                }
                tempFile = cache
                extractor.setDataSource(cache.absolutePath)
            }

            var audioTrack = -1
            var mime: String? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val candidate = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (candidate.startsWith("audio/")) {
                    audioTrack = i
                    mime = candidate
                    break
                }
            }
            if (audioTrack < 0 || mime == null) return null
            extractor.selectTrack(audioTrack)

            val trackFormat = extractor.getTrackFormat(audioTrack)
            val channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(
                MediaFormat.createAudioFormat(mime, sampleRate, channels),
                null, null, 0
            )
            decoder.start()

            val info = MediaCodec.BufferInfo()
            val bytes = ByteArrayOutputStream()
            var inputDone = false
            while (true) {
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuffer = decoder.getInputBuffer(inIndex)
                        if (inBuffer == null) {
                            decoder.queueInputBuffer(
                                inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val size = extractor.readSampleData(inBuffer, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(
                                    inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(
                                    inIndex, 0, size, extractor.sampleTime, 0
                                )
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIndex = decoder.dequeueOutputBuffer(info, 10_000)
                if (outIndex >= 0) {
                    val outBuffer = decoder.getOutputBuffer(outIndex)
                    if (outBuffer != null && info.size > 0) {
                        outBuffer.position(info.offset)
                        outBuffer.limit(info.offset + info.size)
                        val chunk = ByteArray(info.size)
                        outBuffer.get(chunk)
                        bytes.write(chunk)
                    }
                    decoder.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }

            val raw = bytes.toByteArray()
            val sampleCount = raw.size / 2
            val shorts = ShortArray(sampleCount)
            for (i in 0 until sampleCount) {
                val low = raw[i * 2].toInt() and 0xFF
                val high = raw[i * 2 + 1].toInt()
                shorts[i] = ((high shl 8) or low).toShort()
            }
            if (channels >= 2) {
                val mono = ShortArray(sampleCount / 2)
                for (i in mono.indices) {
                    mono[i] = ((shorts[i * 2].toInt() + shorts[i * 2 + 1].toInt()) / 2).toShort()
                }
                return mono
            }
            return shorts
        } catch (e: Exception) {
            android.util.Log.w("SeedTime", "白噪音素材解码失败，回退程序合成: " + e.message)
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
            runCatching { tempFile?.delete() }
        }
    }

    // ---- 播放 ----

    private fun startStream(pcm: ShortArray, gen: Int) {
        if (gen != generation.get()) return
        val minBuffer = AudioTrack.getMinBufferSize(
            SAMPLE_RATE, CHANNEL_OUT, AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBuffer, CHUNK_SAMPLES * 2 * 4)
        val at = runCatching {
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
                        .setChannelMask(CHANNEL_OUT)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(bufferSize)
                .build()
        }.getOrNull() ?: return

        if (gen != generation.get()) {
            runCatching { at.release() }
            return
        }

        runCatching { at.setVolume(0f) }
        runCatching { at.play() }
        track = at
        playing = true

        Thread({
            try {
                var offset = 0
                while (offset < pcm.size && gen == generation.get()) {
                    val written = at.write(pcm, offset, minOf(CHUNK_SAMPLES, pcm.size - offset))
                    if (written <= 0) break
                    offset += written
                }
                // 循环：素材本身已做无缝交叉淡化，这里直接回到起点续写
                while (gen == generation.get()) {
                    var head = 0
                    while (head < pcm.size && gen == generation.get()) {
                        val written = at.write(pcm, head, minOf(CHUNK_SAMPLES, pcm.size - head))
                        if (written <= 0) break
                        head += written
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("SeedTime", "白噪音写入中断: " + e.message)
            }
        }, "seedtime-noise-writer").apply { isDaemon = true }.start()

        fade(at, 0f, MAX_LEVEL, 700)
    }

    /** 音量线性渐变。AudioTrack 的 volume 变更本身是平滑的，这里只负责分步。 */
    private fun fade(target: AudioTrack, from: Float, to: Float, millis: Long) {
        val steps = 18
        val stepMillis = (millis / steps).coerceAtLeast(1L)
        repeat(steps + 1) { i ->
            val level = from + (to - from) * (i.toFloat() / steps)
            if (runCatching { target.setVolume(level) }.isFailure) return
            if (i < steps) {
                runCatching { Thread.sleep(stepMillis) }.onFailure { return }
            }
        }
    }

    // ---- 兜底：程序合成 ----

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
                Preset.AMBIENT -> 1f + 0.12f * sin(2f * PI.toFloat() * 0.09f * seconds).toFloat()
            }
            raw[i] = (low * 0.8f + lower * 0.7f) * gain * lfo * 0.35f
        }

        val out = raw.copyOf()
        for (i in 0 until crossfade) {
            val t = i.toFloat() / crossfade
            out[i] = raw[total - crossfade + i] * sqrt(1f - t) + raw[i] * sqrt(t)
        }
        return out
    }

    private fun FloatArray.toPcm(): ShortArray = ShortArray(size) {
        (this[it].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
    }

    private const val SECONDS = 6
    private const val CROSSFADE_SECONDS = 0.5
    private val PRESET_SEED = intArrayOf(20261208, 20261209, 20261210)
}
