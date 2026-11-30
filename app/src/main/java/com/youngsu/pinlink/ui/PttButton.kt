package com.youngsu.pinlink.ui

import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.youngsu.pinlink.R
import com.youngsu.pinlink.core.RtdbCodec
import com.youngsu.pinlink.data.PinSession

/**
 * 인터넷 무전 버튼 (v1.1.0) — 지도 화면에서 **꾹 눌러 말한다**.
 *
 *  · 손가락을 대면 녹음이 시작되고, 떼면 그 길이만큼(최대 15초) 방 멤버에게 보낸다.
 *  · 녹음 중에 손가락을 위로 밀면 취소한다(톡 앱과 같은 방식).
 *  · 블루투스 이어폰·헬멧은 [com.youngsu.pinlink.data.Radio] 가 통화 쪽 소리 길로 잡는다.
 *  · 라이더가 장갑을 낀 채로도 누를 수 있게 버튼을 크게(56dp) 둔다.
 */
class PttButton(private val host: MainActivity) {

    private val main = Handler(Looper.getMainLooper())

    /** 버튼 + 상태 글자를 세로로 담는 그릇 */
    val view: LinearLayout = Ui.column(host).apply {
        gravity = Gravity.CENTER_HORIZONTAL
    }

    private val button: FrameLayout = FrameLayout(host).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(host.getColor(R.color.glass_strong))
            setStroke(host.dp(1.5f), host.getColor(R.color.accent_soft))
        }
        addView(
            Ui.icon(host, R.drawable.ic_mic, 24f, host.getColor(R.color.accent)),
            FrameLayout.LayoutParams(host.dp(24f), host.dp(24f)).apply { gravity = Gravity.CENTER }
        )
        contentDescription = host.getString(R.string.radio_button)
        isClickable = true
        isFocusable = true
    }

    private val status: TextView = Ui.text(host, "", 9.5f, host.getColor(R.color.text_secondary), bold = true).apply {
        gravity = Gravity.CENTER
        visibility = View.GONE
    }

    private var pressing = false
    private var fingerDown = false
    private var startY = 0f
    private var cancelled = false

    init {
        view.addView(button, LinearLayout.LayoutParams(host.dp(52f), host.dp(52f)))
        view.addView(status, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = host.dp(3f) })
        bind()
    }

    @Suppress("ClickableViewAccessibility")
    private fun bind() {
        button.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // 누름 상태는 **녹음이 실제로 시작된 뒤에만** 세운다 (v1.1.1).
                    // 마이크 권한 팝업이 뜨면 시스템이 UP/CANCEL 을 주지 않는 기기가 있어
                    // '누르는 중'으로 남으면 버튼이 굳은 것처럼 보였다.
                    fingerDown = true
                    startY = event.y
                    cancelled = false
                    pressing = false
                    if (PinSession.hasMicPermission()) {
                        beginTalk()
                    } else {
                        // 권한만 받아 온다 — 안내 토스트는 창구(MainActivity.micLauncher)가 띄운다
                        host.withMic { _ ->
                            pressing = false
                            refresh()
                        }
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    // 위로 40dp 넘게 밀면 취소 — 손가락을 떼도 보내지 않는다
                    if (pressing && startY - event.y > host.dp(40f) && !cancelled) {
                        cancelled = true
                        PinSession.cancelTalking()
                        refresh()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    fingerDown = false
                    if (pressing) {
                        pressing = false
                        if (!cancelled) finishTalk() else refresh()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    fingerDown = false
                    if (pressing) {
                        pressing = false
                        cancelled = true
                        PinSession.cancelTalking()
                        refresh()
                    }
                    true
                }
                else -> false
            }
        }
    }

    /** 녹음 시작 — 실패하면 조용히 넘기지 않고 토스트로 알린다 (v1.1.1) */
    private fun beginTalk() {
        if (!fingerDown) return
        pressing = PinSession.startTalking()
        if (!pressing) {
            host.toast(host.getString(R.string.radio_unavailable))
        }
        refresh()
    }

    private fun finishTalk() {
        PinSession.stopTalking { sent ->
            main.post {
                refresh()
                if (sent) host.toast(host.getString(R.string.radio_sent))
                else if (PinSession.radioFault == "short") host.toast(host.getString(R.string.radio_too_short))
                else if (PinSession.radioFault.isNotEmpty()) host.toast(host.getString(R.string.radio_failed))
            }
        }
    }

    /** 상태에 맞춰 색·글자를 바꾼다 */
    fun refresh() {
        val state = PinSession.radioState
        val available = PinSession.hasRoom()
        view.visibility = if (available) View.VISIBLE else View.GONE
        val accent = host.getColor(R.color.accent)
        val danger = host.getColor(R.color.danger)
        val color = when (state) {
            PinSession.RadioState.RECORDING -> danger
            PinSession.RadioState.PLAYING -> host.getColor(R.color.sky)
            else -> accent
        }
        button.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(host.getColor(if (state == PinSession.RadioState.RECORDING) R.color.danger_dim else R.color.glass_strong))
            setStroke(host.dp(1.5f), host.getColor(
                when (state) {
                    PinSession.RadioState.RECORDING -> R.color.danger
                    PinSession.RadioState.PLAYING -> R.color.sky
                    else -> R.color.accent_soft
                }
            ))
        }
        (button.getChildAt(0) as? android.widget.ImageView)?.imageTintList =
            android.content.res.ColorStateList.valueOf(color)
        val text = when {
            state == PinSession.RadioState.RECORDING -> host.getString(R.string.radio_talking)
            state == PinSession.RadioState.SENDING -> host.getString(R.string.radio_sending)
            state == PinSession.RadioState.PLAYING -> host.getString(R.string.radio_hearing)
            !PinSession.radioAvailable -> host.getString(R.string.radio_unavailable_short)
            else -> host.getString(R.string.radio_press_hint)
        }
        status.text = text
        status.setTextColor(
            when (state) {
                PinSession.RadioState.RECORDING -> danger
                PinSession.RadioState.IDLE -> host.getColor(R.color.text_secondary)
                else -> accent
            }
        )
        status.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    /** 화면 검사용 — 지금 버튼이 보여 주는 상태 글자 */
    fun statusText(): String = if (status.visibility == View.VISIBLE) status.text.toString() else ""

    /** 화면 검사용 — 마지막으로 보낸 녹음 길이 안내 */
    fun lastLengthLabel(durationMs: Long): String = RtdbCodec.durationLabel(durationMs)
}
