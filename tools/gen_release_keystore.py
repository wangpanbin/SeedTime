# -*- coding: utf-8 -*-
"""生成 release keystore，并把签名凭据写入 local.properties（该文件已被 .gitignore 忽略）。

在仓库根目录执行：
    python tools/gen_release_keystore.py

约束：
- keystore 固定落在 app/seedtime-release.jks，该路径已在 .gitignore 中
- 口令随机生成，只写进 local.properties，不打印、不入库
- keystore 已存在且 local.properties 里已有口令时，不重复生成
"""
import os
import secrets
import string
import subprocess
import sys

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APP_DIR = os.path.join(REPO_ROOT, "app")
KEYSTORE = os.path.join(APP_DIR, "seedtime-release.jks")
LOCAL_PROPERTIES = os.path.join(REPO_ROOT, "local.properties")

ALIAS = "seedtime-release"
STORE_FILE_KEY = "seedtime.release.storeFile"
STORE_PASSWORD_KEY = "seedtime.release.storePassword"
KEY_ALIAS_KEY = "seedtime.release.keyAlias"
KEY_PASSWORD_KEY = "seedtime.release.keyPassword"
ALPHABET = string.ascii_letters + string.digits
VALIDITY_DAYS = 10000


def find_keytool():
    """优先用 JAVA_HOME，其次用本机固定路径，最后退回 PATH 里的 keytool。"""
    candidates = []
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidates.append(os.path.join(java_home, "bin", "keytool.exe"))
        candidates.append(os.path.join(java_home, "bin", "keytool"))
    candidates.append(os.path.join(r"D:\develop\Java\jdk-25", "bin", "keytool.exe"))
    for candidate in candidates:
        if os.path.exists(candidate):
            return candidate
    return "keytool"


def read_props(path):
    props = {}
    if os.path.exists(path):
        with open(path, "r", encoding="utf-8") as handle:
            for line in handle:
                stripped = line.strip()
                if not stripped or stripped.startswith("#") or "=" not in stripped:
                    continue
                key, value = stripped.split("=", 1)
                props[key.strip()] = value.strip()
    return props


def set_prop(lines, key, value):
    result = []
    replaced = False
    for line in lines:
        if line.strip().startswith(key + "="):
            result.append(key + "=" + value)
            replaced = True
        else:
            result.append(line)
    if not replaced:
        result.append(key + "=" + value)
    return result


def main():
    props = read_props(LOCAL_PROPERTIES)
    password = props.get(STORE_PASSWORD_KEY)

    if os.path.exists(KEYSTORE):
        if not password:
            sys.exit(
                "keystore 已存在但 local.properties 里没有口令，无法匹配。"
                "请手工确认口令后补写 local.properties，或删除 keystore 后重跑。"
            )
        print("keystore 已存在，跳过生成")
    else:
        password = "".join(secrets.choice(ALPHABET) for _ in range(28))
        command = [
            find_keytool(), "-genkeypair", "-v",
            "-keystore", KEYSTORE,
            "-storetype", "PKCS12",
            "-alias", ALIAS,
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-validity", str(VALIDITY_DAYS),
            "-storepass", password,
            "-keypass", password,
            "-dname", "CN=SeedTime, OU=SeedTime, O=SeedTime, L=Shanghai, ST=Shanghai, C=CN",
        ]
        process = subprocess.run(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        if process.returncode != 0:
            sys.stderr.write(process.stdout.decode("utf-8", "replace"))
            sys.exit("keytool 生成失败")
        print("keystore 已生成: " + KEYSTORE)

    lines = []
    if os.path.exists(LOCAL_PROPERTIES):
        with open(LOCAL_PROPERTIES, "r", encoding="utf-8") as handle:
            lines = [line.rstrip("\n") for line in handle]

    lines = set_prop(lines, STORE_FILE_KEY, "seedtime-release.jks")
    lines = set_prop(lines, STORE_PASSWORD_KEY, password)
    lines = set_prop(lines, KEY_ALIAS_KEY, ALIAS)
    lines = set_prop(lines, KEY_PASSWORD_KEY, password)

    with open(LOCAL_PROPERTIES, "w", encoding="utf-8", newline="\n") as handle:
        handle.write("\n".join(lines) + "\n")

    print("local.properties 已写入签名配置（口令不回显）")


if __name__ == "__main__":
    main()
