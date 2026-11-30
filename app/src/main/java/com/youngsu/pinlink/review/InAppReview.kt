package com.youngsu.pinlink.review

import android.app.Activity
import android.util.Log
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * v1.1.1 — Google Play 인앱 리뷰(별점 팝업).
 *
 * `com.google.android.play:review-ktx` 의 [ReviewManagerFactory] 로 인앱 리뷰 흐름을 띄운다.
 * 이 흐름은 Play 스토어 앱이 있고 사용자가 아직 리뷰를 남기지 않았을 때만 실제 창이 뜨며
 * (언제 띄울지는 구글이 정한다), 그 밖에는 아무 일도 일어나지 않는다 — 그래서 공유를 막지 않는다.
 *
 * 테스트·개발 기기처럼 PlayCore 가 없는 곳에서도 앱이 죽지 않도록 전부 try/catch 로 감싼다.
 */
object InAppReview {

    private const val TAG = "PinLinkReview"

    /** 테스트에서 갈아 끼우는 자리 */
    var launcher: ((Activity) -> Unit)? = null

    /** 별점 팝업을 요청한다 — 실패해도 조용히 넘어간다 */
    fun request(activity: Activity) {
        val custom = launcher
        if (custom != null) {
            runCatching { custom(activity) }
            return
        }
        runCatching {
            val manager = ReviewManagerFactory.create(activity)
            val flow = manager.requestReviewFlow()
            flow.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    runCatching {
                        manager.launchReviewFlow(activity, task.result)
                            .addOnFailureListener { e -> Log.w(TAG, "리뷰 창을 띄우지 못했다", e) }
                    }.onFailure { e -> Log.w(TAG, "리뷰 창 오류", e) }
                } else {
                    Log.w(TAG, "인앱 리뷰를 쓸 수 없다", task.exception)
                }
            }
        }.onFailure { e ->
            // Play 스토어가 없는 기기·에뮬레이터 — 앱은 그대로 쓴다
            Log.w(TAG, "인앱 리뷰 요청 실패", e)
        }
    }
}
