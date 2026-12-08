package com.youngsu.pinlink

import android.graphics.Rect
import android.location.Location
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.youngsu.pinlink.core.ChatMessage
import com.youngsu.pinlink.core.MeetingPoint
import com.youngsu.pinlink.core.Member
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
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * v1.1.4 화면 검사 도우미 — 서버 없이 방·동료·약속 장소를 채운다.
 * (실제 서버에는 아무것도 쓰지 않는다. [Sync.useEngineForTest] 는 검사용 통로만 끼운다.)
 *
 * `tools/ui-smoke/run.sh` 가 이 폴더의 검사들을 작업 사본에 넣고 Robolectric 으로 돌린다.
 */
class FakeEngine(
    var peers: List<Member> = emptyList(),
    var meeting: MeetingPoint? = null
) : SyncEngine {

    override val demo: Boolean = true

    override fun createRoom(code: String, ownerName: String, hostId: String, createdAt: Long, onDone: (SyncFault?) -> Unit) = onDone(null)
    override fun claimHost(code: String, hostId: String, onDone: (SyncFault?) -> Unit) = onDone(null)
    override fun kick(code: String, targetId: String, onDone: (SyncFault?) -> Unit) = onDone(null)
    override fun fetchRoom(code: String, onDone: (RoomLookup) -> Unit) =
        onDone(RoomLookup.Found(RoomInfo(code, "영수", 1L, meeting, "dev-self")))

    override fun ensureRoom(seed: RoomSeed, onDone: (SyncFault?) -> Unit) = onDone(null)
    override fun upload(code: String, member: Member, onDone: (SyncFault?) -> Unit) = onDone(null)
    override fun members(code: String, onDone: (List<Member>?, SyncFault?) -> Unit) = onDone(peers, null)
    override fun setMeeting(seed: RoomSeed, meeting: MeetingPoint?, onDone: (SyncFault?) -> Unit) = onDone(null)
    override fun sendMessage(code: String, message: ChatMessage, onDone: (SyncFault?) -> Unit) = onDone(null)
    override fun messages(code: String, limit: Int, onDone: (List<ChatMessage>?, SyncFault?) -> Unit) = onDone(emptyList(), null)
    override fun leave(code: String, deviceId: String) {}
    override fun sendRadio(code: String, clip: RadioClip, onDone: (SyncFault?) -> Unit) = onDone(null)
}

object ScreenTest {

    fun member(id: String, name: String, color: String, lat: Double, lng: Double, speedKmh: Double = 0.0): Member =
        Member(
            id = id,
            name = name,
            color = color,
            lat = lat,
            lng = lng,
            battery = 68,
            moving = speedKmh > 0.5,
            updatedAt = System.currentTimeMillis() - 3_000L,
            sharing = true,
            speedKmh = speedKmh
        )

    fun fix(lat: Double, lng: Double, speedMps: Float = 0f): Location = Location("gps").apply {
        latitude = lat
        longitude = lng
        time = System.currentTimeMillis()
        accuracy = 6f
        if (speedMps > 0f) speed = speedMps
    }

    /** 앱을 띄우고 방·멤버·약속 장소를 채운다 */
    fun launchWithRoom(
        code: String = "FAMLY1",
        members: List<Member> = emptyList(),
        meeting: MeetingPoint? = null
    ): MainActivity {
        val app = RuntimeEnvironment.getApplication()
        AppPrefs.get(app).languageOnboarded = true
        AppPrefs.get(app).nickname = "영수"
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        PinSession.previewRoomsForTest(codes = listOf(code), active = code, members = members)
        PinSession.applyRoomForTest(RoomInfo(code, "영수", 1L, meeting, "dev-self"))
        PinSession.onLocation(fix(37.3948, 127.1112, speedMps = 8.3f))
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        return activity
    }

    fun layout(activity: MainActivity) {
        val root = activity.window.decorView
        val dm = activity.resources.displayMetrics
        repeat(4) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, dm.widthPixels, dm.heightPixels)
            ShadowLooper.idleMainLooper()
        }
    }

    fun <T : View> find(root: View, predicate: (View) -> Boolean): T? {
        if (predicate(root)) {
            @Suppress("UNCHECKED_CAST")
            return root as? T
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) find<T>(root.getChildAt(i), predicate)?.let { return it }
        }
        return null
    }

    fun findText(root: View, text: String): TextView? =
        find(root) { it is TextView && it.visibility == View.VISIBLE && it.text?.toString() == text }

    fun rect(view: View): Rect {
        val loc = IntArray(2)
        view.getLocationInWindow(loc)
        return Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
    }

    fun visibleTexts(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView && v.visibility == View.VISIBLE) out += v.text?.toString().orEmpty()
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }
}
