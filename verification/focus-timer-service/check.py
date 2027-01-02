#!/usr/bin/env python3
"""FocusTimerService 编排模型（TLA+）的一键检查。

用法（仓库根目录）：
    python verification/focus-timer-service/check.py             # 基线：cfg 里登记的「已落地修复」= 代码现状
    python verification/focus-timer-service/check.py --trace     # 基线 + 打印每条反例的最短路径
    python verification/focus-timer-service/check.py --mutants   # 全部修复 + 逐个去掉 + 文本变异：证明每条护栏会咬人
    python verification/focus-timer-service/check.py --all       # 基线 + mutants
    python verification/focus-timer-service/check.py --variant no_break_stop_row --trace
    python verification/focus-timer-service/check.py --variant break:pause_releases_lock --trace

退出码：0 = 反例集合与预期完全一致；1 = 出现新反例 / 预期的反例消失了 / TLC 没跑成。

首次运行会下载 TLC（tla2tools 1.7.4，固定 sha256）到 build/verification/tla2tools-1.7.4/，
需要联网一次；之后离线可跑。Java 用 JAVA 环境变量或 PATH 上的 java（11+）。
每次运行的 TLC 完整输出留在 build/verification/out/<变体>/。
"""
import argparse
import hashlib
import os
import re
import shutil
import subprocess
import sys
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent.parent
SPEC = HERE / "FocusTimerService.tla"
CFG = HERE / "FocusTimerService.cfg"
TOOLS = REPO / "build" / "verification"
OUT = TOOLS / "out"
TLC_VERSION = "1.7.4"
TLC_URL = "https://github.com/tlaplus/tlaplus/releases/download/v%s/tla2tools.jar" % TLC_VERSION
TLC_SHA256 = "936a262061c914694dfd669a543be24573c45d5aa0ff20a8b96b23d01e050e88"
JAR = TOOLS / ("tla2tools-%s" % TLC_VERSION) / "tla2tools.jar"

# ---- 不变式：名字 → 一句人话（与 SKILL.md「护栏」表同源，改这里也要改那里）----
INVARIANTS = {
    "LockHasReason": "锁机不会无故挂着：拦截开着就必须有原因（专注锁机 或 定时锁机生效）",
    "LockIsEnforced": "该锁的时候拦截必须在线：锁机模式显示中，无障碍服务连着，拦截标记却灭了",
    "EscapeHolds": "紧急退出在窗口内管用到窗口结束，而不是不到 15 分钟就被锁回去",
    "OneRowPerFocus": "一轮专注最多一条账本记录",
    "NoDiscardedFocus": "开始新一轮不会顶掉正在跑的那一轮",
    "AbortedOnlyWhenViolated": "只有本轮真的有违规，到点落库才会记成 ABORTED",
    "NoPhantomRestore": "开机 / 覆盖安装只会恢复用户眼里还在跑的专注",
    "PauseKeepsLock": "暂停不解除锁机：暂停前锁着的专注，暂停期间仍然锁着",
}

# ---- 修复开关：名字 → (代码里要改什么, 它守住的不变式)。
# 模型里每个开关都是一行条件分支；cfg 的 AppliedFixes 列出代码里已经落地的那些。
FIXES = {
    "release_respects_scheduled": (
        "FocusTimerService.releaseLock()：定时锁机生效时不 LockRuntime.setActive(false)",
        {"LockIsEnforced"}),
    "release_scheduled_checks_lock_active": (
        "ScheduledLockWorker.releaseScheduledLock()：判 lockActive 而不是 running",
        {"LockHasReason"}),
    "toggle_releases_runtime": (
        "SettingsScreen / LockConfigScreen 关定时锁机：同时 LockRuntime.setActive(false)",
        {"LockHasReason"}),
    "rearm_on_reconnect": (
        "LockAccessibilityService.onServiceConnected()：按 state.lockActive || scheduledEngaged 重新置位 active",
        {"LockIsEnforced"}),
    "escape_holds": (
        "ScheduledLockWorker.engageScheduledLock()：本段窗口内紧急退出过就不再上锁",
        {"EscapeHolds"}),
    "no_break_stop_row": (
        "FocusTimerService.stopTimer()：BREAKING 期只复位、不落库",
        {"OneRowPerFocus"}),
    "stop_waits_for_completion": (
        "FocusTimerService.stopTimer()：到点落库在途时拒绝停止请求",
        {"OneRowPerFocus"}),
    "start_respects_running_focus": (
        "FocusTimerService.startFocus()：已有专注在跑就拒绝 ACTION_START",
        {"NoDiscardedFocus", "LockHasReason", "NoPhantomRestore"}),
    "reset_violation_count_per_cycle": (
        "TimerEngine.advance() BREAKING→FOCUSING：violationCount / pauseCount / degraded 归零",
        {"AbortedOnlyWhenViolated"}),
    "clear_stale_session_on_open": (
        "进程重启后首页空闲时 clearLockSession()（SeedTimeApp 或 MainActivity）",
        {"NoPhantomRestore"}),
    "activation_rechecks": (
        "FocusTimerService.activateLock() 协程：setActive(true) / saveLockSession 前重读 lockActive / destroyed",
        {"LockHasReason", "NoPhantomRestore"}),
    "stop_clears_session_first": (
        "FocusTimerService.stopTimer()：停的是锁机专注时，clearLockSession() 排在落库之前",
        {"NoPhantomRestore"}),
}
ALL_FIXES = set(FIXES)

# ---- 文本变异：只改 scratch 目录里的模型副本，模拟「有人把代码改坏了」，
# 用来证明某条护栏会咬人——尤其是基线里本来就成立的那几条。
# 名字 → (说明, 应破的不变式, 动作名, [(旧片段, 新片段), ...])；片段只在该动作定义内部替换。
BREAKS = {
    "pause_releases_lock": (
        "Pause 动作把 lockActive 清掉 = pauseTimer() 里 _state.value = current.copy(lockActive = false)；"
        "连带：拦截亮着却没原因、停掉它时不再清锁机会话",
        {"PauseKeepsLock", "LockHasReason", "NoPhantomRestore"}, "Pause",
        [("  /\\ lockAtPause' = lockActive\n",
          "  /\\ lockAtPause' = lockActive\n  /\\ lockActive' = FALSE\n"),
         ("                 lockActive, violationCount, pendingViolations,\n",
          "                 violationCount, pendingViolations,\n")]),
    "pause_disarms_runtime": (
        "Pause 动作加上 ReleaseRuntime = pauseTimer() 里只 LockRuntime.setActive(false)",
        {"LockIsEnforced"}, "Pause",
        [("  /\\ lockAtPause' = lockActive\n",
          "  /\\ lockAtPause' = lockActive\n  /\\ ReleaseRuntime\n"),
         ("abortPending, abortFinishing, stopped, activating, runtimeActive, a11yConnected,",
          "abortPending, abortFinishing, stopped, activating, a11yConnected,")]),
}


def fail(msg):
    print("错误: " + msg, file=sys.stderr)
    sys.exit(1)


# ---------------------------------------------------------------- TLC / Java
def sha256_of(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def ensure_tlc():
    if JAR.exists():
        actual = sha256_of(JAR)
        if actual != TLC_SHA256:
            fail("%s 校验和不符（%s），删掉它重跑即可重新下载" % (JAR, actual))
        return JAR
    JAR.parent.mkdir(parents=True, exist_ok=True)
    print("下载 TLC %s → %s" % (TLC_VERSION, JAR))
    tmp = JAR.with_suffix(".part")
    req = urllib.request.Request(TLC_URL, headers={"User-Agent": "seedtime-verify"})
    with urllib.request.urlopen(req, timeout=120) as resp, open(tmp, "wb") as out:
        shutil.copyfileobj(resp, out)
    if sha256_of(tmp) != TLC_SHA256:
        tmp.unlink()
        fail("下载的 tla2tools.jar 校验和不符，拒绝使用")
    tmp.rename(JAR)
    return JAR


def find_java():
    exe = os.environ.get("JAVA")
    if exe:
        return exe
    for name in ("java", "java.exe"):
        found = shutil.which(name)
        if found:
            return found
    fail("找不到 java；请设 JAVA 环境变量指向 JDK 11+ 的 java 可执行文件")


# ---------------------------------------------------------------- cfg 解析 / 生成
def parse_applied_fixes(cfg_text):
    m = re.search(r"^CONSTANT\s+AppliedFixes\s*=\s*(\{[^}]*\})", cfg_text, flags=re.M)
    if not m:
        fail("cfg 里找不到 CONSTANT AppliedFixes = {...}")
    applied = set(re.findall(r'"([^"]+)"', m.group(1)))
    unknown = applied - ALL_FIXES
    if unknown:
        fail("cfg 里的 AppliedFixes 有 check.py 不认识的名字：%s" % ", ".join(sorted(unknown)))
    return applied


def write_cfg(run_dir, applied, invariants):
    lines = [
        "\\* 由 check.py 生成，手改无效；基线请改 verification/focus-timer-service/FocusTimerService.cfg",
        "SPECIFICATION Spec",
        "CONSTANT AppliedFixes = {%s}" % ", ".join('"%s"' % f for f in sorted(applied)),
    ]
    lines += ["INVARIANT " + i for i in invariants]
    lines.append("CONSTRAINT Bound")
    (run_dir / "FocusTimerService.cfg").write_text("\n".join(lines) + "\n", encoding="utf-8")


def break_spec(spec_text, break_name):
    """把 BREAKS[break_name] 的片段替换应用到模型副本上，返回新文本。"""
    _, _, action, patches = BREAKS[break_name]
    start = spec_text.index("\n" + action + " ==") + 1
    end = spec_text.find("\n\n", start)
    block = spec_text[start:end]
    for old, new in patches:
        if block.count(old) != 1:
            fail("文本变异 %s 在 %s 里找不到唯一的片段：%r（模型改了？同步更新 check.py 的 BREAKS）"
                 % (break_name, action, old))
        block = block.replace(old, new)
    return spec_text[:start] + block + spec_text[end:]


# ---------------------------------------------------------------- 跑 TLC
def run_tlc(java, jar, run_dir, fp_index=1):
    """跑一次 TLC（广度优先，完整探索）。返回输出文本。"""
    cmd = [java, "-XX:+UseParallelGC", "-cp", str(jar), "tlc2.TLC",
           "-config", "FocusTimerService.cfg", "-nowarning", "-workers", "auto",
           "-fp", str(fp_index), "-deadlock", "-cleanup", "FocusTimerService.tla"]
    try:
        proc = subprocess.run(cmd, cwd=str(run_dir), capture_output=True, text=True,
                              encoding="utf-8", errors="replace", timeout=1800)
    except subprocess.TimeoutExpired:
        return "Error: TLC 超时（30 分钟）\n"
    out = proc.stdout + proc.stderr
    (run_dir / "tlc.out").write_text(out, encoding="utf-8")
    return out


def first_violation(out):
    """输出里第一条被打破的不变式名；没有则 None；TLC 自身出错则 "TLC_ERROR"。"""
    m = re.search(r"^Error: Invariant (\w+) is violated\.", out, flags=re.M)
    if m:
        return m.group(1)
    if "No error has been found" not in out:
        return "TLC_ERROR"
    return None


def trace_actions(out):
    """从 TLC 输出里抽出反例的动作序列（State N: <Action ...>）。"""
    return [m.group(1) for m in re.finditer(r"^State \d+: <(\w+)", out, flags=re.M)]


def last_state(out):
    """把反例最后一个打印出来的状态解析成 {变量: 文本}（多行值拼成一行）。"""
    headers = list(re.finditer(r"^State \d+:", out, flags=re.M))
    if not headers:
        return {}
    body = out[headers[-1].end():]
    body = re.split(r"^\d+ states generated|^Error:|^The depth", body, flags=re.M)[0]
    state, name = {}, None
    for line in body.splitlines():
        m = re.match(r"^/\\ (\w+) = ?(.*)$", line)
        if m:
            name = m.group(1)
            state[name] = m.group(2).strip()
        elif name and line.startswith(" "):
            state[name] += " " + line.strip()
    return state


def violated(inv, st):
    """用 Python 复算一遍不变式在最后状态里是否真的不成立（防 TLC 偶尔少打印最后一个状态）。"""
    b = lambda k: st.get(k) == "TRUE"
    if inv == "LockHasReason":
        return b("runtimeActive") and not (b("lockActive") or b("scheduledEngaged"))
    if inv == "LockIsEnforced":
        return (b("lockActive") or b("scheduledEngaged")) and b("a11yConnected") and not (b("runtimeActive") or b("activating"))
    if inv == "EscapeHolds":
        return b("escapedInWindow") and b("scheduledEngaged")
    if inv == "OneRowPerFocus":
        focuses = re.findall(r"focus \|-> (\d+)", st.get("ledger", ""))
        return len(focuses) != len(set(focuses))
    if inv == "NoDiscardedFocus":
        return st.get("discarded") != "0"
    if inv == "AbortedOnlyWhenViolated":
        return st.get("wronglyAborted") != "0"
    if inv == "NoPhantomRestore":
        return st.get("phantom") == "TRUE"
    if inv == "PauseKeepsLock":
        return st.get("phase") == '"PAUSED"' and st.get("persistStage") == "0" and st.get("lockActive") != st.get("lockAtPause")
    return False


def check_variant(java, jar, name, applied, break_name=None):
    """对一个变体跑完所有不变式（破了就摘掉再跑），返回 (broken, notes)：
    broken = {invariant: 动作序列}，notes = 需要人看一眼的提示。"""
    run_dir = OUT / name.replace("break:", "break-")   # Windows 目录名不能有冒号
    if run_dir.exists():
        try:
            shutil.rmtree(run_dir)
        except PermissionError:
            fail("删不掉 %s：请把 shell 的当前目录移出 build/verification/out" % run_dir)
    run_dir.mkdir(parents=True)
    spec_text = SPEC.read_text(encoding="utf-8")
    if break_name:
        spec_text = break_spec(spec_text, break_name)
    (run_dir / "FocusTimerService.tla").write_text(spec_text, encoding="utf-8")
    remaining = list(INVARIANTS)
    broken, notes = {}, []
    while remaining:
        write_cfg(run_dir, applied, remaining)
        out = run_tlc(java, jar, run_dir)
        inv = first_violation(out)
        if inv is None:
            break
        if inv == "TLC_ERROR":
            broken["TLC_ERROR"] = [line.strip() for line in out.splitlines() if "Error" in line][:5]
            break
        remaining.remove(inv)
        trace = trace_actions(out)
        if not violated(inv, last_state(out)):
            # TLC 1.7.4 广度优先偶尔会少打印反例的最后一个状态。换指纹函数重跑几遍，
            # 拿一条完整的；都拿不到就保留这条并记一笔。
            for fp in (2, 3, 4, 5):
                write_cfg(run_dir, applied, [inv])
                out2 = run_tlc(java, jar, run_dir, fp_index=fp)
                if first_violation(out2) == inv and violated(inv, last_state(out2)):
                    out, trace = out2, trace_actions(out2)
                    break
            else:
                notes.append("%s 的反例路径缺最后一个状态（TLC 打印缺陷，判定不受影响）" % inv)
        (run_dir / ("tlc-%s.out" % inv)).write_text(out, encoding="utf-8")
        broken[inv] = trace
    return broken, notes


# ---------------------------------------------------------------- 主流程
def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--mutants", action="store_true", help="全部修复 + 逐个去掉 + 文本变异")
    ap.add_argument("--all", action="store_true", help="基线 + mutants")
    ap.add_argument("--trace", action="store_true", help="打印每条反例的最短路径")
    ap.add_argument("--variant", choices=sorted(ALL_FIXES) + sorted("break:" + b for b in BREAKS) + ["all"],
                    help="只跑某一个变体（all = 全部修复；break:<名> 为文本变异）")
    args = ap.parse_args()

    if args.variant:
        plan = [args.variant]
    else:
        plan = [] if (args.mutants and not args.all) else ["baseline"]
        if args.mutants or args.all:
            plan += ["all"] + sorted(ALL_FIXES) + sorted("break:" + b for b in BREAKS)

    base = parse_applied_fixes(CFG.read_text(encoding="utf-8"))
    java = find_java()
    jar = ensure_tlc()

    problems = 0
    for name in plan:
        break_name = name[len("break:"):] if name.startswith("break:") else None
        if break_name:
            applied, expected = set(ALL_FIXES), set(BREAKS[break_name][1])   # 在全部修复之上注入破坏
            label = "文本变异 %s：%s（应破：%s）" % (break_name, BREAKS[break_name][0], ", ".join(sorted(expected)))
        elif name == "baseline":
            applied = base
            expected = set().union(*[FIXES[f][1] for f in ALL_FIXES - base]) if ALL_FIXES - base else set()
            label = "基线（已落地修复：%s）" % (", ".join(sorted(base)) or "无")
        elif name == "all":
            applied, expected = set(ALL_FIXES), set()
            label = "全部修复（应全部通过）"
        else:
            applied, expected = ALL_FIXES - {name}, set(FIXES[name][1])
            label = "去掉修复 %s（应破：%s）" % (name, ", ".join(sorted(expected)))
        broken, notes = check_variant(java, jar, name, applied, break_name)
        got = set(broken)
        print("[%s] %s" % ("OK " if got == expected else "差异", label))
        for inv in sorted(got - expected):
            problems += 1
            print("    !! 新反例：%s — %s" % (inv, INVARIANTS.get(inv, "TLC 本身出错，看下面的错误行")))
            for step in broken[inv]:
                print("       " + step)
        for inv in sorted(expected - got):
            problems += 1
            print("    !! 预期会破却没破：%s（模型没跟上代码？还是修复其实已在代码里？）" % inv)
        for inv in sorted(got & expected):
            print("    反例 %-22s %3d 步  %s" % (inv, len(broken[inv]), INVARIANTS.get(inv, "")))
            if args.trace:
                for k, step in enumerate(broken[inv], 1):
                    print("       %d. %s" % (k, step))
        for note in notes:
            print("    注意：%s" % note)
        if not got:
            print("    全部 %d 条不变式通过（状态图完整探索）" % len(INVARIANTS))
    print()
    if problems:
        print("结果：%d 处与预期不符，见上面的 !! 行。TLC 完整输出在 %s" % (problems, OUT))
        sys.exit(1)
    print("结果：与预期完全一致。TLC 完整输出在 %s" % OUT)


if __name__ == "__main__":
    main()
