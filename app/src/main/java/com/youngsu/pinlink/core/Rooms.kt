package com.youngsu.pinlink.core

import java.util.Locale

/**
 * 참여 중인 방 하나의 '기억' (v1.1.0 — 여러 방 동시 참여).
 *
 * 한 사람이 가족방·대리방처럼 여러 방에 같이 들어 있을 수 있게 되면서, 방마다 따로 남겨야 하는
 * 것이 생겼다 — 방장 여부, 방을 만든 시각, 그리고 **그 방의 위치 공유 모드와 종료 시각**이다.
 * (가족방은 계속 공유, 대리방은 8시간처럼 방마다 다르게 둘 수 있어야 한다)
 *
 * 이 클래스는 문자열/숫자만 들고 있어 안드로이드 없이 시험할 수 있다 — 저장(JSON)과
 * 목록 규칙은 [RoomLedger] 가 맡는다.
 */
data class RoomEntry(
    val code: String,
    val owner: Boolean = false,
    val hostId: String = "",
    val createdAt: Long = 0L,
    val shareMode: ShareMode = ShareMode.PAUSED,
    val startedAt: Long = 0L,
    val expiresAt: Long = 0L,
    /** 이 방을 마지막으로 열어 본 시각 — 방 목록 정렬에 쓴다 */
    val openedAt: Long = 0L
) {
    /** 지금 이 방에서 위치를 올리고 있는가 */
    fun sharingNow(now: Long): Boolean = shareMode.isSharing && !PinLogic.isExpired(expiresAt, now)

    fun remaining(now: Long): Long = PinLogic.remainingMillis(expiresAt, now)
}

/**
 * 참여 중인 방 목록 — 더하기·빼기·활성 방 고르기·저장 문자열.
 *
 * 규칙
 *  - 같은 코드는 두 번 들어가지 않는다(다시 참여하면 기존 항목을 새 값으로 바꾼다).
 *  - 최대 [MAX_ROOMS] 개까지만 기억한다 — 넘치면 **가장 오래 열지 않은 방**을 버린다.
 *  - 목록의 순서는 '마지막으로 연 순서'다(최근에 쓴 방이 앞). 화면 칩도 이 순서로 보여 준다.
 */
object RoomLedger {

    /** 한 기기가 동시에 참여해 둘 수 있는 방 수 (서버 요청이 방 수만큼 늘어난다) */
    const val MAX_ROOMS = 5

    /** 목록에 더한다 — 이미 있으면 새 값으로 바꾸고 맨 앞으로 옮긴다 */
    fun add(existing: List<RoomEntry>, entry: RoomEntry, limit: Int = MAX_ROOMS): List<RoomEntry> {
        val code = PinLogic.normalizeCode(entry.code) ?: entry.code.trim().uppercase(Locale.US)
        if (code.isEmpty()) return existing
        val cleaned = entry.copy(code = code)
        val out = ArrayList<RoomEntry>(existing.size + 1)
        out.add(cleaned)
        for (item in existing) {
            if (item.code == code) continue
            out.add(item)
        }
        return if (out.size > limit) out.take(limit) else out
    }

    /** 목록에서 뺀다 */
    fun remove(existing: List<RoomEntry>, code: String): List<RoomEntry> =
        existing.filterNot { it.code == code }

    /**
     * 방을 나간 뒤 어느 방을 보여 줄까.
     *  - 내가 보던 방이 아니면 지금 방을 그대로
     *  - 보던 방을 나갔으면 목록의 첫 방(가장 최근에 쓴 방), 목록이 비면 ""
     */
    fun activeAfterRemove(existing: List<RoomEntry>, removedCode: String, activeCode: String): String {
        val left = remove(existing, removedCode)
        if (activeCode != removedCode) return if (left.any { it.code == activeCode }) activeCode else (left.firstOrNull()?.code ?: "")
        return left.firstOrNull()?.code ?: ""
    }

    /** 고른 방이 목록에 있을 때만 그 방으로 바꾼다 (없는 코드가 화면을 비우지 않게) */
    fun switchTo(existing: List<RoomEntry>, code: String, activeCode: String): String {
        val target = code.trim().uppercase(Locale.US)
        return if (existing.any { it.code == target }) target else activeCode
    }

    /** 그 방의 공유 모드를 바꾼 값 — 시간 제한은 지금부터 다시 센다 */
    fun withMode(existing: List<RoomEntry>, code: String, mode: ShareMode, now: Long): List<RoomEntry> =
        existing.map { item ->
            if (item.code != code) item
            else item.copy(
                shareMode = mode,
                startedAt = if (mode.isSharing) now else 0L,
                expiresAt = if (mode.isSharing) PinLogic.expiryFrom(now, mode) else 0L
            )
        }

    /**
     * 모든 방의 위치 공유를 한 번에 멈춘다 — 앱을 완전히 종료할 때 (v1.1.1).
     *
     * 방 목록(참여 중인 방)은 **그대로 둔다**. 다시 앱을 열면 방도 채팅도 약속 장소도 남아 있고,
     * 위치만 '숨김'에서 시작한다. 이미 숨김이던 방은 건드리지 않는다.
     * 이 값이 비면 [sharingCodes] 가 비고, 그것이 포그라운드 서비스를 내리는 조건이다.
     */
    fun pauseAll(existing: List<RoomEntry>): List<RoomEntry> =
        existing.map { item ->
            if (!item.shareMode.isSharing) item
            else item.copy(shareMode = ShareMode.PAUSED, startedAt = 0L, expiresAt = 0L)
        }

    /** 그 방의 방장 정보를 서버에서 받은 값으로 맞춘다 */
    fun withHost(existing: List<RoomEntry>, code: String, hostId: String, owner: Boolean = false): List<RoomEntry> =
        existing.map { item ->
            if (item.code != code) item else item.copy(hostId = hostId, owner = item.owner || owner)
        }

    /**
     * 이 방에서 이 기기가 방장인가.
     *  · 새 방: 서버의 `hostDeviceId` 와 내 기기 ID 가 같을 때만
     *  · 옛 방(hostId 없음): 그 방을 **이 기기에서 만들었을 때**만 ([RoomEntry.owner])
     */
    fun isHost(entry: RoomEntry, myDeviceId: String): Boolean {
        if (myDeviceId.isBlank()) return false
        val host = entry.hostId.trim()
        return if (host.isNotEmpty()) host == myDeviceId else entry.owner
    }

    /** 시간이 다 된 방 (공유를 스스로 멈춰야 하는 방) */
    fun expired(existing: List<RoomEntry>, now: Long): List<RoomEntry> =
        existing.filter { it.shareMode.isSharing && PinLogic.isExpired(it.expiresAt, now) }

    /** 지금 위치를 올리고 있는 방 코드들 */
    fun sharingCodes(existing: List<RoomEntry>, now: Long): List<String> =
        existing.filter { it.sharingNow(now) }.map { it.code }

    /** 방 목록에서 '그 방이 지금 공유 중인가' */
    fun modeOf(existing: List<RoomEntry>, code: String): ShareMode =
        existing.firstOrNull { it.code == code }?.shareMode ?: ShareMode.PAUSED

    // ------------------------------------------------------------------ 저장

    /**
     * 저장 문자열 — 방 목록을 `코드|방장|방장기기|만든시각|모드|시작|종료|연시각` 줄로 적는다.
     * (JSONObject 를 쓰지 않는 이유: 이 로직을 JVM 검사에서 그대로 돌리기 위해서다)
     */
    fun encode(existing: List<RoomEntry>): String = existing.joinToString("\n") { entry ->
        listOf(
            entry.code,
            if (entry.owner) "1" else "0",
            entry.hostId,
            entry.createdAt.toString(),
            entry.shareMode.id,
            entry.startedAt.toString(),
            entry.expiresAt.toString(),
            entry.openedAt.toString()
        ).joinToString("|")
    }

    /** 저장 문자열 → 목록. 깨진 줄은 조용히 버린다(업데이트 뒤에도 앱이 열려야 한다) */
    fun decode(raw: String?): List<RoomEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<RoomEntry>()
        for (line in raw.split('\n')) {
            if (line.isBlank()) continue
            val parts = line.split('|')
            if (parts.size < 7) continue
            val code = PinLogic.normalizeCode(parts[0]) ?: continue
            val createdAt = parts[3].toLongOrNull() ?: 0L
            out.add(
                RoomEntry(
                    code = code,
                    owner = parts[1] == "1",
                    hostId = parts[2],
                    createdAt = createdAt,
                    shareMode = ShareMode.fromId(parts[4]),
                    startedAt = parts[5].toLongOrNull() ?: 0L,
                    expiresAt = parts[6].toLongOrNull() ?: 0L,
                    openedAt = parts.getOrNull(7)?.toLongOrNull() ?: 0L
                )
            )
            if (out.size >= MAX_ROOMS) break
        }
        return out
    }
}
