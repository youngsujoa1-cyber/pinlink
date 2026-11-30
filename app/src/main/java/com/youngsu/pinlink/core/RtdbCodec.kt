package com.youngsu.pinlink.core

import java.util.Locale

/**
 * 무전 한 건 (v1.1.0 — 라이더용 인터넷 무전/Push-to-Talk).
 *
 * 짧게(최대 [MAX_CLIP_MS]) 녹음한 음성을 AAC 로 압축해 base64 문자열로 주고받는다.
 * 8초 · 24kbps ≈ 24KB → base64 약 32KB 라 Realtime Database 한 값으로도 넉넉하다.
 */
data class RadioClip(
    /** 서버 키 — [PinLogic.chatDocId] 와 같은 '뒤집은 시각' 형식이라 키 순서 = 최신 순서 */
    val id: String,
    val from: String,
    val name: String,
    val color: String,
    /** 녹음을 시작한 시각(ms) */
    val sentAt: Long,
    /** 길이(ms) */
    val durationMs: Long,
    /** AAC 음성 (base64) */
    val audioBase64: String,
    /** 내가 보낸 것인가 */
    val mine: Boolean = false
) {
    val valid: Boolean
        get() = id.isNotBlank() && from.isNotBlank() && audioBase64.isNotBlank() && sentAt > 0L &&
            durationMs in 1..RadioCodec.MAX_CLIP_MS && audioBase64.length <= RadioCodec.MAX_BASE64_CHARS
}

/**
 * 무전·속도 표시의 순수 로직 — 안드로이드 없이 시험한다.
 */
object RadioCodec {

    /** 한 번에 말할 수 있는 최대 길이 (초과분은 잘라 보낸다) */
    const val MAX_CLIP_MS = 15_000L

    /** 이보다 짧으면 '말한 게 없다'로 보고 보내지 않는다 (버튼만 스친 경우) */
    const val MIN_CLIP_MS = 350L

    /** base64 로 바꾼 음성의 최대 길이 — RTDB 값 크기·전송 시간을 지키는 선 */
    const val MAX_BASE64_CHARS = 640_000

    /** 방마다 서버에 남겨 두는 최근 무전 수 (넘치면 오래된 것부터 지운다) */
    const val KEEP_CLIPS = 12

    /** 이 시간이 지난 무전은 들을 필요가 없다 — 목록에서 거른다 */
    const val CLIP_TTL_MS = 10 * 60_000L

    /** [durationMs] 길이의 녹음을 보낼 수 있는가 */
    fun canSend(durationMs: Long, base64Length: Int): Boolean =
        durationMs in MIN_CLIP_MS..MAX_CLIP_MS && base64Length in 1..MAX_BASE64_CHARS

    /** 버튼을 누르고 있는 시간이 길어졌을 때 실제로 보낼 길이 (최대값으로 자른다) */
    fun clipLength(heldMs: Long, maxMs: Long = MAX_CLIP_MS): Long =
        heldMs.coerceIn(0L, maxMs)

    /**
     * 최근 무전 목록에서 [keep] 개만 남기고 지울 키.
     *
     * 키가 '뒤집은 시각'([PinLogic.chatDocId])이라 **오름차순 = 최신 순서**다.
     * 그래서 뒤쪽(오름차순 마지막)이 가장 오래된 무전 — 그쪽부터 지운다.
     */
    fun pruneKeys(allKeys: List<String>, keep: Int = KEEP_CLIPS): List<String> {
        if (allKeys.size <= keep) return emptyList()
        val sorted = allKeys.sorted()
        return if (sorted.size <= keep) emptyList() else sorted.takeLast(sorted.size - keep)
    }

    /** 재생 소리 길 — 블루투스 통화(SCO)가 있으면 그쪽, 없으면 스피커(미디어) (v1.1.1) */
    enum class Route { BLUETOOTH_VOICE, SPEAKER_MEDIA }

    /**
     * 받은 무전을 어디로 낼 것인가.
     *
     * v1.1.0 은 늘 `USAGE_VOICE_COMMUNICATION` + 통화 모드였다 — 블루투스가 없는 폰에서는
     * 소리가 **수화부(귀에 대는 작은 스피커)** 로 나가 무전이 거의 안 들렸다(실기기: "마이크랑 안 돼").
     * 이제 블루투스 통화 기기가 있을 때만 통화 쪽을 쓰고, 없으면 스피커(미디어)로 크게 낸다.
     */
    fun route(hasBluetoothVoice: Boolean): Route =
        if (hasBluetoothVoice) Route.BLUETOOTH_VOICE else Route.SPEAKER_MEDIA

    /** 지금 받아 온 무전 중 재생할 것 — 내가 보낸 것·이미 들은 것·너무 오래된 것은 뺀다 */
    fun playable(incoming: List<RadioClip>, heardIds: Set<String>, myId: String, now: Long): List<RadioClip> =
        incoming
            .filter { it.valid && !it.mine && it.from != myId }
            .filterNot { heardIds.contains(it.id) }
            .filter { now - it.sentAt <= CLIP_TTL_MS }
            .sortedBy { it.sentAt }

    /** 무전 목록을 화면용으로 — 최신이 위 */
    fun newestFirst(clips: List<RadioClip>): List<RadioClip> =
        clips.filter { it.valid }.sortedByDescending { it.sentAt }
}

/**
 * Realtime Database REST 직렬화 (v1.1.0).
 *
 * Firestore 와 달리 RTDB 는 `PATCH` 로 **보낸 키만** 바꾼다 — 약속 장소를 지울 때처럼
 * 필드를 지우려면 `null` 을 보내면 된다(RTDB 는 null 값을 받으면 그 키를 지운다).
 *
 * 경로
 *  · `rooms/{code}` — 방 문서(소유자·방장·약속 장소·내보낸 기기)
 *  · `rooms/{code}/members/{deviceId}` — 멤버 위치
 *  · `rooms/{code}/messages/{id}` — 채팅
 *  · `rooms/{code}/radio/{id}` — 무전 음성
 */
object RtdbCodec {

    /** 무료 Spark 프로젝트의 기본 데이터베이스 주소 (2026-11-29 만든 싱가포르 리전) */
    fun defaultBase(projectId: String): String =
        "https://$projectId-default-rtdb.asia-southeast1.firebasedatabase.app"

    fun roomPath(code: String): String = "rooms/$code"
    fun membersPath(code: String): String = "rooms/$code/members"
    fun memberPath(code: String, deviceId: String): String = "rooms/$code/members/$deviceId"
    fun messagesPath(code: String): String = "rooms/$code/messages"
    fun messagePath(code: String, id: String): String = "rooms/$code/messages/$id"
    fun radioPath(code: String): String = "rooms/$code/radio"
    fun radioClipPath(code: String, id: String): String = "rooms/$code/radio/$id"

    /** REST URL — `.json` 을 붙이고 키가 있으면 `?auth=` 로 넘긴다 (공개 규칙이면 키 없이도 통과) */
    fun url(base: String, path: String, apiKey: String = ""): String =
        restUrl(base, path, apiKey)

    /**
     * REST URL + 조건(`orderBy`·`limitToFirst` …).
     *
     * v1.1.0 은 조건을 그냥 `&` 로 이어 붙였다 — 키가 없어 `?auth=` 가 없으면 URL 이
     * `.../messages.json&orderBy=...` 가 되고, RTDB 는 그런 경로를 모른다며 **404 not found** 를 돌려줬다.
     * 그래서 앱은 채팅·무전 목록을 **한 번도 받아 오지 못했다**(v1.1.1 실기기: "채팅이 안 돼").
     * 이제 `?` 로 시작하고, 조건이 여럿이면 그 사이만 `&` 로 잇는다.
     */
    fun restUrl(base: String, path: String, apiKey: String = "", query: String = ""): String {
        val trimmed = base.trimEnd('/')
        val head = "$trimmed/$path.json"
        val parts = ArrayList<String>(2)
        if (apiKey.isNotBlank()) parts.add("auth=" + apiKey)
        if (query.isNotBlank()) parts.add(query.trimStart('?', '&'))
        return if (parts.isEmpty()) head else head + "?" + parts.joinToString("&")
    }

    /**
     * 키 조건 — `orderBy="$key"`.
     *
     * 채팅·무전 키는 [PinLogic.chatDocId] 의 '뒤집은 시각'이라 **오름차순 = 최신 순서**다.
     * 그래서 최근 몇 건은 `limitToLast` 가 아니라 **[limitToFirst]** 로 받아야 한다
     * (`limitToLast` 는 가장 오래된 것부터 준다 — v1.1.0 의 또 다른 실수).
     */
    fun keyQuery(firstCount: Int, max: Int): String {
        val count = firstCount.coerceIn(1, max)
        return "orderBy=" + encodeQuery("\"\$key\"") + "&limitToFirst=" + count
    }

    /** 최근 채팅 [limit] 건 — 최신이 먼저 온다 */
    fun chatQuery(limit: Int): String = keyQuery(limit, 200)

    /** 최근 무전 [limit] 건 — 최신이 먼저 온다 */
    fun radioQuery(limit: Int): String = keyQuery(limit, 50)

    private fun encodeQuery(raw: String): String = try {
        java.net.URLEncoder.encode(raw, "UTF-8")
    } catch (error: Throwable) {
        raw
    }

    // ------------------------------------------------------------- 방 문서

    /**
     * 방 문서 병합 본문 — [meeting] 이 null 이면 약속 장소 키를 지운다.
     * `createdAt` 은 밀리초 정수다(정렬·비교가 쉽고, 시계 형식 오류가 없다).
     */
    fun roomJson(owner: String, createdAt: Long, hostDeviceId: String = ""): String = buildString {
        append('{')
        var first = true
        fun field(name: String, value: String) {
            if (!first) append(',')
            first = false
            append(FirestoreCodec.jsonString(name)).append(':').append(value)
        }
        if (owner.isNotBlank()) field("owner", FirestoreCodec.jsonString(owner.take(40)))
        if (createdAt > 0L) field("createdAt", createdAt.toString())
        if (hostDeviceId.isNotBlank()) field("hostDeviceId", FirestoreCodec.jsonString(hostDeviceId.take(64)))
        append('}')
    }

    /** 약속 장소만 바꾸는 본문 — null 이면 지운다 */
    fun meetingJson(meeting: MeetingPoint?): String {
        if (meeting == null) {
            return "{\"meeting\":null}"
        }
        return "{\"meeting\":{" +
            "\"lat\":" + FirestoreCodec.numberString(meeting.lat) +
            ",\"lng\":" + FirestoreCodec.numberString(meeting.lng) +
            ",\"name\":" + FirestoreCodec.jsonString(meeting.name.take(40)) +
            ",\"by\":" + FirestoreCodec.jsonString(meeting.by.take(40)) +
            ",\"at\":" + meeting.updatedAt +
            "}}"
    }

    /** 내보낸 기기 목록 (없애면 빈 목록 → null 로 지운다) */
    fun kickedJson(ids: List<String>): String =
        if (ids.isEmpty()) "{\"kickedIds\":null}"
        else "{\"kickedIds\":[" + ids.joinToString(",") { FirestoreCodec.jsonString(it.take(64)) } + "]}"

    // ------------------------------------------------------------- 멤버

    /** 멤버 한 명의 위치 — 9개 키(이름·색·좌표·배터리·공유·속도·체류·시각) */
    fun memberJson(member: Member, at: Long): String = buildString {
        append('{')
        append("\"name\":").append(FirestoreCodec.jsonString(member.name.take(40)))
        append(",\"color\":").append(FirestoreCodec.jsonString(member.color.take(9)))
        append(",\"lat\":").append(FirestoreCodec.numberString(member.lat))
        append(",\"lng\":").append(FirestoreCodec.numberString(member.lng))
        append(",\"battery\":").append(member.battery)
        append(",\"sharing\":").append(if (member.sharing) "true" else "false")
        append(",\"speedKmh\":").append(FirestoreCodec.numberString(PinLogic.sanitizeSpeedKmh(member.speedKmh)))
        append(",\"staySince\":").append(member.staySince.takeIf { it > 0L } ?: at)
        append(",\"at\":").append(at)
        append('}')
    }

    // ------------------------------------------------------------- 채팅·무전

    fun chatJson(message: ChatMessage): String = buildString {
        append('{')
        append("\"senderId\":").append(FirestoreCodec.jsonString(message.senderId.take(64)))
        append(",\"senderName\":").append(FirestoreCodec.jsonString(message.senderName.take(40)))
        append(",\"senderColor\":").append(FirestoreCodec.jsonString(message.senderColor.take(9)))
        append(",\"text\":").append(FirestoreCodec.jsonString(message.text.take(PinLogic.CHAT_MAX_LENGTH)))
        append(",\"createdAtMs\":").append(message.createdAtMs)
        append('}')
    }

    fun radioJson(clip: RadioClip): String = buildString {
        append('{')
        append("\"from\":").append(FirestoreCodec.jsonString(clip.from.take(64)))
        append(",\"name\":").append(FirestoreCodec.jsonString(clip.name.take(40)))
        append(",\"color\":").append(FirestoreCodec.jsonString(clip.color.take(9)))
        append(",\"sentAt\":").append(clip.sentAt)
        append(",\"durMs\":").append(clip.durationMs.coerceIn(0L, RadioCodec.MAX_CLIP_MS))
        append(",\"audio\":").append(FirestoreCodec.jsonString(clip.audioBase64))
        append('}')
    }

    /** 서버 키 → 무전 ID (키에 쓸 수 없는 글자를 걸러 낸다) */
    fun safeKey(raw: String): String =
        raw.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(80)

    /** 사람이 읽는 길이 표기 — `3.2초` */
    fun durationLabel(durationMs: Long): String {
        val seconds = durationMs.coerceAtLeast(0L) / 1000.0
        return String.format(Locale.US, "%.1f", seconds)
    }
}
