"""真机 UI 自动化辅助：dump / 按文本点击 / 截图 / 读日志。

用法:
    python tools/ui.py dump            列出所有带文本的节点
    python tools/ui.py all             列出所有节点（含 class/clickable）
    python tools/ui.py taps            列出所有可点击节点
    python tools/ui.py click <文本> [序号]
    python tools/ui.py tap <x> <y>
    python tools/ui.py shot <文件>
    python tools/ui.py text <字符串>   输入文本
    python tools/ui.py back
    python tools/ui.py shell <命令>
"""
import re
import subprocess
import sys
import time

DEVICE = "10AE791CB90024C"
ADB = r"D:\develop\platform-tools\adb.exe"


def adb(*args, binary=False, timeout=60):
    cmd = [ADB, "-s", DEVICE] + list(args)
    if binary:
        return subprocess.run(cmd, capture_output=True, timeout=timeout).stdout
    return subprocess.run(cmd, capture_output=True, text=True, timeout=timeout,
                          encoding="utf-8", errors="replace").stdout


def dump():
    """拉取当前界面的 uiautomator XML，返回节点列表。"""
    for _ in range(3):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        raw = adb("shell", "cat", "/sdcard/ui.xml")
        if "<node" in raw:
            break
        time.sleep(1)
    nodes = []
    for m in re.finditer(r"<node\s([^>]*?)/?>", raw):
        attrs = dict(re.findall(r'(\w[\w-]*)="([^"]*)"', m.group(1)))
        nodes.append(attrs)
    return nodes


def label(n):
    t = n.get("text") or n.get("content-desc") or ""
    return t.strip()


def center(n):
    b = n.get("bounds", "")
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", b)
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def main():
    cmd = sys.argv[1] if len(sys.argv) > 1 else "dump"
    if cmd in ("dump", "all", "taps"):
        nodes = dump()
        for i, n in enumerate(nodes):
            t = label(n)
            cls = n.get("class", "").split(".")[-1]
            if cmd == "all":
                c = center(n)
                print(f"[{i}] {t!r} cls={cls} click={n.get('clickable')} "
                      f"checked={n.get('checked')} center={c} bounds={n.get('bounds')}")
            elif cmd == "taps":
                if n.get("clickable") == "true":
                    print(f"[{i}] {t!r} cls={cls} center={center(n)} bounds={n.get('bounds')}")
            else:
                if t:
                    print(f"[{i}] {t} | cls={cls} click={n.get('clickable')} "
                          f"checked={n.get('checked')} center={center(n)} bounds={n.get('bounds')}")
    elif cmd == "click":
        want = sys.argv[2]
        idx = int(sys.argv[3]) if len(sys.argv) > 3 else 0
        hits = [n for n in dump() if want in label(n)]
        if not hits:
            print("NOT_FOUND:", want)
            sys.exit(2)
        if idx >= len(hits):
            print("INDEX_OUT_OF_RANGE:", len(hits))
            sys.exit(3)
        c = center(hits[idx])
        adb("shell", "input", "tap", str(c[0]), str(c[1]))
        print(f"CLICKED: {label(hits[idx])} at {c[0]},{c[1]}")
    elif cmd == "tap":
        adb("shell", "input", "tap", sys.argv[2], sys.argv[3])
        print(f"TAPPED {sys.argv[2]},{sys.argv[3]}")
    elif cmd == "shot":
        data = adb("exec-out", "screencap", "-p", binary=True)
        with open(sys.argv[2], "wb") as f:
            f.write(data)
        print(f"SAVED {sys.argv[2]} ({len(data)} bytes)")
    elif cmd == "text":
        adb("shell", "input", "text", sys.argv[2])
        print("INPUT:", sys.argv[2])
    elif cmd == "back":
        adb("shell", "input", "keyevent", "4")
        print("BACK")
    elif cmd == "shell":
        print(adb("shell", *sys.argv[2:]))
    else:
        print("unknown command", cmd)
        sys.exit(1)


if __name__ == "__main__":
    main()
