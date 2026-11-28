package com.youngsu.pinlink.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.youngsu.pinlink.R
import com.youngsu.pinlink.data.AppLanguage
import com.youngsu.pinlink.data.AppPrefs

/**
 * 설정의 언어 고르기 (v1.1.0) — 12개 언어 + 기기 언어를 **원형 국기**와 함께 보여 준다.
 *
 * 기본 다이얼로그의 글자 목록 대신 직접 만든 목록을 쓰는 이유는 국기를 같이 보여 주기 위해서다.
 * 고르면 곧바로 앱 언어가 바뀌고(화면이 다시 만들어진다) 이 선택은 다음 실행에도 남는다.
 */
object LanguagePicker {

    /** 화면 배율을 곱한 값 — 국기·간격을 dp 로 맞춘다 */
    private fun dp(activity: Activity, value: Float): Int =
        (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    private fun dpf(activity: Activity, value: Float): Float =
        value * activity.resources.displayMetrics.density


    fun show(activity: Activity) {
        if (activity.isFinishing) return
        val current = AppLanguage.currentTag()

        val list = Ui.column(activity).apply {
            setPadding(dp(activity, 6f), dp(activity, 6f), dp(activity, 6f), dp(activity, 6f))
        }
        var dialog: AlertDialog? = null
        for (tag in AppLanguage.TAGS) {
            val selected = tag == current
            val row = Ui.row(activity).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dpf(activity, 14f)
                    setColor(activity.getColor(if (selected) R.color.accent_dim else Color.TRANSPARENT))
                }
                setPadding(dp(activity, 12f), dp(activity, 10f), dp(activity, 12f), dp(activity, 10f))
            }
            val flag = ImageView(activity).apply {
                setImageResource(AppLanguage.flagOf(tag))
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = AppLanguage.NATIVE[tag]
            }
            row.addView(flag, LinearLayout.LayoutParams(dp(activity, 26f), dp(activity, 26f)).apply {
                rightMargin = dp(activity, 12f)
            })
            row.addView(
                Ui.text(
                    activity,
                    if (tag.isEmpty()) activity.getString(R.string.language_system) else AppLanguage.NATIVE[tag] ?: tag,
                    14f,
                    activity.getColor(if (selected) R.color.accent else R.color.text_primary),
                    bold = selected
                ),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f }
            )
            if (selected) {
                row.addView(
                    Ui.text(activity, "✓", 15f, activity.getColor(R.color.accent), bold = true),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )
            }
            row.contentDescription = AppLanguage.NATIVE[tag]
            Ui.clickable(row) {
                dialog?.dismiss()
                AppPrefs.get(activity).languageOnboarded = true
                AppLanguage.apply(tag)
            }
            list.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(activity, 2f) })
        }

        val scroll = ScrollView(activity).apply { addView(list) }
        dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(activity.getString(R.string.settings_language))
            .setView(scroll)
            .setNegativeButton(activity.getString(R.string.cancel), null)
            .create()
        dialog.show()
        dialog.window?.setBackgroundDrawable(ColorDrawable(activity.getColor(R.color.surface)))
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (activity.resources.displayMetrics.heightPixels * 0.8).toInt()
        )
    }

    /** 화면 검사용 — 지금 고른 언어의 국기 리소스 */
    fun flagOfCurrent(): Int = AppLanguage.flagOf(AppLanguage.currentTag())

    /** 화면 검사용 — 목록 순서 (국기 포함) */
    fun entries(): List<Pair<String, Int>> = AppLanguage.TAGS.map { it to AppLanguage.flagOf(it) }

    /** 화면 검사용 — 아랍어 카드가 RTL 로 표시되는지 */
    fun isRtl(tag: String): Boolean = AppLanguage.isRtl(tag)
}
