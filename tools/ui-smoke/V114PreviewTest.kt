package com.youngsu.pinlink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.TextView
import com.youngsu.pinlink.core.MeetingPoint
import com.youngsu.pinlink.data.Sync
import com.youngsu.pinlink.ui.MapChatPanel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * v1.1.4 미리보기 그림 — 360dp(1080×1920) 기기 기준.
 *
 *  1. `PinLink-v1.1.4-chat-hidden.png` — 방에 처음 들어온 지도. 채팅창이 **닫혀 있고**
 *     데모 배너·상단 칩이 서로 겹치지 않는다.
 *  2. `PinLink-v1.1.4-chat-open.png` — 지도 위 채팅 버튼을 눌러 채팅창을 연 모습.
 *  3. `PinLink-v1.1.4-meeting-name.png` — 방 탭 '약속 장소' 카드가 `Mina님이 지정`
 *     (멤버 ID `dev-mina` 대신 표시 이름)으로 보인다.
 *
 * 그림은 `/workspace/work/` 에 남는다(downloads/ 로 옮겨 보여 준다).
 * 저장소 검사(testDebugUnitTest)에는 넣지 않는다 — 화면을 눈으로 보려고 돌리는 도구다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-rKR-w360dp-h640dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V114PreviewTest {

    private val now = System.currentTimeMillis()
    private val mina = ScreenTest.member("dev-mina", "Mina", "#7C3AED", 37.3880, 127.1180)
    private val hong = ScreenTest.member("dev-hong", "홍", "#FF2E63", 37.4020, 127.1080, 31.0)
    private val meeting = MeetingPoint(37.4005, 127.1090, "판교역 2번 출구", "dev-mina", now - 60_000L)

    private fun capture(activity: com.youngsu.pinlink.ui.MainActivity, name: String) {
        ScreenTest.layout(activity)
        val dm = activity.resources.displayMetrics
        val bitmap = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        activity.window.decorView.draw(Canvas(bitmap))
        val out = File("/workspace/work/$name")
        out.parentFile?.mkdirs()
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun mapAndMeetingPreview() {
        Sync.useEngineForTest(FakeEngine(listOf(mina, hong), meeting), rtdb = true)
        try {
            val activity = ScreenTest.launchWithRoom(members = listOf(mina, hong), meeting = meeting)
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            capture(activity, "pinlink-v114-chat-hidden.png")

            val chatButton = ScreenTest.find<View>(activity.window.decorView) {
                it.contentDescription == activity.getString(R.string.chat_title) && it.isClickable
            }!!
            chatButton.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            capture(activity, "pinlink-v114-chat-open.png")

            // 방 탭 — 약속 장소 카드까지 스크롤해서 찍는다
            chatButton.performClick()
            activity.findViewById<View>(R.id.nav_room)?.performClick()
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            ScreenTest.layout(activity)
            val scroll = ScreenTest.find<View>(activity.window.decorView) {
                it is androidx.core.widget.NestedScrollView
            } as? androidx.core.widget.NestedScrollView
            val section = ScreenTest.find<View>(activity.window.decorView) {
                it is TextView && it.text?.toString() == activity.getString(R.string.section_meeting)
            }
            if (scroll != null && section != null) {
                val loc = IntArray(2)
                section.getLocationInWindow(loc)
                scroll.scrollTo(0, (loc[1] - 120).coerceAtLeast(0))
                ShadowLooper.idleMainLooper()
                ScreenTest.layout(activity)
            }
            capture(activity, "pinlink-v114-meeting-name.png")

            val panel = ScreenTest.find<View>(activity.window.decorView) { it.tag == MapChatPanel.TAG }
            val shown = ScreenTest.findText(activity.window.decorView, "Mina님이 지정")
            println("PREVIEW panel=$panel meeting=${(shown as? TextView)?.text}")
        } finally {
            Sync.resetEngineForTest()
        }
    }
}
