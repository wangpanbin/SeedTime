# 权限、后台存活与 ROM 引导

## 1. 权限清单（Manifest 实际声明）

| 权限 | 用途 | 缺失后果 |
|---|---|---|
| `FOREGROUND_SERVICE` | 计时服务常驻 | 无法计时 |
| `FOREGROUND_SERVICE_SPECIAL_USE` | FGS 类型 `specialUse`（专注计时） | targetSdk 34+ 崩溃 |
| `POST_NOTIFICATIONS` | 计时通知 + 四类提醒 + 成就通知 | 计时仍在跑，但看不到通知、收不到提醒 |
| `RECEIVE_BOOT_COMPLETED` | 重启后恢复锁机会话 | 重启后锁机丢失 |
| `VIBRATE` | 紧急退出失败反馈 | 无 |

**没有**声明的权限（刻意）：

- `INTERNET` / `ACCESS_NETWORK_STATE` —— 本应用零联网，数据只在本机。
- `QUERY_ALL_PACKAGES` —— 白名单选择器用 `<queries>` 的 LAUNCHER 意图枚举桌面应用即可。
- `SYSTEM_ALERT_WINDOW` —— 覆盖层用 `TYPE_ACCESSIBILITY_OVERLAY`，无需悬浮窗权限。
- `PACKAGE_USAGE_STATS` —— 未实现 UsageStats 轮询路线，故不申请。
- `SCHEDULE_EXACT_ALARM` —— 提醒走 WorkManager 周期任务，不做精确闹钟。

## 2. 用户必须自己开启的三件事

这三项无法由 App 静默开启，只能引导用户操作（对应「权限与后台自启」页）：

1. **无障碍服务**：设置 → 无障碍 → 已下载的服务 → 种时光 锁机拦截 → 开启。
   - 没有它：本应用只能计时，**完全无法拦截**切出（首页会显示「拦截服务未开启，本次不锁定」）。
2. **通知权限**（Android 13+）：首次启动会请求一次。
3. **设备管理员**（仅极限档需要）：设置 → 安全 → 设备管理器 → 激活「种时光 防卸载」。

## 3. ROM 后台存活清单

各家 ROM 的入口名称不同，App 内置清单页（`ui/guide/PermissionGuideScreen.kt`）按此顺序引导：

| 品牌 | 需要处理的位置 |
|---|---|
| 小米 / Redmi（HyperOS、MIUI） | 设置 → 应用设置 → 应用管理 → 种时光 → 自启动 / 省电策略「无限制」；最近任务下拉锁定 |
| 华为 / 荣耀（HarmonyOS、EMUI） | 手机管家 → 应用启动管理 → 种时光 → 手动管理（全部允许）；电池 → 应用耗电管理 → 允许后台运行 |
| OPPO / 一加（ColorOS） | 设置 → 电池 → 应用耗电管理 → 允许后台运行；应用管理 → 自启动 |
| vivo（OriginOS） | i管家 → 应用管理 → 权限管理 → 自启动；后台高耗电允许 |
| 三星（One UI） | 设置 → 电池 → 后台使用限制 → 从「休眠应用」移除 |
| 原生 Android / Pixel | 设置 → 应用 → 种时光 → 电池 → 不受限制 |

> 这些入口在不同 ROM 版本上会移动位置。找不到时按关键词搜「自启动」「后台」「省电」。

## 4. 为什么不做「电池优化白名单」的自动跳转

`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 需要声明 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 权限，Google Play 政策对此有限制；本应用自用侧载虽不受限，但该权限会带来商店审核风险，且部分 ROM 上无效。因此改为引导用户手动设置。

## 5. 侧载 APK 的安装路径

```powershell
& 'D:\develop\platform-tools\adb.exe' install -r .\app\build\outputs\apk\debug\app-debug.apk
```
