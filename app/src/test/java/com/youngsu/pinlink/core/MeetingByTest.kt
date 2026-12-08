package com.youngsu.pinlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 약속 장소를 찍은 사람 표시 (v1.1.4).
 *
 * 예전 방에는 `meetingBy` 에 멤버 **ID** 가 그대로 저장돼 있어 화면에 `Set by dev-mina` 처럼
 * 노출됐다. 지금 방 멤버 목록에서 ID 를 찾아 **표시 이름**으로 바꾸고, 방에 없는 ID 는
 * 절대 그대로 보여 주지 않는다(화면이 '방 멤버'로 대체).
 */
class MeetingByTest {

    private fun member(id: String, name: String) =
        Member(id, name, "#FF2E63", 37.4, 127.1, 68, false, 1L)

    private val members = listOf(
        member("dev-mina", "Mina"),
        member("dev-hong", "홍"),
        member("6f1c2a9b8d7e4f3a2b1c0d9e", "지우")
    )

    @Test
    fun `멤버 ID 는 그 사람의 표시 이름으로 바뀐다`() {
        assertEquals("Mina", MeetingBy.displayName("dev-mina", members))
        assertEquals("홍", MeetingBy.displayName("dev-hong", members))
    }

    @Test
    fun `24자리 기기 ID 도 표시 이름으로 바뀐다`() {
        assertEquals("지우", MeetingBy.displayName("6f1c2a9b8d7e4f3a2b1c0d9e", members))
    }

    @Test
    fun `이름이 그대로 저장된 옛 값은 그대로 보여 준다`() {
        assertEquals("Mina", MeetingBy.displayName("Mina", members))
        // 방에 없는 사람이 붙인 이름도 사람이 쓴 이름이면 그대로 (ID 가 아니므로)
        assertEquals("수진", MeetingBy.displayName("수진", listOf(member("dev-mina", "Mina"))))
    }

    @Test
    fun `나간 멤버의 ID 는 빈 값 - 화면이 안전한 문구로 대체한다`() {
        assertEquals("", MeetingBy.displayName("dev-gone", members))
        assertEquals("", MeetingBy.displayName("a1b2c3d4e5f60718293a4b5c", members))
    }

    @Test
    fun `빈 값은 빈 값`() {
        assertEquals("", MeetingBy.displayName("", members))
        assertEquals("", MeetingBy.displayName("   ", members))
    }

    @Test
    fun `이름이 비어 있는 멤버는 ID 를 보여 주지 않는다`() {
        val quiet = listOf(Member("dev-quiet", "  ", "#FF2E63", 37.4, 127.1, 68, false, 1L))
        assertEquals("", MeetingBy.displayName("dev-quiet", quiet))
    }

    @Test
    fun `ID 모양 판별`() {
        assertTrue(MeetingBy.looksLikeId("dev-mina"))
        assertTrue(MeetingBy.looksLikeId("a1b2c3d4e5f60718293a4b5c"))
        assertFalse(MeetingBy.looksLikeId("Mina"))
        assertFalse(MeetingBy.looksLikeId(""))
        assertFalse(MeetingBy.looksLikeId("판교역"))
    }

    @Test
    fun `멤버가 이름을 바꾸면 지금 이름으로 보여 준다`() {
        val renamed = listOf(member("dev-mina", "미나"))
        assertEquals("미나", MeetingBy.displayName("dev-mina", renamed))
    }
}
