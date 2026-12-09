import struct, subprocess, math, statistics, os

FF = r"C:\Users\wang\AppData\Local\Microsoft\WinGet\Packages\Gyan.FFmpeg_Microsoft.Winget.Source_8wekyb3d8bbwe\ffmpeg-9.0.2-full_build\bin\ffmpeg.exe"
RAW = r"D:\dev\workspace\AdPros\SeedTime\app\src\main\res\raw"

def decode(path):
    p = subprocess.run([FF, "-v", "quiet", "-i", path, "-f", "s16le", "-ac", "1", "-ar", "44100", "-"],
                       capture_output=True)
    data = p.stdout
    n = len(data) // 2
    return struct.unpack("<%dh" % n, data[:n * 2])

def rms(xs):
    return math.sqrt(sum(x * x for x in xs) / len(xs))

for name in ["seedtime_rain.mp3", "seedtime_library.mp3", "seedtime_ambient.mp3"]:
    path = os.path.join(RAW, name)
    s = decode(path)
    peak = max(abs(x) for x in s)
    deltas = [abs(s[i] - s[i - 1]) for i in range(1, len(s))]
    typical = statistics.mean(deltas)
    p95 = sorted(deltas)[int(len(deltas) * 0.95)]
    seam = abs(s[-1] - s[0])
    silent = sum(1 for x in s if x == 0) / float(len(s))
    print(name)
    print("  duration=%.2fs  peak=%d  rms=%.1f" % (len(s)/44100.0, peak, rms(s)))
    print("  head_rms=%.1f tail_rms=%.1f  零样本占比=%.3f%%" % (rms(s[:4410]), rms(s[-4410:]), silent*100))
    print("  循环点跳变=%d  常态均值=%.1f  p95=%.1f  -> 比值 %.2f" % (seam, typical, p95, seam/typical))
    print("  接缝判定: %s" % ("无缝" if seam <= p95*1.5 else "有跳变"))
