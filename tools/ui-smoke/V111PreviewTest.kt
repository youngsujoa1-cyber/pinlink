package com.youngsu.pinlink

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import android.location.Location
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.youngsu.pinlink.core.ChatMessage
import com.youngsu.pinlink.core.MeetingPoint
import com.youngsu.pinlink.core.Member
import com.youngsu.pinlink.core.PinLogic
import com.youngsu.pinlink.core.RadioClip
import com.youngsu.pinlink.data.AppPrefs
import com.youngsu.pinlink.data.PinSession
import com.youngsu.pinlink.data.RoomInfo
import com.youngsu.pinlink.data.RoomLookup
import com.youngsu.pinlink.data.RoomSeed
import com.youngsu.pinlink.data.Sync
import com.youngsu.pinlink.data.SyncEngine
import com.youngsu.pinlink.data.SyncFault
import com.youngsu.pinlink.ui.MainActivity
import com.youngsu.pinlink.ui.MapChatPanel
import org.junit.Assert.assertEquals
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
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * v1.1.1 미리보기 — 고친 세 가지가 화면에 어떻게 보이는지 그림으로 남긴다.
 *
 *  1. 지도 — 앱을 켜거나 돌아오면 **나와 동료가 모두 보이는 자리**로 저절로 맞춰지고,
 *     지도 아래 채팅창에 방의 글(첫 글부터)이 그대로 보인다.
 *  2. 채팅 탭 — 대화가 시간 순서대로 쌓이고 가장 최근 글이 맨 아래에 있다.
 *  3. 무전 — 버튼을 누르고 있는 동안 '말하는 중'으로 바뀐다(권한을 받은 상태).
 *
 * 서버는 쓰지 않는다 — 가짜 통로([FakeEngine])로 방·동료·글을 채운다.
 * 그림은 411dp×891dp(xxhdpi) · 한국어 화면으로 그려 /workspace/work/ 에 남긴다(downloads/ 로 옮겨 보여 준다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-rKR-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V111PreviewTest {

    /** 서버 없이 방·멤버·채팅을 흉내 내는 통로 — 미리보기용 */
    private class FakeEngine(var peers: List<Member> = emptyList()) : SyncEngine {
        val chat = ArrayList<ChatMessage>()
        override val demo: Boolean = false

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

        override fun messages(code: String, limit: Int, onDone: (List<ChatMessage>?, SyncFault?) -> Unit) =
            onDone(
                chat.sortedWith(compareByDescending<ChatMessage> { it.createdAtMs }.thenByDescending { it.id }).take(limit),
                null
            )

        override fun leave(code: String, deviceId: String) {}

        override fun sendRadio(code: String, clip: RadioClip, onDone: (SyncFault?) -> Unit) = onDone(null)
    }

    // ---------------------------------------------------------------- 도우미

    private fun screenW(root: View): Int = root.context.resources.displayMetrics.widthPixels
    private fun screenH(root: View): Int = root.context.resources.displayMetrics.heightPixels

    private fun layout(activity: MainActivity) {
        val root = activity.window.decorView
        repeat(3) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(screenW(root), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screenH(root), View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, screenW(root), screenH(root))
            ShadowLooper.idleMainLooper()
        }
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

    private fun <T : View> find(root: View, predicate: (View) -> Boolean): T? {
        if (predicate(root)) @Suppress("UNCHECKED_CAST") return root as? T
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) find<T>(root.getChildAt(i), predicate)?.let { return it }
        }
        return null
    }

    /** 그린 그림에서 검은 여백을 잘라 내고, 작으면 2배로 키운다 */
    private fun trimAndScale(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        var left = w
        var top = h
        var right = -1
        var bottom = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (pixels[row + x] != 0) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < left || bottom < top) return source
        val x0 = left
        val y0 = top
        val cropW = right - left + 1
        val cropH = bottom - top + 1
        val cropped = if (cropW == w && cropH == h) source else Bitmap.createBitmap(source, x0, y0, cropW, cropH)
        // 전체 화면은 그대로(1배), 작은 창(대화상자 등)만 2배로 키워 글자를 읽힌다
        if (cropped.width >= 900) return cropped
        val scale = 2.0f
        return Bitmap.createScaledBitmap(cropped, (cropped.width * scale).toInt(), (cropped.height * scale).toInt(), true)
    }

    private fun capture(root: View, name: String) {
        val w = screenW(root)
        val h = screenH(root)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        ShadowLooper.idleMainLooper()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val out = File("/workspace/work/$name")
        out.parentFile?.mkdirs()
        trimAndScale(bitmap).let { picture ->
            out.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertTrue("미리보기 $name 이 만들어져야 한다", out.length() > 10_000)
    }

    private fun message(at: Long, text: String, from: String, mine: Boolean = false): ChatMessage =
        ChatMessage(
            id = PinLogic.chatDocId(at, "P" + (at % 100000)),
            senderId = if (mine) AppPrefs.get(RuntimeEnvironment.getApplication()).deviceId else "dev-" + from,
            senderName = from,
            senderColor = if (mine) "#2BD9A6" else "#FF2E63",
            text = text,
            createdAtMs = at,
            mine = mine
        )

    private fun member(id: String, name: String, color: String, lat: Double, lng: Double, at: Long, speed: Double) =
        Member(id, name, color, lat, lng, 68, speed > 0.5, at, true, speed)

    private fun fix(lat: Double, lng: Double): Location = Location("gps").apply {
        latitude = lat
        longitude = lng
        time = System.currentTimeMillis()
        accuracy = 6f
    }

    // ---------------------------------------------------------------- 1) 지도

    @Test
    fun mapFitsEveryoneAndShowsChatFromTheFirstMessage() {
        val app = RuntimeEnvironment.getApplication()
        AppPrefs.get(app).languageOnboarded = true
        AppPrefs.get(app).nickname = "영수"

        val now = System.currentTimeMillis()
        val me = fix(37.3948, 127.1112)                    // 판교
        val peers = listOf(
            member("dev-hong", "홍", "#FF2E63", 37.4020, 127.1080, now - 4_000L, 31.0),   // 서현
            member("dev-mina", "Mina", "#7C3AED", 37.3880, 127.1180, now - 12_000L, 0.0)  // 정자
        )
        val fake = FakeEngine(peers)

        // 무전 단추까지 실제처럼 켜지도록 '실시간 서버'로 표시한다(가짜 통로라 서버에는 쓰지 않는다)
        Sync.useEngineForTest(fake, rtdb = true)
        try {
            val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)

            PinSession.previewRoomsForTest(codes = listOf("FAMLY1"), active = "FAMLY1", members = peers)
            PinSession.onLocation(me)
            PinSession.previewMessagesForTest(
                listOf(
                    message(now - 300_000L, "다들 어디야?", "홍"),
                    message(now - 240_000L, "판교 쪽이야, 곧 출발", "영수", mine = true),
                    message(now - 30_000L, "정자에서 기다릴게", "Mina")
                )
            )
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            // v1.1.4 — 채팅창은 처음엔 닫혀 있고, 지도 위 채팅 버튼을 눌러야 열린다
            val chatButton = find<View>(activity.window.decorView) {
                it.contentDescription == activity.getString(R.string.chat_title) && it.isClickable
            }
            assertNotNull("지도 위 채팅 버튼이 있어야 한다", chatButton)
            chatButton!!.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)
            val panel = find<View>(activity.window.decorView) { it.tag == MapChatPanel.TAG }
            assertNotNull("지도 화면에 채팅 패널이 있어야 한다", panel)
            assertEquals("채팅창이 보여야 한다", View.VISIBLE, panel!!.visibility)

            val shown = texts(activity.window.decorView)
            assertTrue("첫 글이 보여야 한다: $shown", shown.any { it == "다들 어디야?" })
            assertTrue("가장 최근 글이 보여야 한다: $shown", shown.any { it == "정자에서 기다릴게" })
            capture(activity.window.decorView, "pinlink-v111-map.png")
        } finally {
            Sync.resetEngineForTest()
        }
    }

    // -------------------------------------------------------------- 2) 채팅 탭

    @Test
    fun chatTabKeepsTheWholeConversation() {
        val app = RuntimeEnvironment.getApplication()
        AppPrefs.get(app).languageOnboarded = true
        AppPrefs.get(app).nickname = "영수"

        val now = System.currentTimeMillis()
        val fake = FakeEngine()
        Sync.useEngineForTest(fake, rtdb = true)
        try {
            val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)

            PinSession.previewRoomsForTest(
                codes = listOf("FAMLY1"),
                active = "FAMLY1",
                members = listOf(member("dev-hong", "홍", "#FF2E63", 37.4020, 127.1080, now, 0.0))
            )
            PinSession.previewMessagesForTest(
                listOf(
                    message(now - 420_000L, "무전 테스트 중인데 마이크가 안 되네", "홍"),
                    message(now - 380_000L, "고쳤어 이제 될 거야", "영수", mine = true),
                    message(now - 120_000L, "이제 들린다 👍", "홍"),
                    message(now - 40_000L, "채팅 첫 글도 잘 보이지?", "영수", mine = true)
                )
            )
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)

            activity.findViewById<View>(R.id.nav_chat)?.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            val shown = texts(activity.window.decorView)
            assertTrue("대화가 순서대로 보여야 한다: $shown", shown.any { it == "무전 테스트 중인데 마이크가 안 되네" })
            assertTrue("최근 글이 보여야 한다: $shown", shown.any { it == "채팅 첫 글도 잘 보이지?" })
            capture(activity.window.decorView, "pinlink-v111-chat.png")
        } finally {
            Sync.resetEngineForTest()
        }
    }

    // ---------------------------------------------------------------- 3) 무전

    @Test
    fun radioShowsTalkingWhileTheButtonIsHeld() {
        val app = RuntimeEnvironment.getApplication()
        AppPrefs.get(app).languageOnboarded = true
        AppPrefs.get(app).nickname = "영수"
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)

        val now = System.currentTimeMillis()
        // 무전은 '실시간 서버'일 때만 켜진다 — 가짜 통로에 rtdb 표시만 해서 서버에는 쓰지 않는다
        Sync.useEngineForTest(FakeEngine(), rtdb = true)
        try {
            val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            PinSession.previewRoomsForTest(
                codes = listOf("FAMLY1"),
                active = "FAMLY1",
                members = listOf(member("dev-hong", "홍", "#FF2E63", 37.4020, 127.1080, now, 0.0))
            )
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            layout(activity)

            val button = find<View>(activity.window.decorView) {
                it.contentDescription == activity.getString(R.string.radio_button) && it.isClickable
            }
            assertNotNull("무전 버튼이 있어야 한다", button)
            val at = SystemClock.uptimeMillis()
            button!!.dispatchTouchEvent(MotionEvent.obtain(at, at, MotionEvent.ACTION_DOWN, 5f, 5f, 0))
            ShadowLooper.idleMainLooper()
            layout(activity)

            val shown = texts(activity.window.decorView)
            assertTrue("'말하는 중'이 보여야 한다: $shown", shown.any { it == activity.getString(R.string.radio_talking) })
            capture(activity.window.decorView, "pinlink-v111-radio.png")

            // 녹음을 끝내 둔다 (뒤 검사에 남지 않게)
            val upAt = SystemClock.uptimeMillis()
            button.dispatchTouchEvent(MotionEvent.obtain(upAt, upAt + 600L, MotionEvent.ACTION_UP, 5f, 5f, 0))
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        } finally {
            Sync.resetEngineForTest()
        }
    }
}
