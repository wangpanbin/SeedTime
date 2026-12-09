package com.binbin.seedtime.ui.lock

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.binbin.seedtime.R
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.lock.EscapeQuota
import com.binbin.seedtime.service.FocusTimerService
import com.binbin.seedtime.ui.lockui.LockActivity
import com.binbin.seedtime.util.PinHasher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

/**
 * 紧急退出对话框（Plan 默认项：每天 3 次，6 位 PIN，用完当日不可再解锁）。
 * 使用紧急退出同样作废本次专注并中断连击。
 */
object EscapeDialog {

    private val PIN_PATTERN = Regex("\\d{6}")

    fun show(context: Context) {
        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = context.getString(R.string.escape_pin_hint)
            maxLines = 1
        }
        val pad = (24 * context.resources.displayMetrics.density).toInt()
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }

        AlertDialog.Builder(context)
            .setTitle(R.string.lock_escape)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_confirm) { _, _ ->
                val pin = input.text.toString()
                CoroutineScope(Dispatchers.Main).launch {
                    val result = withContext(Dispatchers.IO) { attemptEscape(context, pin) }
                    if (!result.ok) {
                        Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                    } else {
                        // 退出成功：锁机界面随之收起。
                        // 从首页触发时 context 是 MainActivity，拿不到另一个任务里的锁机界面，
                        // 必须显式结束它，否则会留下一个无人可操作的覆盖层。
                        if (context is LockActivity) context.finish()
                        LockActivity.finishCurrent()
                    }
                }
            }
            .show()
    }

    data class EscapeResult(val ok: Boolean, val message: Int)

    /** 校验 PIN 与配额。成功则中止本次专注（作废）。 */
    private suspend fun attemptEscape(context: Context, pin: String): EscapeResult {
        if (!PIN_PATTERN.matches(pin)) {
            return EscapeResult(false, R.string.escape_pin_invalid)
        }

        val settings = ServiceLocator.settings(context)
        val today = todayKey()

        val limit = settings.currentEscapeLimit()
        val used = settings.readEscapeUsage(today)
        val quota = EscapeQuota(limit)
        val state = EscapeQuota.State(today, used)
        if (!quota.canEscape(state, today)) {
            return EscapeResult(false, R.string.escape_quota_exhausted)
        }

        val (salt, hash) = settings.currentEscapePin()
        if (!PinHasher.verify(pin, salt, hash)) {
            return EscapeResult(false, R.string.escape_wrong_pin)
        }

        settings.consumeEscape(today)
        // 紧急退出同样作废本次专注并中断连击
        FocusTimerService.current()?.stopTimer(verifiedEscape = true)
        // 定时锁机也要一并解除：否则 PIN 过了、专注也停了，人还在锁机里
        if (settings.isScheduledLockEngaged()) {
            settings.setScheduledLockEngaged(false)
            com.binbin.seedtime.service.LockRuntime.setActive(false)
            com.binbin.seedtime.service.LockAccessibilityService.instance?.setLockActive(false)
            com.binbin.seedtime.service.lock.ScheduledLockNotifier.cancel(context)
        }
        return EscapeResult(true, R.string.escape_success)
    }

    private fun todayKey(): String {
        val cal = Calendar.getInstance()
        return String.format(
            Locale.CHINA,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }
}
