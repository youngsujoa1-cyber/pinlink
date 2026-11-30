package com.youngsu.pinlink.core

/**
 * 앱 '종료' 가 해야 할 일 (v1.1.1).
 *
 * 사용자가 종료를 누르면 **앱만 닫히는 것이 아니라** 위치 공유·포그라운드 서비스(알림)·
 * 위치 측정·무전·폴링 타이머가 모두 내려가야 한다. 예전에는 화면만 닫히고 서비스가 살아 있어
 * 알림을 눌러 다시 들어오는 일이 반복됐다.
 *
 * 이 객체는 안드로이드에 기대지 않는 순수 로직이라 JVM 단위 테스트로 '무엇을 내리는지'를
 * 고정해 둘 수 있다 — Play 심사에서도 "종료하면 스스로 다시 살아나지 않는다"를 코드로 보일 수 있다.
 */
data class QuitPlan(
    /** 종료할 때 공유 중이던 방 — 서버에 '숨김'을 한 번 알릴 방 (없으면 알릴 것도 없다) */
    val sharingCodes: List<String>,
    /** 종료해도 참여는 유지하는 방 — 다시 열면 방·채팅·약속 장소가 그대로 있다 */
    val keptRoomCodes: List<String>,
    /** 포그라운드 서비스(알림)를 내린다 */
    val stopService: Boolean,
    /** 위치 측정(융합·GPS·기지국)을 뺀다 */
    val stopLocationUpdates: Boolean,
    /** 무전 녹음·재생을 끈다 */
    val stopRadio: Boolean,
    /** 1초 틱·멤버/채팅/방 폴링 타이머를 끈다 */
    val cancelTimers: Boolean,
    /** 남아 있는 공유 알림을 지운다 */
    val clearNotification: Boolean,
    /** 액티비티와 태스크(최근 앱 목록)를 끝낸다 */
    val finishActivity: Boolean
)

object QuitFlow {

    /**
     * 방 목록 → 종료 계획.
     *
     * 공유 중인 방이 하나도 없어도 서비스·위치·알림·화면은 **항상** 내린다(멱등).
     * 재시작 경로가 남지 않는 것이 종료의 핵심이므로 조건 없이 내린다.
     */
    fun plan(rooms: List<RoomEntry>, now: Long): QuitPlan {
        val sharing = RoomLedger.sharingCodes(rooms, now)
        return QuitPlan(
            sharingCodes = sharing,
            keptRoomCodes = rooms.map { it.code },
            stopService = true,
            stopLocationUpdates = true,
            stopRadio = true,
            cancelTimers = true,
            clearNotification = true,
            finishActivity = true
        )
    }

    /**
     * 종료 상태로 저장할 방 목록 — 모두 '숨김'(만료 시각 0).
     *
     * 이 값을 그대로 저장하므로 앱을 다시 열어도 [RoomLedger.sharingCodes] 가 비어 있고,
     * [com.youngsu.pinlink.data.PinSession] 이 시작할 때 서비스를 되살리지 않는다.
     */
    fun afterQuit(rooms: List<RoomEntry>): List<RoomEntry> = RoomLedger.pauseAll(rooms)

    /** 종료 뒤 다시 열었을 때 **자동으로** 공유를 되살릴 방 — 늘 비어 있어야 한다 */
    fun autoResumeCodes(rooms: List<RoomEntry>, now: Long): List<String> =
        RoomLedger.sharingCodes(afterQuit(rooms), now)
}
