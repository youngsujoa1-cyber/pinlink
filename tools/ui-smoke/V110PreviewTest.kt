package com.youngsu.pinlink

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.youngsu.pinlink.core.Member
import com.youngsu.pinlink.data.AppPrefs
import com.youngsu.pinlink.data.PinSession
import com.youngsu.pinlink.ui.LanguageOnboarding
import com.youngsu.pinlink.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * v1.1.0 미리보기·화면 검사 — 여러 방 칩, 무전 버튼, 12개 언어 국기 카드.
 *
 * 기기 없이 Robolectric 으로 실제 화면을 그려 PNG 로 남긴다(downloads/ 로 옮겨 사용자에게 보여 준다).
 * 서버는 쓰지 않는다 — 방·멤버는 [PinSession.previewRoomsForTest] 로 채운다.
 *
 * 그림은 411dp×891dp(xxhdpi = 1233×2673px) 화면 크기로 그린다. 대화상자처럼 창이 작은 경우에는
 * 검은 여백을 잘라 내고 2배로 키워 글자가 읽히게 한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V110PreviewTest {

    private fun screenW(root: View): Int = root.context.resources.displayMetrics.widthPixels
    private fun screenH(root: View): Int = root.context.resources.displayMetrics.heightPixels

    private fun layout(activity: MainActivity) {
        val root = activity.window.decorView
        val w = screenW(root)
        val h = screenH(root)
        repeat(3) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, w, h)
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
                if (pixels[row + x] != 0 && pixels[row + x] != android.graphics.Color.BLACK.toInt()) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < 0) return source
        val pad = 6
        val x0 = (left - pad).coerceAtLeast(0)
        val y0 = (top - pad).coerceAtLeast(0)
        val x1 = (right + pad).coerceAtMost(w - 1)
        val y1 = (bottom + pad).coerceAtMost(h - 1)
        val cropW = x1 - x0 + 1
        val cropH = y1 - y0 + 1
        val cropped = if (cropW == w && cropH == h) source else Bitmap.createBitmap(source, x0, y0, cropW, cropH)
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

    private fun seedRooms() {
        val now = System.currentTimeMillis()
        PinSession.previewRoomsForTest(
            codes = listOf("FAMLY1", "DAERI8"),
            active = "FAMLY1",
            members = listOf(
                Member("demo-hong", "홍", "#FF2E63", 37.5050, 127.0280, 76, true, now - 4_000L, true, 42.0),
                Member("demo-mina", "Mina", "#7C3AED", 37.4990, 127.0180, 43, false, now - 30_000L, true, 0.0)
            )
        )
    }

    @Test
    fun multiRoomChipsAndRadioButton() {
        val app = RuntimeEnvironment.getApplication()
        AppPrefs.get(app).languageOnboarded = true
        AppPrefs.get(app).nickname = "영수"
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper()
        seedRooms()
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
        layout(activity)

        val shown = texts(activity.window.decorView)
        // 방 칩 두 개 + '방 추가' 칩
        assertTrue("방 칩이 두 개 보여야 한다: $shown", shown.count { it == "FAMLY1" || it == "DAERI8" } >= 2)
        // 지도 화면의 무전 버튼
        assertTrue("무전 버튼이 있어야 한다", shown.any { it.contains("무전") || it.contains("Hold") || it.contains("TALK", true) } || hasMicButton(activity.window.decorView))
        capture(activity.window.decorView, "pinlink-v110-map.png")

        // 방 화면 — 방 목록 카드에 두 방이 함께 보인다
        activity.findViewById<View>(R.id.nav_room)?.performClick()
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        layout(activity)
        val roomTexts = texts(activity.window.decorView)
        assertTrue("방 화면에 두 방이 보여야 한다: $roomTexts", roomTexts.any { it == "FAMLY1" } && roomTexts.any { it == "DAERI8" })
        capture(activity.window.decorView, "pinlink-v110-rooms.png")

        // 다른 방으로 전환하면 활성 방이 바뀐다 (지도 코드 칩이 그 방 코드)
        PinSession.switchRoom("DAERI8")
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
        layout(activity)
        assertEquals("전환한 방이 활성 방", "DAERI8", PinSession.roomCode)
        assertTrue("전환한 방 코드가 화면에", texts(activity.window.decorView).any { it == "DAERI8" })

        // 설정 — 무전 자동 재생 카드
        activity.findViewById<View>(R.id.nav_settings)?.performClick()
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        layout(activity)
        capture(activity.window.decorView, "pinlink-v110-settings.png")
    }

    @Test
    fun languageCardHasTwelveFlags() {
        val app = RuntimeEnvironment.getApplication()
        AppPrefs.get(app).languageOnboarded = false
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        LanguageOnboarding.show(activity)
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        layout(activity)

        val dialog: Dialog? = ShadowDialog.getLatestDialog()
        assertTrue("언어 카드가 떠야 한다", dialog != null && dialog.isShowing)
        val root = dialog!!.window!!.decorView
        val flags = ArrayList<ImageView>()
        fun walk(v: View) {
            if (v is ImageView && v.visibility == View.VISIBLE) flags.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        // 국기 13개(기기 언어 포함) + 머리말 아이콘
        assertTrue("원형 국기 목록이 12개 이상: ${flags.size}", flags.size >= 12)
        val labels = texts(root)
        assertTrue("언어 이름이 보여야 한다: $labels", labels.any { it == "한국어" } && labels.any { it == "العربية" } && labels.any { it == "हिन्दी" })
        capture(root, "pinlink-v110-language.png")
    }

    private fun hasMicButton(root: View): Boolean {
        var found = false
        fun walk(v: View) {
            if (v.contentDescription != null && (v.contentDescription.contains("무전") || v.contentDescription.contains("talk", true))) found = true
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return found
    }
}
