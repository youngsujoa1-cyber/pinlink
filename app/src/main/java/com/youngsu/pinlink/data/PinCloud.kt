package com.youngsu.pinlink.data

import android.os.Handler
import android.os.Looper
import com.youngsu.pinlink.BuildConfig
import com.youngsu.pinlink.core.ChatMessage
import com.youngsu.pinlink.core.FirestoreCodec
import com.youngsu.pinlink.core.Fix
import com.youngsu.pinlink.core.MeetingPoint
import com.youngsu.pinlink.core.Member
import com.youngsu.pinlink.core.PinLogic
import com.youngsu.pinlink.core.RadioClip
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 방 하나의 정보 — 방장·만든 시각·약속 장소·내보낸 기기 (v1.0.7) */
data class RoomInfo(
    val code: String,
    val owner: String,
    val createdAt: Long,
    val meeting: MeetingPoint?,
    /** 방장 기기 ID — v1.0.6 이전에 만든 방은 "" (모름) */
    val hostId: String = "",
    /** 방장이 내보낸 기기 ID 목록 — 이 기기들은 규칙이 멤버 문서 쓰기를 막는다 */
    val kicked: List<String> = emptyList()
)

/** 방을 만들거나 되살릴 때 필요한 최소 정보 */
data class RoomSeed(val code: String, val owner: String, val createdAt: Long, val hostId: String = "")

/**
 * 실패한 이유. v1.0.4 까지는 모든 실패를 `false` 하나로 뭉개서 화면에
 * "서버에 연결하지 못했어요"만 떴다 — 5G 가 멀쩡해도 권한(403) 문제를 네트워크 문제로 보여 주는 바람에
 * 원인을 찾을 수 없었다. 이제는 이유를 나눠서 화면·설정의 진단에 그대로 남긴다.
 */
enum class SyncFailure {
    /** 기기·인터넷·DNS·시간 초과 — 서버에 닿지 못함 */
    OFFLINE,

    /** 서버가 거부함 (403) — 보안 규칙·잘못된 문서 모양 */
    DENIED,

    /** 문서가 없음 (404) */
    MISSING,

    /** 요청 모양이 틀림 (400·409) */
    BAD_REQUEST,

    /** 서버·할당량 문제 (429·5xx) */
    SERVER,

    UNKNOWN
}

data class SyncFault(
    val failure: SyncFailure,
    val httpCode: Int = 0,
    val reason: String = ""
) {
    /** 로그·진단에 쓰는 한 줄 (예: `DENIED 403 PERMISSION_DENIED: Missing or insufficient permissions.`) */
    val logText: String get() = "$failure $httpCode $reason".trim()

    /** 화면에 덧붙이는 짧은 사유 (예: `권한 거부(403)`) */
    fun shortText(): String = when (failure) {
        SyncFailure.OFFLINE -> if (reason.isNotBlank()) "연결 실패: $reason" else "연결 실패"
        SyncFailure.DENIED -> "권한 거부(403)"
        SyncFailure.MISSING -> "문서 없음(404)"
        SyncFailure.BAD_REQUEST -> "요청 오류($httpCode)"
        SyncFailure.SERVER -> "서버 오류($httpCode)"
        SyncFailure.UNKNOWN -> "알 수 없는 오류($httpCode)"
    }

    companion object {
        fun offline(reason: String) = SyncFault(SyncFailure.OFFLINE, 0, reason)
    }
}

/** 방 조회 결과 — '없음'과 '못 물어봄'을 구분한다 */
sealed class RoomLookup {
    data class Found(val room: RoomInfo) : RoomLookup()
    object Missing : RoomLookup()
    data class Failed(val fault: SyncFault) : RoomLookup()
}

/**
 * 방·멤버 위치를 주고받는 통로.
 * 실제 서버(Firestore REST)와 데모(친구 2명 시뮬레이션)가 같은 인터페이스를 쓴다.
 */
interface SyncEngine {

    val demo: Boolean

    fun createRoom(code: String, ownerName: String, hostId: String, createdAt: Long, onDone: (SyncFault?) -> Unit)

    /** 옛 방(hostDeviceId 없음)을 만든 기기가 자기 자신을 방장으로 한 번 등록한다 */
    fun claimHost(code: String, hostId: String, onDone: (SyncFault?) -> Unit)

    /**
     * 방장이 멤버를 내보낸다.
     *  1) `rooms/{code}.kickedIds` 에 대상을 **먼저** 더하고(규칙이 그 기기의 멤버 문서 쓰기를 막는다)
     *  2) `rooms/{code}/members/{targetId}` 를 지운다.
     * 순서가 반대면 상대 폰의 다음 업로드(8초)가 그 사이에 자기 문서를 다시 써서 방에 재등장한다.
     */
    fun kick(code: String, targetId: String, onDone: (SyncFault?) -> Unit)

    /** 없으면 Missing, 못 물어보면 Failed */
    fun fetchRoom(code: String, onDone: (RoomLookup) -> Unit)

    /** 방이 서버에 없으면 만든다(있으면 그대로 둔다). 약속 장소·멤버를 쓰기 전에 늘 부른다 */
    fun ensureRoom(seed: RoomSeed, onDone: (SyncFault?) -> Unit)

    fun upload(code: String, member: Member, onDone: (SyncFault?) -> Unit)

    /** 실패하면 list 가 null 이고 fault 가 채워진다 */
    fun members(code: String, onDone: (List<Member>?, SyncFault?) -> Unit)

    fun setMeeting(seed: RoomSeed, meeting: MeetingPoint?, onDone: (SyncFault?) -> Unit)

    /** 방 채팅 — 보낸 메시지 한 건 올리기 */
    fun sendMessage(code: String, message: ChatMessage, onDone: (SyncFault?) -> Unit)

    /** 최근 메시지 — 문서 ID 순서(최신이 먼저)로 최대 [limit] 건. 실패하면 list 가 null */
    fun messages(code: String, limit: Int, onDone: (List<ChatMessage>?, SyncFault?) -> Unit)

    fun leave(code: String, deviceId: String)

    // ------------------------------------------------------- 무전 (v1.1.0)

    /**
     * 짧은 음성 클립을 방 멤버에게 보낸다.
     * 기본 구현은 '지원하지 않음' — Firestore 로 돌아간 경우(하이브리드 폴백)에는
     * 무전이 RTDB 에만 있으므로 화면이 그 사실을 안내한다.
     */
    fun sendRadio(code: String, clip: RadioClip, onDone: (SyncFault?) -> Unit) {
        onDone(SyncFault(SyncFailure.BAD_REQUEST, 0, "radio-rtdb-only"))
    }

    /** 최근 무전 — 최신 순서 */
    fun radioClips(code: String, limit: Int, onDone: (List<RadioClip>?, SyncFault?) -> Unit) {
        onDone(emptyList(), null)
    }

    /** 오래된 무전 정리 (아무것도 하지 않는 기본 구현) */
    fun trimRadio(code: String, keep: Int) {}
}

/**
 * Firestore REST(외부 SDK 없음 — HttpURLConnection).
 *
 * 문서 모양: `rooms/{code}` + `rooms/{code}/members/{deviceId}`
 * 키는 local.properties 의 FIREBASE_API_KEY → BuildConfig 로만 들어온다.
 * 보안 규칙이 rooms 쓰기를 허용해야 실제 동기화가 된다(README 참고).
 */
class CloudEngine(private val projectId: String, private val apiKey: String) : SyncEngine {

    override val demo: Boolean = false

    private val base = "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents"
    private val main = Handler(Looper.getMainLooper())

    /**
     * 통신 스레드 (v1.0.8: 3 → 6).
     * 화면이 켜져 있을 때 멤버(6초)·방 문서(6초)·채팅(2.5초)·내 위치(움직일 때)가 함께 돌기 때문에,
     * 3개로는 느린 요청 하나가 뒤의 요청을 줄 세워 체감 지연이 커진다.
     */
    private val pool = Executors.newFixedThreadPool(6)

    /**
     * 429(일일 무료 사용량 초과) 를 받은 뒤 이 시각까지는 **서버로 요청을 보내지 않는다** (v1.0.9).
     *
     * v1.0.8 은 429 를 받아도 다음 폴링이 1~3초 뒤에 그대로 다시 나갔다 —
     * 한도가 바닥난 서버에 초당 요청을 계속 보내며 로그·전력만 썼다.
     * 이제는 쉬는 동안 요청을 만들지 않고 그 자리에서 같은 429 로 돌려준다(화면·진단 문구는 그대로).
     */
    @Volatile private var quotaAt = 0L
    @Volatile private var quotaUntil = 0L

    /** 쉬는 동안 생략한 요청 수 — 로그는 첫 번째 것만 남긴다 */
    @Volatile private var quotaSkips = 0

    /**
     * 이번 실행에서 서버에 있다고 확인한 방 (v1.0.8).
     * 약속 장소를 찍을 때마다 방 문서를 먼저 읽던 왕복 1회를 줄인다.
     * (방 문서 폴링이 3초마다 돌므로 사라진 방은 곧 알아채고, 그때는 다시 확인한다)
     */
    private val verifiedRooms: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private fun roomUrl(code: String) = "$base/rooms/$code"
    private fun membersUrl(code: String) = "$base/rooms/$code/members"
    private fun messagesUrl(code: String) = "$base/rooms/$code/messages"

    override fun createRoom(code: String, ownerName: String, hostId: String, createdAt: Long, onDone: (SyncFault?) -> Unit) {
        val body = FirestoreCodec.documentJson(FirestoreCodec.roomFields(code, ownerName, createdAt, null, hostId))
        send("PATCH rooms/$code", "${roomUrl(code)}?key=$apiKey", "PATCH", body) { onDone(it) }
    }

    override fun claimHost(code: String, hostId: String, onDone: (SyncFault?) -> Unit) {
        val fields = mapOf("hostDeviceId" to mapOf<String, Any>("stringValue" to hostId.take(64)))
        val body = FirestoreCodec.documentJson(fields)
        send("PATCH host", "${roomUrl(code)}?key=$apiKey&${FirestoreCodec.hostMaskQuery()}", "PATCH", body) { onDone(it) }
    }

    override fun kick(code: String, targetId: String, onDone: (SyncFault?) -> Unit) {
        pool.execute {
            // 1) 지금 내보낸 목록을 읽어 **합친다** (덮어쓰면 다른 방장 기기가 내보낸 사람이 풀린다)
            val current = call("GET room (kick)", "${roomUrl(code)}?key=$apiKey", "GET", null)
            val kicked = if (current != null && current.ok) roomOf(code, current.body).kicked else emptyList()
            val next = PinLogic.withKicked(kicked, targetId)
            val body = FirestoreCodec.documentJson(
                mapOf("kickedIds" to FirestoreCodec.stringArray(next))
            )
            val patch = call(
                "PATCH kicked",
                "${roomUrl(code)}?key=$apiKey&${FirestoreCodec.kickMaskQuery()}",
                "PATCH",
                body
            )
            var fault: SyncFault? = when {
                patch == null -> SyncFault.offline("connection failed")
                patch.ok -> null
                else -> faultOf(patch)
            }
            // 2) kickedIds 가 올라간 뒤에만 멤버 문서를 지운다
            if (fault == null) {
                val deleted = call("DELETE kicked member", "${membersUrl(code)}/$targetId?key=$apiKey", "DELETE", null)
                if (deleted == null) fault = SyncFault.offline("connection failed")
                else if (!deleted.ok && deleted.code != 404) fault = faultOf(deleted)
            }
            main.post { onDone(fault) }
        }
    }

    override fun fetchRoom(code: String, onDone: (RoomLookup) -> Unit) {
        read("GET rooms/$code", "${roomUrl(code)}?key=$apiKey") { reply ->
            if (reply == null) {
                onDone(RoomLookup.Failed(SyncFault.offline("no response")))
                return@read
            }
            when {
                reply.ok -> {
                    verifiedRooms.add(code)
                    onDone(RoomLookup.Found(roomOf(code, reply.body)))
                }
                reply.code == 404 -> {
                    verifiedRooms.remove(code)
                    onDone(RoomLookup.Missing)
                }
                else -> onDone(RoomLookup.Failed(faultOf(reply) ?: SyncFault(SyncFailure.UNKNOWN, reply.code)))
            }
        }
    }

    /**
     * 방 문서가 사라졌을 때 스스로 되살린다.
     *
     * 실기기에서 나온 버그: 방 문서가 서버에 없는데 앱은 prefs 의 코드를 그대로 띄웠고,
     * 그 상태에서 약속 장소를 찍으면 `PATCH rooms/{code}?updateMask=...` 가 **문서 만들기**로 처리되면서
     * 보안 규칙(`request.resource.data.code == code`)에 걸려 403 → 화면에는 "서버에 연결하지 못했어요"가 떴다.
     * 그래서 방을 쓰기 전에 늘 `code`·`owner`·`createdAt` 이 들어간 온전한 문서를 먼저 만든다.
     */
    override fun ensureRoom(seed: RoomSeed, onDone: (SyncFault?) -> Unit) {
        // 방금(3초 안에) 방이 있는 것을 확인했으면 읽기 왕복을 건너뛴다 (v1.0.8)
        if (verifiedRooms.contains(seed.code)) {
            onDone(null)
            return
        }
        fetchRoom(seed.code) { lookup ->
            when (lookup) {
                is RoomLookup.Found -> onDone(null)
                is RoomLookup.Failed -> onDone(lookup.fault)
                is RoomLookup.Missing -> {
                    SyncLog.record("room-missing", "rooms/${seed.code} → create")
                    createRoom(seed.code, seed.owner, seed.hostId, seed.createdAt) { fault ->
                        if (fault == null) SyncLog.record("room-recreated", "rooms/${seed.code}")
                        onDone(fault)
                    }
                }
            }
        }
    }

    override fun upload(code: String, member: Member, onDone: (SyncFault?) -> Unit) {
        val body = FirestoreCodec.documentJson(FirestoreCodec.memberFields(member))
        // updateMask 없이 PATCH = 문서 전체 교체 → 필드가 정확히 8개로 유지된다(보안 규칙의 size() <= 8)
        send("PATCH member", "${membersUrl(code)}/${member.id}?key=$apiKey", "PATCH", body) { onDone(it) }
    }

    override fun members(code: String, onDone: (List<Member>?, SyncFault?) -> Unit) {
        read("GET members", "${membersUrl(code)}?key=$apiKey&pageSize=50") { reply ->
            if (reply == null) {
                onDone(null, SyncFault.offline("no response"))
                return@read
            }
            if (!reply.ok) {
                // 아직 아무도 안 올린 방은 하위 컬렉션이 404 다 — 오류가 아니라 '빈 목록'
                if (reply.code == 404) onDone(emptyList(), null) else onDone(null, faultOf(reply))
                return@read
            }
            val json = runCatching { JSONObject(reply.body) }.getOrNull()
            val documents = json?.optJSONArray("documents")
            val out = ArrayList<Member>()
            if (documents != null) {
                for (i in 0 until documents.length()) {
                    val doc = documents.optJSONObject(i) ?: continue
                    val id = doc.optString("name").substringAfterLast('/')
                    val updateTime = FirestoreCodec.parseIso(doc.optString("updateTime"))
                    val member = FirestoreCodec.memberFrom(docFields(doc), id, updateTime = updateTime) ?: continue
                    out.add(member)
                }
            }
            onDone(out, null)
        }
    }

    override fun setMeeting(seed: RoomSeed, meeting: MeetingPoint?, onDone: (SyncFault?) -> Unit) {
        ensureRoom(seed) { fault ->
            if (fault != null) {
                onDone(fault)
                return@ensureRoom
            }
            // 항상 updateMask 를 붙인다 — 없으면 Firestore 가 방 문서를 통째로 교체해 owner·createdAt 이 날아간다
            if (meeting != null) {
                val fields = FirestoreCodec.roomFields(seed.code, "", 0L, meeting)
                    .filterKeys { it.startsWith("meeting") }
                val body = FirestoreCodec.documentJson(fields)
                send("PATCH 약속", "${roomUrl(seed.code)}?key=$apiKey&${FirestoreCodec.meetingMaskQuery()}", "PATCH", body) { fault ->
                    // 방이 사라졌거나 규칙이 막았으면 다음번에는 방 문서를 다시 확인하게 둔다
                    if (fault?.failure == SyncFailure.DENIED) verifiedRooms.remove(seed.code)
                    onDone(fault)
                }
            } else {
                // updateMask 에만 있고 본문에 없는 필드는 삭제된다 — 약속 장소 지우기(나머지 필드는 그대로)
                send("PATCH 약속 지움", "${roomUrl(seed.code)}?key=$apiKey&${FirestoreCodec.meetingMaskQuery()}", "PATCH", "{\"fields\":{}}") { fault ->
                    if (fault?.failure == SyncFailure.DENIED) verifiedRooms.remove(seed.code)
                    onDone(fault)
                }
            }
        }
    }

    override fun leave(code: String, deviceId: String) {
        pool.execute {
            runCatching { call("DELETE member", "${membersUrl(code)}/$deviceId?key=$apiKey", "DELETE", null) }
        }
    }

    // -------------------------------------------------------------- 방 채팅 (v1.0.6)

    /**
     * 메시지 문서는 `rooms/{code}/messages/{id}` — 5필드(senderId·senderName·senderColor·text·createdAtMs).
     * 규칙이 create 만 허용하므로 같은 ID 로 다시 보내면 403(고치기·지우기 금지).
     */
    override fun sendMessage(code: String, message: ChatMessage, onDone: (SyncFault?) -> Unit) {
        val body = FirestoreCodec.documentJson(FirestoreCodec.chatFields(message))
        send("PATCH chat", "${messagesUrl(code)}/${message.id}?key=$apiKey", "PATCH", body) { onDone(it) }
    }

    /**
     * 최근 메시지 읽기.
     * 문서 ID 가 '뒤집은 시각'으로 시작해서 **목록 순서 = 최신 순서**다(v1.0.6 실서버 확인).
     * 정렬 옵션이 있는 runQuery 는 하위 컬렉션에서 403 이라 쓰지 않는다.
     */
    override fun messages(code: String, limit: Int, onDone: (List<ChatMessage>?, SyncFault?) -> Unit) {
        read("GET chat", "${messagesUrl(code)}?key=$apiKey&pageSize=$limit") { reply ->
            if (reply == null) {
                onDone(null, SyncFault.offline("no response"))
                return@read
            }
            if (!reply.ok) {
                // 아직 대화가 없는 방은 하위 컬렉션이 404 — 오류가 아니라 '빈 대화'
                if (reply.code == 404) onDone(emptyList(), null) else onDone(null, faultOf(reply))
                return@read
            }
            val json = runCatching { JSONObject(reply.body) }.getOrNull()
            val documents = json?.optJSONArray("documents")
            val out = ArrayList<ChatMessage>()
            if (documents != null) {
                for (i in 0 until documents.length()) {
                    val doc = documents.optJSONObject(i) ?: continue
                    val id = doc.optString("name").substringAfterLast('/')
                    val message = FirestoreCodec.chatFrom(docFields(doc), id) ?: continue
                    out.add(message)
                }
            }
            onDone(out, null)
        }
    }

    // ------------------------------------------------------------- HTTP / JSON

    private fun send(tag: String, url: String, method: String, body: String, onDone: (SyncFault?) -> Unit) {
        pool.execute {
            val reply = call(tag, url, method, body)
            val fault = if (reply == null) SyncFault.offline("connection failed") else faultOf(reply)
            main.post { onDone(fault) }
        }
    }

    private fun read(tag: String, url: String, onDone: (Reply?) -> Unit) {
        pool.execute {
            val reply = call(tag, url, "GET", null)
            main.post { onDone(reply) }
        }
    }

    private data class Reply(val code: Int, val body: String) {
        val ok: Boolean get() = code in 200..299
    }

    /** 실제 요청 — 예외는 삼키지 않고 '왜 닿지 못했는지'로 바꿔서 남긴다 */
    private fun call(tag: String, url: String, method: String, body: String?): Reply? {
        val started = System.currentTimeMillis()
        val path = url.substringAfter("/documents/").substringBefore("?")
        // 429 쿨다운 — 서버에 닿지도 않고 같은 답을 돌려준다 (v1.0.9)
        if (started < quotaUntil) {
            if (quotaSkips++ == 0) {
                SyncLog.record("quota", "쿨다운 중 — 요청 생략 (${(quotaUntil - started) / 1000}초 남음)")
            }
            return Reply(429, QUOTA_BODY)
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (body != null) {
                val bytes = body.toByteArray(StandardCharsets.UTF_8)
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            }
            val code = conn.responseCode
            if (code == 429) {
                // 쿨다운을 세션에 걸어 둔다 — 다음 폴링이 바로 재시도하지 않게 (v1.0.9)
                val hitAt = System.currentTimeMillis()
                val cooldown = PinLogic.quotaCooldownMs(quotaAt, hitAt)
                quotaAt = hitAt
                quotaUntil = hitAt + cooldown
                quotaSkips = 0
                SyncLog.record("quota", "429 → ${cooldown / 1000}초 쿨다운")
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let {
                BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8)).use { r -> r.readText() }
            }.orEmpty()
            val ms = System.currentTimeMillis() - started
            SyncLog.record(tag, "$path → $code (${ms}ms)${if (code in 200..299) "" else " " + errorLine(text)}")
            Reply(code, text)
        } catch (error: Throwable) {
            val reason = when (error) {
                is SocketTimeoutException -> "timeout"
                is UnknownHostException -> "unknown host"
                else -> error.javaClass.simpleName + (error.message?.let { ": $it" } ?: "")
            }
            SyncLog.record(tag, "$path → 실패 · $reason")
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /** Firestore 오류 본문 → `PERMISSION_DENIED: Missing or insufficient permissions.` */
    private fun errorLine(body: String): String {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return body.take(120)
        val error = json.optJSONObject("error") ?: return body.take(120)
        val status = error.optString("status")
        val message = error.optString("message")
        return listOf(status, message).filter { it.isNotBlank() }.joinToString(": ").take(160)
    }

    private fun faultOf(reply: Reply): SyncFault? {
        if (reply.ok) return null
        val reason = errorLine(reply.body)
        val failure = when (reply.code) {
            403 -> SyncFailure.DENIED
            404 -> SyncFailure.MISSING
            400, 409, 412 -> SyncFailure.BAD_REQUEST
            429 -> SyncFailure.SERVER
            in 500..599 -> SyncFailure.SERVER
            else -> SyncFailure.UNKNOWN
        }
        return SyncFault(failure, reply.code, reason)
    }

    private fun roomOf(code: String, body: String): RoomInfo {
        val json = runCatching { JSONObject(body) }.getOrNull()
        val fields = json?.let { docFields(it) } ?: emptyMap()
        return RoomInfo(
            code = code,
            owner = FirestoreCodec.str(fields, "owner").orEmpty(),
            createdAt = FirestoreCodec.parseIso(FirestoreCodec.str(fields, "createdAt")),
            meeting = FirestoreCodec.meetingFrom(fields),
            hostId = FirestoreCodec.str(fields, "hostDeviceId").orEmpty(),
            kicked = FirestoreCodec.strList(fields, "kickedIds")
        )
    }

    /** Firestore 응답 문서 → (필드 → {타입: 값}) */
    private fun docFields(doc: JSONObject): com.youngsu.pinlink.core.FirestoreFields {
        val fields = doc.optJSONObject("fields") ?: return emptyMap()
        val out = HashMap<String, Map<String, Any>>()
        val names = fields.keys()
        while (names.hasNext()) {
            val name = names.next()
            val value = fields.optJSONObject(name) ?: continue
            val type = value.keys().asSequence().firstOrNull() ?: continue
            val raw: Any = when (type) {
                "integerValue" -> value.optString(type)
                "booleanValue" -> value.optBoolean(type)
                "doubleValue" -> value.optDouble(type)
                // v1.0.7 — kickedIds 처럼 문자열 배열 필드
                "arrayValue" -> {
                    val array = value.optJSONObject(type)?.optJSONArray("values")
                    val items = ArrayList<String>()
                    if (array != null) {
                        for (i in 0 until array.length()) {
                            val item = array.optJSONObject(i) ?: continue
                            val text = item.optString("stringValue")
                            if (text.isNotEmpty()) items.add(text)
                        }
                    }
                    items
                }
                else -> value.optString(type)
            }
            out[name] = mapOf(type to raw)
        }
        return out
    }

    companion object {
        /**
         * v1.0.8: 10초 → 연결 6초·응답 8초.
         * 폴링이 3초마다 도는데 한 요청이 20초씩 스레드를 붙잡으면 그 뒤 요청이 모두 늦어진다.
         * (Firestore 문서 하나를 읽고 쓰는 요청이라 8초면 충분하다)
         */
        private const val CONNECT_TIMEOUT_MS = 6_000
        private const val READ_TIMEOUT_MS = 8_000

        /** 쿨다운 중 요청에 그대로 돌려주는 답 — 서버가 준 429 와 같은 모양으로 읽한다 */
        private const val QUOTA_BODY =
            "{\"error\":{\"code\":429,\"status\":\"RESOURCE_EXHAUSTED\",\"message\":\"daily quota cooldown\"}}"
    }
}

/**
 * 데모 모드 — 서버 키가 없는 빌드에서도 지도가 살아 있게 친구 2명을 움직인다.
 *
 * 내 위치(마지막 측정값)를 기준으로 반경 200~600m 안에서 천천히 도는 두 친구를 만든다.
 * 방·약속 장소는 앱이 켜져 있는 동안 메모리에만 남는다(앱을 끄면 처음부터).
 */
class DemoEngine : SyncEngine {

    override val demo: Boolean = true

    @Volatile var anchor: Fix? = null

    private val rooms = HashMap<String, RoomInfo>()

    override fun createRoom(code: String, ownerName: String, hostId: String, createdAt: Long, onDone: (SyncFault?) -> Unit) {
        rooms[code] = RoomInfo(code, ownerName, createdAt, rooms[code]?.meeting, hostId, rooms[code]?.kicked.orEmpty())
        onDone(null)
    }

    override fun claimHost(code: String, hostId: String, onDone: (SyncFault?) -> Unit) {
        rooms[code] = rooms[code]?.copy(hostId = hostId) ?: RoomInfo(code, hostId, System.currentTimeMillis(), null, hostId)
        onDone(null)
    }

    override fun kick(code: String, targetId: String, onDone: (SyncFault?) -> Unit) {
        val room = rooms[code]
        rooms[code] = room?.copy(kicked = PinLogic.withKicked(room.kicked, targetId))
            ?: RoomInfo(code, "demo", System.currentTimeMillis(), null, kicked = listOf(targetId))
        onDone(null)
    }

    override fun fetchRoom(code: String, onDone: (RoomLookup) -> Unit) {
        val room = rooms[code]
        onDone(if (room == null) RoomLookup.Missing else RoomLookup.Found(room))
    }

    override fun ensureRoom(seed: RoomSeed, onDone: (SyncFault?) -> Unit) {
        if (rooms[seed.code] == null) {
            rooms[seed.code] = RoomInfo(seed.code, seed.owner, seed.createdAt, null)
        }
        onDone(null)
    }

    override fun upload(code: String, member: Member, onDone: (SyncFault?) -> Unit) {
        if (member.valid) anchor = Fix(member.lat, member.lng, at = member.updatedAt)
        onDone(null)
    }

    override fun members(code: String, onDone: (List<Member>?, SyncFault?) -> Unit) {
        val base = anchor ?: DEFAULT_ANCHOR
        val now = System.currentTimeMillis()
        val t = now / 1000.0
        val kicked = rooms[code]?.kicked.orEmpty()
        val out = DEMO_FRIENDS
            // 방장이 내보낸 친구는 목록에서 사라진다 — 데모에서도 내보내기 흐름이 그대로 보인다
            .filterNot { PinLogic.kickedOut(kicked, it.id) }
            .mapIndexed { index, friend ->
            val radius = 230.0 + index * 170.0
            val angle = t / (60.0 + index * 25.0) + index * PI
            val lat = base.lat + (radius * sin(angle)) / 111_320.0
            val lng = base.lng + (radius * cos(angle)) / (111_320.0 * cos(Math.toRadians(base.lat)))
            Member(
                id = friend.id,
                name = friend.name,
                color = friend.color,
                lat = lat,
                lng = lng,
                battery = friend.battery,
                moving = index == 0,
                updatedAt = now - (index * 20_000L),
                sharing = true,
                speedKmh = if (index == 0) 24.0 else 0.0
            )
        }
        onDone(out, null)
    }

    override fun setMeeting(seed: RoomSeed, meeting: MeetingPoint?, onDone: (SyncFault?) -> Unit) {
        rooms[seed.code] = rooms[seed.code]?.copy(meeting = meeting)
            ?: RoomInfo(seed.code, seed.owner, System.currentTimeMillis(), meeting, seed.hostId)
        onDone(null)
    }

    // 데모: 대화는 메모리에만 쌓인다(앱을 끄면 사라진다). 가상 친구가 대답하지는 않는다 —
    // 진짜 대화가 아니라 화면을 확인하는 용도임을 분명히 하기 위해서다.
    private val chats = HashMap<String, MutableList<ChatMessage>>()

    override fun sendMessage(code: String, message: ChatMessage, onDone: (SyncFault?) -> Unit) {
        if (message.valid) {
            chats.getOrPut(code) { ArrayList() }.add(message.copy(mine = true))
        }
        onDone(null)
    }

    override fun messages(code: String, limit: Int, onDone: (List<ChatMessage>?, SyncFault?) -> Unit) {
        val list = chats[code] ?: emptyList()
        onDone(list.sortedByDescending { it.createdAtMs }.take(limit), null)
    }

    override fun leave(code: String, deviceId: String) {
        rooms.remove(code)
        chats.remove(code)
    }

    private data class DemoFriend(val id: String, val name: String, val color: String, val battery: Int)

    companion object {
        /** 내 위치를 아직 못 받았을 때 — 서울시청 */
        val DEFAULT_ANCHOR = Fix(37.5665, 126.9780)

        private val DEMO_FRIENDS = listOf(
            DemoFriend("demo-mina", "Mina", "#FF7A59", 76),
            DemoFriend("demo-alex", "Alex", "#B776FF", 43)
        )
    }
}

/** 앱이 쓰는 통로 하나 — RTDB(기본) → Firestore(폴백) → 데모
 *
 * v1.1.0: 무료 한도가 큰 **Realtime Database** 를 기본으로 쓰고,
 * 그 데이터베이스가 없거나 막히면(404·권한) 이번 실행에서 Firestore 로 갈아탄다.
 * 키가 아예 없는 빌드는 예전처럼 데모 모드다.
 */
object Sync {

    @Volatile private var engineRef: SyncEngine? = null

    val engine: SyncEngine
        get() = engineRef ?: createEngine()

    private fun createEngine(): SyncEngine = synchronized(this) {
        engineRef ?: buildEngine().also { engineRef = it }
    }

    private fun buildEngine(): SyncEngine {
        val key = BuildConfig.FIREBASE_API_KEY
        if (key.isBlank()) return DemoEngine()
        val rtdb = BuildConfig.RTDB_URL.trim()
        if (rtdb.isEmpty()) return CloudEngine(BuildConfig.FIREBASE_PROJECT_ID, key)
        return RtdbEngine(rtdb, "").also { engine ->
            engine.onUnavailable = { switchToFirestore() }
        }
    }

    /** RTDB 를 쓸 수 없게 되었을 때 Firestore 로 되돌린다 (그 뒤로는 이번 실행 내내 Firestore) */
    private fun switchToFirestore() {
        synchronized(this) {
            if (engineRef is CloudEngine) return
            engineRef = CloudEngine(BuildConfig.FIREBASE_PROJECT_ID, BuildConfig.FIREBASE_API_KEY)
        }
    }

    val isDemo: Boolean get() = engine.demo || BuildConfig.FIREBASE_API_KEY.isBlank()

    /**
     * 화면 검사에서 가짜 통로를 끼워 넣을 때만 쓴다 (서버 없이 폴링·화면 갱신을 확인한다).
     * v1.1.1 — 채팅 폴링이 실제로 새 글을 가져오는지 검사하려고 열어 두었다.
     */
    @androidx.annotation.VisibleForTesting
    fun useEngineForTest(fake: SyncEngine, rtdb: Boolean = false) {
        engineRef = fake
        forceRtdbForTest = rtdb
    }

    /** 검사에서 가짜 통로를 걷고 다시 실제 통로를 만들게 한다 */
    @androidx.annotation.VisibleForTesting
    fun resetEngineForTest() {
        engineRef = null
        forceRtdbForTest = false
    }

    /** 검사용 — 가짜 통로를 쓸 때도 '실시간 서버'처럼 보이게 (무전 단추가 켜지는 조건) */
    @androidx.annotation.VisibleForTesting
    private var forceRtdbForTest = false

    val demoEngine: DemoEngine? get() = engine as? DemoEngine

    /** 서버에 붙어 있는가 (데모면 false) */
    val isLive: Boolean get() = !isDemo

    /** 지금 Realtime Database 로 돌고 있는가 (설정의 동기화 진단에 보여 준다) */
    val isRtdb: Boolean get() = engine is RtdbEngine || forceRtdbForTest
}
