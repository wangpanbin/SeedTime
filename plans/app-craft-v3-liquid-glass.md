# App Craft Pro V3.0 —— 空间液态光学改造（SeedTime）

> 状态：**待审阅**（Round 1–6 全部裁决完毕，共 21 个决策，无遗留假设）
> 提示词原文：用户粘贴的《App Craft Pro V3.0 (Android Native Edition)》，3 大板块 10 条规则。

## 五行蓝图（提示词要求的交付前置）

1. **产品形态**：不新建 App，改造已发版的 SeedTime（5 页签 + 8 二级页，`enableEdgeToEdge()` 已在位，补 `safeDrawing`）。
2. **四极柔光场 + 80/20**：1 层全屏固定 `LightField`（4 团 blob，α ≤ 0.24，底色随 4 个柔光色组变），全站只有**首页计时卡 + 账本主数字卡**两块透彩光，其余卡片清透无色。
3. **水滴表面张力与飞珠**：首页「一键时长」chips 换成液态刻度尺（`spring(dampingRatio = 0.4f)` 驱动拉伸）；飞珠两条同屏轨迹（任务勾选 → 分区计数、首页开始专注 → 计时卡），写库立即、显示滞后到落点。
4. **0.20s 原位缩放**：新建只读 `TaskDetailScreen`，`SharedTransitionLayout` 包住 `NavHost`，`sharedBounds` 只包卡面（文字不在共享层内）⇒ 天然零重影（0–60ms 旧字隐去，100–200ms 新字浮现）。
5. **人味完成礼 + 棱镜开屏**：删除 `LineThrough`，改翡翠星花粒子 + 标题 α 0.56 + 「完成于 HH:MM」胶囊；0.85s 棱镜微动效接在系统 splash 的**同色**首帧后面（重播入口在设置页外观分组）。

---

## Context

本仓库不是空项目：已发版（v1.0.x）、有 CI 与发版流水线、193 个 JVM 单测、ADR 目录。
外观是 ADR-0001 定的 4 主题 × 明暗三态 = 8 套配色，`ui/theme/Palette.kt`（纯 Kotlin）是唯一事实源，
`ThemePaletteTest` 用 WCAG 断言锁死对比度。`ui/` 层目前**零动画**（全仓无 `Animatable` /
`animateFloatAsState` / `spring` / `graphicsLayer`），详情交互全是 Dialog。

因此这份提示词在本仓是一次**外观体系与动效层的整体替换**，而不是新建。它同时与既有设计法
存在 7 处正面冲突（下表），每一处都已由用户裁决，不存在实现者私自取舍。

| # | 冲突 | 裁决 |
| --- | --- | --- |
| 1 | 玻璃半透明 ⇒ `textPrimary/surface ≥ 7:1` 变空断言 | 改成**合成后对比度**（Q6） |
| 2 | 禁 `LineThrough`，任务行正在用 | 删除，改完成仪式（Q3 包 B） |
| 3 | 禁紫粉，本仓有紫罗兰 / 樱粉主题 | 保留色相，压饱和度（Q9） |
| 4 | 真玻璃需模糊，`minSdk 24` 下失效 | 拟态玻璃，零 API 分支（Q4） |
| 5 | 棱镜开屏与系统 splash 叠成双开屏 | 接在同色首帧后（Q12） |
| 6 | `SharedTransitionLayout` 只是传递依赖 | 显式进版本目录（Q7） |
| 7 | 「从零构建完整代码」但仓库已满 | 改造现有界面（Q1） |

## 决议全表（21 项，均已确认）

| # | 决策 |
| --- | --- |
| Q1 | 改造 SeedTime 现有界面，不动包名与业务逻辑 |
| Q2 | 玻璃**替换**整套外观系统，写 ADR-0003 取代 ADR-0001 |
| Q3 | 本轮四包全上：A 静态质感 / B 完成仪式与数字 / C 转场与物理 / D 棱镜开屏 |
| Q4 | 拟态玻璃（渐变 + 顶左棱 + 同色焦散影），不引入任何模糊 |
| Q5 | 4 个 `theme_id` 全部存活，语义改为「柔光色组」⇒ DataStore 零迁移、导出格式不变 |
| Q6 | 护栏改为**合成后对比度**断言，光场必须是可计算的纯数据 |
| Q7 | 新建只读 `TaskDetailScreen` 承载共享元素；编辑仍走 Dialog |
| Q8 | A → B → C → D 逐包分支，每包独立可编译可验收可回退 |
| Q9 | 禁令解读为「禁高饱和紫粉渐变」：保留色相，压饱和度到阈值 |
| Q10 | 首页「一键时长」改液态刻度尺（破例改首页，记账见下） |
| Q11 | 飞珠两条同屏轨迹，不建跨页签全局 overlay |
| Q12 | 棱镜接在系统 splash 后面，重播按钮进设置页 |
| Q13 | 图标保持 Canvas 手绘，不引 `material-icons-extended` |
| Q14 | 二八主角卡 = 首页计时卡 + 账本主数字卡 |
| Q15 | 规则 9 只做账本页日目标双波弯月水杯，不加 24h 环 |
| Q16 | 锁机 Compose 页跟玻璃走深色形态；无障碍遮罩维持纯色 |
| Q17 | 验证 = `MotionSpecTest` 常量单测 + `docs/` 真机验收脚本；不引 UI 测试/截图基线 |
| Q18 | 玻璃只给页面级容器卡；Dialog / Chip / TextField / Button 走合成后实色 |
| Q19 | 首页只换控件，不动区块顺序 |
| Q20 | `ChartPalettes` 原样保留（只把 3:1 断言改成对合成底色算） |
| Q21 | 飞珠：写库立即，显示滞后到落点（约 300ms） |

## Approach

### 1. 纯 Kotlin 数据层（新增 `ui/theme/Glass.kt`）

玻璃体系的三块数据必须是**纯 Kotlin**，理由与 `Palette.kt` 当初相同的两条：无障碍遮罩是原生 View，
JVM 单测要直接在无 Android 运行时下算对比度。

```kotlin
data class LightBlob(val cx: Float, val cy: Float, val radius: Float, val color: Long)
data class LightField(val base: Long, val blobs: List<LightBlob>)
data class GlassTokens(
    val tintTop: Long, val tintBottom: Long,
    val rimStrong: Long, val rimWeak: Long,
    val caustic: Long
)
```

阈值全部落成 `const` 并由单测断言（Q9 的「压饱和度」要可验，否则是句废话）：

- `BLOB_ALPHA_MAX = 0.24f`、`TINT_ALPHA_MAX = 0.10f`、`RIM_ALPHA_MAX = 0.55f`
- `ACCENT_SATURATION_MAX = 0.55f`（现有紫罗兰 ≈ 0.47、樱粉 ≈ 0.44，本就在线内，无需改色相）
- `composite(base: Long, overlay: Long): Long` —— alpha 合成，**测试与运行时共用这一个函数**

### 2. 「合成后对比度」的落地方式（Q6 的关键，别做成空断言）

1. `LightField` 由 `(themeId, dark)` 确定 ⇒ `LiquidPalettes.of(id, dark)` 在纯 Kotlin 里算出**最坏合成点**
   （blob 中心处亮度最不利的那个点叠最大 α 的 tint），得到不透明的 `effectiveSurface`。
2. `Palette.surface / surfaceHigh` 直接填这个不透明值 ⇒ `MaterialTheme.colorScheme.surface` 永不半透明（Q18 要求）。
3. 玻璃卡实际绘制时，卡体底色**就是**这个不透明值；棱（`border` 渐变）、焦散影（`shadow(ambientColor/spotColor)`）、
   内部同色系渐变（α ≤ 0.06）全部是**装饰层**，其中 `α ≤ 0.06` 那层按最坏方向并入 tint 模型一起断言。
4. 于是 `ThemePaletteTest` 的 7:1 断言仍然成立且**指向真实像素**；新增 `GlassContrastTest` 断阈值与合成函数。

### 3. 光场是单层、固定的（否则「透」会穿帮）

`LightBackdrop()` 放在 `SeedTimeNavHost` 的 `Scaffold` 之下、所有页面之上，**不随内容滚动**。
若光场跟着滚动，玻璃与光场会相对滑动，拟态玻璃立刻露馅——这不是性能问题，是正确性问题。

### 4. 动效层（新增 `ui/motion/`）

`MotionSpec.kt` 只存数字（纯 Kotlin，可 JVM 测）；`MotionEasing.kt` 才构造 `CubicBezierEasing` 等 Compose 类型。

- `EMPHASIS_DURATION_MS = 200`（硬上限 340）
- `OLD_TEXT_HIDE_END_MS = 60`、`NEW_CONTENT_IN_START_MS = 100`、`NEW_CONTENT_IN_END_MS = 200`
- `SPRING_DAMPING = 0.4f`、`DROP_MAX_STRETCH = 1.35f`、`DROPLET_FLIGHT_MS = 300`、`PRISM_REVEAL_MS = 850`

`MotionSpecTest` 断的是**关系**：`OLD_TEXT_HIDE_END_MS < NEW_CONTENT_IN_START_MS ≤ NEW_CONTENT_IN_END_MS
≤ EMPHASIS_DURATION_MS < 340`。这样「后人把时长改回 400ms」会红，而不是靠 code review 的眼神。

### 5. 零重影：共享层里不放文字（这是机制，不是参数）

`sharedBounds` 会把容器里的内容一起搬过去，新旧文字必然叠影。所以：

- 被 `Modifier.sharedBounds(...)` 包住的只有**卡面骨架**（底色 / 圆角 / 棱），文字是它的兄弟节点，不进共享层；
- 列表侧文字：`animateFloatAsState(0f, tween(OLD_TEXT_HIDE_END_MS))` 在导航触发时立刻起跑；
- 详情侧文字：`tween(NEW_CONTENT_IN_END_MS - NEW_CONTENT_IN_START_MS, delayMillis = NEW_CONTENT_IN_START_MS)`。

### 6. 四包的落点

- **包 A（静态质感）**：`Glass.kt` + `LiquidBackdrop` + `GlassContainer`（同色棱 / 焦散影 / 数学同心圆角
  `R_inner = max(0, R_outer - padding)`，外 26dp + 内边 10dp ⇒ 内 16dp）+ `SectionCard` 改造 + 两块主角卡透彩光。
- **包 B（完成仪式 + 数字）**：删除 `TasksScreen.kt:420` 的 `LineThrough`；`CompletionCeremony`（Canvas 星花粒子，
  6–10 颗，位移在 `remember` 里预计算）；标题 α 0.56；「完成于 HH:MM」胶囊（数据现成：`TaskEntity.completedAt`）；
  大数字 `fontFeatureSettings = "tnum"` + 微虚焦 → 合焦（`Modifier.blur` 禁用，用 α/字重/字距近似）；账本日目标水杯。
- **包 C（转场 + 物理）**：`SharedTransitionLayout` 包 `NavHost`；`Routes.TASK_DETAIL`；`TaskDetailScreen`；
  `LiquidMinuteScale`（弹簧水滴）；`DropletOverlay`（二次贝塞尔飞行 + 落点涟漪）。
- **包 D（棱镜开屏）**：`PrismReveal` + `res/values(-night)/colors.xml` 的 `window_background` 换成光场基色
  （顺带把 ADR-0001 记录的「冷启动两段底色」在 SYSTEM 模式下修好）+ 设置页「重播开屏」。

### 7. 首页破例的代价（Q10 / Q19 显式记账）

AGENTS.md 写着「首页一个字不改」。本轮把一键时长 chips 换成液态刻度尺即为破例，必须守两条底线：

1. 刻度尺**不得增加点选步骤**（点一下即选，不允许「拖完再确认」）；
2. 开始按钮仍是首屏第一眼可点击的大按钮，不被刻度尺挤下去。

同时必须更新 AGENTS.md 与新建 ADR-0003，否则下一个人会以为自己看错了。

## Files to modify

**新增**

| 路径 | 内容 |
| --- | --- |
| `ui/theme/Glass.kt` | `LightField` / `LightBlob` / `GlassTokens` / `LiquidPalettes` / `composite()` / 全部阈值 const（纯 Kotlin） |
| `ui/components/glass/GlassContainer.kt` | 玻璃卡：同色棱 + 焦散影 + 同心圆角 |
| `ui/components/glass/LightBackdrop.kt` | 全屏固定光场 |
| `ui/components/glass/CrescentCup.kt` | 双波弯月水杯（Canvas） |
| `ui/components/glass/LiquidMinuteScale.kt` | 液态刻度尺 + 水滴指示器 |
| `ui/components/glass/CompletionCeremony.kt` | 星花粒子 + 完成时间胶囊 |
| `ui/motion/MotionSpec.kt` | 纯 Kotlin 时序常量 |
| `ui/motion/MotionEasing.kt` | Compose 侧缓动曲线 |
| `ui/motion/DropletOverlay.kt` | 飞珠 + 涟漪 |
| `ui/prism/PrismReveal.kt` | 0.85s 棱镜开屏 |
| `ui/task/TaskDetailScreen.kt` | 只读任务详情页（共享元素落点） |
| `app/src/test/java/com/binbin/seedtime/ui/theme/GlassContrastTest.kt` | 合成后对比度 + 阈值断言 |
| `app/src/test/java/com/binbin/seedtime/ui/motion/MotionSpecTest.kt` | 时序关系断言 |
| `docs/adr/0003-liquid-glass-appearance.md` | 取代 ADR-0001 |

**改动**

| 路径 | 改动 |
| --- | --- |
| `ui/theme/Palette.kt` | 16 token 值改由 `LiquidPalettes` 派生；`ChartPalettes` 原样保留（Q20） |
| `ui/theme/Color.kt` | 保持 14 个只读属性签名不变（280+ 调用点零改动），新增玻璃相关读取 |
| `ui/theme/Theme.kt` | `ColorScheme.surface` 映射到合成后实色；状态栏/导航栏图标明暗逻辑保留 |
| `ui/components/Common.kt` | `SectionCard` 换 `GlassContainer`；`NavIcon` 不动（Q13） |
| `ui/nav/SeedTimeNavHost.kt` | 包 `SharedTransitionLayout` + 挂 `LightBackdrop` + 新路由 |
| `ui/nav/Routes.kt` | 新增 `TASK_DETAIL` |
| `ui/nav/SharedTransition.kt` | 共享元素的两个作用域（CompositionLocal）+ `Modifier.sharedCard` |
| `ui/home/HomeScreen.kt` | 计时卡玻璃化 + 彩光；chips → `LiquidMinuteScale`；飞珠源/靶点 |
| `ui/task/TasksScreen.kt` | 去 `LineThrough`（:420）+ 完成仪式 + 飞珠靶点 + 打开详情页 |
| `ui/stats/StatsScreen.kt` | 主数字卡玻璃化 + 彩光；`GoalRow` 换双波水杯 |
| `ui/lockui/LockActivity.kt` | 跟深色玻璃形态（遮罩不动） |
| `ui/settings/SettingsScreen.kt` | 外观分组加「重播开屏」按钮 |
| `MainActivity.kt` | 窗口底色指向新基色；首帧起棱镜 |
| `res/values/colors.xml`、`res/values-night/colors.xml` | `window_background` 换新基色 |
| `gradle/libs.versions.toml`、`app/build.gradle.kts` | 新增 `androidx.compose.animation`（显式依赖） |
| `app/src/test/.../ThemePaletteTest.kt` | 删 `生长绿深色与旧版本逐像素一致`；其余断言改指向合成实色 |
| `AGENTS.md`、`GLOSSARY.md` | 外观条目、首页破例、新术语（柔光色组 / 玻璃 token / 合成后对比度 / 零重影） |

## Reuse

- `ui/theme/Palette.kt` / `Color.kt` —— 纯 Kotlin 色表 + `@ReadOnlyComposable` 桥接，280+ 调用点不动
- `ui/components/Common.kt` —— `SectionCard` / `SettingRow` / `StatTile` / `NavIcon` / `ThinDivider`
- `ThemePaletteTest` 的 `luminance()` / `contrast()` / `hueOf()` —— 直接用，不重写
- `ui/stats/SubjectDonut.kt`、`StatsScreen.HourDistribution` —— Canvas 绘图与图表色板的使用先例
- `domain/stats/SliceColors.kt` —— 「看起来随机、实则稳定」的色位算法，水滴与粒子配色可照抄思路
- `TaskEntity.completedAt` —— 「完成于 HH:MM」胶囊的数据现成
- `SeedPalettes.darkOf(id)` —— 锁机页与无障碍遮罩同源的既有机制（`LockAccessibilityService:181`）
- `docs/` 现有真机手动验收脚本 —— 包 C/B 的验收页照同一格式写
- `TaskEditorDialog` —— 保留为编辑入口，不在本轮改造范围

## Steps

- [x] **包 A（分支 `feat/glass-appearance`）**
  - [x] `ui/theme/Glass.kt`：阈值 const、`composite()`、`LiquidPalettes.of(id, dark)` 算最坏合成点
  - [x] `GlassContrastTest` 先写（红）→ 再让 `LiquidPalettes` 变绿 ⇒ 护栏先于实现
  - [x] `ThemePaletteTest` 删「逐像素一致」、其余改指合成实色
  - [x] `LightBackdrop` + `GlassContainer`（棱 / 焦散影 / 同心圆角）+ `SectionCard` 改造
  - [x] 两块主角卡透彩光；锁机页深色玻璃形态
  - [x] `assembleDebug` + `testDebugUnitTest` + `lintDebug`
- [x] **包 B（`feat/completion-ceremony`）**
  - [x] `MotionSpec` + `MotionSpecTest`（先红后绿）
  - [x] 删 `LineThrough`，标题 α 0.56，「完成于 HH:MM」胶囊
  - [x] `CompletionCeremony` Canvas 星花粒子（位移在 `remember` 预计算）
  - [x] 大数字 tnum + 合焦；`CrescentCup` 替换账本日目标文字
- [x] **包 C（`feat/liquid-motion`）**
  - [x] 显式加 `androidx.compose.animation`；`SharedTransitionLayout` 包 `NavHost`
  - [x] `Routes.TASK_DETAIL` + `TaskDetailScreen` + `sharedBounds`（文字不入共享层）
  - [x] 零重影两段计时（0–60 / 100–200）
  - [x] `LiquidMinuteScale` 替换首页时长 chips（守住「点一下就能选」）
  - [x] `DropletOverlay` 两条同屏轨迹（写库立即、显示滞后到落点）
- [x] **包 D（`feat/prism-reveal`）**
  - [x] `PrismReveal` 0.85s + `window_background` 换基色
  - [x] 设置页「重播开屏」
- [x] **收尾**：ADR-0003、AGENTS.md、GLOSSARY.md、`docs/acceptance-liquid-glass.md`

## Verification

每包交付前必跑（AGENTS.md 的既有门槛）：

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug          # 0 error 门槛
```

针对性验证：

- `GlassContrastTest`：8 套（4 色组 × 明暗）合成后正文 ≥ 7:1、弱化 ≥ 4.5:1、图形 ≥ 3:1；三个 α 阈值上限
- `ThemePaletteTest`：`ChartPalettes` 的 3:1 改对合成底色算（Q20）
- `MotionSpecTest`：时序关系与 340ms 硬上限
- 真机手动验收（写进 `docs/`，这是 Q17 选定的唯一动效验证手段）：
  - 展开/收起计时是否 ≈ 0.20s；新旧文字是否**无一层同时半透明**叠加
  - 水滴滑过刻度时下方刻度是否放大；撞边界是否有两次回弹
  - 飞珠轨迹是否从按钮中心出发、落入目标后才跳数
  - 锁机页与无障碍遮罩是否「一套东西」
  - SYSTEM 模式冷启动是否还有两段底色闪变（包 D 的目标是消掉它）

## 明确不做（防越界）

- 不引入任何模糊（`Modifier.blur` / `RenderEffect`）—— Q4
- 不引图标库、不重画现有图标 —— Q13
- 不引 UI 测试 / 截图基线 —— Q17
- 不新增联网路径、不碰 `QUERY_ALL_PACKAGES`、不碰 `SYSTEM_ALERT_WINDOW`（安全红线）
- 不删除任何数据库迁移、不改 schema
- 不改 `TaskEditorDialog` 的表单交互（共享元素只覆盖只读详情页）—— Q7
