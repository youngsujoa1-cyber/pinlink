package com.youngsu.pinlink

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import com.youngsu.pinlink.ui.widget.NaverMapView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * v1.1.3 — 지도 타일이 뜨기 전 빈 자리 바탕색 회귀 검사 (2026-12-05).
 *
 *   · 밝은 지도에서 확대·축소·이동하면 새 타일이 뜨기 전 빈 자리가 **검게** 비쳤다
 *     (`#0E1520` 고정).
 *   · 어두운 지도는 화면을 색반전하므로 같은 색이 **하얗게** 튀었다.
 *
 * 이제 WebView 바탕은 지도 스타일을 따라간다 — 밝은 지도 `#EDEBE4`, 어두운 지도 `#0E1520`.
 * (페이지 안 `#map`·마커 바탕은 tools/map-js-check 가 함께 본다.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class V113BackdropTest {

    private fun backdrop(view: View): Int = (view.background as ColorDrawable).color

    @Test
    fun `밝은 지도 바탕은 연한 지도색`() {
        val context = RuntimeEnvironment.getApplication()
        val view = NaverMapView(context)
        try {
            view.setDark(false)
            assertEquals(Color.parseColor("#EDEBE4"), backdrop(view))
        } finally {
            view.destroy()
        }
    }

    @Test
    fun `어두운 지도 바탕은 어두운색`() {
        val context = RuntimeEnvironment.getApplication()
        val view = NaverMapView(context)
        try {
            view.setDark(true)
            assertEquals(Color.parseColor("#0E1520"), backdrop(view))
        } finally {
            view.destroy()
        }
    }

    @Test
    fun `스타일을 바꾸면 바탕도 따라 바뀐다`() {
        val context = RuntimeEnvironment.getApplication()
        val view = NaverMapView(context)
        try {
            view.setDark(false)
            view.setDark(true)
            assertEquals(Color.parseColor("#0E1520"), backdrop(view))
            view.setDark(false)
            assertEquals(Color.parseColor("#EDEBE4"), backdrop(view))
        } finally {
            view.destroy()
        }
    }
}
