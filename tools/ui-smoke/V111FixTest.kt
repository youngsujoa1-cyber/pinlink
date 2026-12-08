package com.youngsu.pinlink

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.media.MediaRecorder
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import com.youngsu.pinlink.core.ChatMessage
import com.youngsu.pinlink.core.MeetingPoint
import com.youngsu.pinlink.core.Member
import com.youngsu.pinlink.core.PinLogic
import com.youngsu.pinlink.core.RadioClip
import com.youngsu.pinlink.core.ShareMode
import com.youngsu.pinlink.data.AppPrefs
import com.youngsu.pinlink.data.PinSession
import com.youngsu.pinlink.data.Radio
import com.youngsu.pinlink.data.RoomInfo
import com.youngsu.pinlink.data.RoomLookup
import com.youngsu.pinlink.data.RoomSeed
import com.youngsu.pinlink.data.Sync
import com.youngsu.pinlink.data.SyncEngine
import com.youngsu.pinlink.data.SyncFault
import com.youngsu.pinlink.ui.MainActivity
import com.youngsu.pinlink.ui.MapChatPanel
import com.youngsu.pinlink.ui.widget.HybridMapView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * v1.1.1 실기기 제보 3건의 회귀 검사 (2026-11-30).
 *
 *  1. **방 채팅이 안 됨 / "첫 글도 안 가던데"** — 새 글 확인 쿼리(`limitToLast`)와
 *     조건을 `&` 로 이은 주소 때문에 서버에서 목록을 한 번도 받아 오지 못했다.
 *     여기서는 가짜 통로로 **폴링 → 새 글 반영 → 지도 아래 채팅창**까지 이어지는 길을 본다.
 *  2. **무전 마이크가 안 됨** — 녹음 입력이 통화 전용이었다. 이제 `MIC` 를 먼저 쓴다.
 *     권한이 없을 때 버튼 상태가 꼬이지 않는지도 본다.
 *  3. **앱을 켜면 예전 자리에 멈춰 있음** — 돌아오면 최신 위치로, 나와 상대방이 모두 보이게 맞춘다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V111FixTest {

    // ------------------------------------------------------------- 가짜 서버

    /**
     * 가짜 통로로 검사를 돌리고, 끝나면 걷어 낸다 — 같은 JVM 을 쓰는 다른 검사 파일이
     * 실제 통로(RTDB)를 그대로 쓰게 하기 위해서다.
     */
    private fun withFakeEngine(fake: FakeEngine, block: () -> Unit) {
        Sync.useEngineForTest(fake)
        try {
            block()
        } finally {
            Sync.resetEngineForTest()
        }
    }

    /** 서버 없이 방·멤버·채팅을 흉내 내는 통로 — 앱이 부르는 순서를 그대로 센다 */
    private class FakeEngine : SyncEngine {
        override val demo: Boolean = false

        val chat = ArrayList<ChatMessage>()
        var peers: List<Member> = emptyList()

        /** 최근 몇 건인지 확인하는 조회(`messages(1)`) 횟수 */
        var peeks = 0

        /** 전체 목록 조회(`messages(40)`) 횟수 */
        var pulls = 0

        override fun createRoom(code: String, ownerName: String, hostId: String, createdAt: Long, onDone: (SyncFault?) -> Unit) =
            onDone(null)

        override fun claimHost(code: String, hostId: String, onDone: (SyncFault?) -> Unit) = onDone(null)

        override fun kick(code: String, targetId: String, onDone: (SyncFault?) -> Unit) = onDone(null)

        override fun fetchRoom(code: String, onDone: (RoomLookup) -> Unit) =
            onDone(RoomLookup.Found(RoomInfo(code, "영수", 1L, null as MeetingPoint?, "dev-self")))

        override fun ensureRoom(seed: RoomSeed, onDone: (SyncFault?) -> Unit) = onDone(null)

        override fun upload(code: String, member: Member, onDone: (SyncFault?) -> Unit) = onDone(null)

        override fun members(code: String, onDone: (List<Member>?, SyncFault?) -> Unit) = onDone(peers, null)

        override fun setMeeting(seed: RoomSeed, meeting: MeetingPoint?, onDone: (SyncFault?) -> Unit) = onDone(null)

        override fun sendMessage(code: String, message: ChatMessage, onDone: (SyncFault?) -> Unit) {
            chat.add(message)
            onDone(null)
        }

        override fun messages(code: String, limit: Int, onDone: (List<ChatMessage>?, SyncFault?) -> Unit) {
            if (limit <= 1) peeks++ else pulls++
            // 실제 RTDB 와 같은 모양 — 최신이 먼저
            val sorted = chat.sortedWith(
                compareByDescending<ChatMessage> { it.createdAtMs }.thenByDescending { it.id }
            )
            onDone(sorted.take(limit), null)
        }

        override fun leave(code: String, deviceId: String) {}

        override fun sendRadio(code: String, clip: RadioClip, onDone: (SyncFault?) -> Unit) = onDone(null)
    }

    // ------------------------------------------------------------- 도우미

    private fun find(root: View, predicate: (View) -> Boolean): View? {
        if (predicate(root)) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) find(root.getChildAt(i), predicate)?.let { return it }
        }
        return null
    }

    private fun texts(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView && v.visibility == View.VISIBLE) out += v.text?.toString().orEmpty()
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun layout(activity: MainActivity) {
        val root = activity.window.decorView
        repeat(3) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, 1080, 2340)
            ShadowLooper.idleMainLooper()
        }
    }

    private fun prepareRoom(app: android.app.Application, code: String) {
        val prefs = AppPrefs.get(app)
        prefs.languageOnboarded = true
        prefs.nickname = "영수"
        prefs.roomsRaw = ""
        prefs.roomCode = code
        prefs.roomOwner = true
        prefs.shareMode = ShareMode.PAUSED
        prefs.startedAt = 0L
        prefs.expiresAt = 0L
    }

    /**
     * 검사들이 PinSession 하나를 함께 쓴다 — 앞 검사(다른 파일 포함)가 남긴 측정보다
     * **항상 새 측정**이 되도록 시각을 크게 앞으로 밀어 준다(기기에서는 언제나 '지금'이다).
     */
    private fun nextFixTime(): Long = CLOCK.addAndGet(600_000L)

    private fun fix(lat: Double, lng: Double, at: Long): Location = Location("gps").apply {
        latitude = lat
        longitude = lng
        time = at
        accuracy = 8f
    }

    private fun message(id: String, text: String, at: Long, mine: Boolean = false): ChatMessage =
        ChatMessage(
            id = PinLogic.chatDocId(at, id),
            senderId = if (mine) AppPrefs.get(RuntimeEnvironment.getApplication()).deviceId else "dev-peer",
            senderName = if (mine) "영수" else "홍",
            senderColor = "#FF2E63",
            text = text,
            createdAtMs = at,
            mine = mine
        )

    private fun member(id: String, name: String, lat: Double, lng: Double, at: Long) = Member(
        id = id,
        name = name,
        color = "#FF2E63",
        lat = lat,
        lng = lng,
        battery = 70,
        moving = true,
        updatedAt = at,
        sharing = true
    )

    // ------------------------------------------- 1) 방 채팅 — 폴링이 새 글을 가져오는가

    @Test
    fun chatPollingPicksUpNewMessages() {
        val app = RuntimeEnvironment.getApplication()
        val fake = FakeEngine()
        prepareRoom(app, "CHAT11")

        withFakeEngine(fake) {
            val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            assertEquals("방이 있어야 한다", "CHAT11", PinSession.roomCode)

            val base = System.currentTimeMillis() - 60_000L
            fake.chat += message("AAAAAA", "첫 글", base)
            fake.chat += message("BBBBBB", "두 번째", base + 5_000L)

            // 앱을 켤 때 받아 오는 첫 목록(전체 40건)
            PinSession.refreshChat(full = true)
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            assertEquals("처음에 두 글을 받아 온다", 2, PinSession.messages.size)
            assertEquals("가장 최근 글이 맨 뒤", "두 번째", PinSession.messages.last().text)
            assertEquals(
                "가장 최근 글 ID 를 기억한다",
                PinSession.messages.last().id,
                PinLogic.newestChatId(PinSession.messages)
            )

            // 새 글이 없을 때 — 최근 1건만 확인하고 전체를 다시 받지는 않는다
            val pullsBefore = fake.pulls
            val peeksBefore = fake.peeks
            PinSession.refreshChat()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            assertTrue("확인은 1건만", fake.peeks > peeksBefore)
            assertEquals("새 글이 없으면 전체를 다시 받지 않는다", pullsBefore, fake.pulls)

            // 상대가 한 마디 더 — 다음 확인에서 새 글을 알아채고 전체를 다시 받아 온다
            fake.chat += message("CCCCCC", "세 번째야", base + 9_000L)
            PinSession.refreshChat()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            assertEquals("새 글이 들어오면 전체를 다시 받는다", pullsBefore + 1, fake.pulls)
            assertEquals("글이 셋이 된다", 3, PinSession.messages.size)
            assertEquals("가장 최근 글", "세 번째야", PinSession.messages.last().text)

            // 지도 아래 채팅창에도 곧바로 보인다 (지도 화면에서 바로 답장할 수 있게)
            // v1.1.4 — 채팅창은 채팅 버튼을 눌러야 열린다
            val chatButton = find(activity.window.decorView) {
                it.contentDescription == activity.getString(R.string.chat_title) && it.isClickable
            }
            assertNotNull("지도 위 채팅 버튼이 있어야 한다", chatButton)
            chatButton!!.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)
            val panel = find(activity.window.decorView) { it.tag == MapChatPanel.TAG }
            assertNotNull("지도 화면에 채팅 패널이 있어야 한다", panel)
            assertEquals(View.VISIBLE, panel!!.visibility)
            val shown = texts(activity.window.decorView)
            assertTrue("새 글이 지도 아래 채팅창에 보여야 한다: $shown", shown.any { it == "세 번째야" })
            assertTrue("첫 글도 남아 있어야 한다: $shown", shown.any { it == "첫 글" })
        }
    }

    @Test
    fun myMessageShowsRightAwayAndSurvivesPolling() {
        val app = RuntimeEnvironment.getApplication()
        val fake = FakeEngine()
        prepareRoom(app, "CHAT12")

        withFakeEngine(fake) {
            val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            PinSession.sendChat("보낸다") { }
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            val mine = PinSession.messages.lastOrNull()
            assertNotNull("보낸 글이 목록에 있다", mine)
            assertEquals("보낸 글", "보낸다", mine!!.text)
            assertTrue("내가 보낸 것으로 표시", mine.mine)
            assertTrue("서버에도 올라갔다", fake.chat.any { it.text == "보낸다" })

            // 다음 확인(폴링)에서도 사라지지 않는다
            PinSession.refreshChat(full = true)
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            assertEquals("폴링 뒤에도 한 건", 1, PinSession.messages.size)
            // v1.1.4 — 채팅창은 채팅 버튼을 눌러야 열린다
            find(activity.window.decorView) {
                it.contentDescription == activity.getString(R.string.chat_title) && it.isClickable
            }?.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)
            val shown = texts(activity.window.decorView)
            assertTrue("지도 아래 채팅창에 내 글: $shown", shown.any { it == "보낸다" })
        }
    }

    // ------------------------------------------------- 2) 무전 — 녹음 입력과 권한 흐름

    @Test
    fun recorderUsesPlainMicFirst() {
        // v1.1.0 은 VOICE_COMMUNICATION(통화 전용) 하나만 썼다 — 다른 앱이 오디오를 잡으면 무음이 됐다
        assertEquals(
            "녹음 입력은 일반 MIC 가 먼저",
            MediaRecorder.AudioSource.MIC,
            Radio.recordingSources.first()
        )
        assertTrue(
            "실패하면 DEFAULT 로도 시도한다",
            Radio.recordingSources.contains(MediaRecorder.AudioSource.DEFAULT)
        )
        assertFalse(
            "통화 전용 입력은 쓰지 않는다",
            Radio.recordingSources.contains(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
        )
    }

    @Test
    fun pttTurnsOffPressedStateWhenMicPermissionMissing() {
        val app = RuntimeEnvironment.getApplication()
        Sync.resetEngineForTest()
        prepareRoom(app, "PTT001")
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        layout(activity)

        val button = pttButton(activity.window.decorView)
        assertNotNull("무전 버튼이 있어야 한다", button)

        down(button!!)
        ShadowLooper.idleMainLooper()
        // 권한이 없으면 녹음을 시작하지 않고 '누르는 중' 상태도 남기지 않는다
        assertEquals("녹음 중이 아니어야 한다", PinSession.RadioState.IDLE, PinSession.radioState)
        assertEquals(
            "권한이 없으면 마이크 권한이 없다고 기록",
            PackageManager.PERMISSION_DENIED,
            app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        )
        up(button)
        ShadowLooper.idleMainLooper()
        assertEquals("손을 뗀 뒤에도 조용", PinSession.RadioState.IDLE, PinSession.radioState)
        // 다시 눌러도 꼬이지 않는다 (v1.1.0 은 권한 팝업 뒤 버튼이 굳었다)
        down(button)
        ShadowLooper.idleMainLooper()
        up(button)
        ShadowLooper.idleMainLooper()
        assertEquals("다시 눌러도 그대로", PinSession.RadioState.IDLE, PinSession.radioState)
    }

    @Test
    fun pttRecordsAndSendsWithPermission() {
        val app = RuntimeEnvironment.getApplication()
        Sync.resetEngineForTest()
        prepareRoom(app, "PTT002")
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        layout(activity)

        val button = pttButton(activity.window.decorView)
        assertNotNull("무전 버튼이 있어야 한다", button)

        down(button!!)
        ShadowLooper.idleMainLooper()
        assertTrue("방이 있고 RTDB 로 붙어 있으면 무전을 쓸 수 있어야 한다", PinSession.radioAvailable)
        assertEquals("누르면 녹음이 시작된다", PinSession.RadioState.RECORDING, PinSession.radioState)
        assertEquals("녹음 입력은 MIC", MediaRecorder.AudioSource.MIC, Radio.recordingSource())

        up(button)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        layout(activity)
        assertEquals("손을 떼면 녹음이 끝난다", PinSession.RadioState.IDLE, PinSession.radioState)
        // 화면 검사 환경에는 실제 녹음 파일이 없어 '너무 짧다'로 끝난다 — 조용히 사라지지 않고 알려 준다
        assertTrue("실패 사유가 남는다: ${PinSession.radioFault}", PinSession.radioFault.isNotEmpty())
        assertTrue("안내 문구가 떠야 한다", ShadowToast.getTextOfLatestToast() != null)
    }

    private fun pttButton(root: View): View? {
        val label = root.context.getString(R.string.radio_button)
        return find(root) { it.contentDescription == label && it.isClickable }
    }

    private fun down(view: View) {
        val now = SystemClock.uptimeMillis()
        view.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 5f, 5f, 0))
    }

    private fun up(view: View) {
        val now = SystemClock.uptimeMillis()
        view.dispatchTouchEvent(MotionEvent.obtain(now, now + 900L, MotionEvent.ACTION_UP, 5f, 5f, 0))
    }

    // ---------------------------------------- 3) 앱을 켜거나 돌아오면 최신 위치로

    @Test
    fun resumeCentersOnLatestPositionsOfEveryone() {
        val app = RuntimeEnvironment.getApplication()
        val fake = FakeEngine()
        prepareRoom(app, "MAP001")

        withFakeEngine(fake) {
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            val activity = controller.get()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            val map = find(activity.window.decorView) { it is HybridMapView } as? HybridMapView
            assertNotNull("지도가 화면에 있어야 한다", map)
            val carto = map!!.cartoForTest

            // 나는 판교, 상대는 강남 (약 18km)
            PinSession.onLocation(fix(37.3948, 127.1112, nextFixTime()))
            fake.peers = listOf(member("dev-peer", "홍", 37.4979, 127.0276, System.currentTimeMillis()))
            PinSession.refreshMembers()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            assertTrue("따라가기가 켜져 있어야 한다", map.followForTest)
            assertTrue("함께 보기(나 + 상대)로 맞춘다", map.groupFollowForTest)
            val view = carto.groupViewForTest()
            assertNotNull("함께 보기 자리가 계산되어야 한다", view)
            assertTrue("중심은 나와 상대 사이 (${carto.centerLat})", carto.centerLat in 37.39..37.50)
            assertTrue("경도도 사이 (${carto.centerLng})", carto.centerLng in 127.02..127.12)
            assertTrue("18km 를 담으려면 배율을 낮춘다 (${carto.zoom})", carto.zoom < 14f)

            // 손으로 지도를 옮기면(따라가기 끔) 저절로 움직이지 않는다
            map.setFollow(false)
            val centerLat = carto.centerLat
            val centerLng = carto.centerLng
            PinSession.onLocation(fix(37.6000, 127.1000, nextFixTime()))
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)
            assertEquals("손으로 옮긴 뒤엔 예전 자리 그대로", centerLat, carto.centerLat, 1e-6)
            assertEquals("경도도 그대로", centerLng, carto.centerLng, 1e-6)

            // 앱으로 돌아오면 — 현위치를 누르지 않아도 최신 위치로 다시 맞춘다
            controller.pause()
            controller.resume()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            assertTrue("돌아오면 따라가기가 다시 켜진다", map.followForTest)
            assertTrue("함께 보기도 다시 켜진다", map.groupFollowForTest)
            assertTrue("새 위치 쪽으로 지도가 옮겨 간다 (${carto.centerLat})", carto.centerLat > 37.50)
            assertTrue("여전히 나와 상대가 모두 보이는 배율 (${carto.zoom})", carto.zoom < 15f)
        }
    }

    @Test
    fun firstFixCentersWithoutPressingMyLocation() {
        val app = RuntimeEnvironment.getApplication()
        val fake = FakeEngine()
        prepareRoom(app, "MAP002")

        withFakeEngine(fake) {
            val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)
            val map = find(activity.window.decorView) { it is HybridMapView } as? HybridMapView
            assertNotNull(map)

            // 측정이 하나 들어오면 곧바로 그 자리로 맞춘다
            PinSession.onLocation(fix(37.5665, 126.9780, nextFixTime()))
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            val carto = map!!.cartoForTest
            assertEquals("내 위치로 맞춘다", 37.5665, carto.centerLat, 2e-3)
            assertEquals("경도도", 126.9780, carto.centerLng, 2e-3)
            assertEquals("한 사람이면 기본 배율", 15f, carto.zoom, 0.01f)
            assertTrue("따라가기 켜짐", map.followForTest)
        }
    }

    /** 채팅 입력칸이 지도 화면에 그대로 있는지 (지도 탭에서 바로 답장) */
    @Test
    fun mapChatPanelKeepsInputAfterTheFix() {
        val app = RuntimeEnvironment.getApplication()
        prepareRoom(app, "CHAT13")

        withFakeEngine(FakeEngine()) {
            val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            val input = find(activity.window.decorView) { it is EditText && it.visibility == View.VISIBLE }
            assertNotNull("지도 화면에 채팅 입력칸이 있어야 한다", input)
            assertEquals(app.getString(R.string.chat_hint), (input as EditText).hint)
        }
    }

    companion object {
        /** 검사 사이에 계속 앞으로 가는 시각 — 측정이 앞 검사 값에 가려 버려지지 않게 */
        private val CLOCK = AtomicLong(System.currentTimeMillis() + 172_800_000L)
    }
}
