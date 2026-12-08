package com.youngsu.pinlink.ui

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import com.youngsu.pinlink.R
import com.youngsu.pinlink.core.MeetingBy
import com.youngsu.pinlink.core.Member
import com.youngsu.pinlink.core.PinLogic
import com.youngsu.pinlink.core.ShareMode
import com.youngsu.pinlink.data.PinSession

/**
 * 방 화면 — 6자리 코드 공유, 공유 시간 선택, 멤버 목록, 약속 장소, 방 나가기.
 */
class RoomScreen(private val host: MainActivity) {

    private val act = host

    val view: View

    private val column: LinearLayout
    /** 참여 중인 방 목록 (v1.1.0 — 여러 방을 같이 쓴다) */
    private val roomsCard: LinearLayout
    private val roomsBox: LinearLayout
    private var roomsSignature = ""
    private val emptyCard: LinearLayout
    private val codeCard: LinearLayout
    private val codeText: TextView
    private val sharingCard: LinearLayout
    private val sharingStatus: TextView
    private val modeRows = LinkedHashMap<ShareMode, LinearLayout>()
    private val modeTrailing = LinkedHashMap<ShareMode, TextView>()
    private val modeDots = LinkedHashMap<ShareMode, View>()
    private val membersCard: LinearLayout
    private val membersTitle: TextView
    private val membersBox: LinearLayout
    private val meetingCard: LinearLayout
    private val meetingName: TextView
    private val meetingBy: TextView
    private val clearMeeting: TextView
    private val leaveCard: LinearLayout
    private lateinit var chatCard: LinearLayout
    private lateinit var chatUnread: TextView

    private var signature = ""

    init {
        val scroll = NestedScrollView(act).apply { isFillViewport = true; clipToPadding = false }
        view = scroll
        column = Ui.column(act).apply {
            setPadding(act.dp(16f), act.dp(18f), act.dp(16f), act.dp(24f))
        }
        scroll.addView(column, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        column.addView(
            Ui.text(act, act.getString(R.string.tab_room), 22f, act.getColor(R.color.text_primary), bold = true),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // 참여 중인 방 — 여러 개면 여기서 바로 바꾸고, 하나 더 초대받을 수도 있다
        roomsCard = card()
        roomsCard.addView(
            Ui.sectionTitle(act, act.getString(R.string.rooms_title)),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        roomsBox = Ui.column(act)
        roomsCard.addView(roomsBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(6f) })
        val addRoom = Ui.button(act, act.getString(R.string.rooms_add), primary = false, iconRes = R.drawable.ic_add) {
            host.showAddRoomMenu()
        }
        roomsCard.addView(addRoom, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(12f) })
        column.addView(roomsCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(12f) })

        // 방이 없을 때
        emptyCard = card()
        emptyCard.addView(
            Ui.text(act, act.getString(R.string.room_empty), 13f, act.getColor(R.color.text_secondary)),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        val emptyButtons = Ui.row(act)
        emptyButtons.addView(
            Ui.button(act, act.getString(R.string.btn_create_room), primary = true) { host.startCreateRoom() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                weight = 1f
                rightMargin = act.dp(8f)
            }
        )
        emptyButtons.addView(
            Ui.button(act, act.getString(R.string.btn_join_room), primary = false) { host.startJoinRoom() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f }
        )
        emptyCard.addView(emptyButtons, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(14f) })
        column.addView(emptyCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(14f) })

        // 방 코드 카드
        codeCard = card()
        codeCard.addView(
            Ui.sectionTitle(act, act.getString(R.string.room_code_title)),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        codeText = Ui.text(act, "------", 34f, act.getColor(R.color.accent), bold = true).apply {
            typeface = Typeface.create("monospace", Typeface.BOLD)
            letterSpacing = 0.18f
            gravity = Gravity.CENTER
            setPadding(0, act.dp(10f), 0, act.dp(2f))
        }
        codeCard.addView(codeText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        codeCard.addView(
            Ui.text(act, act.getString(R.string.room_code_sub), 11.5f, act.getColor(R.color.text_tertiary)).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        val codeButtons = Ui.row(act)
        codeButtons.addView(
            Ui.button(act, act.getString(R.string.btn_copy), primary = false, iconRes = R.drawable.ic_copy) {
                host.copyRoomCode()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                weight = 1f
                rightMargin = act.dp(8f)
            }
        )
        codeButtons.addView(
            Ui.button(act, act.getString(R.string.btn_share), primary = true, iconRes = R.drawable.ic_share) {
                host.shareRoomCode()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f }
        )
        codeCard.addView(codeButtons, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(14f) })
        column.addView(codeCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(12f) })

        // 방 채팅 카드 (v1.0.6) — 누르면 채팅 탭으로
        chatCard = card()
        val chatRow = Ui.row(act).apply {
            setPadding(act.dp(4f), act.dp(4f), act.dp(4f), act.dp(4f))
            addView(
                Ui.icon(act, R.drawable.ic_chat, 20f, act.getColor(R.color.accent)),
                LinearLayout.LayoutParams(act.dp(20f), act.dp(20f)).apply { rightMargin = act.dp(12f) }
            )
            val chatTexts = Ui.column(act)
            chatTexts.addView(
                Ui.text(act, act.getString(R.string.chat_title), 14f, act.getColor(R.color.text_primary), bold = true)
            )
            chatTexts.addView(
                Ui.text(act, act.getString(R.string.chat_card_desc), 11f, act.getColor(R.color.text_tertiary)),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = act.dp(2f) }
            )
            addView(chatTexts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
            chatUnread = Ui.pill(act, "", act.getColor(R.color.accent), act.getColor(R.color.on_accent), 9.5f).apply {
                visibility = View.GONE
            }
            addView(chatUnread, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = act.dp(6f) })
            addView(
                Ui.icon(act, R.drawable.ic_chevron_right, 16f, act.getColor(R.color.text_tertiary)),
                LinearLayout.LayoutParams(act.dp(16f), act.dp(16f))
            )
            Ui.clickable(this) { host.openChatTab() }
        }
        chatCard.addView(chatRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        column.addView(chatCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(12f) })

        // 공유 시간 카드
        sharingCard = card()
        sharingCard.addView(
            Ui.sectionTitle(act, act.getString(R.string.section_share_mode)),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        sharingStatus = Ui.text(act, "", 12.5f, act.getColor(R.color.accent), bold = true)
        sharingCard.addView(sharingStatus, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(8f) })

        addModeRow(sharingCard, ShareMode.ALWAYS, R.string.share_always, R.string.share_always_desc)
        addModeRow(sharingCard, ShareMode.HOUR_1, R.string.share_1h, 0)
        addModeRow(sharingCard, ShareMode.HOUR_3, R.string.share_3h, 0)
        addModeRow(sharingCard, ShareMode.HOUR_8, R.string.share_8h, 0)
        addModeRow(sharingCard, ShareMode.HOUR_24, R.string.share_24h, 0)
        addModeRow(sharingCard, ShareMode.PAUSED, R.string.share_paused, R.string.share_paused_desc)
        column.addView(sharingCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(12f) })

        // 멤버 카드
        membersCard = card()
        membersTitle = Ui.sectionTitle(act, act.getString(R.string.members_title))
        membersCard.addView(membersTitle, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        membersBox = Ui.column(act)
        membersCard.addView(membersBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(6f) })
        column.addView(membersCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(12f) })

        // 약속 장소 카드
        meetingCard = card()
        meetingCard.addView(
            Ui.sectionTitle(act, act.getString(R.string.section_meeting)),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        meetingName = Ui.text(act, "", 15f, act.getColor(R.color.text_primary), bold = true)
        meetingCard.addView(meetingName, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(8f) })
        meetingBy = Ui.text(act, "", 11.5f, act.getColor(R.color.text_tertiary))
        meetingCard.addView(meetingBy, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(3f) })

        val meetingButtons = Ui.row(act)
        meetingButtons.addView(
            Ui.button(act, act.getString(R.string.btn_pick_meeting), primary = false, iconRes = R.drawable.ic_place) {
                host.openMeetingPicker()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                weight = 1f
                rightMargin = act.dp(8f)
            }
        )
        clearMeeting = Ui.button(act, act.getString(R.string.btn_clear_meeting), primary = false, iconRes = R.drawable.ic_close) {
            PinSession.setMeeting(null) { fault ->
                if (fault == null) host.toast(act.getString(R.string.toast_meeting_cleared))
                else host.toastFault(act.getString(R.string.err_meeting_save), fault)
            }
        }
        meetingButtons.addView(clearMeeting, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        meetingCard.addView(meetingButtons, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(14f) })
        column.addView(meetingCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(12f) })

        // 나가기
        leaveCard = card()
        val leave = Ui.row(act).apply {
            background = Ui.rounded(act, act.getColor(R.color.danger_dim), 16f, ripple = true)
            setPadding(act.dp(14f), act.dp(14f), act.dp(14f), act.dp(14f))
            addView(Ui.icon(act, R.drawable.ic_exit, 18f, act.getColor(R.color.danger)), LinearLayout.LayoutParams(act.dp(18f), act.dp(18f)).apply {
                rightMargin = act.dp(9f)
            })
            addView(Ui.text(act, act.getString(R.string.btn_leave_room), 13.5f, act.getColor(R.color.danger), bold = true))
            Ui.clickable(this) { host.confirmLeaveRoom() }
        }
        leaveCard.addView(leave, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        column.addView(leaveCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(12f) })
    }

    // ------------------------------------------------------------------ 화면 갱신

    fun refresh() {
        val hasRoom = PinSession.hasRoom()
        roomsCard.visibility = if (PinSession.rooms.isEmpty()) View.GONE else View.VISIBLE
        if (PinSession.rooms.isNotEmpty()) rebuildRooms()
        emptyCard.visibility = if (hasRoom) View.GONE else View.VISIBLE
        codeCard.visibility = if (hasRoom) View.VISIBLE else View.GONE
        chatCard.visibility = if (hasRoom) View.VISIBLE else View.GONE
        sharingCard.visibility = if (hasRoom) View.VISIBLE else View.GONE
        membersCard.visibility = if (hasRoom) View.VISIBLE else View.GONE
        meetingCard.visibility = if (hasRoom) View.VISIBLE else View.GONE
        leaveCard.visibility = if (hasRoom) View.VISIBLE else View.GONE
        if (!hasRoom) return

        codeText.text = PinSession.roomCode

        val unread = PinSession.chatUnread
        chatUnread.visibility = if (unread > 0) View.VISIBLE else View.GONE
        if (unread > 0) chatUnread.text = act.getString(R.string.chat_unread, unread)

        val now = System.currentTimeMillis()
        val mode = PinSession.mode
        val sharing = PinSession.isSharingNow()
        val remaining = PinLogic.remainingMillis(PinSession.expiresAt, now)
        sharingStatus.text = when {
            !mode.isSharing -> act.getString(R.string.sharing_paused)
            remaining < 0 -> act.getString(R.string.share_expired)
            remaining == 0L -> act.getString(R.string.share_no_expiry)
            else -> act.getString(R.string.share_expires, PinLogic.formatDuration(remaining))
        }
        sharingStatus.setTextColor(
            act.getColor(
                when {
                    !mode.isSharing -> R.color.text_secondary
                    remaining < 0 -> R.color.danger
                    else -> R.color.accent
                }
            )
        )

        for ((rowMode, row) in modeRows) {
            val active = rowMode == mode
            val dot = modeDots[rowMode]
            if (dot != null) {
                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (active) act.getColor(R.color.accent) else Color.TRANSPARENT)
                    setStroke(act.dp(1.6f), act.getColor(if (active) R.color.accent else R.color.outline))
                }
                val dotDot = (dot as? FrameLayout)?.getChildAt(0)
                dotDot?.visibility = if (active) View.VISIBLE else View.GONE
            }
            row.background = Ui.rounded(
                act,
                if (active) act.getColor(R.color.accent_dim) else Color.TRANSPARENT,
                14f,
                ripple = true
            )
            modeTrailing[rowMode]?.text = if (active && rowMode.isSharing && remaining > 0) {
                PinLogic.formatDuration(remaining)
            } else {
                ""
            }
        }

        // 멤버 목록은 구성이 바뀔 때만 다시 그린다
        val newSignature = buildString {
            append(PinSession.roomCode).append('|')
            append(PinSession.myName).append(PinSession.myColor).append('|')
            append(PinSession.members.joinToString { it.id + it.name + it.color })
            append('|')
            append(
                PinSession.meeting?.let {
                    "${it.name}${MeetingBy.displayName(it.by, PinSession.members)}"
                } ?: "-"
            )
            append('|')
            append(if (sharing) "1" else "0")
            // 방장·내보내기 권한이 정해지면 배지와 버튼을 다시 그린다 (v1.0.7)
            append('|').append(PinSession.hostIdResolved)
            append(if (PinSession.isHost) "·host" else "")
        }
        if (newSignature != signature) {
            signature = newSignature
            rebuildMembers(now)
            rebuildMeeting()
        } else {
            // 시간·배터리처럼 자주 바뀌는 글자만 갱신
            for (i in 0 until membersBox.childCount) {
                val row = membersBox.getChildAt(i)
                val id = row.tag as? String ?: continue
                val meta = row.findViewWithTag<TextView>("meta") ?: continue
                val trail = row.findViewWithTag<TextView>("trail")
                if (id == "__me__") {
                    meta.text = myMetaLine(now)
                    trail?.text = myTrailing()
                } else {
                    val member = PinSession.members.firstOrNull { it.id == id } ?: continue
                    meta.text = memberMetaLine(member, now)
                    // v1.0.10 — 오른쪽 상태 글자가 행을 만들 때 값('2분째')에 멈춰 있어
                    // 왼쪽 문구('2시간 11분째 머무름')와 서로 다른 말을 하고 있었다. 함께 갱신한다.
                    trail?.text = memberTrailing(member)
                }
            }
        }
        membersTitle.text = act.getString(
            R.string.members_count,
            PinSession.members.size + 1
        )
    }

    /**
     * 참여 중인 방 목록 — 방마다 코드·공유 상태·방장 여부·나가기를 보여 주고,
     * 누르면 그 방으로 바로 전환한다(톡방 목록과 같은 방식, v1.1.0).
     */
    private fun rebuildRooms() {
        val rooms = PinSession.rooms
        val key = rooms.joinToString("|") { "${it.code}${it.shareMode.id}${it.owner}${it.hostId}" } +
            "|active=" + PinSession.roomCode
        if (key == roomsSignature) return
        roomsSignature = key
        roomsBox.removeAllViews()
        val now = System.currentTimeMillis()
        for (room in rooms) {
            val active = room.code == PinSession.roomCode
            val row = Ui.row(act).apply {
                background = Ui.rounded(
                    act,
                    if (active) act.getColor(R.color.accent_dim) else Color.TRANSPARENT,
                    14f,
                    ripple = true
                )
                setPadding(act.dp(10f), act.dp(10f), act.dp(8f), act.dp(10f))
            }
            row.addView(View(act).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(act.getColor(if (room.sharingNow(now)) R.color.accent else R.color.text_tertiary))
                }
            }, LinearLayout.LayoutParams(act.dp(7f), act.dp(7f)).apply { rightMargin = act.dp(10f) })

            val texts = Ui.column(act)
            val codeLine = Ui.row(act)
            codeLine.addView(
                Ui.text(act, room.code, 15f, act.getColor(if (active) R.color.accent else R.color.text_primary), bold = true).apply {
                    typeface = Typeface.create("monospace", Typeface.BOLD)
                    letterSpacing = 0.12f
                }
            )
            if (PinSession.isHostOf(room.code)) {
                codeLine.addView(
                    Ui.pill(act, act.getString(R.string.host_badge), act.getColor(R.color.accent_dim), act.getColor(R.color.accent), 9f),
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { leftMargin = act.dp(6f) }
                )
            }
            if (active) {
                codeLine.addView(
                    Ui.pill(act, act.getString(R.string.rooms_active), act.getColor(R.color.accent), act.getColor(R.color.on_accent), 9f),
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { leftMargin = act.dp(6f) }
                )
            }
            texts.addView(codeLine)
            texts.addView(
                Ui.text(act, shareModeLabel(room.shareMode, room.remaining(now)), 11f, act.getColor(R.color.text_secondary)),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = act.dp(2f) }
            )
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
            if (!active) {
                row.addView(
                    Ui.text(act, act.getString(R.string.rooms_view), 11f, act.getColor(R.color.accent), bold = true),
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { leftMargin = act.dp(8f) }
                )
            }
            val exit = Ui.icon(act, R.drawable.ic_exit, 14f, act.getColor(R.color.danger)).apply {
                contentDescription = act.getString(R.string.rooms_leave)
            }
            row.addView(exit, LinearLayout.LayoutParams(act.dp(28f), act.dp(28f)).apply { leftMargin = act.dp(6f) })
            Ui.clickable(exit) { confirmLeave(room.code) }
            Ui.clickable(row) {
                if (!active) {
                    PinSession.switchRoom(room.code)
                    host.onRoomSwitched(room.code)
                    refresh()
                }
            }
            roomsBox.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = act.dp(4f) })
        }
    }

    private fun shareModeLabel(mode: ShareMode, remaining: Long): String {
        val name = act.getString(
            when (mode) {
                ShareMode.ALWAYS -> R.string.share_always
                ShareMode.HOUR_1 -> R.string.share_1h
                ShareMode.HOUR_3 -> R.string.share_3h
                ShareMode.HOUR_8 -> R.string.share_8h
                ShareMode.HOUR_24 -> R.string.share_24h
                ShareMode.PAUSED -> R.string.share_paused
            }
        )
        return if (mode.isSharing && remaining > 0L) "$name · ${PinLogic.formatDuration(remaining)}" else name
    }

    private fun confirmLeave(code: String) {
        Dialogs.confirm(
            act,
            act.getString(R.string.leave_room_title),
            act.getString(R.string.rooms_leave_body, code),
            act.getString(R.string.leave),
            act.getString(R.string.cancel),
            destructive = true
        ) {
            PinSession.leaveRoom(code) {
                host.toast(act.getString(R.string.leave))
                host.refreshNow()
                refresh()
            }
        }
    }

    private fun myMetaLine(now: Long): String {
        val parts = ArrayList<String>()
        parts.add(act.getString(R.string.member_you))
        val speed = PinLogic.speedLabelValue(PinSession.mySpeedKmh)
        if (speed > 0) {
            parts.add(act.getString(R.string.speed_kmh, speed))
        } else if (PinSession.myStaySince > 0L) {
            parts.add(stayText(act, PinSession.myStaySince, now))
        }
        val battery = PinSession.battery
        if (battery in 0..100) parts.add(act.getString(R.string.member_battery, battery))
        // '공유 중/일시정지'는 오른쪽 상태 자리(myTrailing)에만 둔다 — 같은 말을 두 번 쓰지 않는다 (v1.0.10)
        return parts.joinToString(" · ")
    }

    /** 내 오른쪽 상태 글자 */
    private fun myTrailing(): String =
        act.getString(if (PinSession.isSharingNow()) R.string.sharing_live else R.string.sharing_paused)

    private fun memberMetaLine(member: Member, now: Long): String {
        val parts = ArrayList<String>()
        parts.add(lastUpdateText(member.updatedAt, now))
        val speed = PinLogic.speedLabelValue(member.speedKmh)
        if (speed > 0) parts.add(act.getString(R.string.speed_kmh, speed))
        else if (member.staySince > 0L) parts.add(stayText(act, member.staySince, now))
        if (member.battery in 0..100) parts.add(act.getString(R.string.member_battery, member.battery))
        return parts.joinToString(" · ")
    }

    /** 오른쪽 상태 글자 — 머문 시간은 왼쪽 문구에만 두어 같은 말이 겹치지 않게 한다 */
    private fun memberTrailing(member: Member): String = act.getString(
        if (member.moving || PinLogic.speedLabelValue(member.speedKmh) > 0) R.string.state_moving
        else R.string.state_stopped
    )

    private fun rebuildMembers(now: Long) {
        membersBox.removeAllViews()

        val hostId = PinSession.hostIdResolved
        val amHost = PinSession.isHost

        // 나
        val me = memberRow(
            name = PinSession.myName,
            color = PinSession.myColor,
            meta = myMetaLine(now),
            trailing = myTrailing(),
            host = hostId.isNotEmpty() && hostId == pinDeviceId()
        )
        me.tag = "__me__"
        membersBox.addView(me, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(8f) })

        for (member in PinSession.members) {
            val row = memberRow(
                name = member.name,
                color = member.color,
                meta = memberMetaLine(member, now),
                trailing = memberTrailing(member),
                host = hostId.isNotEmpty() && member.id == hostId,
                // 방장일 때만, 그리고 내 행이 아닌 사람에게만 내보내기 버튼
                onKick = if (amHost) {
                    { host.confirmKickMember(member) }
                } else {
                    null
                }
            )
            row.tag = member.id
            membersBox.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = act.dp(8f) })
        }

        if (PinSession.members.isEmpty()) {
            membersBox.addView(
                Ui.text(act, act.getString(R.string.room_empty), 11.5f, act.getColor(R.color.text_tertiary)),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = act.dp(10f)
                }
            )
        }
    }

    private fun memberRow(
        name: String,
        color: String,
        meta: String,
        trailing: String,
        host: Boolean = false,
        onKick: (() -> Unit)? = null
    ): LinearLayout {
        val row = Ui.row(act)
        val avatar = Ui.text(act, name.trim().firstOrNull()?.toString()?.uppercase() ?: "?", 13f, Color.parseColor("#0B0F19"), bold = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(runCatching { Color.parseColor(color) }.getOrDefault(Color.GRAY))
            }
        }
        row.addView(avatar, LinearLayout.LayoutParams(act.dp(34f), act.dp(34f)).apply { rightMargin = act.dp(11f) })

        val texts = Ui.column(act)
        val nameLine = Ui.row(act)
        nameLine.addView(Ui.text(act, name, 13.5f, act.getColor(R.color.text_primary), bold = true))
        if (host) {
            // v1.0.7 — 방장에게만 붙는 작은 배지 (6개 언어)
            nameLine.addView(
                Ui.pill(act, act.getString(R.string.host_badge), act.getColor(R.color.accent_dim), act.getColor(R.color.accent), 9f),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = act.dp(6f) }
            )
        }
        texts.addView(nameLine)
        texts.addView(
            // v1.0.10 — 상태 문구가 두 줄까지 늘어나도 오른쪽 상태·내보내기 버튼과 붙지 않도록
            // 최대 2줄 + 말줄임으로 두고, 오른쪽 요소에는 왼쪽 여백을 넉넉히 준다
            Ui.text(act, meta, 11f, act.getColor(R.color.text_secondary), maxLines = 2).apply { tag = "meta" },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = act.dp(2f)
            }
        )
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        row.addView(
            Ui.text(act, trailing, 10.5f, act.getColor(R.color.text_tertiary), bold = true, maxLines = 1).apply { tag = "trail" },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = act.dp(10f)
                if (onKick != null) rightMargin = act.dp(2f)
            }
        )
        if (onKick != null) {
            row.addView(kickButton(onKick), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = act.dp(10f) })
        }
        return row
    }

    /** 방장 전용 — 멤버를 방에서 내보내는 작은 버튼 (누르면 확인 창) */
    private fun kickButton(onClick: () -> Unit): LinearLayout = Ui.row(act).apply {
        background = Ui.rounded(act, act.getColor(R.color.danger_dim), 12f, ripple = true)
        setPadding(act.dp(9f), act.dp(5f), act.dp(9f), act.dp(5f))
        addView(
            Ui.icon(act, R.drawable.ic_exit, 12f, act.getColor(R.color.danger)),
            LinearLayout.LayoutParams(act.dp(12f), act.dp(12f)).apply { rightMargin = act.dp(4f) }
        )
        addView(Ui.text(act, act.getString(R.string.kick_member), 10.5f, act.getColor(R.color.danger), bold = true))
        contentDescription = act.getString(R.string.kick_member)
        Ui.clickable(this) { onClick() }
    }

    /** 내 기기 ID — '나' 행에 방장 배지를 붙일지 판단할 때만 쓴다 */
    private fun pinDeviceId(): String = com.youngsu.pinlink.data.AppPrefs.get(act).deviceId

    private fun rebuildMeeting() {
        val meeting = PinSession.meeting
        if (meeting == null) {
            meetingName.text = act.getString(R.string.meeting_none)
            meetingBy.text = ""
            clearMeeting.visibility = View.GONE
        } else {
            meetingName.text = meeting.name.ifBlank { act.getString(R.string.meeting_name_default) }
            // 서버 값이 멤버 ID 로 저장돼 있어도(ID 노출) 방 멤버의 **지금 이름**으로 바꿔 보여 준다 (v1.1.4)
            val who = MeetingBy.displayName(meeting.by, PinSession.members)
            meetingBy.text =
                if (who.isBlank()) act.getString(R.string.meeting_set_by_unknown)
                else act.getString(R.string.meeting_set_by, who)
            clearMeeting.visibility = View.VISIBLE
        }
    }

    private fun lastUpdateText(updatedAt: Long, now: Long): String {
        if (PinLogic.isStale(updatedAt, now, limitMs = 10 * 60_000L)) return act.getString(R.string.last_update_stale)
        val minutes = PinLogic.minutesAgo(updatedAt, now)
        return when {
            minutes < 1 -> act.getString(R.string.last_update_now)
            minutes < 60 -> act.getString(R.string.last_update_min, minutes.toInt())
            else -> act.getString(R.string.last_update_hours, (minutes / 60).toInt())
        }
    }

    // ------------------------------------------------------------------ 부품

    private fun addModeRow(parent: LinearLayout, mode: ShareMode, labelRes: Int, descRes: Int) {
        val row = Ui.row(act).apply {
            setPadding(act.dp(10f), act.dp(10f), act.dp(10f), act.dp(10f))
            background = Ui.rounded(act, Color.TRANSPARENT, 14f, ripple = true)
        }
        val dot = FrameLayout(act)
        val inner = View(act).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(act.getColor(R.color.on_accent))
            }
        }
        dot.addView(inner, FrameLayout.LayoutParams(act.dp(6f), act.dp(6f)).apply { gravity = Gravity.CENTER })
        dot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setStroke(act.dp(1.6f), act.getColor(R.color.outline))
        }
        row.addView(dot, LinearLayout.LayoutParams(act.dp(19f), act.dp(19f)).apply { rightMargin = act.dp(11f) })

        val texts = Ui.column(act)
        texts.addView(Ui.text(act, act.getString(labelRes), 13.5f, act.getColor(R.color.text_primary), bold = true))
        if (descRes != 0) {
            texts.addView(
                Ui.text(act, act.getString(descRes), 11f, act.getColor(R.color.text_tertiary)),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = act.dp(2f)
                }
            )
        }
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })

        val trailing = Ui.text(act, "", 11.5f, act.getColor(R.color.accent), bold = true)
        row.addView(trailing)

        Ui.clickable(row) { host.requestShareMode(mode) }

        parent.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = act.dp(4f) })

        modeRows[mode] = row
        modeDots[mode] = dot
        modeTrailing[mode] = trailing
    }

    private fun card(): LinearLayout = Ui.column(act).apply {
        background = Ui.rounded(
            act,
            act.getColor(R.color.surface_alt),
            22f,
            act.getColor(R.color.outline),
            ripple = false
        )
        setPadding(act.dp(16f), act.dp(16f), act.dp(16f), act.dp(16f))
    }
}
