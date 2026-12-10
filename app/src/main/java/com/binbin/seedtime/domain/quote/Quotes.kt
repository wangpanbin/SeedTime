package com.binbin.seedtime.domain.quote

import kotlin.random.Random

/**
 * 一条鼓励语：主句（短、强调）+ 副句（长、承接）。
 *
 * 用具名类型而不是 `Pair<String, String>`：锁屏气泡里第二个串就是副句，
 * 而 `pair.second` 读代码的时候看不出那是什么，也容易在某处被写反。
 */
data class Encouragement(val main: String, val sub: String)

/**
 * 锁屏专注页的鼓励语料（Plan 默认项：内置本地文案库，可在设置关闭）。
 * 纯本地，不联网；两类语料并存：
 *
 * - [random] 旧的三类随机语料（坚持 / 专注 / 焦虑），保留给非阶段化的调用点；
 * - [of] 按 [EncourageStage] 取词，锁屏专注页用它。
 *
 * 注意：本文件是 `AGENTS.md` 里点名的**合法例外**——这里是「语料」而不是「界面标签」，
 * 所以中文写在代码里，不搬进 `strings.xml`。新增语料照此惯例。
 */
object Quotes {

    private val persistence = listOf(
        "种下的时间会说话。",
        "今天多坐的一小时，是明年多出的选择。",
        "别人在刷手机，你在推进自己。",
        "进度条不会自己走，但你一坐下它就会动。",
        "种时光：把时间种在今天。",
        "把「等会儿」换成「现在」，焦虑就少一半。",
        "你已经开了个头，别在这里停。",
        "安静下来的每一分钟都算数。",
        "状态是靠次数堆出来的，不是靠想。",
        "此刻的枯燥，是以后回看的底气。"
    )

    private val focus = listOf(
        "只做一件事，就够了。",
        "一次只啃一个知识点。",
        "把手机放远一点，注意力就回来了。",
        "专注不是咬牙，是把范围缩小。",
        "进入状态比保持状态容易，先开始。",
        "让手比脑子先动起来。",
        "此刻的深度，就是以后的广度。",
        "别开新战场，把这一个收尾。"
    )

    private val anxiety = listOf(
        "进度落后不等于来不及。",
        "慌的时候先做十分钟。",
        "不用全学完，先学完第一页。",
        "焦虑是提醒，不是命令。",
        "把大目标切到今天能做完的大小。",
        "比昨天多懂一点就赢了。",
        "别跟别人比进度，跟昨天的自己比。",
        "深呼吸，然后只做下一件事。"
    )

    // ---- 按阶段的鼓励语（锁屏专注页的气泡）----
    //
    // 每条是「主句 + 副句」：主句短、副句长，与原型的两行气泡对齐。
    // 同一阶段给 2 条以上，靠 seed 在**一次展示内固定、跨次展示可变**：
    // 这样 25 分钟里不会每帧换一句，但明天再做一次番茄时会看到不同的话。

    private val opening = listOf(
        Encouragement("加油！", "专注的你，正在变更好！"),
        Encouragement("开始就好。", "最难的部分已经过去了。")
    )

    private val steady = listOf(
        Encouragement("不必着急，", "认真做好眼前的事。"),
        Encouragement("保持住。", "此刻的安静，会变成以后的底气。")
    )

    private val push = listOf(
        Encouragement("你正在为自己的未来努力，", "每一分钟的坚持，都有意义。"),
        Encouragement("再推一把。", "剩下的路比你以为的短。")
    )

    private val finalMinute = listOf(
        Encouragement("最后一分钟，", "把这点时间完整交给自己。"),
        Encouragement("就要结束了，", "别在终点前松手。")
    )

    private val paused = listOf(
        Encouragement("已经暂停，", "准备好了就接着来。"),
        Encouragement("歇一下没关系，", "回来的时候还是刚才那条路。")
    )

    private val rest = listOf(
        Encouragement("休息一下，", "起身走走，让眼睛也放个假。"),
        Encouragement("这一段结束了，", "松开肩膀，慢慢呼吸。")
    )

    /**
     * 按阶段取一条鼓励语。
     *
     * @param seed 同一次展示内必须固定（调用方用 `remember` 存一次随机数即可），
     *             保证阶段内不闪字；不同次展示会拿到不同条目。
     */
    fun of(stage: EncourageStage, seed: Int): Encouragement {
        val pool = poolOf(stage)
        // seed 可能是负数，先取绝对值再取模；size 恒 > 0
        val index = ((seed.toLong() and 0x7FFFFFFFL) % pool.size.toLong()).toInt()
        return pool[index]
    }

    /** 某阶段的候选语料，单测据此断言每个阶段都有词可说 */
    fun poolOf(stage: EncourageStage): List<Encouragement> = when (stage) {
        EncourageStage.OPENING -> opening
        EncourageStage.STEADY -> steady
        EncourageStage.PUSH -> push
        EncourageStage.FINAL_MINUTE -> finalMinute
        EncourageStage.PAUSED -> paused
        EncourageStage.REST -> rest
    }

    /** 随机取一条。三类文案等概率抽取。 */
    fun random(): String {
        val pool = when (Random.nextInt(3)) {
            0 -> persistence
            1 -> focus
            else -> anxiety
        }
        return pool[Random.nextInt(pool.size)]
    }
}
