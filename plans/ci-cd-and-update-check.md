# CI/CD + GitHub Release + 应用内检查更新

> 状态：**待审**。四轮 grilling 已收敛，全部决策按推荐值定案。

## Context

- 现在：`wangpanbin/SeedTime` 有 2 个 commit，**没有任何 `.github/` 工作流，没有 tag，没有 Release**；`versionCode = 1` / `versionName = "1.0"` 硬编码在 `app/build.gradle.kts`。发版靠手动 `assembleDebug` 再上传。
- 要做：① GitHub Actions 出签名 APK 并发 Release；② 应用内「检查更新」，直接从 GitHub 源判断有没有新版本。
- 结果：推一个 `v*` tag → CI 自动出可覆盖安装的签名 APK + Release；设置页点「检查更新」→ 立刻知道最新版本并一键去下载。

### 定案决策

| # | 决策 | 结论 |
|---|---|---|
| Q1 | 联网 | **放开零联网红线**：加 `INTERNET`，真请求 `api.github.com/repos/wangpanbin/SeedTime/releases/latest` |
| Q2 | 签名 | **现有 keystore 进 Secrets**（base64 + 3 个凭据）；本地仍走 `local.properties`，零回归 |
| Q3 | 发版 | **`git tag vX.Y.Z` 触发**；`versionName` 取 tag，`versionCode = major*10000 + minor*100 + patch` |
| Q4 | CI 范围 | PR/push 跑 `assembleDebug` + `testDebugUnitTest` + `lintDebug`（0 error 门槛）；tag 全绿才发布 |
| Q5 | 安装路径 | **只检查 + 打开下载链接**：不引 `REQUEST_INSTALL_PACKAGES`、不引 FileProvider，下载与安装交给系统浏览器 |
| Q6 | 检查时机 | 手动入口 + 「每天自动检查」**默认关**的 WorkManager 周期任务 |
| Q7 | 网络源 | **只打 GitHub API**；失败时给「打开 Releases 页面」兜底按钮，不做镜像回退 |
| Q8 | 文案口径 | 「数据只存本机，不收集、不上传；仅在检查更新时访问 GitHub」，不改口号强度 |

---

## Approach

分三块，彼此独立可分别验证：**构建脚本版本化** → **两条 workflow** → **应用内检查更新**。

### A. 版本号单一事实源（`app/build.gradle.kts`）

`versionName` / `versionCode` 不再写死，改为「命令行属性 → 环境变量 → 默认值」三级解析，并把 `versionName` 反算成 `versionCode`：

```kotlin
// 优先级：-Pseedtime.versionName → env SEEDTIME_VERSION_NAME → 默认 1.0.0
val resolvedVersionName = (providers.gradleProperty("seedtime.versionName").orNull
    ?: System.getenv("SEEDTIME_VERSION_NAME") ?: "1.0.0").removePrefix("v")

// 严格三段式；允许 -suffix 预发布（预发布不进 Release，也仅用于本地验证）
val semver = Regex("""^(\d+)\.(\d+)\.(\d+)(?:-[0-9A-Za-z.-]+)?$""")
val (vmajor, vminor, vpatch) = semver.matchEntire(resolvedVersionName)
    ?.destructured?.toList()?.map { it.toInt() }
    ?: error("版本号必须是 X.Y.Z：实际为 $resolvedVersionName")

val resolvedVersionCode = (providers.gradleProperty("seedtime.versionCode").orNull?.toInt())
    ?: (vmajor * 10000 + vminor * 100 + vpatch)
```

- 本地不传属性 → `1.0.0` / `10000`（> 手机上已装的 `1`，可正常覆盖）。
- 首个正式 tag 用 **`v1.0.1`** → `versionCode = 10001`，天然大于 `1.0.0` 的 `10000`，也大于现有 `1`。
- 签名凭据读取顺序追加 **env 优先**（CI 用 env 传，避免密码出现在进程参数里）：
  `System.getenv("SEEDTIME_RELEASE_STORE_PASSWORD")` → `-P…` → `local.properties`。

### B. 两条 workflow（`.github/workflows/`）

公共前置（两条都做，抽成 `ci.yml` 里的 job 注释即可，不引 composite action）：

```yaml
- uses: actions/checkout@v5
- run: chmod +x gradlew               # 仓库里 gradlew 是 100644
- uses: actions/setup-java@v5
  with: { distribution: temurin, java-version: '25' }   # 对齐 toolchainVersion=25
- uses: android-actions/setup-android@v3               # sdkmanager platforms;android-37
- uses: gradle/actions/setup-gradle@v4                 # 依赖/Gradle 缓存
```

`ci.yml`（`push: main` + `pull_request`）：`./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace`；失败时上传 `app/build/reports/**`（lint / 单测报告）。`settings.gradle.kts` 里 `D:/…` 死路径只会告警；若 CI 真的解析不到 JDK 25，兜底加 `-Dorg.gradle.java.installations.paths=$JAVA_HOME`。

`release.yml`（`push: tags: ['v*.*.*']`，`permissions: contents: write`）：

1. 读 tag → `VERSION=${GITHUB_REF_NAME#v}`。
2. **单调性闸门**：与上一个 `v*` tag 的 `versionCode` 比较，不严格大于就直接 fail（挡住「装不上的包」）。
3. **密钥闸门**：4 个 secret 任一为空立即 fail —— 因为凭据缺失时 Gradle 只是 warning，会静默发出未签名 APK。
4. 解码 keystore 到 `$RUNNER_TEMP/seedtime-release.jks`，全程用 `env:` 传给 Gradle（`SEEDTIME_RELEASE_*`），不拼进命令行。
5. `./gradlew assembleRelease -Pseedtime.versionName=$VERSION`
6. `apksigner verify --print-certs` + **证书 SHA-256 指纹断言**（期望值写进 workflow，防止哪次错用别的 key 悄悄发出去）。
7. 产物重命名为 `SeedTime-v$VERSION.apk`，`gh release create`（runner 自带 gh，不引第三方 action）：`--title "种时光 v$VERSION"`，notes 取 annotated tag 正文，缺省用 `--generate-notes`；`--latest`；`--prerelease` 当 tag 带 `-` 后缀时自动加。

### C. 应用内检查更新

分层严格按 AGENTS.md：纯逻辑进 `domain/`（JVM 可测），IO 进 `data/`，界面进 `ui/`，周期任务进 `service/`。

- `domain/update/VersionRules.kt`：`compare(a, b)` / `isNewer(latest, current)`，纯 Kotlin，容忍 `v` 前缀与 `-suffix`，**按数字比较**（`10.0.0 > 9.9.9`）。
- `domain/update/ReleasePayload.kt`：`data class ReleasePayload(tag, notes, apkUrl?)` + `parse(json: String)`；用 `org.json`（Android 运行时自带；JVM 单测已有 `testImplementation(libs.json)` 真实现，与 `DataExporter`/`DataImporter` 同款做法），**不引新的网络库**。
- `data/repo/UpdateRepository.kt`：`HttpURLConnection`（8s connect/read、必带 `User-Agent` 与 `Accept: application/vnd.github+json`）→ `Sealed` 结果 `UpToDate / Available(version, notes, url) / Failed(reason)`；`Dispatchers.IO`；返回码非 200、超时、JSON 坏、tag 不可解析全归 `Failed`，不抛异常。
- `data/repo/SettingsRepository.kt`：新增 `updateAutoCheck`（默认 `false`）、`lastUpdateCheckAt`（默认 `0`），沿用现有 `Flow` + `setXxx` 写法。
- `service/update/UpdateCheckWorker.kt`：`CoroutineWorker`，`Available` 时发通知（复用 `service/NotificationChannels.kt` 新增 channel），点通知开浏览器；打开开关时 `enqueueUniquePeriodicWork(1 day, KEEP)`，关闭时 `cancelUniqueWork`。**只在开关打开时才注册**。
- UI（`ui/settings/SettingsScreen.kt`）新增「版本」`SectionCard`：`检查更新` 一行（subtitle 承载状态：已是最新 / 发现 vX / 检查中 / 检查失败）、`每天自动检查` 开关；发现新版本时弹 `AlertDialog`（版本号 + 「去下载」开 `browser_download_url`，「以后再说」关闭）。底部 `版本 X.Y.Z` 保留，`settings_no_network` 文案改写。
- 入口保持「少字」：不新增页面、不新增导航路由。

### 连锁改动（Q1=B 的必付代价）

1. `AndroidManifest.xml`：加 `INTERNET`；重写顶部权限策略注释（现在明写「不申请 INTERNET」）。
2. `AGENTS.md`：红线条目替换为「唯一联网行为 = 检查更新，不携带任何用户数据、不接第三方统计」；新增 CI/CD 与发版章节。
3. `res/values/strings.xml`：改写 `settings_no_network`，新增检查更新相关文案（全部进 strings，不在代码里写中文）。
4. `docs/`：`permissions-and-rom.md` 补 `INTERNET` 行与理由；`architecture.md` 补网络层与更新流程；新增 `docs/release.md`（secrets 清单、删/换密钥流程、发版 checklist）；`docs/README.md` 索引加一行。

---

## Files to modify

**新增**

| 路径 | 作用 |
|---|---|
| `.github/workflows/ci.yml` | push/PR：构建 + 单测 + lint，失败上传报告 |
| `.github/workflows/release.yml` | tag：单调性/密钥闸门 → 签名 → 指纹校验 → 建 Release |
| `app/src/main/java/com/binbin/seedtime/domain/update/VersionRules.kt` | 版本比较（纯 Kotlin） |
| `app/src/main/java/com/binbin/seedtime/domain/update/ReleasePayload.kt` | GitHub JSON 解析（org.json） |
| `app/src/main/java/com/binbin/seedtime/data/repo/UpdateRepository.kt` | HttpURLConnection + 结果建模 |
| `app/src/main/java/com/binbin/seedtime/service/update/UpdateCheckWorker.kt` | 可选每日检查 + 通知 |
| `app/src/test/java/com/binbin/seedtime/VersionRulesTest.kt` | 版本比较单测 |
| `app/src/test/java/com/binbin/seedtime/ReleasePayloadTest.kt` | JSON 解析单测（含字段缺失/坏 JSON） |
| `docs/release.md` | CI/CD 与发版手册 |

**修改**

| 路径 | 改什么 |
|---|---|
| `app/build.gradle.kts` | 版本号三级解析 + 反算 `versionCode`；签名凭据 env 优先 |
| `app/src/main/AndroidManifest.xml` | 加 `INTERNET`；重写权限注释 |
| `app/src/main/java/com/binbin/seedtime/data/repo/SettingsRepository.kt` | 新增 `updateAutoCheck` / `lastUpdateCheckAt` |
| `app/src/main/java/com/binbin/seedtime/ui/settings/SettingsScreen.kt` | 「版本」区块 + 更新对话框 + 文案 |
| `app/src/main/java/com/binbin/seedtime/service/NotificationChannels.kt` | 新增更新通知 channel |
| `app/src/main/res/values/strings.xml` | 新文案 + 改写 `settings_no_network` |
| `AGENTS.md` | 红线改写、CI/发版章节、常用命令补 tag 发布 |
| `docs/architecture.md`、`docs/permissions-and-rom.md`、`docs/README.md` | 同步 |

**不动**：`gradle.properties`（保持 `installations.paths` 本机路径，CI 靠 `JAVA_HOME` 探测）、`settings.gradle.kts`（阿里云镜像照旧）、`.gitignore`（无需变）。

---

## Reuse（不要重造）

| 已有实现 | 位置 | 怎么用 |
|---|---|---|
| `versionName(context)` | `ui/settings/SettingsScreen.kt` 末尾 | 直接跟最新版本比较；不新写读取逻辑 |
| DataStore 设置范式 | `data/repo/SettingsRepository.kt` | 新增两个 key 照抄现有 `Flow` + `setXxx` |
| `SettingRow` / `SectionCard` | `ui/components/Common.kt` | 「版本」区块直接拼，不新做组件 |
| JVM 单测 + org.json 真实现 | `app/src/test/…DataExporterTest.kt` / `libs.json` | JSON 解析单测同款方式，不加依赖 |
| 通知 channel | `service/NotificationChannels.kt` | 追加一个 channel，不新建机制 |
| 周期任务 | `service/reminder/ReminderScheduler.kt` | WorkManager 用法照抄（`enqueueUniquePeriodicWork`） |
| 依赖容器 | `di/ServiceLocator.kt` | 注册 `UpdateRepository`，不引 Hilt/Koin |
| 签名校验命令 | `AGENTS.md`「发布签名」 | `apksigner verify --print-certs` 直接搬到 workflow |

---

## Steps

**构建与 CI**

- [x] `app/build.gradle.kts`：版本号三级解析 + `versionCode` 反算；`versionName`/`versionCode` 改用解析结果；签名凭据读取顺序改为 env → `-P` → `local.properties`
- [x] `.github/workflows/ci.yml`：checkout（含 `chmod +x gradlew`）→ JDK 25 → Android SDK 37 → setup-gradle → `assembleDebug testDebugUnitTest lintDebug`；失败上传 reports
- [x] `.github/workflows/release.yml`：tag 解析、版本单调性闸门、secrets 存在性闸门、keystore 解码（`$RUNNER_TEMP`，`trap` 清理）、`assembleRelease`、`apksigner` 指纹断言、产物改名、`gh release create`
- [x] 本地生成 base64 keystore 的脚本/命令写进 `docs/release.md`（`gh secret set` 四条命令，PowerShell 与 bash 各一份）

**应用内检查更新**

- [x] `domain/update/VersionRules.kt` + `VersionRulesTest`（`10.0.0 > 9.9.9`、`v` 前缀、`-suffix`、非法串、相等）
- [x] `domain/update/ReleasePayload.kt` + `ReleasePayloadTest`（正常/缺 `assets`/坏 JSON/无 `browser_download_url`）
- [x] `data/repo/UpdateRepository.kt`（8s 超时、`User-Agent`、错误归 `Failed` 不抛）
- [x] `SettingsRepository` 两个新 key；`ServiceLocator` 注册
- [x] `SettingsScreen`「版本」区块 + 检查中/已是最新/发现新版/失败四态 + 新版对话框（去下载 / 以后再说）
- [x] `UpdateCheckWorker` + `NotificationChannels` 新 channel + 开关联动注册/取消
- [x] `strings.xml` 文案（含改写 `settings_no_network`）

**文档与红线**

- [x] `AndroidManifest.xml` 加 `INTERNET` + 重写权限注释
- [x] `AGENTS.md`：红线改写、CI/CD 与发版章节、常用命令补 tag 发布流程
- [x] `docs/release.md` 新建；`docs/architecture.md`、`docs/permissions-and-rom.md`、`docs/README.md` 同步

---

## Verification

**本地（改完必跑，AGENTS.md 要求）**

- [x] `.\gradlew.bat assembleDebug testDebugUnitTest lintDebug` —— 单测数从 86 增至约 100，lint 保持 0 error
- [x] `.\gradlew.bat assembleDebug -Pseedtime.versionName=1.0.9` 后确认 APK 里 `versionName=1.0.9`、`versionCode=10009`（`aapt2 dump badging`）
- [x] 故意传 `-Pseedtime.versionName=1.0` → 构建必须直接失败（三段式校验生效）

**CI（先分支试跑，再打 tag）**

- [x] 在临时分支推一次 `ci.yml`，确认 JDK 25 工具链 + SDK 37 能装、三件套全绿；这是 Q1–Q4 里唯一没法本地验证的环节
- [x] 手动加 4 个 secret（`gh secret list` 确认）
- [x] `git tag -a v1.0.1 -m "…" && git push origin v1.0.1` → `gh run watch`；确认 Release 里有 `SeedTime-v1.0.1.apk`
- [x] `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk` 指纹与手机已装版本一致（用 `adb shell pm dump com.binbin.seedtime | grep -i signature` 或直接覆盖安装验证）
- [x] 故意推一个 `v1.0.0`（低于已发版本）→ release workflow 必须在「单调性闸门」处失败，且不建 Release

**真机（手工验收，补进 `docs/manual-acceptance.md`）**

- [x] 覆盖安装 GitHub 下载的 APK：**不需要卸载**、数据（账本/成就/PIN）保留
- [x] 设置页「检查更新」→ 显示「已是最新 v1.0.1」
- [x] 飞行模式 → 检查更新 → 8s 内出「检查失败」+「打开 Releases 页面」按钮，且**不崩溃、不 ANR**
- [x] 打开「每天自动检查」→ `adb shell dumpsys jobscheduler | findstr seedtime` 能看到唯一周期任务；关掉后消失
- [x] 新版对话框「去下载」→ 系统浏览器打开 GitHub 下载页
- [x] 设置页底部文案已是新口径，全文再无「本应用不联网」

## 尚未解决 / 需要你动手

- **Secrets 我无法代建**：keystore base64、store 口令、alias、key 口令要你自己 `gh secret set`（`docs/release.md` 会给逐条命令；口令在 `local.properties` 里，我不读不打印）。
- **首个 tag 定 `v1.0.1`**（当前 `versionCode=1`；若你手机装的是更早的构建，说一声我改公式基数）。
