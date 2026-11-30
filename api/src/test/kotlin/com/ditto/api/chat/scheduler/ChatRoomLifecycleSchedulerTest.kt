package com.ditto.api.chat.scheduler

import com.ditto.api.chat.dto.ChatMessageResponse
import com.ditto.api.chat.quiz.QuizHintService
import com.ditto.api.chat.service.ChatRoomEndService
import com.ditto.api.notification.notifier.ChatEndingSoonNotifier
import com.ditto.api.notification.notifier.ChatNoMessageNotifier
import com.ditto.api.notification.notifier.ChatRoomOpenedNotifier
import com.ditto.api.match.service.UnansweredGroupInvitationJoiner
import com.ditto.api.match.service.UnformedGroupNotifier
import com.ditto.api.notification.notifier.RematchNotifier
import com.ditto.api.notification.notifier.ReviewRequestNotifier
import com.ditto.api.rematch.service.RematchChatRoomOpener
import com.ditto.api.review.service.EndedChatReviewOpener
import com.ditto.api.system.ServerTimeProvider
import com.ditto.domain.chat.ChatRoomFixture
import com.ditto.domain.chat.entity.ChatMessageType
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import java.time.LocalDateTime
import org.springframework.messaging.simp.SimpMessagingTemplate

/** 실제 시각과 확연히 달라, 넘어온 값만 보고 어느 시계인지 가릴 수 있는 오버라이드 시각. */
private val OVERRIDDEN_NOW = LocalDateTime.of(2020, 1, 1, 0, 0)

/**
 * 어느 호출이 어느 시계를 받는지 고정한다 — 저장(`opens_at`)은 실제 시각, 상태 전이 판단은 서버 시각(#146).
 * 규칙이 코드에만 있으면 누가 한쪽으로 통일해도 드러나지 않는다.
 */
class ChatRoomLifecycleSchedulerTest : FreeSpec({
    val chatRoomEndService = mockk<ChatRoomEndService>(relaxed = true)
    val endedChatReviewOpener = mockk<EndedChatReviewOpener>(relaxed = true)
    val rematchChatRoomOpener = mockk<RematchChatRoomOpener>(relaxed = true)
    val reviewRequestNotifier = mockk<ReviewRequestNotifier>(relaxed = true)
    val rematchNotifier = mockk<RematchNotifier>(relaxed = true)
    val chatEndingSoonNotifier = mockk<ChatEndingSoonNotifier>(relaxed = true)
    val chatRoomOpenedNotifier = mockk<ChatRoomOpenedNotifier>(relaxed = true)
    val chatNoMessageNotifier = mockk<ChatNoMessageNotifier>(relaxed = true)
    val unformedGroupNotifier = mockk<UnformedGroupNotifier>(relaxed = true)
    val unansweredGroupInvitationJoiner = mockk<UnansweredGroupInvitationJoiner>(relaxed = true)
    val serverTimeProvider = mockk<ServerTimeProvider>()
    val quizHintService = mockk<QuizHintService>(relaxed = true)
    val messagingTemplate = mockk<SimpMessagingTemplate>(relaxed = true)

    val scheduler = ChatRoomLifecycleScheduler(
        chatRoomEndService,
        endedChatReviewOpener,
        rematchChatRoomOpener,
        reviewRequestNotifier,
        rematchNotifier,
        chatEndingSoonNotifier,
        chatRoomOpenedNotifier,
        chatNoMessageNotifier,
        unformedGroupNotifier,
        unansweredGroupInvitationJoiner,
        serverTimeProvider,
        quizHintService,
        messagingTemplate,
    )

    // 호출 기록만 지운다(answers = false) — 기록이 쌓이면 다음 테스트의 verify 가 이전 호출까지 본다.
    beforeTest {
        clearMocks(
            chatRoomEndService,
            endedChatReviewOpener,
            rematchChatRoomOpener,
            reviewRequestNotifier,
            rematchNotifier,
            chatEndingSoonNotifier,
            chatRoomOpenedNotifier,
            chatNoMessageNotifier,
            unformedGroupNotifier,
            unansweredGroupInvitationJoiner,
            serverTimeProvider,
            quizHintService,
            messagingTemplate,
            answers = false,
        )
        every { serverTimeProvider.now() } returns OVERRIDDEN_NOW
    }

    "상태 전이 판단은 서버 시각을 쓴다 — 어드민이 시각을 옮기면 방이 열리고 닫힌다" {
        scheduler.sweep()

        verify { chatRoomEndService.openDue(OVERRIDDEN_NOW) }
        verify { chatRoomEndService.endExpired(OVERRIDDEN_NOW) }
        verify { chatEndingSoonNotifier.notifyEndingSoon(OVERRIDDEN_NOW) }
        verify { chatNoMessageNotifier.notifyNoMessage(OVERRIDDEN_NOW) }
        verify { unformedGroupNotifier.notifyUnformed(OVERRIDDEN_NOW) }
        verify { unansweredGroupInvitationJoiner.joinUnanswered(OVERRIDDEN_NOW) }
    }

    "재매칭 예약은 실제 시각으로 구간을 잡는다 — opens_at 에 가짜 시각이 저장되면 오버라이드를 꺼도 방이 미래에 갇힌다" {
        val reservedAt = slot<LocalDateTime>()

        scheduler.sweep()

        // 바로 열지와 성사 문구는 같은 주기의 개방처럼 서버 시각으로 정한다.
        verify { rematchChatRoomOpener.openMissing(capture(reservedAt), OVERRIDDEN_NOW) }
        (reservedAt.captured == OVERRIDDEN_NOW) shouldBe false
        (reservedAt.captured > LocalDateTime.of(2026, 1, 1, 0, 0)) shouldBe true
    }

    "마감된 방은 평가 개방과 평가 요청, 미뤄 둔 재매칭 신청 알림으로 이어진다" {
        scheduler.sweep()

        verify { endedChatReviewOpener.openFor(emptyList()) }
        verify { endedChatReviewOpener.openMissing() }
        verify { reviewRequestNotifier.notifyFor(emptyList()) }
        verify { rematchNotifier.notifyWaitingRequestsFor(emptyList()) }
    }

    "누락 복구로 평가가 열린 방에도 미뤄 둔 재매칭 신청을 보낸다" {
        every { chatRoomEndService.endExpired(any()) } returns listOf(ChatRoomFixture.group(id = 21L))
        every { endedChatReviewOpener.openMissing() } returns listOf(21L, 22L)

        scheduler.sweep()

        verify { reviewRequestNotifier.notifyFor(listOf(21L)) }
        verify { rematchNotifier.notifyWaitingRequestsFor(listOf(21L, 22L)) }
    }

    "이번 주기에 열린 방만 오픈 알림으로 넘긴다" {
        val opened = listOf(ChatRoomFixture.personal(id = 11L), ChatRoomFixture.group(id = 12L))
        every { chatRoomEndService.openDue(any()) } returns opened

        scheduler.sweep()

        verify { chatRoomOpenedNotifier.notifyOpened(opened) }
    }

    "그룹 미응답 자동 참여" - {

        "개방보다 먼저 돈다" {
            scheduler.sweep()

            verifyOrder {
                unansweredGroupInvitationJoiner.joinUnanswered(OVERRIDDEN_NOW)
                chatRoomEndService.openDue(OVERRIDDEN_NOW)
            }
        }

        "자동 참여로 사람이 들어간 열린 방도 오픈 알림으로 넘긴다" {
            val opened = listOf(ChatRoomFixture.personal(id = 11L))
            val autoJoinedOpenRooms = listOf(ChatRoomFixture.group(id = 12L))
            every { chatRoomEndService.openDue(any()) } returns opened
            every { unansweredGroupInvitationJoiner.joinUnanswered(any()) } returns autoJoinedOpenRooms

            scheduler.sweep()

            verify { chatRoomOpenedNotifier.notifyOpened(opened + autoJoinedOpenRooms) }
        }

        "자동 참여가 실패해도 같은 주기의 개방과 마감은 돈다" {
            every { unansweredGroupInvitationJoiner.joinUnanswered(any()) } throws IllegalStateException("db down")

            scheduler.sweep()

            verify { chatRoomEndService.openDue(OVERRIDDEN_NOW) }
            verify { chatRoomEndService.endExpired(OVERRIDDEN_NOW) }
        }
    }

    "개방 뒤 서버 시각으로 첫 대화 힌트를 만들고, 만든 힌트를 그 방 토픽으로 보낸다" {
        val hint = ChatMessageResponse(
            id = 31L,
            roomId = 11L,
            senderId = null,
            messageType = ChatMessageType.QUIZ_HINT,
            content = "{}",
            imageUrl = null,
            createdAt = OVERRIDDEN_NOW,
            unreadCount = 0,
        )
        every { quizHintService.createMissing(OVERRIDDEN_NOW) } returns listOf(hint)

        scheduler.sweep()

        verifyOrder {
            chatRoomEndService.openDue(OVERRIDDEN_NOW)
            quizHintService.createMissing(OVERRIDDEN_NOW)
        }
        verify { messagingTemplate.convertAndSend("/sub/chat/rooms/11", hint) }
    }

    "힌트 단계가 실패해도 같은 주기의 마감·평가 개방·알림은 그대로 돈다" {
        every { quizHintService.createMissing(any()) } throws IllegalStateException("db down")

        scheduler.sweep()

        verify { chatRoomEndService.endExpired(OVERRIDDEN_NOW) }
        verify { endedChatReviewOpener.openMissing() }
        verify { chatEndingSoonNotifier.notifyEndingSoon(OVERRIDDEN_NOW) }
        verify { unformedGroupNotifier.notifyUnformed(OVERRIDDEN_NOW) }
    }

    "힌트 하나의 브로드캐스트가 실패해도 다음 힌트는 보낸다" {
        val first = ChatMessageResponse(1L, 11L, null, ChatMessageType.QUIZ_HINT, "{}", null, OVERRIDDEN_NOW, 0)
        val second = first.copy(id = 2L, roomId = 12L)
        every { quizHintService.createMissing(any()) } returns listOf(first, second)
        every { messagingTemplate.convertAndSend("/sub/chat/rooms/11", first) } throws IllegalStateException("broker down")

        scheduler.sweep()

        verify { messagingTemplate.convertAndSend("/sub/chat/rooms/12", second) }
        verify { chatRoomEndService.endExpired(OVERRIDDEN_NOW) }
    }
})
