package com.youngsu.pinlink.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.LocaleList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.youngsu.pinlink.R
import com.youngsu.pinlink.data.AppLanguage
import com.youngsu.pinlink.data.AppPrefs
import java.util.Locale

/**
 * 첫 실행 언어 선택 — 앱을 처음 열면 이 카드가 먼저 뜬다.
 *
 * v1.1.0 — 5개 언어에서 **12개 언어 + 기기 언어**로 늘리고, 카드마다 **원형 국기**를 붙였다.
 *  · 고른 언어로 카드 문구가 곧바로 바뀌어 미리 보인다(앱을 다시 그리지 않는다).
 *  · [시작하기]를 누르면 AppPrefs.languageOnboarded = true 로 저장하고 앱 언어를 적용한다.
 *    (언어가 바뀌면 액티비티가 다시 만들어지므로 저장을 먼저 한다)
 *  · 닫아도(뒤로 가기) 다시 묻지 않는다. 이후 설정 → 앱 언어에서 언제든 바꿀 수 있다.
 */
object LanguageOnboarding {

    /** 화면 배율을 곱한 값 — 국기·간격을 dp 로 맞춘다 */
    private fun dp(activity: Activity, value: Float): Int =
        (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    private fun dpf(activity: Activity, value: Float): Float =
        value * activity.resources.displayMetrics.density


    fun show(activity: Activity) {
        val prefs = AppPrefs.get(activity)
        var tag = AppLanguage.currentTag()

        val dialog = Dialog(activity).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCanceledOnTouchOutside(false)
            setOnCancelListener { prefs.languageOnboarded = true }
        }

        val card = Ui.column(activity).apply {
            background = GradientDrawable().apply {
                cornerRadius = dpf(activity, 24f)
                setColor(activity.getColor(R.color.surface))
                setStroke(dp(activity, 1f), activity.getColor(R.color.outline))
            }
            setPadding(dp(activity, 18f), dp(activity, 20f), dp(activity, 18f), dp(activity, 16f))
        }

        // ------------------------------------------------------------ 머리말
        val badge = LinearLayout(activity).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dpf(activity, 14f)
                setColor(activity.getColor(R.color.accent_dim))
                setStroke(dp(activity, 1f), activity.getColor(R.color.accent_soft))
            }
            addView(Ui.icon(activity, R.drawable.ic_language, 20f, activity.getColor(R.color.accent)).apply {
                layoutParams = LinearLayout.LayoutParams(dp(activity, 20f), dp(activity, 20f)).apply { gravity = Gravity.CENTER }
            })
        }
        card.addView(badge, LinearLayout.LayoutParams(dp(activity, 44f), dp(activity, 44f)))

        val title = Ui.text(activity, "", 20f, activity.getColor(R.color.text_primary), bold = true, letterSpacing = -0.01f)
        card.addView(title, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(activity, 12f) })

        val sub = Ui.text(activity, "", 12f, activity.getColor(R.color.text_secondary))
        card.addView(sub, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(activity, 6f) })

        // ------------------------------------------------------- 언어 선택 카드
        var render: () -> Unit = {}
        val chips = LinkedHashMap<String, LinearLayout>()
        val chipFlags = LinkedHashMap<String, ImageView>()
        val chipTexts = LinkedHashMap<String, TextView>()
        var index = 0
        while (index < AppLanguage.TAGS.size) {
            val line = Ui.row(activity)
            for (column in 0 until 2) {
                val code = AppLanguage.TAGS.getOrNull(index + column) ?: break
                val chip = Ui.row(activity).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(activity, 8f), 0, dp(activity, 8f), 0)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (tag != code) {
                            tag = code
                            render()
                        }
                    }
                }
                val flag = ImageView(activity).apply {
                    setImageResource(AppLanguage.flagOf(code))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = AppLanguage.NATIVE[code]
                }
                chip.addView(flag, LinearLayout.LayoutParams(dp(activity, 22f), dp(activity, 22f)).apply {
                    rightMargin = dp(activity, 7f)
                })
                val label = Ui.text(activity, "", 12f, activity.getColor(R.color.text_primary), maxLines = 2).apply {
                    includeFontPadding = false
                }
                chip.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
                chips[code] = chip
                chipFlags[code] = flag
                chipTexts[code] = label
                line.addView(chip, LinearLayout.LayoutParams(0, dp(activity, 46f)).apply {
                    weight = 1f
                    if (column == 0) rightMargin = dp(activity, 7f)
                })
            }
            card.addView(line, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(activity, 6f) })
            index += 2
        }

        // ------------------------------------------------------------ 시작 버튼
        val start = Ui.text(activity, "", 15f, activity.getColor(R.color.on_accent), bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(activity, 50f)
            setPadding(dp(activity, 14f), dp(activity, 13f), dp(activity, 14f), dp(activity, 13f))
            background = GradientDrawable().apply {
                cornerRadius = dpf(activity, 16f)
                setColor(activity.getColor(R.color.accent))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                prefs.languageOnboarded = true
                dialog.dismiss()
                AppLanguage.apply(tag)
            }
        }
        card.addView(start, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(activity, 14f) })

        val note = Ui.text(activity, "", 10.5f, activity.getColor(R.color.text_tertiary)).apply {
            gravity = Gravity.CENTER
        }
        card.addView(note, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(activity, 8f) })

        // ------------------------------------------------------- 고른 언어로 그리기
        render = {
            val ctx = localized(activity, tag)
            title.text = ctx.getString(R.string.onboarding_language_title)
            sub.text = ctx.getString(R.string.onboarding_language_sub)
            note.text = ctx.getString(R.string.onboarding_language_note)
            start.text = ctx.getString(R.string.onboarding_start)
            AppLanguage.TAGS.forEach { code ->
                val chip = chips[code] ?: return@forEach
                val label = chipTexts[code] ?: return@forEach
                val selected = code == tag
                label.text = if (code.isEmpty()) ctx.getString(R.string.language_system) else AppLanguage.NATIVE[code] ?: code
                label.typeface = if (selected)
                    Typeface.create("sans-serif-medium", Typeface.BOLD)
                else Typeface.create("sans-serif", Typeface.NORMAL)
                label.setTextColor(activity.getColor(if (selected) R.color.on_accent else R.color.text_primary))
                chip.background = GradientDrawable().apply {
                    cornerRadius = dpf(activity, 13f)
                    setColor(activity.getColor(if (selected) R.color.accent else R.color.surface_high))
                    setStroke(dp(activity, 1f), activity.getColor(if (selected) R.color.accent_strong else R.color.outline))
                }
                // 고른 국기는 조금 크게 — 어느 것을 골랐는지 한눈에
                chipFlags[code]?.let { flag ->
                    flag.layoutParams = flag.layoutParams.apply {
                        width = dp(activity, if (selected) 24f else 22f)
                        height = dp(activity, if (selected) 24f else 22f)
                    }
                }
            }
            // 아랍어를 고르면 카드도 오른쪽에서 왼쪽으로 — 실제 앱 화면과 같은 방향으로 미리 본다
            val rtl = AppLanguage.isRtl(tag)
            card.layoutDirection = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            note.textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LOCALE
        }
        render()

        val scroll = ScrollView(activity).apply {
            isFillViewport = false
            clipToPadding = false
            addView(card, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        val outer = FrameLayout(activity).apply {
            setPadding(dp(activity, 14f), dp(activity, 18f), dp(activity, 14f), dp(activity, 18f))
            addView(scroll, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        dialog.setContentView(outer)
        dialog.setOnShowListener {
            dialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setDimAmount(0.72f)
                setGravity(Gravity.CENTER)
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(0.72f)
            setGravity(Gravity.CENTER)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    /**
     * 고른 언어의 문구를 읽기 위한 컨텍스트 — 앱을 다시 그리지 않고도 카드가 미리 바뀐다.
     */
    @SuppressLint("AppBundleLocaleChanges")
    private fun localized(activity: Activity, tag: String): Context {
        if (tag.isEmpty()) return activity
        return runCatching {
            val locale = Locale.forLanguageTag(tag)
            val config = Configuration(activity.resources.configuration)
            config.setLocale(locale)
            config.setLocales(LocaleList(locale))
            activity.createConfigurationContext(config)
        }.getOrDefault(activity)
    }
}
