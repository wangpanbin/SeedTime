package com.binbin.seedtime.domain.quote

import kotlin.random.Random

/**
 * 锁机界面的励志语（Plan 默认项：内置本地文案库，可在设置关闭）。
 * 纯本地，不联网；三类按「坚持 / 专注 / 焦虑」切换，缓解被拦截时的对抗感。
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
