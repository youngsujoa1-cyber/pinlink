package com.youngsu.pinlink

import android.graphics.Rect
import android.view.View
import android.widget.TextView
import com.youngsu.pinlink.core.MeetingPoint
import com.youngsu.pinlink.data.Sync
import com.youngsu.pinlink.ui.MainActivity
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
 * v1.1.4 — 360dp 폭(1080×1920) 기기에서 지도 위쪽 칩이 서로 겹치지 않는지.
 *
 * 재현하던 문제: 상태 칩 옆 '속도' 칩이 좁은 폭에서 두 줄로 접혀(높이 34dp) 아래 줄의 멤버 칩과
 * 겹쳤고, 지도 핀 이름표가 투명한 상단 칩 사이로 비쳐 데모 배너와 글자가 겹쳐 보였다.
 *
 * 고친 뒤: 360dp 에서 속도 칩을 접고, 모든 상단 칩을 한 줄로 묶어 서로 겹치지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-rKR-w360dp-h640dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V114NarrowScreenTest {

    private val now = System.currentTimeMillis()
    private val mina = ScreenTest.member("dev-mina", "Mina", "#7C3AED", 37.3880, 127.1180)
    private val hong = ScreenTest.member("dev-hong", "홍", "#FF2E63", 37.4020, 127.1080, 31.0)
    private val meeting = MeetingPoint(37.4005, 127.1090, "판교역 2번 출구", "dev-mina", now - 60_000L)

    private fun setup(): MainActivity {
        Sync.useEngineForTest(FakeEngine(listOf(mina, hong), meeting), rtdb = true)
        val activity = ScreenTest.launchWithRoom(members = listOf(mina, hong), meeting = meeting)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        ScreenTest.layout(activity)
        return activity
    }

    /** 화면에서 상단 칩 하나하나를 찾는다 */
    private fun chips(activity: MainActivity): Map<String, View> {
        val root = activity.window.decorView
        val out = LinkedHashMap<String, View>()
        ScreenTest.find<View>(root) { it is TextView && it.text?.toString().orEmpty().startsWith("데모 미리보기") }
            ?.let { out["데모 배너"] = it }
        ScreenTest.find<View>(root) { it is TextView && it.text?.toString() == activity.getString(R.string.status_sharing) }
            ?.let { out["상태"] = it }
        ScreenTest.find<View>(root) { it.contentDescription == activity.getString(R.string.chat_title) && it.isClickable }
            ?.let { out["채팅 버튼"] = it }
        ScreenTest.find<View>(root) { it.contentDescription == activity.getString(R.string.map_source_badge) }
            ?.let { out["지도 출처"] = it }
        ScreenTest.find<View>(root) { it.contentDescription == activity.getString(R.string.map_style_toggle) }
            ?.let { out["지도 스타일"] = it }
        ScreenTest.find<View>(root) { it.contentDescription == activity.getString(R.string.quit_title) }
            ?.let { out["종료"] = it }
        return out
    }

    @Test
    fun `360dp 에서 상단 칩과 데모 배너가 서로 겹치지 않는다`() {
        val activity = setup()
        try {
            val found = chips(activity)
            assertNotNull("데모 배너가 보여야 한다(디버그 빌드는 데모 모드)", found["데모 배너"])
            assertNotNull("상태 칩이 보여야 한다", found["상태"])
            assertTrue("상단 칩을 충분히 찾아야 한다: ${found.keys}", found.size >= 5)

            val rects = found.mapValues { ScreenTest.rect(it.value) }
            val names = rects.keys.toList()
            for (i in names.indices) for (j in i + 1 until names.size) {
                val a = rects[names[i]]!!
                val b = rects[names[j]]!!
                val overlap = Rect(a)
                assertFalse(
                    "'${names[i]}' 와(과) '${names[j]}' 가 겹친다: $a / $b",
                    overlap.intersect(b)
                )
            }
        } finally {
            Sync.resetEngineForTest()
        }
    }

    @Test
    fun `360dp 에서 상단 영역의 모든 칩 글자가 한 줄에 들어간다`() {
        val activity = setup()
        try {
            val root = activity.window.decorView
            val banner = ScreenTest.find<View>(root) { it is TextView && it.text?.toString().orEmpty().startsWith("데모 미리보기") }
            assertNotNull("데모 배너가 있어야 한다", banner)
            val topBar = banner!!.parent as View
            val maxOneLine = (40 * activity.resources.displayMetrics.density).toInt()

            val wrapped = ArrayList<String>()
            fun walk(v: View) {
                if (v.visibility == View.VISIBLE && v is TextView && v !== banner) {
                    val label = v.text?.toString().orEmpty()
                    if (label.isNotBlank() && v.height > maxOneLine) wrapped += "$label(${v.height}px)"
                }
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(topBar)
            assertTrue("상단 칩 글자가 두 줄로 접혀 아래 줄을 덮는다: $wrapped", wrapped.isEmpty())
        } finally {
            Sync.resetEngineForTest()
        }
    }

    @Test
    fun `360dp 에서 상단 칩은 모두 한 줄 높이다`() {
        val activity = setup()
        try {
            val maxOneLine = (40 * activity.resources.displayMetrics.density).toInt()
            for ((name, view) in chips(activity)) {
                if (name == "데모 배너") continue          // 배너는 두 줄까지 허용
                assertTrue("'$name' 칩이 두 줄로 접혔다(높이 ${view.height}px)", view.height <= maxOneLine)
            }
        } finally {
            Sync.resetEngineForTest()
        }
    }

    @Test
    fun `360dp 에서 속도 칩은 접혀 있다`() {
        val activity = setup()
        try {
            val speed = ScreenTest.find<TextView>(activity.window.decorView) {
                it is TextView && it.text?.toString().orEmpty().let { text ->
                    text.contains("km/h") || text == activity.getString(R.string.speed_idle)
                }
            }
            assertNotNull("속도 칩이 만들어져 있어야 한다", speed)
            assertEquals("좁은 화면에서는 속도 칩을 숨긴다", View.GONE, speed!!.visibility)
        } finally {
            Sync.resetEngineForTest()
        }
    }
}

/** 같은 상태를 411dp 일반 폰에서 — 속도 칩이 한 줄로 제대로 보이는지 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-rKR-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V114WideScreenTest {

    private val now = System.currentTimeMillis()
    private val mina = ScreenTest.member("dev-mina", "Mina", "#7C3AED", 37.3880, 127.1180)
    private val hong = ScreenTest.member("dev-hong", "홍", "#FF2E63", 37.4020, 127.1080, 31.0)
    private val meeting = MeetingPoint(37.4005, 127.1090, "판교역 2번 출구", "dev-mina", now - 60_000L)

    @Test
    fun `411dp 에서는 속도 칩이 한 줄로 보인다`() {
        Sync.useEngineForTest(FakeEngine(listOf(mina, hong), meeting), rtdb = true)
        try {
            val activity = ScreenTest.launchWithRoom(members = listOf(mina, hong), meeting = meeting)
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            ScreenTest.layout(activity)

            val speed = ScreenTest.find<TextView>(activity.window.decorView) {
                it is TextView && it.text?.toString().orEmpty().contains("km/h")
            }
            assertNotNull("넓은 화면에서는 속도 칩이 보여야 한다", speed)
            assertEquals(View.VISIBLE, speed!!.visibility)
            val maxOneLine = (40 * activity.resources.displayMetrics.density).toInt()
            assertTrue("속도 칩이 두 줄로 접히면 안 된다(높이 ${speed.height}px)", speed.height <= maxOneLine)
        } finally {
            Sync.resetEngineForTest()
        }
    }

    @Test
    fun `411dp 에서도 상단 칩이 서로 겹치지 않는다`() {
        Sync.useEngineForTest(FakeEngine(listOf(mina, hong), meeting), rtdb = true)
        try {
            val activity = ScreenTest.launchWithRoom(members = listOf(mina, hong), meeting = meeting)
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
            ScreenTest.layout(activity)
            val root = activity.window.decorView

            val views = listOfNotNull(
                ScreenTest.find<View>(root) { it is TextView && it.text?.toString() == activity.getString(R.string.status_sharing) },
                ScreenTest.find<View>(root) { it is TextView && it.text?.toString().orEmpty().contains("km/h") },
                ScreenTest.find<View>(root) { it.contentDescription == activity.getString(R.string.chat_title) && it.isClickable },
                ScreenTest.find<View>(root) { it.contentDescription == activity.getString(R.string.map_source_badge) },
                ScreenTest.find<View>(root) { it.contentDescription == activity.getString(R.string.map_style_toggle) }
            )
            assertEquals("상단 칩을 모두 찾아야 한다", 5, views.size)
            for (i in views.indices) for (j in i + 1 until views.size) {
                val a = ScreenTest.rect(views[i])
                val b = ScreenTest.rect(views[j])
                assertFalse("상단 칩이 겹친다: $a / $b", Rect(a).intersect(b))
            }
        } finally {
            Sync.resetEngineForTest()
        }
    }
}
