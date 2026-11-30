package com.youngsu.pinlink

import android.app.Activity
import com.youngsu.pinlink.data.AppPrefs
import com.youngsu.pinlink.review.InAppReview
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * v1.1.1 — Google Play 인앱 리뷰(별점 팝업) 배선 검사.
 *
 *  · '계속 공유'를 켤 때 부르는 게이트는 **versionCode 마다 한 번만** 통과한다 (앱을 다시 켜도 다시 묻지 않는다)
 *  · [InAppReview.request] 는 PlayCore 가 없는 환경(테스트·에뮬레이터)에서도 예외를 밖으로 던지지 않는다
 *  · 실제 Play 리뷰 창이 뜨는지는 구글이 정한다 — 기기에서 '계속 공유'를 눌러 확인해야 한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V111ReviewTest {

    @After
    fun tearDown() {
        InAppReview.launcher = null
    }

    /** MainActivity.maybeAskForReview 와 같은 규칙 — 버전이 올라가면 한 번 더 묻는다 */
    private fun gate(prefs: AppPrefs, versionCode: Int): Boolean {
        if (prefs.reviewAskedVersion >= versionCode) return false
        prefs.reviewAskedVersion = versionCode
        return true
    }

    @Test
    fun `리뷰 팝업은 버전마다 한 번만 묻는다`() {
        val prefs = AppPrefs.get(RuntimeEnvironment.getApplication())
        prefs.reviewAskedVersion = 0

        assertTrue("처음 '계속 공유' — 한 번은 묻는다", gate(prefs, 14))
        assertEquals(14, prefs.reviewAskedVersion)
        assertFalse("같은 버전에서 또 누르면 묻지 않는다", gate(prefs, 14))
        assertFalse("앱을 다시 켜도 같은 버전이면 묻지 않는다", gate(prefs, 14))
        assertTrue("다음 버전(15)에서는 다시 한 번 묻는다", gate(prefs, 15))
        assertFalse("그 뒤 같은 버전은 다시 묻지 않는다", gate(prefs, 15))
    }

    @Test
    fun `리뷰 요청은 주입한 실행기를 부른다`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        var called = 0
        InAppReview.launcher = { called++ }

        InAppReview.request(activity)

        assertEquals(1, called)
    }

    @Test
    fun `리뷰 요청이 실패해도 앱은 죽지 않는다`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        InAppReview.launcher = { throw IllegalStateException("Play 스토어 없음") }

        // 예외가 밖으로 나오면 테스트가 실패한다 — 공유 화면은 그대로 진행돼야 한다
        InAppReview.request(activity)
    }
}
