"""生成白噪音预制素材（离线 DSP，产物落 res/raw）。

为什么是脚本而不是运行时合成：素材要随包发布，运行时不做任何计算。
为什么不用 AI 生成：目录里唯一的音频生成器是音乐模型，给出的是带旋律与人声的音乐，
无法产出真正的雨声 / 图书馆环境音。AI 那条单独作为「空灵」预设保留。

用法：
    python tools/generate_ambience.py
输出：
    tools/audio-src/rain_dsp.wav      雨声（20s）
    tools/audio-src/library_dsp.wav   图书馆环境音（24s）
再由 ffmpeg 做无缝循环处理（atrim/asplit/acrossfade/loudnorm）转 mp3 进 res/raw。

第三条素材「空灵」是 AI 生成的氛围音（生成器只有音乐模型，做不出纯环境音，
所以雨声/图书馆改由本脚本离线合成，见上）。复现命令：
    mcode-tools connector call connector__matrix__batch_text_to_music --args-file tools/audio-gen-args.json
生成结果 node_id：471918721536764（空灵）、471922128630228（Lo-fi，未采用）。
生成结果按 mcode-tools get_asset_url <node_id> 取下载地址。
"""
import math
import random
import struct
import wave
import os

SR = 44100
OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "audio-src")


def lowpass(buf, cutoff, state=0.0):
    a = 1.0 - math.exp(-2.0 * math.pi * cutoff / SR)
    out = []
    y = state
    for x in buf:
        y += a * (x - y)
        out.append(y)
    return out


def band(buf, lo, hi):
    """两个单极点低通相减，得到带通——比实现 biquad 简单，音色够用。"""
    lp_lo = lowpass(buf, lo)
    lp_hi = lowpass(buf, hi)
    return [h - l for h, l in zip(lp_hi, lp_lo)]


def brown(buf):
    out = []
    y = 0.0
    for x in buf:
        y = (y + 0.02 * x) / 1.02
        out.append(y)
    # 归一化到接近单位幅度
    peak = max(abs(v) for v in out) or 1.0
    return [v / peak for v in out]


def envelope(n, attack, decay):
    """attack 段线性上升，decay 段指数衰减。"""
    a = max(1, int(n * attack))
    env = []
    for i in range(n):
        if i < a:
            env.append(i / a)
        else:
            t = (i - a) / max(1, (n - a))
            env.append(math.exp(-t * decay))
    return env


def mix_into(dst, start, src, env, amp):
    n = len(dst)
    for i, v in enumerate(src):
        j = start + i
        if 0 <= j < n:
            dst[j] += v * env[i] * amp


def make_rain(seconds=20.0, seed=20261208):
    rnd = random.Random(seed)
    n = int(SR * seconds)
    white = [rnd.uniform(-1.0, 1.0) for _ in range(n)]

    body = lowpass(white, 3800)
    mid = band(body, 500, 3800)
    rumble = lowpass(white, 200)

    out = []
    for i in range(n):
        t = i / SR
        # 雨势起伏：两个不同周期的正弦相乘，模拟阵雨强弱
        swell = 0.78 + 0.22 * math.sin(2 * math.pi * 0.037 * t + seed % 7) * math.sin(2 * math.pi * 0.011 * t)
        out.append((mid[i] * 0.45 + body[i] * 0.30 + rumble[i] * 0.55) * swell * 0.55)

    # 雨滴：稀疏的短促带通噪声脉冲
    for _ in range(int(seconds * 2.2)):
        start = rnd.randrange(n)
        dur = int(SR * rnd.uniform(0.010, 0.045))
        burst = [rnd.uniform(-1.0, 1.0) for _ in range(dur)]
        burst = band(burst, 1600, 6500)
        env = envelope(dur, 0.08, 5.0)
        mix_into(out, start, burst, env, rnd.uniform(0.06, 0.26))

    # 檐沟落水：更低沉的偶发闷响
    for _ in range(int(seconds / 4)):
        start = rnd.randrange(n)
        dur = int(SR * rnd.uniform(0.05, 0.14))
        burst = [rnd.uniform(-1.0, 1.0) for _ in range(dur)]
        burst = band(burst, 180, 900)
        env = envelope(dur, 0.05, 6.0)
        mix_into(out, start, burst, env, rnd.uniform(0.08, 0.20))

    return out


def make_library(seconds=24.0, seed=20261209):
    rnd = random.Random(seed)
    n = int(SR * seconds)
    white = [rnd.uniform(-1.0, 1.0) for _ in range(n)]

    room = lowpass(brown(white), 220)
    out = []
    for i in range(n):
        t = i / SR
        # 空调嗡鸣：50Hz 基频 + 两次谐波，音量极低（压得再低就不像房间底噪了）
        hum = (0.010 * math.sin(2 * math.pi * 50.0 * t)
               + 0.004 * math.sin(2 * math.pi * 100.0 * t + 0.6)
               + 0.002 * math.sin(2 * math.pi * 150.0 * t + 1.2))
        drift = 0.93 + 0.07 * math.sin(2 * math.pi * 0.019 * t)
        out.append(room[i] * 0.12 * drift + hum * drift)

    # 翻书页：一次翻页是好几片纸连续摩擦，不是单次爆音
    for _ in range(max(4, int(seconds / 3))):
        base_start = rnd.randrange(n)
        sheets = rnd.randint(3, 6)
        for k in range(sheets):
            start = base_start + int(SR * rnd.uniform(0.0, 0.22))
            dur = int(SR * rnd.uniform(0.05, 0.13))
            burst = [rnd.uniform(-1.0, 1.0) for _ in range(dur)]
            burst = band(burst, 1400, 8000)
            env = envelope(dur, 0.15, 3.6)
            mix_into(out, start, burst, env, rnd.uniform(0.12, 0.30))

    # 笔尖划纸：更轻、更短的高频摩擦
    for _ in range(max(4, int(seconds / 4))):
        start = rnd.randrange(n)
        dur = int(SR * rnd.uniform(0.04, 0.16))
        burst = [rnd.uniform(-1.0, 1.0) for _ in range(dur)]
        burst = band(burst, 2800, 9500)
        env = envelope(dur, 0.06, 4.5)
        mix_into(out, start, burst, env, rnd.uniform(0.02, 0.07))

    return out


def write_wav(path, samples, peak=0.85):
    m = max(abs(v) for v in samples) or 1.0
    scale = peak / m
    frames = bytearray()
    for v in samples:
        s = int(max(-1.0, min(1.0, v * scale)) * 32767)
        frames += struct.pack("<h", s)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(bytes(frames))
    return path


if __name__ == "__main__":
    os.makedirs(OUT_DIR, exist_ok=True)
    rain = make_rain(20.0)
    library = make_library(24.0)
    p1 = write_wav(os.path.join(OUT_DIR, "rain_dsp.wav"), rain)
    p2 = write_wav(os.path.join(OUT_DIR, "library_dsp.wav"), library)
    print("written:", p1, len(rain), "samples")
    print("written:", p2, len(library), "samples")
