package com.example.smartclock.alarm

import android.content.Context
import android.content.res.Configuration
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import com.example.smartclock.R

/**
 * 스톱워치·타이머 알림 모양: 큰 시간(크로노미터) + 오른쪽 둥근 버튼(최대 3개).
 * 알림을 펼치지 않아도 버튼이 바로 보인다.
 */
object ClockNotificationView {
    data class Button(val icon: Int, val description: String, val action: String, val primary: Boolean = false)

    /**
     * @param base   크로노미터 기준 (SystemClock.elapsedRealtime 기준)
     * @param running 시간이 흐르는 중인지 (멈춰 있으면 base 기준 값이 고정 표시)
     */
    fun apply(
        builder: NotificationCompat.Builder,
        context: Context,
        base: Long,
        countDown: Boolean,
        running: Boolean,
        label: String,
        buttons: List<Button>,
    ): NotificationCompat.Builder = builder
        .setStyle(NotificationCompat.DecoratedCustomViewStyle())
        .setCustomContentView(views(context, R.layout.notif_clock, base, countDown, running, label, buttons))
        .setCustomBigContentView(views(context, R.layout.notif_clock_big, base, countDown, running, label, buttons))

    private fun views(
        context: Context, layout: Int, base: Long, countDown: Boolean, running: Boolean,
        label: String, buttons: List<Button>,
    ): RemoteViews {
        val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return RemoteViews(context.packageName, layout).apply {
            setChronometer(R.id.n_chrono, base, null, running)
            setChronometerCountDown(R.id.n_chrono, countDown)
            setTextViewText(R.id.n_label, label)
            // 버튼은 오른쪽부터 채운다 (재생/일시정지가 항상 맨 오른쪽 같은 자리에)
            val slots = listOf(R.id.n_btn0, R.id.n_btn1, R.id.n_btn2)
            val offset = slots.size - buttons.size.coerceAtMost(slots.size)
            slots.forEachIndexed { i, id ->
                val b = buttons.getOrNull(i - offset)
                if (b == null) {
                    setViewVisibility(id, android.view.View.GONE)
                    return@forEachIndexed
                }
                setImageViewResource(id, b.icon)
                setInt(id, "setBackgroundResource", if (b.primary) R.drawable.bg_n_btn_primary else R.drawable.bg_n_btn)
                val tint = when {
                    b.primary -> 0xFFFFFFFF.toInt()
                    night -> 0xFFF2F2F2.toInt()
                    else -> 0xFF202124.toInt()
                }
                setInt(id, "setColorFilter", tint)
                setContentDescription(id, b.description)
                setOnClickPendingIntent(id, ControlReceiver.pending(context, b.action))
            }
        }
    }
}
