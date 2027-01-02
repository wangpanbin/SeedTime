// 给 /statechart 用的「人话」视图：把 FocusTimerService.tla 的状态与动作换成操作者看得懂的说法。
// 用法见 .agents/skills/verify-focus-timer-service/SKILL.md；本文件只被 statechart 读取，不参与 check.py。

export const title = "SeedTime 计时服务 锁机生命周期 基线反例路径";

export const state = (v) => ({
  计时:
    v.phase === "IDLE" ? "空闲"
    : v.phase === "FOCUSING" ? (v.persistStage === 1 ? "到点落库中" : v.persistStage === 2 ? "到点通知中" : "专注中")
    : v.phase === "PAUSED" ? "暂停中"
    : "休息中",
  拦截:
    v.runtimeActive ? "亮"
    : (v.lockActive || v.scheduledEngaged) ? (v.activating ? "即将亮" : "该亮没亮")
    : "灭",
  定时锁机:
    !v.scheduledEnabled ? "已关"
    : v.scheduledEngaged ? "生效"
    : v.inWindow ? "窗口内未生效"
    : "窗口外",
});

const WORDS = {
  StartFocus: "开始专注",
  Stop: "结束专注",
  Escape: "紧急退出（PIN 通过）",
  Pause: "暂停",
  Resume: "继续",
  ToggleLockSetting: "改「专注时锁机」开关",
  ToggleScheduledOff: "设置里关掉定时锁机",
  WindowFlips: "时间跨过窗口边界",
  WorkerChecks: "定时锁机检查（每 15 分钟）",
  Violation: "记一次违规",
  TickFocusCompletes: "专注到点，开始落库",
  TickRowCommitted: "到点那行写入账本",
  TickPersistFinish: "到点收尾，进入休息",
  TickBreakCompletes: "休息结束，进入下一轮",
  AbortRowCommitted: "结束那行写入账本",
  AbortFinish: "结束收尾",
  ActivationResumes: "锁机协程就位",
  A11yConnects: "无障碍服务连上",
  A11yDisconnects: "无障碍服务断开",
  ServiceDestroyed: "服务销毁",
  ProcessDies: "进程被杀",
  AppReopens: "用户重开 App",
  BootExpired: "开机：锁机会话已过期",
  BootRestores: "开机：恢复锁机专注",
};

export const step = (action) => WORDS[action] ?? action;

export const group = (v) =>
  v.runtimeActive ? "锁着" : v.phase === "IDLE" ? "空闲" : "专注中";

export const colors = { "锁着": "pink", "专注中": "blue", "空闲": "tan" };
