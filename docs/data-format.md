# 数据格式与导入导出

本应用**不收集、不上传任何数据**（唯一的联网行为是检查更新，与方法无关）。导入 / 导出都通过系统文件选择器（SAF）完成，不申请任何存储权限。

## 1. 导出

| 入口 | 文件 | 用途 |
|---|---|---|
| 设置 → 导出 JSON（可再导入） | `seedtime-yyyyMMdd-HHmm.json` | 完整备份，可原样导回 |
| 设置 → 导出 CSV 报表 | `seedtime-yyyyMMdd-HHmm.csv` | 给 Excel / 图表用，**不可导回** |

- 加密导出：设置里打开「导出时加密」后，导出前会要求输入密码。加密算法 **AES-256-GCM**，密钥由 PBKDF2-HMAC-SHA256（默认 12 万次迭代）从密码 + 16 字节随机盐派生。
- 加密文件是一行纯文本：`hex(salt):hex(iv):hex(cipher)`，导入时若内容不以 `{` 开头就按加密文件处理。

## 2. JSON 结构（version = 1）

```json
{
  "format": "seedtime-export",
  "version": 1,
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
      "hash": "4f1c…"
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

## 3. 导入语义

导入是**清库重建**，不是合并：

1. 清空 `sessions` / `violations` / `subjects` / `ddays` / `achievements`；
2. 科目按原 id 回写（`session.subjectId` 才能对上）；
3. 专注记录按原 `id` 升序重新走 `appendWithChain`——**旧 hash 不参与 id，重建后由本机重算整条链**，所以导入完成后「校验账本完整性」是绿的；
4. 违规流水按旧 `sessionId → 新 sessionId` 映射挂回去；
5. D-Day、成就按原值写回；
6. 设置走 `SettingsRepository.restore`，**按 key 的真实类型**（int / bool / string / set）回写。

由此产生的一个必须知道的事实：**导入会把外部改动「洗白」**——把别人篡改过的账本导进来，链同样会通过校验。所以导入属于用户的显式选择，不应被当成审计手段。真正的防篡改只在「本机账本被直接改库」这一场景下有效。

失败处理：格式不符 / 解密失败 / 文件读不出来时，界面提示 `导入失败：<原因>`，**不会**清空现有数据（解析在清库之前完成）。

## 4. CSV 结构

```
日期,科目,计划分钟,实际分钟,状态,违规次数
2026-12-08 09:00,数学,25,25,已完成,0
```

- 编码 UTF-8，换行 `\n`，含逗号 / 引号 / 换行的字段用双引号包裹并转义 `"` 为 `""`。
- 只用于人看和画图，**不支持导回**。

## 5. 清空记录

设置 → 清空学习记录：清空 `sessions`、`violations`、`achievements`，保留科目、D-Day 与设置。二次确认后执行。
