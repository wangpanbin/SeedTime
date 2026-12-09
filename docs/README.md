# 文档索引

| 文件 | 讲什么 | 什么时候看 |
|---|---|---|
| [architecture.md](architecture.md) | 分层与数据流、计时时钟、哈希链、DI、测试清单、界面结构 | 上手代码前 |
| [locking-capability.md](locking-capability.md) | 锁机能力边界表、为什么某些事做不到、拦截技术路线 | 讨论「锁得住吗」时 |
| [permissions-and-rom.md](permissions-and-rom.md) | 权限清单、必须手动开启的三件事、各家 ROM 后台清单 | 装机 / 调试后台存活 |
| [data-format.md](data-format.md) | 导出 JSON / CSV 结构与导入语义（含「导入会洗白链」） | 做导入导出、备份时 |
| [manual-acceptance.md](manual-acceptance.md) | 真机手动验收脚本 + 回传模板 | 交付验收 |
| [release.md](release.md) | CI/CD：tag 发版、签名 secrets、指纹校验、排错 | 发版 / 改 workflow |
| [agents/](agents/) | 工程技能配置：issue tracker（GitHub / `gh`）、triage 标签表、domain 文档消费规则 | 用 `/triage`、`/to-tickets`、`/to-spec` 前 |
| [adr/](adr/) | 架构决策记录（ADR），目前为空 | 想知道某决策为何如此时 |

## 交付时必须向用户说明的四件事

1. **「遮挡通知栏 / 隐藏他人通知」未实现** —— 用户在 Plan 阶段主动决定不做，与原始需求相悖。
2. **防强制结束做不到**；防卸载只靠 Device Admin（系统强制，仅极限档，且可被用户停用）；
   防改时间只是尽力而为（只提示，不阻断）。
3. **白噪音用预制素材**（res/raw 下三条 mp3，合计约 490KB）：雨声与图书馆是空环境音，「空灵」是 AI 生成的氛围音；素材已做首尾交叉淡化，循环无缝，缺素材时回退程序合成。
4. **唯一的联网行为是「检查更新」**（`INTERNET` 权限只为它存在）：一次 GET GitHub Releases API，不带任何用户数据，默认不自动检查；查到新版本只打开浏览器下载页，App 不自己装包。其余功能全程离线，数据只存本机。

## 开发期验证记录（2026-12-08，模拟器 Pixel_10 / API 37）

已在模拟器上实测通过：

- 1 分钟专注 → 到点落库（`COMPLETED`）→ 1 分钟休息 → 自动进入下一轮并重新上锁
- 锁机期间打开 Chrome：被拦截（日志 `拦截切出: com.android.chrome`）并顶回桌面，违规计入账本
- 休息期间锁机解除（打开 Chrome 不被拦截）
- 账本 / 成就 / 设置 / 锁机配置 / 白名单 / 权限引导页面渲染正常
- 白噪音：AudioTrack 44.1kHz 单声道启动与释放正常
- 导出 JSON（3315 B）→ 清空 → 导入：4 条记录恢复、违规挂对 session、哈希链重算后完整
- 导出 CSV 表头正确；账本页显示「账本完整」

未在模拟器验证（需真机 / 需人耳 / 需长时间）：

- 声音听感（无爆音、雨声/图书馆音色差异）
- 极限档设备管理员与防卸载
- 重启后恢复锁机（`BootReceiver`）
- 四类提醒的真实到达时机（WorkManager 周期 ≥15 分钟）
