# 种时光 · SeedTime

专注计时 + 锁机 + 任务账本的 Android 应用。零联网、零广告、零账号，数据只存本机。

![种时光](seedtime-cover.jpg)

## 为什么有它

番茄钟 App 大多界面杂乱、塞会员和广告，还默认把你的学习数据传上云。
种时光只做一件事：让你**开始专注**，并把真实的投入记成一本**可自证的账**。

- 首页一键开始，三秒进入状态
- 锁机能真的把非白名单应用挡在外面（尽力而为，边界写在 [docs/locking-capability.md](docs/locking-capability.md)）
- 账本用 SHA-256 哈希链串联，直接改库会留下断链痕迹
- 唯一的联网行为是「检查更新」，默认关闭；不点就不联网

## 功能（v1.1.1）

**专注**
一键时长（25 / 45 / 60，可改）、番茄轮换（短休 / 长休）、科目归属、暂停与恢复（暂停不计入账本，并记录暂停次数）、系统时间被篡改时如实提示。

**账本**
日 / 周 / 月聚合、科目占比环、连续打卡、一天 24 小时时段分布、日 / 周 / 月时长目标（达标与差额现算）、最近记录可改名、账本完整性校验。

**任务体系**
收集箱速记 → 转为任务（原子操作，不会两份并存）、子任务（勾完自动完成父任务）、项目与进度、重复任务（模板每天展开当天实例）、截止日与预计番茄数。从任务直接开专注并自动带上科目。

**每周回顾**
自动汇总本周完成 / 没推进（含断档天数）/ 专注总时长 / 最高产的一天，写下结构化小结，导出一份本地 Markdown 报告。

**锁机**
白名单拦截（无障碍覆盖层）、紧急退出 PIN + 每日配额（下限 1）、定时锁机（每日窗口，支持跨零点，误差不超过一个检查周期）、极限档可选设备管理员防卸载。

**数据与外观**
JSON 全量导出 / 导入（可选 AES-256-GCM 加密，导入前二次确认并列出将清空的条数）、CSV 报表、4 套主题 × 跟随系统 / 浅色 / 深色。

## 隐私

| 联网行为 | 触发条件 | 携带数据 |
|---|---|---|
| `GET api.github.com/.../releases/latest` | 只有你点「检查更新」或手动打开「每天自动检查」 | 无任何用户数据 |

- 没有统计 SDK、没有崩溃上报、没有账号体系、没有云同步
- 跨设备只靠你自己导出的文件
- 新增任何联网路径都属于破坏本项目红线，需先改 [AGENTS.md](AGENTS.md) 与 [docs/release.md](docs/release.md)

## 下载

从 [Releases](https://github.com/wangpanbin/SeedTime/releases/latest) 下载 `SeedTime-vX.Y.Z.apk` 侧载安装。
应用内「设置 → 版本 → 检查更新」也能看到新版本（只打开下载页，不自动装包）。

最低支持 Android 7.0（API 24），目标 API 36。

## 构建

```powershell
# JDK 25 + Android SDK（sdk.dir 写在 local.properties）
.\gradlew.bat assembleDebug        # → app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat testDebugUnitTest    # 193 个 JVM 用例
.\gradlew.bat lintDebug            # 0 error
```

release 签名凭据走环境变量 / `-P` / `local.properties`，密钥与口令都不入库；完整发版流程见 [docs/release.md](docs/release.md)。

## 架构速览

```
domain/   纯 Kotlin 规则（计时状态机、账本聚合、任务/回顾/目标、锁机策略）——零 Android 依赖，全部 JVM 可测
data/     Room（schema v2，显式迁移）+ Repository + JSON/CSV 导入导出
service/  前台计时服务（计时状态唯一事实源）、无障碍拦截、定时锁机 Worker、提醒 Worker
ui/       Jetpack Compose，5 个页签：首页 / 账本 / 任务 / 成就 / 设置
```

关键取舍：

- 计时基准用单调时钟，改系统时间不影响倒计时
- 账本写入与哈希链同事务；补录按**插入序**进链尾（链保证插入序，不保证时间序）
- 数据库升级只走 `data/db/MigrationPlan.kt`，缺一级迁移就直接打不开库——报错能修，账本丢了修不回来
- 不引入 Hilt / Koin、不引入图标库、不做动态取色，依赖与视觉都只有一个事实源

## 文档

| 文件 | 讲什么 |
|---|---|
| [docs/architecture.md](docs/architecture.md) | 分层、数据流、计时时钟、哈希链、测试清单 |
| [docs/data-format.md](docs/data-format.md) | 导出 JSON / CSV / 回顾报告格式与导入语义 |
| [docs/locking-capability.md](docs/locking-capability.md) | 锁机能做到什么、做不到什么 |
| [docs/permissions-and-rom.md](docs/permissions-and-rom.md) | 权限清单与各家 ROM 后台设置 |
| [docs/manual-acceptance.md](docs/manual-acceptance.md) | 真机手动验收脚本 |
| [docs/spec/seedtime-v2.md](docs/spec/seedtime-v2.md) | v2 规格（批次、用户故事、测试决策） |
| [GLOSSARY.md](GLOSSARY.md) | 统一语言表（专注会话 / 账本 / 任务 / 锁机） |
| [docs/adr/](docs/adr/) | 架构决策记录 |
| [AGENTS.md](AGENTS.md) | 工程约定、代码风格、安全红线、已知坑 |
