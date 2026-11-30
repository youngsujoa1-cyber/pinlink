package com.youngsu.pinlink.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * '종료' 동작 고정 (v1.1.1) — 안드로이드 없이 JVM 에서 돈다 (`./gradlew testDebugUnitTest`).
 *
 * 확인하는 것
 *  1) 위치 공유 중지 — 공유 중이던 방이 모두 '숨김'이 되고 서버에 알릴 방이 정확히 잡힌다
 *  2) 포그라운드 서비스 정지 — 공유가 하나도 남지 않아 서비스를 다시 켜는 조건이 성립하지 않는다
 *  3) 액티비티 종료 — 계획에 화면·태스크 종료가 항상 들어 있다
 *  4) 재시작 경로 없음 — 종료 상태를 저장하면 다시 열어도 자동으로 공유가 살아나지 않는다
 */
class QuitFlowTest {

    private val now = 1_800_000_000_000L

    private fun room(
        code: String,
        mode: ShareMode,
        expiresAt: Long = 0L,
        openedAt: Long = 0L
    ) = RoomEntry(
        code = code,
        shareMode = mode,
        startedAt = if (mode.isSharing) now - 60_000L else 0L,
        expiresAt = expiresAt,
        openedAt = openedAt
    )

    @Test
    fun `공유 중이던 방은 모두 숨김이 된다`() {
        val rooms = listOf(
            room("FAMLY1", ShareMode.ALWAYS),
            room("DAERI8", ShareMode.HOUR_8, expiresAt = now + 3_600_000L)
        )
        val paused = QuitFlow.afterQuit(rooms)

        assertEquals(2, paused.size)
        assertTrue(paused.all { it.shareMode == ShareMode.PAUSED })
        assertTrue(paused.all { it.expiresAt == 0L && it.startedAt == 0L })
    }

    @Test
    fun `이미 숨김이던 방은 그대로 둔다`() {
        val pausedRoom = room("WORK22", ShareMode.PAUSED)
        val paused = QuitFlow.afterQuit(listOf(room("FAMLY1", ShareMode.ALWAYS), pausedRoom))

        assertEquals(ShareMode.PAUSED, paused[1].shareMode)
        assertEquals(pausedRoom, paused[1])
    }

    @Test
    fun `종료 뒤에는 위치를 올릴 방이 없다 - 서비스가 다시 켜지지 않는다`() {
        val rooms = listOf(room("FAMLY1", ShareMode.ALWAYS), room("DAERI8", ShareMode.HOUR_1, now + 1L))
        val paused = QuitFlow.afterQuit(rooms)

        assertTrue(RoomLedger.sharingCodes(paused, now).isEmpty())
        assertTrue(QuitFlow.autoResumeCodes(rooms, now).isEmpty())
    }

    @Test
    fun `서버에 숨김을 알릴 방은 종료 직전에 공유 중이던 방이다`() {
        val rooms = listOf(
            room("FAMLY1", ShareMode.ALWAYS),
            room("DAERI8", ShareMode.PAUSED),
            // 이미 시간이 다 된 방은 공유 중이 아니다 (서버에도 이미 멈춤으로 알렸다)
            room("OLD999", ShareMode.HOUR_1, expiresAt = now - 1L)
        )
        val plan = QuitFlow.plan(rooms, now)

        assertEquals(listOf("FAMLY1"), plan.sharingCodes)
    }

    @Test
    fun `종료 계획은 서비스·위치·무전·타이머·알림·화면을 모두 내린다`() {
        val plan = QuitFlow.plan(listOf(room("FAMLY1", ShareMode.ALWAYS)), now)

        assertTrue(plan.stopService)
        assertTrue(plan.stopLocationUpdates)
        assertTrue(plan.stopRadio)
        assertTrue(plan.cancelTimers)
        assertTrue(plan.clearNotification)
        assertTrue(plan.finishActivity)
    }

    @Test
    fun `공유 중인 방이 없어도 종료 계획은 서비스와 화면을 내린다`() {
        val plan = QuitFlow.plan(listOf(room("FAMLY1", ShareMode.PAUSED)), now)

        assertTrue(plan.sharingCodes.isEmpty())
        assertTrue(plan.stopService)
        assertTrue(plan.finishActivity)
    }

    @Test
    fun `방과 순서는 그대로 남는다 - 다시 열면 채팅·약속 장소가 이어진다`() {
        val rooms = listOf(
            room("FAMLY1", ShareMode.ALWAYS, openedAt = 300L),
            room("DAERI8", ShareMode.HOUR_3, expiresAt = now + 1L, openedAt = 200L)
        )
        val plan = QuitFlow.plan(rooms, now)
        val paused = QuitFlow.afterQuit(rooms)

        assertEquals(listOf("FAMLY1", "DAERI8"), plan.keptRoomCodes)
        assertEquals(listOf("FAMLY1", "DAERI8"), paused.map { it.code })
        assertEquals(listOf(300L, 200L), paused.map { it.openedAt })
    }

    @Test
    fun `종료는 공유 시간 제한을 남기지 않는다 - 만료 시각 0`() {
        val paused = QuitFlow.afterQuit(listOf(room("DAERI8", ShareMode.HOUR_24, expiresAt = now + 86_400_000L)))

        assertEquals(0L, paused.first().expiresAt)
        assertFalse(paused.first().shareMode.hasExpiry)
        assertEquals(0L, paused.first().remaining(now))
    }
}
