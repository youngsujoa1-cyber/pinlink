package com.youngsu.pinlink

import android.view.View
import com.youngsu.pinlink.core.MeetingPoint
import com.youngsu.pinlink.data.Sync
import com.youngsu.pinlink.ui.MapChatPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * v1.1.4 — 411dp 일반 폰에서 확인하는 두 가지.
 *
 *  1. 방 탭 '약속 장소' 카드가 멤버 **ID** 가 아니라 **표시 이름**을 보여 준다
 *     (`Set by dev-mina` → `Mina님이 지정`). 모르는/나간 ID 는 안전한 문구로 대체.
 *  2. 지도 화면에 처음 들어왔을 때 채팅창이 **보이지 않고**, 지도 위 채팅 버튼을 눌렀을 때만 보인다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-rKR-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V114ScreenTest {

    private val now = System.currentTimeMillis()
    private val mina = ScreenTest.member("dev-mina", "Mina", "#7C3AED", 37.3880, 127.1180)
    private val hong = ScreenTest.member("dev-hong", "홍", "#FF2E63", 37.4020, 127.1080, 31.0)
    private fun meeting(by: String) = MeetingPoint(37.4005, 127.1090, "판교역 2번 출구", by, now - 60_000L)

    // ------------------------------------------------------- 1) 약속 장소 표시 이름

    @Test
    fun `약속 장소 카드가 멤버 ID 대신 표시 이름을 보여 준다`() {
        val fake = FakeEngine(listOf(mina, hong), meeting("dev-mina"))
        Sync.useEngineForTest(fake, rtdb = true)
        try {
            val activity = ScreenTest.launchWithRoom(members = listOf(mina, hong), meeting = meeting("dev-mina"))
            activity.findViewById<View>(R.id.nav_room)?.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            ScreenTest.layout(activity)

            val shown = ScreenTest.visibleTexts(activity.window.decorView)
            assertTrue("표시 이름이 보여야 한다: $shown", shown.any { it == "Mina님이 지정" })
            assertFalse("멤버 ID 가 그대로 노출되면 안 된다: $shown", shown.any { it.contains("dev-mina") })
        } finally {
            Sync.resetEngineForTest()
        }
    }

    @Test
    fun `나간 멤버 ID 는 안전한 문구로 대체한다`() {
        val fake = FakeEngine(listOf(mina), meeting("dev-gone"))
        Sync.useEngineForTest(fake, rtdb = true)
        try {
            val activity = ScreenTest.launchWithRoom(members = listOf(mina), meeting = meeting("dev-gone"))
            activity.findViewById<View>(R.id.nav_room)?.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            ScreenTest.layout(activity)

            val shown = ScreenTest.visibleTexts(activity.window.decorView)
            assertTrue("안전한 문구가 보여야 한다: $shown", shown.any { it == "방 멤버가 지정" })
            assertFalse("모르는 ID 가 노출되면 안 된다: $shown", shown.any { it.contains("dev-gone") })
        } finally {
            Sync.resetEngineForTest()
        }
    }

    // ------------------------------------------------------------- 2) 채팅창 숨김

    @Test
    fun `지도에 처음 들어오면 채팅창은 닫혀 있고 버튼을 눌러야 열린다`() {
        val fake = FakeEngine(listOf(hong), meeting("dev-hong"))
        Sync.useEngineForTest(fake, rtdb = true)
        try {
            val activity = ScreenTest.launchWithRoom(members = listOf(hong), meeting = meeting("dev-hong"))
            ScreenTest.layout(activity)
            val root = activity.window.decorView

            val panel = ScreenTest.find<View>(root) { it.tag == MapChatPanel.TAG }
            assertNotNull("지도 화면에 채팅 패널이 있어야 한다", panel)
            assertEquals("처음에는 채팅창이 보이면 안 된다", View.GONE, panel!!.visibility)

            val chatButton = ScreenTest.find<View>(root) {
                it.contentDescription == activity.getString(R.string.chat_title) && it.isClickable
            }
            assertNotNull("지도 위 채팅 버튼이 있어야 한다", chatButton)
            chatButton!!.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            ScreenTest.layout(activity)
            assertEquals("채팅 버튼을 누르면 채팅창이 보여야 한다", View.VISIBLE, panel.visibility)

            chatButton.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            ScreenTest.layout(activity)
            assertEquals("한 번 더 누르면 다시 닫혀야 한다", View.GONE, panel.visibility)
        } finally {
            Sync.resetEngineForTest()
        }
    }

    @Test
    fun `방을 옮겨도 채팅창은 저절로 열리지 않는다`() {
        val fake = FakeEngine(listOf(hong), meeting("dev-hong"))
        Sync.useEngineForTest(fake, rtdb = true)
        try {
            val activity = ScreenTest.launchWithRoom(members = listOf(hong), meeting = meeting("dev-hong"))
            ScreenTest.layout(activity)
            val root = activity.window.decorView
            val panel = ScreenTest.find<View>(root) { it.tag == MapChatPanel.TAG }!!

            activity.findViewById<View>(R.id.nav_room)?.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            activity.findViewById<View>(R.id.nav_map)?.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            ScreenTest.layout(activity)

            assertEquals("돌아와도 채팅창은 닫힌 채여야 한다", View.GONE, panel.visibility)
        } finally {
            Sync.resetEngineForTest()
        }
    }

    @Test
    fun `채팅창은 화면 오른쪽 위 채팅 버튼과 겹치지 않는다`() {
        val fake = FakeEngine(listOf(hong), meeting("dev-hong"))
        Sync.useEngineForTest(fake, rtdb = true)
        try {
            val activity = ScreenTest.launchWithRoom(members = listOf(hong), meeting = meeting("dev-hong"))
            val chatButton = ScreenTest.find<View>(activity.window.decorView) {
                it.contentDescription == activity.getString(R.string.chat_title) && it.isClickable
            }!!
            chatButton.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            ScreenTest.layout(activity)

            val panel = ScreenTest.find<View>(activity.window.decorView) { it.tag == MapChatPanel.TAG }!!
            val panelRect = ScreenTest.rect(panel)
            val buttonRect = ScreenTest.rect(chatButton)
            assertFalse(
                "채팅창이 버튼을 덮으면 버튼을 다시 누를 수 없다: $panelRect / $buttonRect",
                panelRect.intersect(buttonRect)
            )
        } finally {
            Sync.resetEngineForTest()
        }
    }
}
