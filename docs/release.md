# 发布与 CI/CD

一条命令发一版：打 tag → CI 出签名 APK → 建 Release。应用内「检查更新」读的就是这个 Release。

```
git tag -a v1.0.1 -m "把水烧开：账本按周聚合"
git push origin v1.0.1
        │
        ├─ .github/workflows/release.yml
        │    1. tag → versionName；versionName → versionCode（必须大于上一个 tag）
        │    2. 4 个 secret 齐备才继续（缺一个就 fail，绝不发未签名包）
        │    3. assembleRelease（口令只走环境变量）
        │    4. apksigner 校验 + 证书 SHA-256 断言
        │    5. gh release create，资产名 SeedTime-vX.Y.Z.apk
        │
        └─ 应用内「设置 → 版本 → 检查更新」：GET releases/latest → 比版本号 → 去下载
```

## 版本号规则

| 项 | 规则 |
|---|---|
| tag 形式 | `vX.Y.Z`（可带 `-beta` 之类后缀，带后缀的自动标为 pre-release，不顶掉 latest） |
| `versionName` | tag 去掉 `v` |
| `versionCode` | `major*10000 + minor*100 + patch`（`v1.0.1` → `10001`） |
| 本地构建 | 不传属性时默认 `1.0.0` / `10000` |
| 覆盖构建 | `.\gradlew.bat assembleDebug "-Pseedtime.versionName=1.0.9"` |

versionCode 由 tag 反算，所以**不可能出现「tag 涨了但 versionCode 没涨」**；`release.yml` 还会再拦一道：新 tag 的 versionCode 不严格大于上一个 tag 就直接失败。

公式给 `major` 留了 2000 的余量（Android 上限 2100000000，即 major ≤ 210000），`minor`/`patch` 各 100。**到 `x.100.0` 或 `x.y.100` 会进位冲突**——真到那天改公式，并按需清空旧 tag。

## 一次性配置：4 个 Secret

凭据来自本机 `local.properties` 与 `app/seedtime-release.jks`（两者都在 `.gitignore` 里，`tools/gen_release_keystore.py` 生成）。**只在你的终端里做，不要把 base64 或口令贴到任何对话里。**

| Secret | 内容 |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | `app/seedtime-release.jks` 的 base64 |
| `RELEASE_STORE_PASSWORD` | `seedtime.release.storePassword` |
| `RELEASE_KEY_ALIAS` | `seedtime.release.keyAlias` |
| `RELEASE_KEY_PASSWORD` | `seedtime.release.keyPassword` |

### Windows / PowerShell

`gh secret set` 从 `--body` 取，绕开 PowerShell 不支持 `<` 重定向的坑。

```powershell
cd D:\dev\workspace\AdPros\SeedTime

# keystore → base64 临时文件 → secret → 立刻删除临时文件
$b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes("app\seedtime-release.jks"))
gh secret set RELEASE_KEYSTORE_BASE64 --body $b64
Remove-Variable b64

# 从 local.properties 取值，不打印
$lp = @{}
Get-Content local.properties | ForEach-Object {
  if ($_ -match '^\s*([^#=]+?)\s*=\s*(.*)$') { $lp[$matches[1]] = $matches[2] }
}
gh secret set RELEASE_STORE_PASSWORD --body $lp['seedtime.release.storePassword']
gh secret set RELEASE_KEY_ALIAS     --body $lp['seedtime.release.keyAlias']
gh secret set RELEASE_KEY_PASSWORD  --body $lp['seedtime.release.keyPassword']
Remove-Variable lp

gh secret list
```

### Linux / macOS / Git Bash

```bash
cd ~/workspace/SeedTime
base64 -w0 app/seedtime-release.jks > /tmp/keystore.b64   # macOS: base64 -i app/seedtime-release.jks -o /tmp/keystore.b64
gh secret set RELEASE_KEYSTORE_BASE64 < /tmp/keystore.b64
rm -f /tmp/keystore.b64

gh secret set RELEASE_STORE_PASSWORD --body "$(sed -n 's/^seedtime\.release\.storePassword=//p' local.properties)"
gh secret set RELEASE_KEY_ALIAS      --body "$(sed -n 's/^seedtime\.release\.keyAlias=//p' local.properties)"
gh secret set RELEASE_KEY_PASSWORD   --body "$(sed -n 's/^seedtime\.release\.keyPassword=//p' local.properties)"

gh secret list
```

### 可选：把签名指纹钉死

本机 keystore（`app/seedtime-release.jks`，alias `seedtime-release`）的证书指纹已实测为：

```
Signer #1 certificate SHA-256 digest: 82288ddbf6d98535b6b8bffb536ddaa202390f0c83f91c940887e624d31b6bb1
Signer #1 certificate SHA-1   digest: fb9df8d81f4ac7a729cb754124d5495d563a0f92
```

把 SHA-256 写进仓库 Variable（这是证书公钥指纹，不是密钥，可以公开）：

```bash
gh variable set EXPECTED_CERT_SHA256 --body "82288ddbf6d98535b6b8bffb536ddaa202390f0c83f91c940887e624d31b6bb1"
```

设置后，`release.yml` 会在建 Release 前比对指纹：CI 上解出来的 keystore 与本地不是同一个就直接 fail，避免「发出去的包我装不上」这种最难查的事故。不设置也能发版，只是少一道保险（日志会打印实际指纹，提示你补上）。

## 发版 checklist

1. 本地三件套全绿：`.\gradlew.bat assembleDebug testDebugUnitTest lintDebug`
2. 版本语义定好（改功能 → `minor`、只修 bug → `patch`）
3. `git tag -a vX.Y.Z -m "一句话说清这版改了什么"`（tag 正文会变成 Release 说明）
4. `git push origin main && git push origin vX.Y.Z`
5. `gh run watch` 看着它绿；失败先看「排错」
6. 手机上点「检查更新」，确认能识别到新版本并跳下载

## 换密钥 / 删密钥

- **换密钥意味着所有已装用户必须卸载重装**（签名不同 → `INSTALL_FAILED_UPDATE_INCOMPATIBLE`），`allowBackup=false` 所以数据会丢。除非密钥泄漏，不要换。
- 真要换：`gh secret delete` 四条 → 重新跑 `tools/gen_release_keystore.py`（先移走旧 `.jks`）→ 重新设置四条 → 同时更新 `vars.EXPECTED_CERT_SHA256` → 发版说明里写明「需先卸载旧版」。
- `gh secret list` 只显示名字与更新时间，看不到值——这是设计如此，别指望「查回口令」。

## 排错

| 现象 | 原因与处理 |
|---|---|
| `versionCode 未递增` | 用了比上一个 Release 更低的 tag。`git tag -d` 删本地、`git push origin :refs/tags/<tag>` 删远端后重打 |
| `没有生成已签名 APK` | 4 个 secret 有一个是空的（Gradle 缺凭据只 warning，不报错），按「一次性配置」重设 |
| `签名证书指纹不符` | `RELEASE_KEYSTORE_BASE64` 与本地那份不是同一个 `.jks`；或 Variable 是换钥匙前的旧值 |
| 应用内检查更新报「返回内容异常」 | ①仓库被改回私有（`releases/latest` 返回 404）；②匿名 API 配额用完（每小时 60 次 / 每 IP，共享出口 IP 容易拮尽）；③仓库还没有任何 Release。三者都用 `gh repo view --json visibility,url` 与浏览器无痕窗口访问 API 地址自查 |
| 应用内检查更新报「连不上 GitHub」 | 真的连不上：无网络、DNS 失败、超时（8s 上限），或网络环境屏蔽了 `api.github.com`（国内常见）。此时用「打开 Releases 页面」兜底 |
| `Could not resolve …` / `Could not find platforms;android-37` | SDK 包名变更；workflow 已同时尝试 `android-37.0` 与 `android-37`，若两者都没有就手动 `sdkmanager --list | grep platforms` 再看 |
| `No matching toolchains found … languageVersion=25` | setup-java 没跑成功；workflow 里已用 `-Dorg.gradle.java.installations.paths="$JAVA_HOME"` 兜底，仍失败就检查 `gradle/gradle-daemon-jvm.properties` 与 setup-java 的 `java-version` 是否一致 |
| `permission denied: ./gradlew` | 忘了 `chmod +x gradlew`（仓库里提交的是 100644） |
| `Plugin [id: 'com.google.devtools.ksp', …] was not found in any of the following sources` | runner 在境外时阿里云镜像的响应会让 Gradle 插件解析直接判失败。两条 workflow 已统一设 `SEEDTIME_NO_MIRROR=1`（`settings.gradle.kts` 里据此不挂镜像，直接走 `google()` / `mavenCentral()` / plugin portal）；本地不设这个变量，继续用镜像 |
| `sdkmanager … --licenses` 以 exit 1 结束 | 旧版 cmdline-tools 的问题；已在 workflow 里改为直接用 runner 自带的 `cmdline-tools/latest/bin/sdkmanager`，不再用 `android-actions/setup-android` |
| CI 里 Gradle 很慢 | 仓库优先走阿里云镜像，境外 runner 命中率低；开着 `gradle/actions/setup-gradle` 缓存，第二次起明显变快 |

## 应用内检查更新（实现要点）

- **仓库必须是公开的**：应用里没有任何凭据，走的是 GitHub 匿名 API。仓库私有 → `releases/latest` 返回 **404**，检查更新永远不可能成功（界面上会显示「检查失败：返回内容异常」）。改密前先确认 `gh repo view --json visibility`。
- 只请求 `https://api.github.com/repos/wangpanbin/SeedTime/releases/latest`，匿名配额 **每小时 60 次 / 每 IP**，单人使用够了；但共享出口 IP（公司 NAT / 部分宽带）可能被别人先把配额吃光，此时同样是「返回内容异常」。这是无账号设计的固有代价，不引入 token 就绕不过去。
- 检查到新版本只**打开下载链接**（`browser_download_url`），下载与安装交给系统浏览器——因此不需要 `REQUEST_INSTALL_PACKAGES`，也不需要 FileProvider。
- 网络失败（超时/不可达/非 200/JSON 异常）一律落到「检查失败」并给出「打开 Releases 页面」兜底按钮，不弹异常、不重试轰炸。
- 「每天自动检查」默认关闭；打开后才注册 WorkManager 周期任务（1 天一次），关掉立即取消。
- 唯一联网行为就是这一次 GET，不带任何用户标识、不做统计上报。
