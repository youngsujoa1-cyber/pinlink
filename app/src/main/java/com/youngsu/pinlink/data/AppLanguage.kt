package com.youngsu.pinlink.data

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.youngsu.pinlink.R

/**
 * 앱 안에서 고르는 언어 — 첫 실행 카드와 설정에서 바꾼다.
 *
 * v1.1.0 — 5개에서 **12개 언어**로 늘렸다(ko·en·ja·zh·es·pt·fr·de·id·vi·hi·ar).
 *  · 빈 태그("")는 '기기 언어 따르기'다.
 *  · 각 언어에는 **원형 국기**([R.drawable.flag_kr] …)가 있어 카드에서 한눈에 알아본다.
 *  · 아랍어는 오른쪽에서 왼쪽(RTL)으로 읽는다 — Android 가 레이아웃을 뒤집고,
 *    매니페스트의 `android:supportsRtl="true"` 가 이미 켜져 있다.
 *
 * AppCompatDelegate.setApplicationLocales 가 열려 있는 화면을 모두 새 언어로 다시 만든다.
 */
object AppLanguage {

    /** 선택 목록 순서 — "" 는 '기기 언어 따르기' */
    val TAGS = listOf("", "ko", "en", "ja", "zh", "es", "pt", "fr", "de", "id", "vi", "hi", "ar")

    /** 목록에 보이는 이름 — 어느 언어로 열려 있어도 자기 언어를 알아보게 */
    val NATIVE = mapOf(
        "" to "기기 언어",
        "ko" to "한국어",
        "en" to "English",
        "ja" to "日本語",
        "zh" to "中文",
        "es" to "Español",
        "pt" to "Português",
        "fr" to "Français",
        "de" to "Deutsch",
        "id" to "Bahasa Indonesia",
        "vi" to "Tiếng Việt",
        "hi" to "हिन्दी",
        "ar" to "العربية"
    )

    /** 원형 국기 — 언어 카드·설정 목록에 쓴다 (기기 언어는 지구 아이콘) */
    private val FLAGS = mapOf(
        "" to R.drawable.flag_system,
        "ko" to R.drawable.flag_kr,
        "en" to R.drawable.flag_en,
        "ja" to R.drawable.flag_ja,
        "zh" to R.drawable.flag_zh,
        "es" to R.drawable.flag_es,
        "pt" to R.drawable.flag_pt,
        "fr" to R.drawable.flag_fr,
        "de" to R.drawable.flag_de,
        "id" to R.drawable.flag_id,
        "vi" to R.drawable.flag_vi,
        "hi" to R.drawable.flag_hi,
        "ar" to R.drawable.flag_ar
    )

    fun flagOf(tag: String): Int = FLAGS[tag] ?: R.drawable.flag_system

    /** 오른쪽에서 왼쪽으로 읽는 언어인가 (아랍어) */
    fun isRtl(tag: String): Boolean = tag == "ar"

    fun currentTag(): String {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty) return ""
        val language = locales.toLanguageTags().substringBefore(',').substringBefore('-')
        return if (language in TAGS) language else ""
    }

    fun apply(tag: String) {
        AppCompatDelegate.setApplicationLocales(
            if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList()
            else LocaleListCompat.forLanguageTags(tag)
        )
    }
}
