package com.youngsu.pinlink.ui

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.youngsu.pinlink.R
import com.youngsu.pinlink.data.AppPrefs
import com.youngsu.pinlink.data.PinSession

/**
 * 여러 방을 오가는 칩 줄 (v1.1.0).
 *
 *  · 참여 중인 방 코드를 톡방 목록처럼 한 줄로 보여 주고, 누르면 그 방으로 **즉시 전환**한다.
 *  · 지금 보고 있는 방은 골드로 채워지고, 다른 방에 안 읽은 대화가 있으면 작은 숫자 배지가 붙는다.
 *  · 맨 끝 `+` 는 방을 하나 더 만드는/참여하는 통로다(가족방 + 대리방처럼 같이 쓰기).
 */
class RoomSwitcher(private val host: MainActivity) {

    val view: HorizontalScrollView = HorizontalScrollView(host).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
    }

    private val row: LinearLayout = Ui.row(host).apply {
        setPadding(host.dp(2f), 0, host.dp(2f), 0)
        isBaselineAligned = false
    }

    private var signature = ""

    init {
        view.addView(row, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
    }

    fun refresh() {
        val rooms = PinSession.rooms
        val key = buildString {
            for (room in rooms) {
                append(room.code).append(':').append(PinSession.unreadOf(room.code)).append(':')
                append(room.shareMode.id).append('|')
            }
            append("active=").append(PinSession.roomCode)
        }
        if (key == signature) return
        signature = key
        row.removeAllViews()
        for (room in rooms) {
            row.addView(chip(room.code, room.shareMode.isSharing, PinSession.unreadOf(room.code)), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = host.dp(6f) })
        }
        row.addView(addChip(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        if (rooms.size > 1) {
            // 전환한 방이 화면 밖에 있지 않게 — 지금 방 칩 위치로 스크롤
            view.post {
                val index = PinSession.rooms.indexOfFirst { it.code == PinSession.roomCode }
                val child = row.getChildAt(index.coerceAtLeast(0)) ?: return@post
                view.smoothScrollTo((child.left - host.dp(6f)).coerceAtLeast(0), 0)
            }
        }
    }

    private fun chip(code: String, sharing: Boolean, unread: Int): LinearLayout {
        val active = code == PinSession.roomCode
        val chip = Ui.row(host).apply {
            background = GradientDrawable().apply {
                cornerRadius = host.dpf(999f)
                setColor(host.getColor(if (active) R.color.accent else R.color.glass_strong))
                setStroke(host.dp(1f), host.getColor(if (active) R.color.accent_strong else R.color.glass_stroke))
            }
            setPadding(host.dp(11f), host.dp(6f), host.dp(11f), host.dp(6f))
            // 방마다 공유 중인지 점으로 — 가족방은 켜 두고 대리방은 잠시 꺼 둘 수 있다
            addView(View(host).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(host.getColor(if (sharing) R.color.accent else R.color.text_tertiary))
                }
            }, LinearLayout.LayoutParams(host.dp(6f), host.dp(6f)).apply { rightMargin = host.dp(6f) })
            val label = Ui.text(host, code, 11.5f, host.getColor(if (active) R.color.on_accent else R.color.text_primary), bold = true).apply {
                typeface = Typeface.create("monospace", Typeface.BOLD)
                letterSpacing = 0.08f
                tag = "chip-label"
            }
            addView(label)
            if (unread > 0) {
                addView(Ui.text(host, if (unread > 9) "9+" else unread.toString(), 8.5f,
                    host.getColor(if (active) R.color.on_accent else R.color.accent), bold = true).apply {
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        cornerRadius = host.dpf(999f)
                        setColor(host.getColor(if (active) R.color.accent_dim else R.color.accent_dim))
                    }
                    minWidth = host.dp(15f)
                    setPadding(host.dp(3f), 0, host.dp(3f), host.dp(1f))
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, host.dp(15f)
                ).apply { leftMargin = host.dp(5f) })
            }
            Ui.clickable(this) {
                if (!active) {
                    PinSession.switchRoom(code)
                    host.onRoomSwitched(code)
                }
            }
        }
        return chip
    }

    private fun addChip(): FrameLayout = FrameLayout(host).apply {
        background = GradientDrawable().apply {
            cornerRadius = host.dpf(999f)
            setColor(host.getColor(R.color.glass))
            setStroke(host.dp(1f), host.getColor(R.color.outline))
        }
        addView(
            Ui.icon(host, R.drawable.ic_add, 13f, host.getColor(R.color.accent)),
            FrameLayout.LayoutParams(host.dp(13f), host.dp(13f)).apply {
                gravity = Gravity.CENTER
                leftMargin = host.dp(7f)
                rightMargin = host.dp(7f)
            }
        )
        layoutParams = LinearLayout.LayoutParams(host.dp(30f), host.dp(30f))
        contentDescription = host.getString(R.string.rooms_add)
        Ui.clickable(this) { host.showAddRoomMenu() }
    }

    /** 지금 방 코드 (진단용) */
    fun activeCode(): String = PinSession.roomCode

    companion object {
        /** 방이 몇 개인지 — 화면이 방 목록 카드를 보일지 정할 때 */
        fun roomCount(): Int = PinSession.rooms.size

        /** 이 기기 ID (방장 표시) */
        fun deviceIdOf(host: MainActivity): String = AppPrefs.get(host).deviceId

        /** 화면 검사에서 쓰는 칩 글자 목록 */
        fun chipLabels(switcher: RoomSwitcher): List<String> {
            val out = ArrayList<String>()
            val row = switcher.row
            for (i in 0 until row.childCount) {
                val child = row.getChildAt(i)
                val text = child.findViewWithTag<TextView>("chip-label")
                out.add(text?.text?.toString() ?: "")
            }
            return out
        }
    }
}
