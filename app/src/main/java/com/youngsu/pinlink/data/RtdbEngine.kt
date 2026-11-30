package com.youngsu.pinlink.data

import android.os.Handler
import android.os.Looper
import com.youngsu.pinlink.core.ChatMessage
import com.youngsu.pinlink.core.FirestoreCodec
import com.youngsu.pinlink.core.MeetingPoint
import com.youngsu.pinlink.core.Member
import com.youngsu.pinlink.core.PinLogic
import com.youngsu.pinlink.core.RadioClip
import com.youngsu.pinlink.core.RadioCodec
import com.youngsu.pinlink.core.RtdbCodec
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

/**
 * Firebase **Realtime Database**(v1.1.0) 로 방·멤버·채팅·무전을 주고받는 통로.
 *
 * 왜 바꿨나 — Firestore 의 무료 한도는 **하루 읽기 5만·쓰기 2만**이라 여러 대를 켜 두면 하루 만에
 * 차서 `429 RESOURCE_EXHAUSTED` 가 떴다(2026-11-27 실기기). RTDB 의 Spark 무료 한도는
 * **월 10GB 전송**이라 같은 사용량으로도 훨씬 여유가 있고, 초과해도 과금 없이 잠깐 막힐 뿐이다.
 *
 * 문서 모양 (모두 JSON, 값이 없으면 `null`)
 * ```
 * rooms/{code}            { code, owner, createdAt(ms), hostDeviceId, kickedIds[], meeting{lat,lng,name,by,at} }
 * rooms/{code}/members/{id}  { name, color, lat, lng, battery, sharing, speedKmh, staySince(ms), at(ms) }
 * rooms/{code}/messages/{id} { senderId, senderName, senderColor, text, createdAtMs }
 * rooms/{code}/radio/{id}    { from, name, color, sentAt, durMs, audio(base64 AAC) }
 * ```
 * 인증은 Firestore 와 같은 공개 규칙(`rooms/$code: read/write true`)을 쓴다 — 방 코드가 곧 열쇠다.
 * 데이터베이스가 없거나(404) 막히면 [onUnavailable] 로 알려 앱이 Firestore 로 돌아가게 한다.
 */
class RtdbEngine(
    private val baseUrl: String,
    private val apiKey: String = ""
) : SyncEngine {

    /** RTDB 를 쓸 수 없다는 것을 알게 됐을 때(인스턴스 없음·권한 거부) 부르는 통로 — Firestore 로 되돌린다 */
    @Volatile var onUnavailable: (() -> Unit)? = null

    override val demo: Boolean = false

    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(6)

    @Volatile private var quotaAt = 0L
    @Volatile private var quotaUntil = 0L
    @Volatile private var quotaSkips = 0

    /** 이번 실행에서 확인한 방 — 약속 장소를 찍을 때 읽기 왕복을 줄인다 */
    private val verifiedRooms: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /**
     * RTDB 가 아예 없거나 막힌 것을 확인했는가.
     * 한 번 확인되면 이후 요청은 곧바로 실패로 돌려주고(서버를 두드리지 않는다) Firestore 로 넘어간다.
     */
    @Volatile private var unavailable = false

    private fun url(path: String, query: String = ""): String =
        RtdbCodec.restUrl(baseUrl, path, apiKey, query)

    // ------------------------------------------------------------- 방 문서

    override fun createRoom(code: String, ownerName: String, hostId: String, createdAt: Long, onDone: (SyncFault?) -> Unit) {
        val body = RtdbCodec.roomJson(ownerName, createdAt, hostId)
        send("PUT room", url(RtdbCodec.roomPath(code)), "PUT", body) { fault ->
            if (fault == null) verifiedRooms.add(code)
            onDone(fault)
        }
    }

    override fun claimHost(code: String, hostId: String, onDone: (SyncFault?) -> Unit) {
        val body = "{\"hostDeviceId\":" + FirestoreCodec.jsonString(hostId.take(64)) + "}"
        send("PATCH host", url(RtdbCodec.roomPath(code)), "PATCH", body) { onDone(it) }
    }

    override fun kick(code: String, targetId: String, onDone: (SyncFault?) -> Unit) {
        pool.execute {
            val current = call("GET room (kick)", url(RtdbCodec.roomPath(code)), "GET", null)
            val kicked = if (current != null && current.ok) roomOf(code, current.body).kicked else emptyList()
            val next = PinLogic.withKicked(kicked, targetId)
            val patch = call(
                "PATCH kicked",
                url(RtdbCodec.roomPath(code)),
                "PATCH",
                RtdbCodec.kickedJson(next)
            )
            var fault: SyncFault? = when {
                patch == null -> SyncFault.offline("connection failed")
                patch.ok -> null
                else -> faultOf(patch)
            }
            // 내보낸 목록이 먼저 올라간 뒤에야 멤버를 지운다 (상대의 다음 업로드가 되살리지 않게)
            if (fault == null) {
                val deleted = call("DELETE kicked member", url(RtdbCodec.memberPath(code, targetId)), "DELETE", null)
                if (deleted == null) fault = SyncFault.offline("connection failed")
                else if (!deleted.ok && deleted.code != 404) fault = faultOf(deleted)
            }
            main.post { onDone(fault) }
        }
    }

    override fun fetchRoom(code: String, onDone: (RoomLookup) -> Unit) {
        read("GET rooms/$code", url(RtdbCodec.roomPath(code))) { reply ->
            if (reply == null) {
                onDone(RoomLookup.Failed(SyncFault.offline("no response")))
                return@read
            }
            when {
                reply.ok -> {
                    if (reply.isNull) {
                        verifiedRooms.remove(code)
                        onDone(RoomLookup.Missing)
                    } else {
                        verifiedRooms.add(code)
                        onDone(RoomLookup.Found(roomOf(code, reply.body)))
                    }
                }
                else -> onDone(RoomLookup.Failed(faultOf(reply) ?: SyncFault(SyncFailure.UNKNOWN, reply.code)))
            }
        }
    }

    override fun ensureRoom(seed: RoomSeed, onDone: (SyncFault?) -> Unit) {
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

    override fun setMeeting(seed: RoomSeed, meeting: MeetingPoint?, onDone: (SyncFault?) -> Unit) {
        ensureRoom(seed) { fault ->
            if (fault != null) {
                onDone(fault)
                return@ensureRoom
            }
            send("PATCH meeting", url(RtdbCodec.roomPath(seed.code)), "PATCH", RtdbCodec.meetingJson(meeting)) { result ->
                if (result?.failure == SyncFailure.DENIED) verifiedRooms.remove(seed.code)
                onDone(result)
            }
        }
    }

    // ------------------------------------------------------------- 멤버

    override fun upload(code: String, member: Member, onDone: (SyncFault?) -> Unit) {
        val now = System.currentTimeMillis()
        send("PUT member", url(RtdbCodec.memberPath(code, member.id)), "PUT", RtdbCodec.memberJson(member, now)) { onDone(it) }
    }

    override fun members(code: String, onDone: (List<Member>?, SyncFault?) -> Unit) {
        read("GET members", url(RtdbCodec.membersPath(code))) { reply ->
            if (reply == null) {
                onDone(null, SyncFault.offline("no response"))
                return@read
            }
            if (!reply.ok) {
                onDone(null, faultOf(reply))
                return@read
            }
            if (reply.isNull) {
                onDone(emptyList(), null)
                return@read
            }
            val json = runCatching { JSONObject(reply.body) }.getOrNull()
            val out = ArrayList<Member>()
            if (json != null) {
                val names = json.keys()
                while (names.hasNext()) {
                    val id = names.next()
                    val doc = json.optJSONObject(id) ?: continue
                    val member = memberOf(doc, id) ?: continue
                    out.add(member)
                }
            }
            onDone(out, null)
        }
    }

    override fun leave(code: String, deviceId: String) {
        pool.execute {
            runCatching { call("DELETE member", url(RtdbCodec.memberPath(code, deviceId)), "DELETE", null) }
        }
    }

    // ------------------------------------------------------------- 채팅

    override fun sendMessage(code: String, message: ChatMessage, onDone: (SyncFault?) -> Unit) {
        send("PUT chat", url(RtdbCodec.messagePath(code, message.id)), "PUT", RtdbCodec.chatJson(message)) { onDone(it) }
    }

    override fun messages(code: String, limit: Int, onDone: (List<ChatMessage>?, SyncFault?) -> Unit) {
        // 키가 '뒤집은 시각'이라 키 오름차순 = 최신 순서 — **앞에서부터(limitToFirst)** 최근 limit 건을 받는다
        read("GET chat", url(RtdbCodec.messagesPath(code), RtdbCodec.chatQuery(limit))) { reply ->
            if (reply == null) {
                onDone(null, SyncFault.offline("no response"))
                return@read
            }
            if (!reply.ok) {
                onDone(null, faultOf(reply))
                return@read
            }
            if (reply.isNull) {
                onDone(emptyList(), null)
                return@read
            }
            val json = runCatching { JSONObject(reply.body) }.getOrNull()
            val out = ArrayList<ChatMessage>()
            if (json != null) {
                val names = json.keys()
                while (names.hasNext()) {
                    val id = names.next()
                    val doc = json.optJSONObject(id) ?: continue
                    val message = chatOf(doc, id) ?: continue
                    out.add(message)
                }
            }
            // 서버가 어떤 순서로 주든 '최신이 먼저'로 맞춰 넘긴다 ([SyncEngine.messages] 약속)
            onDone(newestFirst(out), null)
        }
    }

    // ------------------------------------------------------------- 무전 (v1.1.0)

    override fun sendRadio(code: String, clip: RadioClip, onDone: (SyncFault?) -> Unit) {
        send("PUT radio", url(RtdbCodec.radioClipPath(code, clip.id)), "PUT", RtdbCodec.radioJson(clip)) { fault ->
            onDone(fault)
        }
    }

    override fun radioClips(code: String, limit: Int, onDone: (List<RadioClip>?, SyncFault?) -> Unit) {
        val query = RtdbCodec.radioQuery(limit)
        read("GET radio", url(RtdbCodec.radioPath(code), query)) { reply ->
            if (reply == null) {
                onDone(null, SyncFault.offline("no response"))
                return@read
            }
            if (!reply.ok) {
                onDone(null, faultOf(reply))
                return@read
            }
            if (reply.isNull) {
                onDone(emptyList(), null)
                return@read
            }
            val json = runCatching { JSONObject(reply.body) }.getOrNull()
            val out = ArrayList<RadioClip>()
            if (json != null) {
                val names = json.keys()
                while (names.hasNext()) {
                    val id = names.next()
                    val doc = json.optJSONObject(id) ?: continue
                    val clip = radioOf(doc, id) ?: continue
                    out.add(clip)
                }
            }
            onDone(out, null)
        }
    }

    /** 오래된 무전을 지운다 — 서버 저장소가 계속 커지지 않게 (실패해도 조용히 넘어간다) */
    override fun trimRadio(code: String, keep: Int) {
        pool.execute {
            val reply = call("GET radio keys", url(RtdbCodec.radioPath(code), "shallow=true"), "GET", null) ?: return@execute
            if (!reply.ok) return@execute
            val json = runCatching { JSONObject(reply.body) }.getOrNull() ?: return@execute
            val keys = ArrayList<String>()
            val names = json.keys()
            while (names.hasNext()) {
                val key = names.next()
                if (key == "audio" || key == "durMs") continue // shallow 가 아닌 응답이면 건너뛴다
                keys.add(key)
            }
            for (key in RadioCodec.pruneKeys(keys, keep)) {
                runCatching { call("DELETE radio", url(RtdbCodec.radioClipPath(code, key)), "DELETE", null) }
            }
        }
    }

    // ------------------------------------------------------------- HTTP

    private fun send(tag: String, url: String, method: String, body: String, onDone: (SyncFault?) -> Unit) {
        pool.execute {
            val reply = call(tag, url, method, body)
            val fault = if (reply == null) SyncFault.offline("connection failed") else faultOf(reply)
            if (reply != null && !reply.ok && reply.code == 404 && reply.body.contains("database", ignoreCase = true)) {
                markUnavailable("404 database not found")
            }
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
        /** RTDB 는 값이 없으면 본문이 `null` 이다 — 404 와 다르다 */
        val isNull: Boolean get() = body.trim() == "null"
    }

    private fun call(tag: String, url: String, method: String, body: String?): Reply? {
        val started = System.currentTimeMillis()
        val path = url.substringAfter(".firebasedatabase.app/").substringBefore("?")
        if (unavailable) return Reply(404, "{\"error\":\"rtdb unavailable\"}")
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
            if (code == 429 || code == 402) {
                val hitAt = System.currentTimeMillis()
                val cooldown = PinLogic.quotaCooldownMs(quotaAt, hitAt)
                quotaAt = hitAt
                quotaUntil = hitAt + cooldown
                quotaSkips = 0
                SyncLog.record("quota", "$code → ${cooldown / 1000}초 쿨다운")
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

    /** RTDB 오류 본문 → `Permission denied` / `Not Found.` */
    private fun errorLine(body: String): String {
        val text = body.replace("\n", " ").trim()
        return if (text.length > 160) text.take(160) else text
    }

    private fun faultOf(reply: Reply): SyncFault? {
        if (reply.ok) return null
        val reason = errorLine(reply.body)
        val denied = reason.contains("Permission denied", ignoreCase = true) ||
            reason.contains("unauthorized", ignoreCase = true)
        val failure = when {
            reply.code == 401 || (reply.code == 403 && denied) -> SyncFailure.DENIED
            reply.code == 404 -> SyncFailure.MISSING
            reply.code == 400 || reply.code == 412 -> SyncFailure.BAD_REQUEST
            reply.code == 402 || reply.code == 429 || reply.code in 500..599 -> SyncFailure.SERVER
            else -> SyncFailure.UNKNOWN
        }
        // 데이터베이스 자체가 없으면(404 + 'database' 문구) Firestore 로 돌아간다
        if (failure == SyncFailure.MISSING && reason.contains("database", ignoreCase = true)) {
            markUnavailable("404 database not found")
        }
        return SyncFault(failure, reply.code, reason)
    }

    private fun markUnavailable(reason: String) {
        if (unavailable) return
        unavailable = true
        SyncLog.record("rtdb", "Realtime Database 사용 불가($reason) — Firestore 동기화로 계속")
        val callback = onUnavailable
        main.post { callback?.invoke() }
    }

    // ------------------------------------------------------------- 읽기 도우미

    private fun roomOf(code: String, body: String): RoomInfo {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return RoomInfo(code, "", 0L, null)
        val meeting = json.optJSONObject("meeting")?.let { node ->
            val lat = node.optDouble("lat", Double.NaN)
            val lng = node.optDouble("lng", Double.NaN)
            if (!lat.isFinite() || !lng.isFinite()) null else MeetingPoint(
                lat = lat,
                lng = lng,
                name = node.optString("name"),
                by = node.optString("by"),
                updatedAt = node.optLong("at", 0L)
            )
        }
        val kicked = ArrayList<String>()
        json.optJSONArray("kickedIds")?.let { array ->
            for (i in 0 until array.length()) {
                val id = array.optString(i)
                if (id.isNotBlank()) kicked.add(id)
            }
        }
        return RoomInfo(
            code = code,
            owner = json.optString("owner"),
            createdAt = json.optLong("createdAt", 0L),
            meeting = meeting,
            hostId = json.optString("hostDeviceId"),
            kicked = kicked
        )
    }

    private fun memberOf(doc: JSONObject, id: String): Member? {
        val lat = doc.optDouble("lat", Double.NaN)
        val lng = doc.optDouble("lng", Double.NaN)
        if (!lat.isFinite() || !lng.isFinite()) return null
        val speed = PinLogic.sanitizeSpeedKmh(doc.optDouble("speedKmh", 0.0))
        val at = doc.optLong("at", 0L)
        return Member(
            id = id,
            name = doc.optString("name").ifBlank { "Guest" },
            color = doc.optString("color").ifBlank { "#E5C158" },
            lat = lat,
            lng = lng,
            battery = if (doc.has("battery")) doc.optInt("battery", -1) else -1,
            moving = PinLogic.isMovingAt(speed),
            updatedAt = at,
            sharing = doc.optBoolean("sharing", true),
            speedKmh = speed,
            staySince = doc.optLong("staySince", 0L)
        )
    }

    private fun chatOf(doc: JSONObject, id: String): ChatMessage? {
        val text = doc.optString("text")
        val createdAt = doc.optLong("createdAtMs", 0L)
        if (text.isBlank() || createdAt <= 0L) return null
        return ChatMessage(
            id = id,
            senderId = doc.optString("senderId"),
            senderName = doc.optString("senderName").ifBlank { "Guest" },
            senderColor = doc.optString("senderColor").ifBlank { "#E5C158" },
            text = text.take(PinLogic.CHAT_MAX_LENGTH),
            createdAtMs = createdAt
        )
    }

    private fun radioOf(doc: JSONObject, id: String): RadioClip? {
        val audio = doc.optString("audio")
        val from = doc.optString("from")
        val sentAt = doc.optLong("sentAt", 0L)
        if (audio.isBlank() || from.isBlank() || sentAt <= 0L) return null
        return RadioClip(
            id = id,
            from = from,
            name = doc.optString("name").ifBlank { "Guest" },
            color = doc.optString("color").ifBlank { "#E5C158" },
            sentAt = sentAt,
            durationMs = doc.optLong("durMs", 0L),
            audioBase64 = audio
        )
    }

    /** 채팅 목록을 '최신이 먼저'로 — [PinLogic.newestChatId] 와 같은 순서 규칙 */
    private fun newestFirst(list: List<ChatMessage>): List<ChatMessage> =
        list.sortedWith(compareByDescending<ChatMessage> { it.createdAtMs }.thenByDescending { it.id })

    companion object {
        private const val CONNECT_TIMEOUT_MS = 6_000
        private const val READ_TIMEOUT_MS = 10_000

        private const val QUOTA_BODY =
            "{\"error\":\"Quota exceeded — cooldown\"}"
    }
}
