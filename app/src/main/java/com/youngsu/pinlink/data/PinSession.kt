package com.youngsu.pinlink.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.youngsu.pinlink.core.ChatMessage
import com.youngsu.pinlink.core.Fix
import com.youngsu.pinlink.core.MeetingPoint
import com.youngsu.pinlink.core.Member
import com.youngsu.pinlink.core.PinLogic
import com.youngsu.pinlink.core.QuitFlow
import com.youngsu.pinlink.core.RadioClip
import com.youngsu.pinlink.core.RadioCodec
import com.youngsu.pinlink.core.RoomEntry
import com.youngsu.pinlink.core.RoomLedger
import com.youngsu.pinlink.core.RtdbCodec
import com.youngsu.pinlink.core.ShareMode
import com.youngsu.pinlink.location.ShareService
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * 앱의 상태 한 곳 — 내 프로필·**여러 방**·공유 모드·내 위치·방 멤버·약속 장소·무전.
 *
 * 화면(MainActivity)과 포그라운드 서비스(ShareService)가 같은 객체를 본다.
 *
 * v1.1.0 — **여러 방 동시 참여**
 *  · 가족방·대리방처럼 여러 방에 함께 들어 있고, 위쪽 칩으로 활성 방을 바꾼다([switchRoom]).
 *  · 방마다 자기 공유 모드·종료 시각·약속 핀·채팅·안 읽은 수·무전을 따로 가진다([RoomRuntime]).
 *  · 위치는 **공유 중인 모든 방**에 올라가고, 활성 방은 촘촘히(멤버 6초·채팅 2.5초),
 *    나머지 방은 느슨하게(멤버 30초·채팅 20초) 확인한다 — 안 읽은 배지는 그대로 살아 있다.
 *  · 방이 하나도 공유 중이 아니면 위치 요청과 서비스를 끈다(배터리·개인정보).
 *
 * 폴링·한도·위치 규칙은 v1.0.9~v1.0.11 그대로다(화면 켜짐 1초 틱, 429 쿨다운,
 * Google 융합 위치 1순위 + 기지국 튐 방지).
 */
object PinSession {

    /**
     * 안드로이드 12+ 의 '융합' 위치 제공자 이름.
     * (LocationManager.FUSED_PROVIDER 상수는 API 31 부터라, 옛 기기에서도 컴파일·실행되도록 이름으로 쓴다)
     */
    private const val FUSED_PROVIDER = "fused"

    /** Play Services 융합 위치 요청 간격 — 2.5초마다, 최소 1초 (v1.0.11) */
    private const val FUSED_INTERVAL_MS = 2_500L
    private const val FUSED_MIN_INTERVAL_MS = 1_000L
    private const val FUSED_MAX_DELAY_MS = 5_000L

    /** 활성 방이 아닌 방을 확인하는 주기 — 화면이 켜져 있을 때 / 꺼져 있을 때 */
    private const val OTHER_MEMBER_MS = 30_000L
    private const val OTHER_CHAT_MS = 20_000L
    private const val OTHER_ROOM_MS = 30_000L
    private const val OTHER_IDLE_MS = 90_000L

    /** 무전(PTT) 확인 주기 — 화면이 켜져 있을 때 2.5초, 꺼져 있으면 60초 */
    private const val RADIO_POLL_ACTIVE_MS = 2_500L
    private const val RADIO_POLL_IDLE_MS = 60_000L

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    private lateinit var app: Context
    private val prefs: AppPrefs get() = AppPrefs.get(app)
    private val engine: SyncEngine get() = Sync.engine

    /** 방 하나의 '지금' 상태 — 코드·방장·멤버·채팅·약속·무전·업로드 장부 */
    class RoomRuntime internal constructor(
        var entry: RoomEntry,
        val createdAtFallback: Long
    ) {
        var members: List<Member> = emptyList()
        var meeting: MeetingPoint? = null
        var meetingSaving = false
        var meetingPending: MeetingPoint? = null
        var meetingSeq = 0

        var messages: List<ChatMessage> = emptyList()
        var chatUnread = 0
        var lastReadMs = 0L
        var topChatId = ""
        var lastChatPollAt = 0L

        var kickedIds: List<String> = emptyList()
        var hostClaimed = false
        var onServer: Boolean? = null

        var lastUploadAt = 0L
        var lastUploadLat = 0.0
        var lastUploadLng = 0.0
        var uploadedBefore = false
        var uploadFailed = false

        var lastPollAt = 0L
        var lastRoomAt = 0L

        var radio: List<RadioClip> = emptyList()
        var lastRadioPollAt = 0L
        var fault: SyncFault? = null
        var faultAt = ""

        val createdAt: Long get() = if (entry.createdAt > 0L) entry.createdAt else createdAtFallback
    }

    private var ledger: List<RoomEntry> = emptyList()
    private val runtimes = LinkedHashMap<String, RoomRuntime>()

    @Volatile var activeCode: String = ""
        private set

    /** 참여 중인 방 목록 (최근에 연 순서) */
    val rooms: List<RoomEntry> get() = ledger

    private val active: RoomRuntime? get() = runtimes[activeCode]

    // ------------------------------------------------------------- 호환 필드

    val roomCode: String get() = activeCode

    val roomOwner: Boolean get() = active?.entry?.owner ?: false

    val roomHostId: String get() = active?.entry?.hostId.orEmpty()

    val kickedIds: List<String> get() = active?.kickedIds.orEmpty()

    /** 그 방이 서버에 있는가 (null = 아직 모름) — 설정의 진단 문구 */
    val roomOnServer: Boolean? get() = active?.onServer

    /** 그 방의 안 읽은 대화 수 (방 칩 배지) */
    fun unreadOf(code: String): Int = runtimes[code]?.chatUnread ?: 0

    val members: List<Member> get() = active?.members.orEmpty()

    val meeting: MeetingPoint? get() = active?.meeting

    val messages: List<ChatMessage> get() = active?.messages.orEmpty()

    /** 지금 보고 있는 방의 안 읽은 수 (채팅 탭·지도 버튼 배지) */
    val chatUnread: Int get() = active?.chatUnread ?: 0

    /** 모든 방의 안 읽은 수 — 하단 채팅 탭 배지(다른 방에 새 소식이 있어도 알려 준다) */
    val chatUnreadAll: Int get() = runtimes.values.sumOf { it.chatUnread }

    @Volatile var myFix: Fix? = null
        private set

    @Volatile var battery: Int = -1

    /** 방 채팅 창이 화면에 떠 있는가 */
    @Volatile var chatOpen: Boolean = false
        private set

    @Volatile var inlineChatOpen: Boolean = false
        private set

    @Volatile var uiVisible: Boolean = false
        private set

    @Volatile var busy: Boolean = false
        private set

    /** 내 이동 속도(km/h) — 2km/h 미만은 0 */
    @Volatile var mySpeedKmh: Double = 0.0
        private set

    /** 내가 이 자리에 머물기 시작한 시각(ms) */
    @Volatile var myStaySince: Long = 0L
        private set

    /** 서버에 없던 방을 이번 실행에서 되살렸는가 (한 번만 알려 주려고) */
    @Volatile private var roomRepaired = false

    /** 방장에 의해 내보내졌다는 안내를 한 번만 보여 주려고 */
    @Volatile private var kickedNotice = false

    // ---------------------------------------------------------------- 무전

    /** 무전을 쓸 수 있는가 — RTDB 로 붙어 있고 방이 있을 때만 */
    val radioAvailable: Boolean get() = Sync.isRtdb && activeCode.isNotEmpty()

    /** 무전 주고받기 상태 (녹음 중·전송 중 표시) */
    @Volatile var radioState: RadioState = RadioState.IDLE
        private set

    /** 마지막 무전 실패 사유 (화면에 한 줄) */
    @Volatile var radioFault: String = ""
        private set

    /** 받은 무전 자동 재생 — 설정에서 끌 수 있다 */
    var radioAutoPlay: Boolean
        get() = prefs.radioAutoPlay
        set(value) {
            prefs.radioAutoPlay = value
            notifyChanged()
        }

    enum class RadioState { IDLE, RECORDING, SENDING, PLAYING }

    // ------------------------------------------------------- 위치 수신 상태

    @Volatile var lastFixAt: Long = 0L
        private set

    @Volatile var lastFixProvider: String = ""
        private set

    @Volatile var lastFixAccuracy: Double = 0.0
        private set

    @Volatile var locationFixCount: Int = 0
        private set

    @Volatile var locationProviders: List<String> = emptyList()
        private set

    @Volatile var fusedActive: Boolean = false
        private set

    @Volatile var fusedNote: String = ""
        private set

    @Volatile var coarseDropCount: Int = 0
        private set

    /** 마지막 실패 — 활성 방의 실패를 화면·진단에 보여 준다 */
    val lastFault: SyncFault? get() = active?.fault ?: globalFault

    val lastFaultAt: String get() = active?.faultAt ?: globalFaultAt

    @Volatile private var globalFault: SyncFault? = null
    @Volatile private var globalFaultAt: String = ""

    /** 약속 장소를 찍은 순서 — 늦게 도착한 옛 응답이 최신 값을 덮지 않게 (방마다 따로 센다) */

    @Volatile private var lastPreciseAt = 0L
    @Volatile private var lastSeenAt = 0L
    @Volatile private var lastDropAt = 0L
    @Volatile private var lastDropAccuracy = 0.0
    @Volatile private var lastDropProvider = ""
    @Volatile private var lastDropLoggedAt = 0L
    @Volatile private var lastFixAttemptAt = 0L
    @Volatile private var fixRequestBusy = false
    @Volatile private var reregistering = false
    @Volatile private var serviceRunning = false
    @Volatile private var started = false
    @Volatile private var watchdogOn = false
    @Volatile private var fusedUnavailableLogged = false

    @Volatile private var quotaAt = 0L
    @Volatile private var quotaCooldownMs = 0L
    @Volatile private var quotaNoticeAt = 0L
    @Volatile private var quotaNotice = false
    @Volatile private var reportedHidden = false

    private var locationManager: LocationManager? = null
    private var previousFix: Fix? = null
    private var stayAnchor: Fix? = null
    private var fusedClient: FusedLocationProviderClient? = null
    private var fusedCallback: LocationCallback? = null
    private var listener: LocationListener? = null
    private val madeProviders = HashSet<String>()
    private val registered = HashSet<String>()

    private var radioPollRoom = ""

    val demo: Boolean get() = Sync.isDemo

    // ------------------------------------------------------------------ 초기화

    fun init(context: Context) {
        val fresh = context.applicationContext
        if (started && app === fresh) return
        app = fresh
        started = true
        battery = readBattery()
        SyncLog.init(app)
        // 앱을 껐다 켜도 '여기서 얼마나 있었는지'가 이어지도록 저장해 둔 기준을 읽는다
        myStaySince = prefs.staySince
        if (prefs.stayLat != 0.0 || prefs.stayLng != 0.0) {
            stayAnchor = Fix(prefs.stayLat, prefs.stayLng)
        }
        Sync.demoEngine?.anchor = DemoEngine.DEFAULT_ANCHOR
        loadRooms()
        main.post(ticker)
        main.post {
            if (ledger.isEmpty()) return@post
            // 앱을 다시 켰을 때: 공유 중이던 방이 있으면 서비스도 함께 되살린다
            expireIfNeeded()
            if (anySharing()) startService()
            for (code in ledger.map { it.code }) {
                refreshMembers(code)
                refreshRoom(code)
            }
            verifyRoom(recreate = true)
            refreshChat(full = true, code = activeCode)
        }
    }

    fun addListener(listener: () -> Unit) {
        if (listener !in listeners) listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun notifyChanged() {
        for (listener in listeners) runCatching { listener() }
    }

    /**
     * 저장된 방 목록을 읽는다. v1.1.0 이전(방 하나) 사용자는 그 방을 그대로 목록의 첫 방으로 옮긴다.
     */
    private fun loadRooms() {
        val saved = RoomLedger.decode(prefs.roomsRaw)
        if (saved.isEmpty()) {
            val legacy = prefs.roomCode
            if (legacy.isNotEmpty()) {
                val entry = RoomEntry(
                    code = legacy,
                    owner = prefs.roomOwner,
                    createdAt = prefs.roomCreatedAt,
                    shareMode = prefs.shareMode,
                    startedAt = prefs.startedAt,
                    expiresAt = prefs.expiresAt,
                    openedAt = System.currentTimeMillis()
                )
                ledger = listOf(entry)
                activeCode = legacy
                persist()
            }
        } else {
            ledger = saved
            activeCode = saved.first().code
        }
        for (entry in ledger) runtimeOf(entry)
    }

    private fun persist() {
        prefs.roomsRaw = RoomLedger.encode(ledger)
        // 옛 화면·진단 문구가 읽는 값도 활성 방 기준으로 맞춰 둔다
        val entry = active
        prefs.roomCode = activeCode
        prefs.roomOwner = entry?.entry?.owner ?: false
        prefs.roomCreatedAt = entry?.entry?.createdAt ?: 0L
        prefs.shareMode = entry?.entry?.shareMode ?: ShareMode.PAUSED
        prefs.startedAt = entry?.entry?.startedAt ?: 0L
        prefs.expiresAt = entry?.entry?.expiresAt ?: 0L
    }

    private fun runtimeOf(entry: RoomEntry): RoomRuntime =
        runtimes.getOrPut(entry.code) { RoomRuntime(entry, System.currentTimeMillis()) }.also { it.entry = entry }

    // ---------------------------------------------------------------- 내 프로필

    val myName: String get() = prefs.nickname.ifBlank { "Guest" }
    val myColor: String get() = prefs.color

    fun saveProfile(name: String, color: String) {
        prefs.nickname = name
        prefs.color = color
        notifyChanged()
    }

    // ------------------------------------------------------------------ 공유 상태

    /** 지금 보고 있는 방의 공유 모드 */
    val mode: ShareMode get() = active?.entry?.shareMode ?: ShareMode.PAUSED

    val startedAt: Long get() = active?.entry?.startedAt ?: 0L

    val expiresAt: Long get() = active?.entry?.expiresAt ?: 0L

    /** 그 방이 지금 위치를 올리고 있는가 (모드가 공유이고 시간이 남았을 때) */
    fun isSharing(code: String = activeCode): Boolean =
        ledger.firstOrNull { it.code == code }?.sharingNow(System.currentTimeMillis()) == true

    /** 활성 방이 지금 실제로 위치를 올리고 있는가 */
    fun isSharingNow(): Boolean = isSharing(activeCode)

    fun anySharing(): Boolean = ledger.any { it.sharingNow(System.currentTimeMillis()) }

    fun remainingMillis(): Long = active?.entry?.remaining(System.currentTimeMillis()) ?: 0L

    fun hasRoom(): Boolean = activeCode.isNotEmpty()

    /** 그 방의 공유 모드 (방 목록 화면) */
    fun modeOf(code: String): ShareMode = RoomLedger.modeOf(ledger, code)

    // -------------------------------------------------------------------- 방

    /**
     * 방 만들기 — 결과는 (성공 여부, 실패 사유 코드) 로 돌려준다.
     */
    fun createRoom(name: String, color: String, startSharing: Boolean, onDone: (Boolean, String?) -> Unit) {
        if (busy) return
        busy = true
        saveProfile(name, color)
        tryNewRoom(attempt = 0, startSharing = startSharing, onDone = onDone)
    }

    private fun tryNewRoom(attempt: Int, startSharing: Boolean, onDone: (Boolean, String?) -> Unit) {
        val code = PinLogic.newRoomCode()
        engine.fetchRoom(code) { lookup ->
            when (lookup) {
                is RoomLookup.Found -> {
                    if (attempt < 3) tryNewRoom(attempt + 1, startSharing, onDone)
                    else finishCreate(false, startSharing, onDone)
                }
                is RoomLookup.Failed -> {
                    noteFault("create-room", lookup.fault)
                    finishCreate(false, startSharing, onDone)
                }
                is RoomLookup.Missing -> {
                    val createdAt = System.currentTimeMillis()
                    engine.createRoom(code, myName, prefs.deviceId, createdAt) { fault ->
                        if (fault == null) {
                            enterRoom(code, owner = true, startSharing = startSharing, createdAt = createdAt)
                        } else {
                            noteFault("create-room", fault)
                        }
                        finishCreate(fault == null, startSharing, onDone)
                    }
                }
            }
        }
    }

    private fun finishCreate(ok: Boolean, startSharing: Boolean, onDone: (Boolean, String?) -> Unit) {
        busy = false
        notifyChanged()
        onDone(ok, if (ok) null else "create")
    }

    /**
     * 코드로 참여 — 이미 들어와 있는 방이면 그 방으로 전환만 한다(같은 방을 두 번 만들지 않는다).
     */
    fun joinRoom(code: String, name: String, color: String, startSharing: Boolean, onDone: (Boolean, String?) -> Unit) {
        if (busy) return
        busy = true
        saveProfile(name, color)
        val existing = ledger.firstOrNull { it.code == code }
        if (existing != null) {
            switchRoom(code)
            if (startSharing && !existing.sharingNow(System.currentTimeMillis())) applyMode(ShareMode.ALWAYS)
            busy = false
            notifyChanged()
            onDone(true, null)
            return
        }
        engine.fetchRoom(code) { lookup ->
            when (lookup) {
                is RoomLookup.Failed -> {
                    noteFault("join-room", lookup.fault)
                    busy = false
                    notifyChanged()
                    onDone(false, "network")
                }
                is RoomLookup.Missing -> {
                    if (!demo) {
                        busy = false
                        notifyChanged()
                        onDone(false, "notfound")
                    } else {
                        engine.createRoom(code, "demo", prefs.deviceId, System.currentTimeMillis()) { }
                        enterRoom(code, owner = false, startSharing = startSharing)
                        busy = false
                        notifyChanged()
                        onDone(true, null)
                    }
                }
                is RoomLookup.Found -> {
                    enterRoom(code, owner = false, startSharing = startSharing, createdAt = lookup.room.createdAt)
                    applyRoomInfo(code, lookup.room)
                    busy = false
                    notifyChanged()
                    onDone(true, null)
                }
            }
        }
    }

    /** 다른 방으로 전환 — 그 방의 채팅·약속·멤버가 그대로 이어진다 */
    fun switchRoom(code: String) {
        val target = RoomLedger.switchTo(ledger, code, activeCode)
        if (target == activeCode) return
        activeCode = target
        // 전환하면 그 방의 안 읽은 수는 화면을 보고 있으므로 0 으로 (채팅 탭을 보고 있을 때)
        if (chatOpen || inlineChatOpen) markChatSeen(target)
        ledger = ledger.map { if (it.code == target) it.copy(openedAt = System.currentTimeMillis()) else it }
        persist()
        active?.let {
            it.fault = null
            it.faultAt = ""
            it.lastChatPollAt = 0L
            it.lastPollAt = 0L
            it.lastRoomAt = 0L
        }
        // 전환한 방은 바로 한 번 새로 받아 온다 — 기다리지 않고 그 방 지도가 그려지게
        refreshMembers(target)
        refreshRoom(target)
        refreshChat(full = true, code = target)
        refreshRadio(target)
        notifyChanged()
    }

    /** 방(들) 중 하나를 나간다 — 인자를 주지 않으면 지금 보고 있는 방 */
    fun leaveRoom(code: String = activeCode, onDone: (() -> Unit)? = null) {
        if (code.isEmpty()) {
            onDone?.invoke()
            return
        }
        val next = RoomLedger.activeAfterRemove(ledger, code, activeCode)
        engine.leave(code, prefs.deviceId)
        runtimes.remove(code)
        ledger = RoomLedger.remove(ledger, code)
        activeCode = next
        if (!anySharing()) stopService()
        applyLocation()
        persist()
        active?.let {
            it.lastPollAt = 0L
            it.lastRoomAt = 0L
            it.lastChatPollAt = 0L
        }
        notifyChanged()
        onDone?.invoke()
    }

    /** 방을 만들거나 들어간 뒤 — 그 방을 활성 방으로 올린다 */
    private fun enterRoom(code: String, owner: Boolean, startSharing: Boolean, createdAt: Long = System.currentTimeMillis()) {
        val now = System.currentTimeMillis()
        val entry = RoomEntry(
            code = code,
            owner = owner,
            hostId = if (owner) prefs.deviceId else "",
            createdAt = createdAt,
            shareMode = if (startSharing) ShareMode.ALWAYS else ShareMode.PAUSED,
            startedAt = if (startSharing) now else 0L,
            expiresAt = if (startSharing) PinLogic.expiryFrom(now, ShareMode.ALWAYS) else 0L,
            openedAt = now
        )
        ledger = RoomLedger.add(ledger, entry)
        val runtime = runtimeOf(entry)
        // 새로 들어온 방은 지난 기록을 물려받지 않는다
        runtime.members = emptyList()
        runtime.meeting = null
        runtime.messages = emptyList()
        runtime.topChatId = ""
        runtime.lastReadMs = 0L
        runtime.chatUnread = 0
        runtime.lastChatPollAt = 0L
        runtime.kickedIds = emptyList()
        runtime.hostClaimed = false
        runtime.onServer = true
        runtime.lastUploadAt = 0L
        runtime.lastUploadLat = 0.0
        runtime.lastUploadLng = 0.0
        runtime.uploadedBefore = false
        runtime.radio = emptyList()
        runtime.fault = null
        runtime.faultAt = ""
        activeCode = code
        roomRepaired = false
        reportedHidden = false
        persist()
        if (startSharing) {
            applyLocation()
            startService()
            requestSingleFix("share-start")
            uploadMine(code, force = true)
        } else {
            applyLocation()
            uploadMine(code, force = true, hidden = true)
        }
        refreshMembers(code)
        refreshRoom(code)
        refreshChat(full = true, code = code)
        notifyChanged()
    }

    /**
     * 방을 만들거나 들어간 뒤 — 서버에 방 문서가 실제로 있는지 한 번 더 확인한다.
     * (여러 방을 쓰므로 활성 방뿐 아니라 모든 방을 확인한다)
     */
    fun verifyRoom(recreate: Boolean = true, onDone: ((SyncFault?, Boolean) -> Unit)? = null) {
        val code = activeCode
        if (code.isEmpty()) {
            onDone?.invoke(null, false)
            return
        }
        engine.fetchRoom(code) { lookup ->
            when (lookup) {
                is RoomLookup.Found -> {
                    runtimeOf2(code).onServer = true
                    clearFault(code)
                    applyRoomInfo(code, lookup.room)
                    onDone?.invoke(null, false)
                }
                is RoomLookup.Failed -> {
                    noteFault("room-check", lookup.fault, code)
                    onDone?.invoke(lookup.fault, false)
                }
                is RoomLookup.Missing -> {
                    val runtime = runtimeOf2(code)
                    runtime.onServer = false
                    if (!recreate) {
                        onDone?.invoke(null, false)
                        return@fetchRoom
                    }
                    SyncLog.record("room-check", "rooms/$code missing → recreate")
                    engine.ensureRoom(roomSeed(code)) { fault ->
                        if (fault == null) {
                            runtime.onServer = true
                            roomRepaired = true
                            clearFault(code)
                        } else {
                            noteFault("room-repair", fault, code)
                        }
                        notifyChanged()
                        onDone?.invoke(fault, fault == null)
                    }
                }
            }
        }
    }

    private fun runtimeOf2(code: String): RoomRuntime =
        runtimes.getOrPut(code) { RoomRuntime(RoomEntry(code), System.currentTimeMillis()) }

    fun consumeRoomRepaired(): Boolean {
        val repaired = roomRepaired
        roomRepaired = false
        return repaired
    }

    private fun roomSeed(code: String = activeCode): RoomSeed {
        val entry = ledger.firstOrNull { it.code == code }
        val createdAt = entry?.createdAt?.takeIf { it > 0L }
            ?: prefs.startedAt.takeIf { it > 0L }
            ?: System.currentTimeMillis()
        val host = entry?.hostId?.ifBlank { if (entry.owner) prefs.deviceId else "" }.orEmpty()
        return RoomSeed(code, prefs.nickname.ifBlank { myName }, createdAt, host)
    }

    private fun noteFault(where: String, fault: SyncFault, code: String = activeCode) {
        val runtime = if (code.isEmpty()) null else runtimes[code]
        if (runtime != null) {
            runtime.fault = fault
            runtime.faultAt = where
        } else {
            globalFault = fault
            globalFaultAt = where
        }
        val now = System.currentTimeMillis()
        if (fault.httpCode == 429) {
            val cooling = PinLogic.inQuotaCooldown(quotaAt, quotaCooldownMs, now)
            if (!cooling) {
                val cooldown = PinLogic.quotaCooldownMs(quotaAt, now)
                quotaAt = now
                quotaCooldownMs = cooldown
                SyncLog.record("fail · $where", fault.logText)
                SyncLog.record("quota", "${cooldown / 1000}초 동안 요청을 쉼")
                if (PinLogic.quotaNoticeDue(quotaNoticeAt, now)) {
                    quotaNoticeAt = now
                    quotaNotice = true
                }
            }
            return
        }
        SyncLog.record("fail · $where", fault.logText)
    }

    val inQuotaCooldown: Boolean
        get() = PinLogic.inQuotaCooldown(quotaAt, quotaCooldownMs, System.currentTimeMillis())

    fun consumeQuotaNotice(): Boolean {
        val noticed = quotaNotice
        quotaNotice = false
        return noticed
    }

    private fun clearFault(code: String) {
        val runtime = runtimes[code]
        if (runtime != null) {
            runtime.fault = null
            runtime.faultAt = ""
        } else {
            globalFault = null
            globalFaultAt = ""
        }
    }

    // ------------------------------------------------------- 방장·내보내기

    /** 이 활성 방의 방장 기기 ID (모르면 "") */
    val hostIdResolved: String
        get() = PinLogic.resolveHost(roomHostId, prefs.deviceId, roomOwner)

    /** 지금 이 기기가 활성 방의 방장인가 */
    val isHost: Boolean get() = PinLogic.isHost(roomHostId, prefs.deviceId, roomOwner)

    /** 그 방에서 이 기기가 방장인가 (방 목록 화면) */
    fun isHostOf(code: String): Boolean {
        val entry = ledger.firstOrNull { it.code == code } ?: return false
        return RoomLedger.isHost(entry, prefs.deviceId)
    }

    private fun applyRoomInfo(code: String, room: RoomInfo) {
        val runtime = runtimes[code] ?: return
        runtime.meeting = PinLogic.meetingAfterRefresh(runtime.meetingSaving, runtime.meetingPending, room.meeting)
        runtime.kickedIds = room.kicked
        // 방장 정보를 목록에도 반영한다
        if (room.hostId.isNotBlank() && ledger.any { it.code == code && it.hostId != room.hostId }) {
            ledger = RoomLedger.withHost(ledger, code, room.hostId)
            persist()
        }
        if (PinLogic.kickedOut(room.kicked, prefs.deviceId)) {
            onKickedOut(code)
            return
        }
        if (room.hostId.isBlank() && runtime.entry.owner && !runtime.hostClaimed) {
            runtime.hostClaimed = true
            engine.claimHost(code, prefs.deviceId) { fault ->
                if (fault == null) {
                    ledger = RoomLedger.withHost(ledger, code, prefs.deviceId)
                    persist()
                    SyncLog.record("host-claim", "rooms/$code")
                    notifyChanged()
                } else {
                    noteFault("host-claim", fault, code)
                }
            }
        }
    }

    fun kickMember(target: Member, onDone: (SyncFault?) -> Unit) {
        val code = activeCode
        if (code.isEmpty() || target.id == prefs.deviceId) {
            onDone(null)
            return
        }
        if (!isHost) {
            onDone(SyncFault(SyncFailure.DENIED, 403, "not host"))
            return
        }
        engine.kick(code, target.id) { fault ->
            val runtime = runtimes[code]
            if (fault == null && runtime != null) {
                runtime.members = runtime.members.filterNot { it.id == target.id }
                runtime.kickedIds = PinLogic.withKicked(runtime.kickedIds, target.id)
                clearFault(code)
                SyncLog.record("kick", "rooms/$code · ${target.name}")
            } else if (fault != null) {
                noteFault("kick", fault, code)
            }
            notifyChanged()
            onDone(fault)
        }
    }

    private fun onKickedOut(code: String) {
        SyncLog.record("kicked", "rooms/$code → leave")
        engine.leave(code, prefs.deviceId)
        kickedNotice = true
        leaveRoom(code)
    }

    fun consumeKickedNotice(): Boolean {
        val noticed = kickedNotice
        kickedNotice = false
        return noticed
    }

    val uiVisibleNow: Boolean get() = uiVisible

    // ------------------------------------------------------------- 공유 모드

    /** 활성 방의 공유 모드를 바꾼다 (계속/시간 제한은 서비스를 켜고, 일시정지는 끈다) */
    fun applyMode(newMode: ShareMode) = applyModeTo(activeCode, newMode)

    /** 그 방의 공유 모드만 바꾼다 — 다른 방의 공유는 그대로 */
    fun applyModeTo(code: String, newMode: ShareMode) {
        if (code.isEmpty()) return
        val now = System.currentTimeMillis()
        ledger = RoomLedger.withMode(ledger, code, newMode, now)
        runtimeOf2(code).entry = ledger.first { it.code == code }
        persist()
        if (newMode.isSharing) {
            reportedHidden = false
            startService()
            applyLocation()
            requestSingleFix("share-start")
            uploadMine(code, force = true)
        } else {
            stopServiceIfIdle()
            if (!reportedHidden) {
                uploadMine(code, force = true, hidden = true)
                reportedHidden = true
            }
        }
        runtimeOf2(code).lastUploadAt = now
        notifyChanged()
    }

    /** 시간이 다 된 방은 스스로 멈춘다 */
    private fun expireIfNeeded() {
        val now = System.currentTimeMillis()
        val expired = RoomLedger.expired(ledger, now)
        if (expired.isEmpty()) return
        for (entry in expired) {
            ledger = RoomLedger.withMode(ledger, entry.code, ShareMode.PAUSED, now)
        }
        persist()
        for (entry in expired) {
            uploadMine(entry.code, force = true, hidden = true)
        }
        stopServiceIfIdle()
        applyLocation()
        notifyChanged()
    }

    private fun stopServiceIfIdle() {
        if (!anySharing()) stopService()
    }

    // ------------------------------------------------------------------ 약속 장소

    /**
     * 활성 방의 약속 장소 저장 — 화면에는 즉시(0ms) 반영, 실패하면 되돌린다.
     */
    fun setMeeting(point: MeetingPoint?, onDone: (SyncFault?) -> Unit) {
        val code = activeCode
        if (code.isEmpty()) {
            onDone(null)
            return
        }
        val runtime = runtimeOf2(code)
        val previous = runtime.meeting
        val token = ++runtime.meetingSeq
        runtime.meetingSaving = true
        runtime.meetingPending = point
        runtime.meeting = point
        notifyChanged()
        engine.setMeeting(roomSeed(code), point) { fault ->
            if (token == runtime.meetingSeq) {
                runtime.meetingSaving = false
                runtime.meetingPending = null
                if (fault == null) clearFault(code) else {
                    runtime.meeting = previous
                    noteFault("meeting", fault, code)
                }
                notifyChanged()
            }
            onDone(fault)
        }
    }

    // -------------------------------------------------------------------- 위치

    fun onLocation(location: Location) {
        if (!location.latitude.isFinite() || !location.longitude.isFinite()) return
        if (location.latitude == 0.0 && location.longitude == 0.0) return
        onFix(
            lat = location.latitude,
            lng = location.longitude,
            speedMps = if (location.hasSpeed()) location.speed.toDouble() else null,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy.toDouble() else 0.0,
            at = if (location.time > 0L) location.time else System.currentTimeMillis(),
            provider = location.provider.orEmpty()
        )
    }

    private fun onFix(lat: Double, lng: Double, speedMps: Double?, accuracyMeters: Double, at: Long, provider: String) {
        val now = System.currentTimeMillis()
        lastSeenAt = now
        val previous = myFix
        val verdict = PinLogic.fixVerdict(
            hasFix = previous != null,
            previousAt = previous?.at ?: 0L,
            previousAccuracy = previous?.accuracyMeters ?: 0.0,
            lastPreciseAt = lastPreciseAt,
            newAt = at,
            newAccuracy = accuracyMeters,
            now = now
        )
        when (verdict) {
            PinLogic.FixVerdict.DROP_COARSE -> {
                noteCoarseDrop(accuracyMeters, provider, now)
                return
            }
            PinLogic.FixVerdict.DROP_STALE -> return
            PinLogic.FixVerdict.ACCEPT_COARSE_FIRST -> SyncLog.record(
                "gps",
                "초기 위치 ${PinLogic.accuracyLabel(accuracyMeters)} (${provider.ifBlank { "-" }}) — 정밀 위치가 잡히면 바로 바꿈"
            )
            PinLogic.FixVerdict.ACCEPT -> {}
        }
        val fix = Fix(
            lat = lat,
            lng = lng,
            speedMps = speedMps ?: 0.0,
            accuracyMeters = accuracyMeters,
            at = at
        )
        if (!fix.valid) return
        if (PinLogic.isPreciseFix(accuracyMeters)) lastPreciseAt = now
        val speedKmh = if (speedMps != null && speedMps >= 0.0) {
            PinLogic.speedKmh(speedMps)
        } else {
            PinLogic.speedKmhBetween(previousFix, fix)
        }
        previousFix = fix
        myFix = fix
        mySpeedKmh = speedKmh
        lastFixAt = now
        lastFixProvider = provider
        lastFixAccuracy = accuracyMeters
        locationFixCount++
        val nextStay = PinLogic.nextStaySince(myStaySince, stayAnchor, fix, speedKmh)
        if (nextStay != myStaySince) {
            myStaySince = nextStay
            prefs.staySince = nextStay
        }
        if (myStaySince == fix.at) {
            stayAnchor = fix
            prefs.stayLat = fix.lat
            prefs.stayLng = fix.lng
        }
        Sync.demoEngine?.anchor = fix
        notifyChanged()
        // 공유 중인 **모든 방**에 올린다 (방마다 마지막으로 올린 자리를 따로 기억한다)
        if (!inQuotaCooldown) {
            for (code in RoomLedger.sharingCodes(ledger, now)) uploadMine(code)
        }
    }

    private fun noteCoarseDrop(accuracyMeters: Double, provider: String, now: Long) {
        coarseDropCount++
        lastDropAt = now
        lastDropAccuracy = accuracyMeters
        lastDropProvider = provider
        if (lastDropLoggedAt <= 0L || now < lastDropLoggedAt || now - lastDropLoggedAt >= 30_000L) {
            lastDropLoggedAt = now
            val preciseAgo = if (lastPreciseAt > 0L) ((now - lastPreciseAt) / 1000L).coerceAtLeast(0L) else -1L
            SyncLog.record(
                "gps",
                "기지국 측정 무시 ${PinLogic.accuracyLabel(accuracyMeters)} (${provider.ifBlank { "-" }}) · " +
                    if (preciseAgo >= 0L) "정밀 위치 ${preciseAgo}초 전" else "정밀 위치 없음"
            )
            notifyChanged()
        }
    }

    private fun movingFrom(previous: Fix?, current: Fix): Boolean {
        if (current.speedMps > 0.0) return PinLogic.isMoving(current.speedMps)
        return PinLogic.isMovingBetween(previous, current)
    }

    private fun myMember(hidden: Boolean = false): Member? {
        // 숨김 전송은 마지막으로 머문 자리로도 보낼 수 있다 — 측정이 잠깐 끊긴 순간에 앱을 끝내도
        // 방에 남은 사람에게 내 핀이 '공유 중'으로 남지 않게 (v1.1.1)
        val fix = myFix ?: if (hidden) stayAnchor else null
        if (fix == null) return null
        val now = System.currentTimeMillis()
        return Member(
            id = prefs.deviceId,
            name = myName,
            color = myColor,
            lat = fix.lat,
            lng = fix.lng,
            battery = readBattery(),
            moving = movingFrom(null, fix) || PinLogic.isMovingAt(mySpeedKmh),
            updatedAt = now,
            sharing = !hidden,
            speedKmh = if (hidden) 0.0 else mySpeedKmh,
            staySince = if (myStaySince > 0L) myStaySince else now,
            mine = true
        )
    }

    /**
     * 그 방에 내 위치를 올린다. force 는 공유 시작·숨김·방 입장 같은 수동 즉시 전송에만.
     * [onDone] 은 전송을 시도하지 못했든 응답이 왔든 **한 번** 불린다 — 앱 종료가 마지막 전송을
     * 기다렸다가 화면을 닫는 데 쓴다(v1.1.1).
     */
    private fun uploadMine(
        code: String,
        force: Boolean = false,
        hidden: Boolean = false,
        onDone: (() -> Unit)? = null
    ) {
        if (code.isEmpty()) {
            onDone?.invoke()
            return
        }
        val runtime = runtimes[code]
        val entry = ledger.firstOrNull { it.code == code }
        // 숨김 전송이 아니면 그 방이 공유 중이어야 한다
        if (!hidden && entry?.sharingNow(System.currentTimeMillis()) != true) {
            onDone?.invoke()
            return
        }
        if (runtime == null) {
            onDone?.invoke()
            return
        }
        val now = System.currentTimeMillis()
        if (!force) {
            if (runtime.uploadFailed && runtime.lastUploadAt > 0L && now >= runtime.lastUploadAt &&
                now - runtime.lastUploadAt < 5_000L
            ) {
                onDone?.invoke()
                return
            }
            val every = timing
            if (!PinLogic.shouldUpload(
                    lastUploadAt = runtime.lastUploadAt,
                    lastLat = runtime.lastUploadLat,
                    lastLng = runtime.lastUploadLng,
                    uploadedBefore = runtime.uploadedBefore,
                    fix = myFix,
                    now = now,
                    uploadMeters = every.uploadMeters,
                    maxGapMs = every.uploadMs
                )
            ) {
                onDone?.invoke()
                return
            }
        }
        val member = myMember(hidden)
        if (member == null) {
            onDone?.invoke()
            return
        }
        runtime.lastUploadAt = now
        runtime.uploadedBefore = true
        engine.upload(code, member) { fault ->
            if (fault == null) {
                runtime.lastUploadLat = member.lat
                runtime.lastUploadLng = member.lng
                runtime.uploadFailed = false
                if (runtime.faultAt == "member-upload") clearFault(code)
            } else {
                runtime.uploadFailed = true
                if (!demo) noteFault("member-upload", fault, code)
            }
            notifyChanged()
            onDone?.invoke()
        }
    }

    /** 방 멤버 목록을 새로 받는다 */
    fun refreshMembers(code: String = activeCode) {
        if (code.isEmpty()) return
        val runtime = runtimes[code] ?: return
        runtime.lastPollAt = System.currentTimeMillis()
        engine.members(code) { list, fault ->
            if (list != null) {
                runtime.members = list.filter { it.id != prefs.deviceId }.sortedBy { it.name.lowercase() }
            } else if (fault != null && !demo) {
                noteFault("member-poll", fault, code)
            }
            notifyChanged()
        }
    }

    // --------------------------------------------------------------- 방 채팅

    fun refreshChat(full: Boolean = false, code: String = activeCode) {
        if (code.isEmpty()) return
        val runtime = runtimes[code] ?: return
        runtime.lastChatPollAt = System.currentTimeMillis()
        if (full || runtime.messages.isEmpty() || runtime.topChatId.isEmpty()) {
            engine.messages(code, PinLogic.CHAT_PAGE) { list, fault -> handleChat(code, list, fault) }
            return
        }
        engine.messages(code, 1) { list, fault ->
            if (fault != null) {
                if (!demo) noteFault("chat-poll", fault, code)
                return@messages
            }
            val newest = PinLogic.newestChatId(list.orEmpty())
            if (newest.isNotEmpty() && newest != runtime.topChatId) {
                engine.messages(code, PinLogic.CHAT_PAGE) { fullList, fullFault -> handleChat(code, fullList, fullFault) }
            }
        }
    }

    private fun handleChat(code: String, list: List<ChatMessage>?, fault: SyncFault?) {
        if (list != null) applyChat(code, list)
        else if (fault != null && !demo) noteFault("chat-poll", fault, code)
    }

    private fun applyChat(code: String, incoming: List<ChatMessage>) {
        val runtime = runtimes[code] ?: return
        val mine = incoming.map { it.copy(mine = it.senderId == prefs.deviceId) }
        val merged = PinLogic.mergeChat(runtime.messages, mine)
        runtime.messages = merged
        runtime.topChatId = PinLogic.newestChatId(merged).ifEmpty { runtime.topChatId }
        val looking = code == activeCode && (chatOpen || inlineChatOpen)
        if (looking) {
            runtime.lastReadMs = maxOf(runtime.lastReadMs, merged.maxOfOrNull { it.createdAtMs } ?: 0L)
            runtime.chatUnread = 0
        } else {
            runtime.chatUnread = PinLogic.unreadCount(merged, runtime.lastReadMs, prefs.deviceId)
        }
        notifyChanged()
    }

    fun setInlineChatOpen(open: Boolean) {
        if (inlineChatOpen == open) return
        inlineChatOpen = open
        if (open) {
            markChatSeen()
            active?.let { it.lastChatPollAt = 0L }
        }
        notifyChanged()
    }

    /** 지금 보이는 대화까지를 읽음으로 친다 */
    fun markChatSeen(code: String = activeCode) {
        val runtime = runtimes[code] ?: return
        val latest = runtime.messages.maxOfOrNull { it.createdAtMs } ?: return
        if (latest > runtime.lastReadMs) runtime.lastReadMs = latest
        if (runtime.chatUnread != 0) runtime.chatUnread = 0
        notifyChanged()
    }

    fun openChat() {
        chatOpen = true
        markChatSeen()
        refreshChat(full = true)
        notifyChanged()
    }

    fun closeChat() {
        chatOpen = false
        notifyChanged()
    }

    /** 메시지 보내기 — 화면에는 먼저 띄우고, 실패하면 거둔다 */
    fun sendChat(raw: String, onDone: (SyncFault?) -> Unit) {
        val code = activeCode
        val text = PinLogic.cleanChatText(raw)
        if (code.isEmpty() || text == null) {
            onDone(null)
            return
        }
        val runtime = runtimes[code] ?: return
        val now = System.currentTimeMillis()
        val message = ChatMessage(
            id = PinLogic.chatDocId(now, PinLogic.chatSuffix()),
            senderId = prefs.deviceId,
            senderName = myName,
            senderColor = myColor,
            text = text,
            createdAtMs = now,
            mine = true
        )
        runtime.messages = PinLogic.mergeChat(runtime.messages, listOf(message))
        runtime.topChatId = PinLogic.newestChatId(runtime.messages).ifEmpty { message.id }
        runtime.lastReadMs = maxOf(runtime.lastReadMs, now)
        runtime.chatUnread = 0
        notifyChanged()
        engine.sendMessage(code, message) { fault ->
            if (fault != null) {
                runtime.messages = runtime.messages.filterNot { it.id == message.id }
                runtime.topChatId = PinLogic.newestChatId(runtime.messages)
                if (!demo) noteFault("chat-send", fault, code)
                notifyChanged()
            }
            onDone(fault)
        }
    }

    // --------------------------------------------------------------- 무전 (PTT)

    /** 그 방의 최근 무전 (최신 순) */
    fun radioClips(code: String = activeCode): List<RadioClip> = runtimes[code]?.radio.orEmpty()

    private val heardClips = java.util.Collections.synchronizedSet(HashSet<String>())

    fun refreshRadio(code: String = activeCode) {
        if (code.isEmpty() || !Sync.isRtdb) return
        val runtime = runtimes[code] ?: return
        runtime.lastRadioPollAt = System.currentTimeMillis()
        engine.radioClips(code, RadioCodec.KEEP_CLIPS) { clips, fault ->
            if (clips == null) {
                if (fault != null && !demo) noteFault("radio-poll", fault, code)
                return@radioClips
            }
            val mine = clips.map { it.copy(mine = it.from == prefs.deviceId) }
            runtime.radio = RadioCodec.newestFirst(mine)
            // 들을 것 — 내 것이 아니고, 아직 안 들은 것, 10분 안에 온 것
            val fresh = RadioCodec.playable(mine, heardClips, prefs.deviceId, System.currentTimeMillis())
            notifyChanged()
            if (fresh.isNotEmpty() && radioAutoPlay && radioState == RadioState.IDLE && code == activeCode) {
                for (clip in fresh) heardClips.add(clip.id)
                Radio.play(fresh.first()) { playing ->
                    radioState = if (playing) RadioState.PLAYING else RadioState.IDLE
                    notifyChanged()
                }
            }
        }
    }

    /** 무전 버튼을 눌렀다 — 녹음 시작 */
    fun startTalking(): Boolean {
        if (!radioAvailable) {
            radioFault = "rtdb"
            notifyChanged()
            return false
        }
        val started = Radio.startRecording(app)
        if (!started) {
            radioFault = "mic"
            notifyChanged()
            return false
        }
        radioFault = ""
        radioState = RadioState.RECORDING
        notifyChanged()
        return true
    }

    /** 버튼에서 손을 뗐다 — 녹음을 마치고 방에 보낸다 */
    fun stopTalking(onDone: (Boolean) -> Unit = {}) {
        if (radioState != RadioState.RECORDING) {
            onDone(false)
            return
        }
        val code = activeCode
        val result = Radio.stopRecording() ?: run {
            radioState = RadioState.IDLE
            radioFault = "short"
            notifyChanged()
            onDone(false)
            return
        }
        if (!RadioCodec.canSend(result.durationMs, result.base64.length)) {
            radioState = RadioState.IDLE
            radioFault = if (result.durationMs < RadioCodec.MIN_CLIP_MS) "short" else "large"
            notifyChanged()
            onDone(false)
            return
        }
        val now = System.currentTimeMillis()
        val clip = RadioClip(
            id = PinLogic.chatDocId(now, PinLogic.chatSuffix()),
            from = prefs.deviceId,
            name = myName,
            color = myColor,
            sentAt = now,
            durationMs = result.durationMs,
            audioBase64 = result.base64,
            mine = true
        )
        radioState = RadioState.SENDING
        notifyChanged()
        engine.sendRadio(code, clip) { fault ->
            radioState = RadioState.IDLE
            if (fault == null) {
                heardClips.add(clip.id)
                val runtime = runtimes[code]
                if (runtime != null) runtime.radio = RadioCodec.newestFirst(listOf(clip) + runtime.radio)
                SyncLog.record("radio", "rooms/$code · ${RtdbCodec.durationLabel(clip.durationMs)}초")
                engine.trimRadio(code, RadioCodec.KEEP_CLIPS)
                radioFault = ""
            } else {
                radioFault = if (fault.reason.contains("rtdb", ignoreCase = true)) "rtdb" else "send"
                if (!demo) noteFault("radio-send", fault, code)
            }
            notifyChanged()
            onDone(fault == null)
        }
    }

    /** 무전 취소 (녹음 버리기) */
    fun cancelTalking() {
        Radio.cancelRecording()
        radioState = RadioState.IDLE
        notifyChanged()
    }

    fun stopRadioPlayback() {
        Radio.stopPlayback()
        if (radioState == RadioState.PLAYING) {
            radioState = RadioState.IDLE
            notifyChanged()
        }
    }

    // ------------------------------------------------------- 화면 검사용 통로

    /**
     * 화면 검사 도구가 **여러 방**을 채워 넣을 때만 쓴다 (서버를 부르지 않는다).
     * 방마다 다른 공유 모드를 보여 주려고 두 번째 방은 '8시간'으로 둔다.
     */
    @androidx.annotation.VisibleForTesting
    fun previewRoomsForTest(codes: List<String>, active: String, members: List<Member> = emptyList()) {
        if (codes.isEmpty()) return
        val now = System.currentTimeMillis()
        ledger = codes.mapIndexed { index, code ->
            RoomEntry(
                code = code,
                owner = index == 0,
                hostId = if (index == 0) prefs.deviceId else "peer-device",
                createdAt = now - index * 3_600_000L,
                shareMode = if (index == 0) ShareMode.ALWAYS else ShareMode.HOUR_8,
                startedAt = now,
                expiresAt = if (index == 0) 0L else PinLogic.expiryFrom(now, ShareMode.HOUR_8),
                openedAt = now - index
            )
        }
        activeCode = if (ledger.any { it.code == active }) active else ledger.first().code
        runtimes.clear()
        for (entry in ledger) {
            val runtime = RoomRuntime(entry, now)
            runtime.members = if (entry.code == activeCode) members else emptyList()
            runtime.onServer = true
            runtimes[entry.code] = runtime
        }
        persist()
        notifyChanged()
    }

    @androidx.annotation.VisibleForTesting
    fun previewMessagesForTest(items: List<ChatMessage>) {
        val code = activeCode
        val runtime = runtimes[code] ?: return
        runtime.messages = PinLogic.mergeChat(emptyList(), items.map { it.copy(mine = it.senderId == prefs.deviceId) })
        runtime.topChatId = PinLogic.newestChatId(runtime.messages)
        runtime.chatUnread = 0
        notifyChanged()
    }

    @androidx.annotation.VisibleForTesting
    fun applyRoomForTest(room: RoomInfo) = applyRoomInfo(room.code, room)

    @androidx.annotation.VisibleForTesting
    fun previewRoomForTest(hostId: String, others: List<Member>, kicked: List<String> = emptyList()) {
        val runtime = runtimes[activeCode] ?: return
        runtime.entry = runtime.entry.copy(hostId = hostId)
        ledger = ledger.map { if (it.code == activeCode) it.copy(hostId = hostId) else it }
        runtime.kickedIds = kicked
        runtime.members = others.filter { it.id != prefs.deviceId }.sortedBy { it.name.lowercase() }
        notifyChanged()
    }

    /** 방 문서에서 약속 장소를 받는다 */
    fun refreshRoom(code: String = activeCode) {
        if (code.isEmpty()) return
        val runtime = runtimes[code] ?: return
        runtime.lastRoomAt = System.currentTimeMillis()
        engine.fetchRoom(code) { lookup ->
            when (lookup) {
                is RoomLookup.Found -> applyRoomInfo(code, lookup.room)
                is RoomLookup.Missing -> if (!demo) verifyRoom(recreate = true)
                is RoomLookup.Failed -> if (!demo) noteFault("room-check", lookup.fault, code)
            }
            notifyChanged()
        }
    }

    // ------------------------------------------------------- 위치 업데이트 제어

    fun onServiceStarted() {
        serviceRunning = true
        applyLocation()
    }

    fun onServiceStopped() {
        serviceRunning = false
        applyLocation()
    }

    fun setUiVisible(visible: Boolean) {
        val wasVisible = uiVisible
        uiVisible = visible
        applyLocation()
        if (uiVisible != wasVisible) kickClock()
        if (visible && !wasVisible) refreshOnReturn()
    }

    /**
     * 앱을 켜거나 화면으로 돌아왔을 때 — 예전 자리에 멈춰 있지 않게 최신 값으로 한 번 맞춘다 (v1.1.1).
     *
     *  · 내 최신 측정을 바로 한 번 요청하고(기기 위치가 잠깐 멈춰 있던 경우 되살린다),
     *  · 공유 중인 방마다 지금 좌표를 곧바로 올리고(상대 화면도 최신),
     *  · 동료 위치·방 문서·채팅·무전을 바로 한 번 받아 온다.
     * 지도 중심은 화면([com.youngsu.pinlink.ui.MapScreen])이 '함께 보기'로 새 좌표에 맞춘다.
     */
    fun refreshOnReturn() {
        if (ledger.isEmpty()) {
            requestSingleFix("ui-resume")
            return
        }
        requestSingleFix("ui-resume")
        val now = System.currentTimeMillis()
        for (code in RoomLedger.sharingCodes(ledger, now)) {
            runtimes[code]?.lastUploadAt = 0L
            uploadMine(code, force = true)
        }
        for (code in ledger.map { it.code }) {
            refreshMembers(code)
            refreshRoom(code)
        }
        if (activeCode.isNotEmpty()) {
            refreshChat(full = true, code = activeCode)
            refreshRadio()
        }
        notifyChanged()
    }

    private fun applyLocation() {
        if (serviceRunning || uiVisible) startLocationUpdates() else stopLocationUpdates()
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun startLocationUpdates() {
        if (!hasForegroundPermission()) return
        val manager = app.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        locationManager = manager
        val made = listener ?: object : LocationListener {
            override fun onLocationChanged(location: Location) = onLocation(location)
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) { requestSingleFix("provider-on:$provider") }
            override fun onProviderDisabled(provider: String) {
                SyncLog.record("gps", "$provider 꺼짐 — 다른 제공자로 계속")
            }
        }.also { listener = it }

        startFusedUpdates()

        val fine = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val wanted = ArrayList<String>(3)
        if (fine && supports(manager, FUSED_PROVIDER)) wanted.add(FUSED_PROVIDER)
        if (fine) wanted.add(LocationManager.GPS_PROVIDER)
        wanted.add(LocationManager.NETWORK_PROVIDER)

        for (provider in wanted) {
            if (registered.contains(provider)) continue
            val every = if (provider == LocationManager.NETWORK_PROVIDER) 3_000L else 2_000L
            val ok = runCatching {
                manager.requestLocationUpdates(provider, every, 0f, made, Looper.getMainLooper())
            }.isSuccess
            if (ok) madeProviders.add(provider) else SyncLog.record("gps", "$provider 요청 실패")
        }
        registered.clear()
        registered.addAll(madeProviders)
        locationProviders = describeProviders()

        if (myFix == null) bestLastKnown(manager)?.let { onLocation(it) }
        if (registered.isEmpty() && !fusedActive) {
            SyncLog.record("gps", "걸린 제공자 없음 — 15초마다 다시 시도")
            requestSingleFix("register-failed")
        }
        startFixWatchdog()
    }

    private fun describeProviders(): List<String> {
        val out = ArrayList<String>(registered.size + 1)
        if (fusedActive) out.add("fused(gms)")
        out.addAll(registered)
        return out
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun startFusedUpdates(): Boolean {
        if (fusedCallback != null) return fusedActive
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) return false
        val status = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(app)
        }.getOrDefault(ConnectionResult.SERVICE_MISSING)
        if (status != ConnectionResult.SUCCESS) {
            fusedActive = false
            fusedNote = "gms:$status"
            SyncLog.record("gps", "융합 위치 사용 불가(gms $status) — 기기 위치로 계속")
            return false
        }
        val client = runCatching { LocationServices.getFusedLocationProviderClient(app) }.getOrNull()
        if (client == null) {
            fusedActive = false
            fusedNote = "client:null"
            SyncLog.record("gps", "융합 위치 클라이언트 없음 — 기기 위치로 계속")
            return false
        }
        val request = runCatching {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, FUSED_INTERVAL_MS)
                .setMinUpdateIntervalMillis(FUSED_MIN_INTERVAL_MS)
                .setMaxUpdateDelayMillis(FUSED_MAX_DELAY_MS)
                .setMinUpdateDistanceMeters(0f)
                .setWaitForAccurateLocation(false)
                .build()
        }.getOrNull()
        if (request == null) {
            fusedNote = "request:null"
            return false
        }
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) onLocation(location)
            }

            override fun onLocationAvailability(available: LocationAvailability) {
                if (available.isLocationAvailable) {
                    fusedUnavailableLogged = false
                } else if (!fusedUnavailableLogged) {
                    fusedUnavailableLogged = true
                    SyncLog.record("gps", "융합 측정 잠시 없음 — 기기 위치로 계속")
                }
            }
        }
        val task = runCatching {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        }.getOrNull()
        if (task == null) {
            fusedActive = false
            fusedNote = "register:null"
            SyncLog.record("gps", "융합 위치 요청 실패 — 기기 위치로 계속")
            return false
        }
        fusedClient = client
        fusedCallback = callback
        fusedActive = true
        fusedNote = "ok"
        task.addOnFailureListener { error ->
            synchronized(this) {
                if (fusedCallback === callback) {
                    fusedClient = null
                    fusedCallback = null
                }
                fusedActive = false
                fusedNote = "fail:${error.javaClass.simpleName}"
            }
            SyncLog.record("gps", "융합 위치 요청 거부(${error.javaClass.simpleName}) — 기기 위치로 계속")
            notifyChanged()
        }
        SyncLog.record("gps", "융합 위치 시작 ${FUSED_INTERVAL_MS}ms · 고정밀")
        return true
    }

    @Synchronized
    private fun stopFusedUpdates() {
        val client = fusedClient
        val callback = fusedCallback
        fusedClient = null
        fusedCallback = null
        fusedActive = false
        if (client != null && callback != null) runCatching { client.removeLocationUpdates(callback) }
    }

    @Synchronized
    private fun stopLocationUpdates() {
        stopFixWatchdog()
        stopFusedUpdates()
        val manager = locationManager
        val made = listener
        if (manager != null && made != null) runCatching { manager.removeUpdates(made) }
        madeProviders.clear()
        registered.clear()
        locationProviders = emptyList()
        listener = null
    }

    private fun supports(manager: LocationManager, provider: String): Boolean =
        runCatching { manager.allProviders?.contains(provider) == true }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private fun bestLastKnown(manager: LocationManager): Location? {
        val pairs = ArrayList<Pair<Location, Fix>>(3)
        for (provider in listOf(FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (!supports(manager, provider)) continue
            val location = runCatching { manager.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (location.latitude == 0.0 && location.longitude == 0.0) continue
            pairs.add(
                location to Fix(
                    lat = location.latitude,
                    lng = location.longitude,
                    accuracyMeters = if (location.hasAccuracy()) location.accuracy.toDouble() else 0.0,
                    at = location.time
                )
            )
        }
        val best = PinLogic.pickLastKnown(pairs.map { it.second }) ?: return null
        return pairs.firstOrNull { it.second === best }?.first
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun requestSingleFix(reason: String) {
        if (!hasForegroundPermission()) return
        val now = System.currentTimeMillis()
        if (fixRequestBusy) return
        if (lastFixAttemptAt > 0L && now >= lastFixAttemptAt && now - lastFixAttemptAt < 2_000L) return
        lastFixAttemptAt = now

        val fused = fusedClient
        if (fused != null && fusedActive) {
            val task = runCatching { fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null) }.getOrNull()
            if (task != null) {
                fixRequestBusy = true
                task.addOnSuccessListener { location: Location? ->
                    fixRequestBusy = false
                    if (location != null) onLocation(location)
                    else SyncLog.record("gps", "$reason · 융합 측정 없음")
                }
                task.addOnFailureListener { error ->
                    fixRequestBusy = false
                    SyncLog.record("gps", "$reason · 융합 요청 실패(${error.javaClass.simpleName})")
                }
                return
            }
        }

        val manager = locationManager ?: return
        val made = listener ?: return

        val fine = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val provider = when {
            fine && supports(manager, FUSED_PROVIDER) -> FUSED_PROVIDER
            fine && supports(manager, LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> LocationManager.NETWORK_PROVIDER
        }
        val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                fixRequestBusy = true
                manager.getCurrentLocation(
                    provider,
                    null,
                    ContextCompat.getMainExecutor(app)
                ) { location ->
                    fixRequestBusy = false
                    if (location != null) onLocation(location) else SyncLog.record("gps", "$reason · $provider 측정 없음")
                }
            }.isSuccess
        } else {
            runCatching { manager.requestSingleUpdate(provider, made, Looper.getMainLooper()) }.isSuccess
        }
        if (!ok) {
            fixRequestBusy = false
            SyncLog.record("gps", "$reason · $provider 단발 요청 실패")
            bestLastKnown(manager)?.let { onLocation(it) }
            reregister()
        }
    }

    @Synchronized
    private fun reregister() {
        if (reregistering) return
        reregistering = true
        try {
            stopLocationUpdates()
            startLocationUpdates()
        } finally {
            reregistering = false
        }
    }

    val coarseDropNote: String
        get() {
            if (lastDropAt <= 0L) return ""
            val ago = ((System.currentTimeMillis() - lastDropAt) / 1000L).coerceAtLeast(0L)
            return "drop: ${PinLogic.accuracyLabel(lastDropAccuracy)} ${lastDropProvider.ifBlank { "-" }} ${ago}s ago ($coarseDropCount)"
        }

    private val fixWatchdog = object : Runnable {
        override fun run() {
            if (!(serviceRunning || uiVisible)) return
            val now = System.currentTimeMillis()
            if (fixRequestBusy && lastFixAttemptAt > 0L && now - lastFixAttemptAt > 30_000L) {
                fixRequestBusy = false
            }
            if (PinLogic.fixRetryDue(maxOf(lastFixAt, lastSeenAt), lastFixAttemptAt, now)) {
                requestSingleFix("watchdog")
            }
            main.postDelayed(this, 5_000L)
        }
    }

    private fun startFixWatchdog() {
        if (watchdogOn) return
        watchdogOn = true
        main.removeCallbacks(fixWatchdog)
        main.postDelayed(fixWatchdog, 5_000L)
    }

    private fun stopFixWatchdog() {
        if (!watchdogOn) return
        watchdogOn = false
        main.removeCallbacks(fixWatchdog)
    }

    fun refreshNow(reason: String = "manual") {
        requestSingleFix(reason)
        val now = System.currentTimeMillis()
        for (code in RoomLedger.sharingCodes(ledger, now)) {
            runtimes[code]?.lastUploadAt = 0L
            uploadMine(code, force = true)
        }
        for (code in ledger.map { it.code }) {
            refreshMembers(code)
            refreshRoom(code)
        }
        notifyChanged()
    }

    val fixAgeSeconds: Long
        get() {
            val at = lastFixAt
            if (at <= 0L) return -1L
            val delta = System.currentTimeMillis() - at
            return if (delta < 0L) 0L else delta / 1000L
        }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED

    fun hasForegroundPermission(): Boolean =
        hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) || hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)

    fun hasBackgroundPermission(): Boolean =
        hasPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    fun hasMicPermission(): Boolean = hasPermission(Manifest.permission.RECORD_AUDIO)

    // ------------------------------------------------------------------ 배터리

    fun readBattery(): Int {
        val manager = app.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return -1
        return manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 } ?: -1
    }

    // -------------------------------------------------------------------- 서비스

    private fun startService() {
        runCatching {
            val intent = Intent(app, ShareService::class.java)
            ContextCompat.startForegroundService(app, intent)
        }
    }

    private fun stopService() {
        runCatching { app.stopService(Intent(app, ShareService::class.java)) }
    }

    // ------------------------------------------------------------- 앱 완전 종료

    /** 앱을 완전히 끝내는 중인가 — 늦게 도착한 응답이 서비스를 다시 살리지 않게 */
    @Volatile private var quitting = false

    /**
     * 앱을 완전히 끝낸다 (v1.1.1 — '종료' 버튼).
     *
     * 1) 모든 방의 공유를 '숨김'으로 내리고, 서버에도 한 번 알린다 — 방에 남은 사람에게 내 핀이
     *    계속 살아 있는 것처럼 보이지 않게.
     * 2) 포그라운드 서비스(알림)·위치 측정·무전 녹음/재생·주기 타이머를 모두 내린다.
     *    서비스가 완전히 내려가므로 앱을 닫은 뒤 알림이 다시 떠오르지 않는다.
     * 3) 마지막 전송이 끝나거나 1.2초가 지나면 [onDone] 을 부른다(화면·태스크 종료는 부르는 쪽이 한다).
     *
     * 방 목록은 지우지 않는다 — 다시 열면 방·채팅·약속 장소 그대로, 위치만 숨김에서 시작한다.
     */
    fun quitEverything(onDone: () -> Unit) {
        if (quitting) {
            onDone()
            return
        }
        quitting = true
        // 무엇을 내릴지는 순수 로직(QuitFlow)이 정한다 — 단위 테스트로 고정해 둔다
        val plan = QuitFlow.plan(ledger, System.currentTimeMillis())
        // 1) 무전·녹음부터 즉시 끈다 (재생 중이면 스피커가 남는다)
        if (plan.stopRadio) {
            runCatching { Radio.cancelRecording() }
            runCatching { Radio.stopPlayback() }
            radioState = RadioState.IDLE
        }
        // 2) 모든 방의 공유를 멈춘다 — 서버에 알릴 방은 plan 이 들고 있다
        ledger = QuitFlow.afterQuit(ledger)
        for (runtime in runtimes.values) {
            ledger.firstOrNull { it.code == runtime.entry.code }?.let { runtime.entry = it }
        }
        persist()
        // 3) 화면·서비스·위치·타이머를 모두 내린다
        uiVisible = false
        chatOpen = false
        inlineChatOpen = false
        if (plan.cancelTimers) main.removeCallbacks(ticker)
        if (plan.stopLocationUpdates) {
            stopFixWatchdog()
            stopLocationUpdates()
        }
        if (plan.stopService) {
            stopService()
            serviceRunning = false
        }
        if (plan.clearNotification) runCatching { ShareService.clearNotification(app) }
        notifyChanged()
        if (plan.sharingCodes.isEmpty()) {
            onDone()
            return
        }
        // 4) 서버에 '숨김'을 알린다 — 응답을 오래 기다리지 않는다(최대 1.2초)
        val remaining = AtomicInteger(plan.sharingCodes.size)
        val finished = java.util.concurrent.atomic.AtomicBoolean(false)
        val finish = {
            if (finished.compareAndSet(false, true)) onDone()
        }
        val timeout = Runnable { finish() }
        main.postDelayed(timeout, QUIT_UPLOAD_WAIT_MS)
        for (code in plan.sharingCodes) {
            uploadMine(code, force = true, hidden = true) {
                main.post {
                    if (remaining.decrementAndGet() <= 0) {
                        main.removeCallbacks(timeout)
                        finish()
                    }
                }
            }
        }
    }

    // --------------------------------------------------------------------- 주기

    private val timing: PinLogic.PollTiming
        get() = PinLogic.timing(uiVisible, chatOpen || inlineChatOpen)

    /** 종료할 때 서버에 '숨김'을 알리는 마지막 전송을 기다리는 시간 */
    private const val QUIT_UPLOAD_WAIT_MS = 1_200L

    private val ticker = object : Runnable {
        override fun run() {
            onTick()
            main.postDelayed(this, timing.tickMs)
        }
    }

    private fun kickClock() {
        for (runtime in runtimes.values) {
            runtime.lastUploadAt = 0L
            runtime.lastPollAt = 0L
            runtime.lastRoomAt = 0L
            runtime.lastChatPollAt = 0L
        }
        runtimeOf2(activeCode).lastRadioPollAt = 0L
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    private fun onTick() {
        if (ledger.isEmpty()) return
        val now = System.currentTimeMillis()
        val every = timing
        if (RoomLedger.expired(ledger, now).isNotEmpty()) {
            expireIfNeeded()
            return
        }
        if (PinLogic.inQuotaCooldown(quotaAt, quotaCooldownMs, now)) {
            notifyChanged()
            return
        }
        for (entry in ledger) {
            val runtime = runtimes[entry.code] ?: continue
            val isActive = entry.code == activeCode
            if (entry.sharingNow(now)) {
                if (isActive) {
                    if (PinLogic.isDue(runtime.lastUploadAt, now, every.uploadMs)) uploadMine(entry.code)
                    if (PinLogic.isDue(runtime.lastPollAt, now, every.memberMs)) refreshMembers(entry.code)
                    if (PinLogic.isDue(runtime.lastRoomAt, now, every.roomMs)) refreshRoom(entry.code)
                } else {
                    // 다른 방은 느슨하게 — 안 읽은 배지와 약속 핀이 살아 있으면 된다
                    val idle = if (uiVisible) OTHER_MEMBER_MS else OTHER_IDLE_MS
                    if (PinLogic.isDue(runtime.lastUploadAt, now, every.uploadMs)) uploadMine(entry.code)
                    if (PinLogic.isDue(runtime.lastPollAt, now, idle)) refreshMembers(entry.code)
                    if (PinLogic.isDue(runtime.lastRoomAt, now, idle)) refreshRoom(entry.code)
                }
            } else if (PinLogic.isDue(runtime.lastRoomAt, now, if (isActive) every.roomIdleMs else OTHER_IDLE_MS)) {
                // 위치를 숨겨 둔 방도 가끔 확인한다 — 방장이 내보냈는데 모르고 지나가지 않게
                refreshRoom(entry.code)
            }
            // 채팅은 위치 공유와 별개 — 방마다 안 읽은 수를 센다
            val chatEvery = when {
                isActive -> every.chatMs
                uiVisible -> OTHER_CHAT_MS
                else -> OTHER_IDLE_MS
            }
            if (PinLogic.isDue(runtime.lastChatPollAt, now, chatEvery)) refreshChat(code = entry.code)
        }
        // 무전은 지금 보고 있는 방만 확인한다 (2.5초)
        val activeRuntime = runtimes[activeCode]
        if (activeRuntime != null && Sync.isRtdb) {
            val radioEvery = if (uiVisible) RADIO_POLL_ACTIVE_MS else RADIO_POLL_IDLE_MS
            if (PinLogic.isDue(activeRuntime.lastRadioPollAt, now, radioEvery)) refreshRadio()
        }
        notifyChanged()
    }

    /** 설정의 진단에 보여 줄 한 줄 — 방 수·동기화 방식 */
    val syncSummary: String
        get() = buildString {
            append(if (Sync.isRtdb) "RTDB" else if (demo) "DEMO" else "FIRESTORE")
            append(" · rooms=").append(ledger.size)
            append(" sharing=").append(RoomLedger.sharingCodes(ledger, System.currentTimeMillis()).size)
        }
}
