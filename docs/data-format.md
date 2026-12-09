# 数据格式与导入导出

本应用**不收集、不上传任何数据**（唯一的联网行为是检查更新，与方法无关）。导入 / 导出都通过系统文件选择器（SAF）完成，不申请任何存储权限。

## 1. 导出

| 入口 | 文件 | 用途 |
|---|---|---|
| 设置 → 导出 JSON（可再导入） | `seedtime-yyyyMMdd-HHmm.json` | 完整备份，可原样导回 |
| 设置 → 导出 CSV 报表 | `seedtime-yyyyMMdd-HHmm.csv` | 给 Excel / 图表用，**不可导回** |

- 加密导出：设置里打开「导出时加密」后，导出前会要求输入密码。加密算法 **AES-256-GCM**，密钥由 PBKDF2-HMAC-SHA256（默认 12 万次迭代）从密码 + 16 字节随机盐派生。
- 加密文件是一行纯文本：`hex(salt):hex(iv):hex(cipher)`，导入时若内容不以 `{` 开头就按加密文件处理。

## 2. JSON 结构（version = 2）

```json
{
  "format": "seedtime-export",
  "version": 2,
  "exportedAt": 1790000000000,
  "sessions": [
    {
      "id": 1,
      "subjectId": 1,
      "plannedMinutes": 25,
      "startedAt": 1789990000000,
      "endedAt": 1789991500000,
      "actualMillis": 1500000,
      "status": "COMPLETED",
      "violationCount": 0,
      "plannedBreakMinutes": 5,
      "prevHash": "GENESIS",
      "hash": "4f1c…",
      "source": "LIVE",
      "pauseCount": 0,
      "note": null
    }
  ],
  "subjects": [
    { "id": 1, "name": "数学", "colorHex": "#3FBF7F", "builtin": true, "sortOrder": 0 }
  ],
  "ddays": [
    { "id": 1, "title": "考研初试", "date": 1800000000000, "kind": "postgrad", "createdAt": 1789990000000 }
  ],
  "achievements": [
    { "code": "streak_7", "unlockedAt": 1789990000000, "progress": 7, "target": 7 }
  ],
  "settings": { "focus_minutes": "25", "lock_enabled": "false" },
  "violations": [
    { "id": 1, "sessionId": 1, "at": 1789990500000, "packageName": "com.tencent.mm" }
  ],
  "projects": [
    { "id": 1, "name": "毕业论文", "note": "", "status": "ACTIVE", "createdAt": 1789990000000, "completedAt": null, "sortOrder": 0 }
  ],
  "tasks": [
    { "id": 1, "title": "写第三章", "note": "", "projectId": 1, "subjectId": 1,
      "status": "OPEN", "plannedPomodoros": 3, "dueAt": null, "repeatRule": "NONE",
      "isTemplate": false, "templateId": null, "instanceDay": null,
      "createdAt": 1789990000000, "completedAt": null, "sortOrder": 0 }
  ],
  "subtasks": [
    { "id": 1, "taskId": 1, "title": "列提纲", "done": false, "createdAt": 1789990000000, "completedAt": null, "sortOrder": 0 }
  ],
  "inboxItems": [
    { "id": 1, "title": "买笔记本", "createdAt": 1789990000000 }
  ],
  "weeklyReviews": [
    { "id": 1, "weekStart": 1789952400000, "wins": "推进了两章", "blockers": "", "nextSteps": "", "note": "", "createdAt": 1789990000000 }
  ]
}
```

字段说明：

- `status`：`COMPLETED`（完成）或 `ABORTED`（作废：提前结束 / 违规 / 紧急退出）。
- `prevHash` / `hash`：账本哈希链，`hash = SHA256(canonical(session) + "|" + prevHash)`，链首为 `GENESIS`。
- `settings`：DataStore 里所有键的字符串快照，集合类型用逗号连接（如 `lock_whitelist`）。
- `kind`（D-Day 类型）：新版本存稳定标识 `postgrad` / `cet` / `final`；
  **旧文件与旧库里的中文（`考研` / `四六级` / `期末`）照样能读**，
  由 `domain/dday/DdayKind.from()` 作为迁移别名兼容，所以升级不需要数据迁移。
- `violations`：切出白名单的流水；**没有这个数组的旧文件也能导入**（按空处理）。
- `source`：`LIVE`（实时计时）或 `BACKFILL`（时间轴补录）；**v1 文件没有这个字段时按 `LIVE` 处理**。
- `pauseCount` / `note`：本次专注的暂停次数与用户起的名字；v1 文件缺字段时分别为 0 / null。
- `projects` / `tasks` / `subtasks` / `inboxItems` / `weeklyReviews`：v2 新增的五个数组。
  **v1 文件缺这些数组时按空处理**，导入端同时接受 version 1 与 version 2。
- `repeatRule`：`NONE` 或 `DAILY`；`isTemplate` 为真的任务行是重复模板，
  `templateId` + `instanceDay` 标出每天展开出来的实例。

### 补录与哈希链的语义

补录的专注会话以**插入顺序**进入链尾，但业务时间（`startedAt`）在过去。
链保证的是插入序，不是时间序：同一天里先补录 15 点、再补录 9 点，两条记录在链上仍按补录先后排列。
因此：

- 补录之后链仍然校验通过（`BackfillChainTest` 守着这条）；
- 不能把「链是绿的」当成「记录按时间排好了」的证据；
- `source` 与 `pauseCount` / `note` **不参与哈希**，所以 v1 老库升级补默认值不会让整条链失效。

## 3. 导入语义

导入是**清库重建**，不是合并：

1. 清空 `sessions` / `violations` / `subjects` / `ddays` / `achievements` /
   `projects` / `tasks` / `subtasks` / `inbox_items` / `weekly_reviews`；
2. 科目与项目按原 id 回写（`session.subjectId`、`task.projectId` 才能对上）；
3. 专注记录按原 `id` 升序重新走 `appendWithChain`——**旧 hash 不参与 id，重建后由本机重算整条链**，所以导入完成后「校验账本完整性」是绿的；
4. 违规流水按旧 `sessionId → 新 sessionId` 映射挂回去；
5. 任务按原 id 写入，`templateId` 在第二轮改成新 id；子任务挂到映射后的任务上；
6. D-Day、成就、收集箱、每周回顾按原值写回；
7. 设置走 `SettingsRepository.restore`，**按 key 的真实类型**（int / bool / string / set）回写。

由此产生的一个必须知道的事实：**导入会把外部改动「洗白」**——把别人篡改过的账本导进来，链同样会通过校验。所以导入属于用户的显式选择，不应被当成审计手段。真正的防篡改只在「本机账本被直接改库」这一场景下有效。

**导入前必须二次确认**：明文与加密文件走同一个确认对话框，列出将被清空的表与记录条数，
并明确写出「导入会重算整条哈希链，不能当作防篡改证据」。

失败处理：格式不符 / 解密失败 / 文件读不出来时，界面提示 `导入失败：<原因>`，**不会**清空现有数据（解析在清库之前完成）。

## 4. CSV 结构

```
日期,科目,计划分钟,实际分钟,状态,违规次数,来源
2026-12-08 09:00,数学,25,25,已完成,0,实时
```

- `来源` 列：`实时` 或 `补录`（v2 新增）。
- 编码 UTF-8，换行 `\n`，含逗号 / 引号 / 换行的字段用双引号包裹并转义 `"` 为 `""`。
- 只用于人看和画图，**不支持导回**。

## 4b. 每周回顾报告（Markdown，不可导回）

每周回顾页可以导出一份 `seedtime-review-yyyy-MM-dd.md`，结构与标题属于**文件格式契约**（改标题等于改格式）：

```markdown
# 每周回顾 2026-02-09 ~ 2026-02-15

## 本周完成（1 项）
- 背单词

## 没推进的任务（1 项）
- 写论文（断档 8 天）

## 专注
- 总时长：90 分钟（1 小时 30 分）
- 有记录的天数：2 天
- 最高产的一天：2026-02-10（60 分钟）

## 我写的小结
### 本周收获
…
```

报告只写到用户通过系统文件选择器指定的位置，不自动落到公共目录，也不上传任何服务器。

## 5. 清空记录

设置 → 清空学习记录：清空 `sessions`、`violations`、`achievements`，保留科目、D-Day 与设置。二次确认后执行。
