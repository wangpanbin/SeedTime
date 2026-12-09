# 专注时长饼图（科目占比 · 甜甜圈）

## Context

用户需求：「以饼状图的方式直观地展现每天中专注的时长，每个部分分为不同的颜色，由系统随机生成。」

现状（勘察结论）：

- `ui/stats/StatsScreen.kt` 的「科目分布」卡片已是按科目拆分，但画的是**单色**横向进度条（`Accent` 一色），色彩信息为零。
- `domain/stats/StatsAggregator.bySubject()` 已返回 `SubjectSlice(subjectId, subjectName, millis, ratio)`，扇区数据不用重写。
- 科目本身有颜色（`SubjectEntity.colorHex`，6 个预设），但那是「用户手挑的科目色」，与「系统随机配色」是两套真相源。
- 项目有配色唯一事实源 `ui/theme/Palette.kt`（纯 Kotlin），`ThemePaletteTest` 对 8 套配色做 WCAG 断言。「真随机 RGB」会直接击穿这条护栏。
- 零图表库；`ui/components/Common.kt` 的 `NavIcon` 证明惯例是 **Canvas 手画 + 不引依赖**。
- 账本页只画「当下」这一档，没有回看历史的入口；`ui/dday/DdayScreen.kt:296` 已有平台 `DatePickerDialog` 先例。
- `stats_range_day/week/month` 三个字符串**已存在但无人使用** —— `StatsRange` 枚举的 `label` 写死了中文（既有欠债）。
- 全工程零动画 API，惯例是静态绘制。

**目标产出**：账本页的「科目分布」升级为「甜甜圈（中心显示总时长）+ 图例（色点/科目/时长/百分比）」，扇区颜色由系统按 subjectId 确定性生成（看起来随机、实则稳定），日/周/月三档共用，且可通过日期选择器回看历史某天。

## 决策记录（已与用户逐轮对齐）

| # | 决策 |
|---|---|
| Q1 | 扇区 = **科目**（复用 `bySubject()`） |
| Q2 | 颜色 = **受约束的确定性随机**：系统从无障碍色板按 subjectId 哈希选色；不用、也不改 `SubjectEntity.colorHex` |
| Q3+Q5 | 日视图加**日期选择器**；选中日**锚定三档**（日/周/月都按选中日算），选择只在页面内 `remember`，离开回今天 |
| Q4 | **替换**现有「科目分布」进度条（不保留两套表达） |
| Q6 | 用**平台 `DatePickerDialog`**（与 `DdayScreen` 同构），不引 Material3 DatePicker |
| Q7 | 色板 **8 色 × 明暗 2 套 = 16 色值**，主题无关；超 8 科目做**线性探测避让**；16 色全进 WCAG 断言 |
| Q8 | **甜甜圈 + 中心总时长 + 图例**；扇区内不写字；**零动画** |
| Q9 | 避让的遍历顺序按 **subjectId 升序**（不是时长降序），让同一批科目换天不换色 |
| Q10 | `subjectId == null` 的「未分类」**固定中性灰**（`textTertiary`），不占 8 色预算 |
| Q11 | 相邻扇区留 **2dp surface 色间隙**；**不设最小角度**，极小扇区如实画成细线，精确值在图例 |
| Q12 | 顺带修 `StatsRange` 硬编码中文 + 更新 `AGENTS.md` 测试计数；真机验收脚本**不**改 |

## Approach

分三层落地，严守「domain 纯 Kotlin、ui 只消费」：

### 1. 配色索引（纯逻辑，JVM 可测）

新增 `domain/stats/SliceColors.kt`：

```kotlin
object SliceColors {
    /** 「未分类」不占色板预算，UI 侧用中性灰渲染 */
    const val UNASSIGNED = -1

    /**
     * 给一组科目分配色板下标。
     * - 按 subjectId 升序遍历（不是按时长），保证「同一批科目换一天颜色不变」
     * - 初始位由 subjectId 经过 64 位混合哈希得到，看起来随机
     * - 撞色时线性探测向后找空位，保证同一张图里不撞色
     * - subjectId == null 直接返回 UNASSIGNED
     */
    fun assign(ids: List<Long?>, paletteSize: Int): Map<Long?, Int>
}
```

要点：域层只产出**下标**，不碰任何色值 → 不认识 Compose，也不认识 `ui.theme`。

### 2. 图表色板（色值唯一事实源）

在 `ui/theme/Palette.kt` 新增 `ChartPalettes`（纯 `Long` 0xAARRGGBB，主题无关，明暗各一套 8 色）：

- **浅色套**：8 色须与 `LIGHT_SURFACE (#FFFFFF)` 达到 **≥ 3:1**（WCAG 对非文本图形的门槛）。
- **深色套**：8 色须与最暗卡片底 `#161B18` 与最亮卡片底 `#1D171C`（四主题中 surface 的最亮值）都 ≥ 3:1。
- 色相锚定工程已有语言：绿 / 蓝 / 琥珀 / 紫（即 4 个内置科目色相家族）+ 青 / 洋红 / 橙红 / 橄榄，**两两色相至少隔 30°**，避免相邻扇区糊成一片。
- `ui/theme/Color.kt` 加一个只读入口，例如 `ChartColors: List<Color> @Composable`（明暗由 `LocalPalette` 决定），保持「组合期才取色」的既有护栏。

### 3. UI

- 新增 `ui/stats/SubjectDonut.kt`：`Canvas` 画环（`drawArc` + `Stroke`），按 2dp 间隙留白，中心叠 `formatDuration(total)`，下方/右侧图例行（色点 + 科目名 + 时长 + 百分比）。
- `ui/stats/StatsScreen.kt` 改造：
  - 新增 `anchor` 状态：`startOfDay(now)`，日/周/月三档的 `rangeFor(range, anchor)` 都改用它；
  - **`streakDays(...)` 仍传真实 `now`**（连续打卡是「到今天为止」的语义，不能被选中日带跑）；
  - 顶部档位 chips 旁增加日期按钮（`今天 / 昨天 / 3月5日 / 2025年3月5日`），点击弹平台 `DatePickerDialog`；
  - **空态分支必须保留档位行与日期行**（否则选中一个无记录的日子就再也回不去了 —— 现有代码在空态时 `return@Column`，需把日期行提到空态判断之前）；
  - 「科目分布」卡片内容从进度条列表替换为 `SubjectDonut`；
  - `item.label` → `stringResource(当档位对应的 stats_range_*)`。
- `domain/stats/StatsAggregator.kt`：删掉 `StatsRange.label`（唯一调用点在 `StatsScreen.kt:88`，无测试依赖）。
- `res/values/strings.xml`：新增日期按钮文案（今天/昨天/年格式）、图表无障碍描述等。

## Files to modify

| 文件 | 改动 |
|---|---|
| `app/src/main/java/com/binbin/seedtime/domain/stats/SliceColors.kt` | **新增**：确定性配色下标分配 |
| `app/src/main/java/com/binbin/seedtime/domain/stats/StatsAggregator.kt` | 删除 `StatsRange.label` |
| `app/src/main/java/com/binbin/seedtime/ui/theme/Palette.kt` | 新增 `ChartPalettes`（明暗各 8 色） |
| `app/src/main/java/com/binbin/seedtime/ui/theme/Color.kt` | 新增 `ChartColors` 组合期入口 |
| `app/src/main/java/com/binbin/seedtime/ui/stats/SubjectDonut.kt` | **新增**：Canvas 甜甜圈 + 图例 |
| `app/src/main/java/com/binbin/seedtime/ui/stats/StatsScreen.kt` | 日期锚点、档位文案资源化、替换科目分布块、空态保留日期行 |
| `app/src/main/res/values/strings.xml` | 新增日期与图表文案 |
| `app/src/test/java/com/binbin/seedtime/domain/stats/SliceColorsTest.kt` | **新增**：确定性/避让/未分类/色板轮转 |
| `app/src/test/java/com/binbin/seedtime/ui/theme/ThemePaletteTest.kt` | 扩展：16 个图表色的 WCAG 图形对比度断言 |
| `AGENTS.md` | 更新测试用例/测试类计数、目录结构与约束说明（`domain/` 新增文件、色板 16 色） |

## Reuse

- `StatsAggregator.bySubject()` / `rangeFor()` / `filterInRange()` / `startOfDay()` / `formatDuration()` → 扇区数据、范围切分、日期归零、时长文案，全部现成。
- `SectionCard`、`StatTile`、`ThinDivider`（`ui/components/Common.kt`）→ 卡片与排版骨架。
- `NavIcon` 的 `Canvas` 绘制惯例（`ui/components/Common.kt`）→ 甜甜圈不引依赖。
- `DdayScreen.kt:255-320` 的 `DatePickerDialog` 用法 → 日期选择器照抄结构。
- `formatDate()`（`DdayScreen.kt:451`，`SimpleDateFormat`）→ 日期文案格式，需要按「今天/昨天/跨年」做三档变体。
- `ThemePaletteTest` 的 `luminance()/contrast()/assertContrast()` → 图表色断言直接复用（这套工具已是现成的 WCAG 探针）。
- `stats_empty` / `stats_by_subject` / `stats_range_*` 等既有字符串 → 尽量不新增重复文案。

## Steps

- [x] `ui/theme/Palette.kt` 落 16 个图表色值（明暗各 8），`ThemePaletteTest` 加断言跑绿
- [x] `ui/theme/Color.kt` 加 `ChartColors` 组合期入口
- [x] `domain/stats/SliceColors.kt` 写确定性分配 + 线性探测 + 未分类哨兵
- [x] `SliceColorsTest` 覆盖：同 id 恒同色、同图不撞色、顺序无关（乱序输入同结果）、超 8 科目轮转、null → UNASSIGNED、空输入
- [x] `domain/stats/StatsAggregator.kt` 删除 `StatsRange.label`
- [x] `ui/stats/SubjectDonut.kt` 画环 + 2dp 间隙 + 中心总时长 + 图例
- [x] `ui/stats/StatsScreen.kt` 接 `anchor` 状态与 `DatePickerDialog`，档位文案走 `stringResource`，科目块换成甜甜圈
- [x] 空态分支重排：档位行与日期行始终可见
- [x] `strings.xml` 补文案（今天/昨天/日期年格式/图表无障碍描述）
- [x] `AGENTS.md` 更新计数与约束说明
- [x] `.\gradlew.bat assembleDebug` + `testDebugUnitTest` + `lintDebug` 三连

## Verification

1. `.\gradlew.bat testDebugUnitTest` —— `SliceColorsTest` 与 `ThemePaletteTest` 全绿（含新增 16 色断言）。
2. `.\gradlew.bat lintDebug` —— 保持 0 error（新增 Canvas/DatePickerDialog 不得引入 `NewApi`：`minSdk 24`，若用到 API 26+ 需 `Build.VERSION` 分支或 `@RequiresApi`）。
3. `.\gradlew.bat assembleDebug` + `installDebug` 手动核对：
   - 今天有 2 个以上科目 → 甜甜圈扇区颜色互不相同，图例百分比合计 100%；
   - 点日期选一个历史有记录的日子 → 三档都跟着锚点走，连续打卡数字**不**跟着变；
   - 选一个无记录的日子 → 空态可见，且档位行与日期行仍可点，能选回今天；
   - 切换 4 个主题 × 明暗三态 → 同一科目颜色不变，扇区在深色底上依然可辨。
4. 边角：单科目 100% → 整环 + 中心总时长；超 8 个科目 → 颜色回绕但同图内不撞色。

## 风险与注意

- **不要碰 `SubjectEntity.colorHex` 与 Room schema**：本次是纯 UI 层配色，动实体就要连带 schema/导出格式/导入兼容，收益为零。
- **WCAG 是图形口径（3:1）不是正文口径（4.5:1/7:1）**：图表色断言阈值要与文本断言分开，否则为了凑 7:1 会把扇区色压得发灰、失去区分度。
- **`streakDays` 的参数**：改 `anchor` 时最容易顺手把 `now` 一起替掉，那会让「连续打卡」跟着历史日期漂移。
- **空态早退**：现有 `return@Column` 在档位行之后就退出，加日期选择器后必须重排，否则用户会「选进一个空白日子就出不来」。
- **单扇区观感**：单科目 100% 时就是一个素环，中心显示总时长 —— 与「加载中/进度」的相似性靠卡片标题「科目分布」与图例消解，不额外加装饰。
