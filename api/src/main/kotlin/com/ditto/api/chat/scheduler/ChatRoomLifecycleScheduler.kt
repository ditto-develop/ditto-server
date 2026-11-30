package com.ditto.api.chat.scheduler

import com.ditto.api.chat.quiz.QuizHintService
import com.ditto.api.chat.service.ChatRoomEndService
import com.ditto.api.chat.websocket.ChatStompDestinations
import com.ditto.api.config.SchedulerLockDurations
import com.ditto.api.match.service.UnansweredGroupInvitationJoiner
import com.ditto.api.match.service.UnformedGroupNotifier
import com.ditto.api.notification.notifier.ChatEndingSoonNotifier
import com.ditto.api.notification.notifier.ChatNoMessageNotifier
import com.ditto.api.notification.notifier.ChatRoomOpenedNotifier
import com.ditto.api.notification.notifier.RematchNotifier
import com.ditto.api.notification.notifier.ReviewRequestNotifier
import com.ditto.api.rematch.service.RematchChatRoomOpener
import com.ditto.api.review.service.EndedChatReviewOpener
import com.ditto.api.system.ServerTimeProvider
import com.ditto.api.support.runCatchingExceptions
import com.ditto.domain.chat.entity.ChatRoom
import io.github.oshai.kotlinlogging.KotlinLogging
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock
import org.springframework.messaging.simp.SimpMessagingTemplate
import java.time.LocalDateTime
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 채팅방을 예약하고 열고 마감하는 스케줄러.
 *
 * 성사된 재매칭의 방 예약도 여기서 한다 — 성사 트랜잭션은 방을 만들지 않는다(방 생성 실패가
 * 평가 제출을 되돌리면 안 된다). 월~수 성사는 곧바로 열리지만(#401) 한 주기(1분) 늦는 것은 감수한다.
 *
 * 전이 로직은 [ChatRoomEndService]에 있고 사용자 종료와 공유한다.
 *
 * **개방·마감·임박 알림은 [ServerTimeProvider]의 서버 시각으로 판단한다**(#146) — 어드민 시각 오버라이드를
 * 따른다. 1:1·그룹 방도 같은 시계로 기간을 잡아 만든다(#218, `ChatService`). 재매칭 예약만 구간을 실제 시각으로 잡는다 —
 * 예약은 `opens_at`을 저장하는데 가짜 시각이 박히면 오버라이드를 끈 뒤 그 방이 미래에 갇힌다. 바로 열지와 성사 알림 문구는
 * 같은 주기의 개방과 어긋나지 않게 서버 시각으로 정한다(#401).
 *
 * 판단이 서버 시각을 봐야 하는 이유: 접근 검사([com.ditto.api.chat.service.ChatRoomAccessChecker])는
 * 시각이 아니라 `status`만 보고, `status`를 바꾸는 경로가 이 스케줄러뿐이다. 여기가 실제 시각을 쓰면
 * 어드민이 시각을 채팅 요일로 맞춰도 방이 열리지 않는다.
 *
 * **오버라이드를 `expires_at` 이후로 옮기면 그 방들이 마감되고 되돌릴 수 없다**(`ACTIVE → ENDED`는
 * 한 번만 일어난다). 시각 오버라이드로 채팅 종료·평가 개방을 확인하려면 감수해야 하는 대가다.
 *
 * 개방을 먼저 하고 마감을 나중에 한다. 순서를 뒤집으면 개방과 동시에 기한이 지난 방이
 * 다음 주기까지 열린 채로 남는다. 둘 다 멱등이라 주기가 겹치거나 건너뛰어도 결과가 같다.
 *
 * 마감한 방의 평가는 곧바로 열고, 그와 별개로 놓친 방을 매 주기 복구한다 — 채팅 종료와 평가 생성을
 * 한 트랜잭션으로 묶지 않기 때문에(계획서 ⑤-1) 종료만 되고 평가가 안 열린 방이 남을 수 있다.
 *
 * 그룹 미응답 자동 참여와 인원 미달 안내도 여기서 한다. 응답 마감(금요일 00:00)이 채팅 개방과 같은 순간이라
 * 개방을 보는 이 스케줄러가 마감도 함께 본다. 인원 미달 안내는 그룹 상태를 바꾸지 않고 알림만 남기며,
 * 재발송은 알림 유형의 중복 정책이 막는다.
 *
 * 첫 대화 힌트(IMP-1)도 개방 직후 여기서 남기고 방 토픽으로 보낸다. 개방 생성과 누락 복구가 같은 경로라
 * 주말 중 수락으로 처음부터 열린 방도 다음 주기에 잡힌다([QuizHintService]). 힌트는 알림을 보내지 않는다 —
 * 같은 순간 '채팅방 오픈' 알림이 나간다.
 *
 * 알림(채팅방 오픈·평가 요청·종료 임박·첫 메시지 리마인드)도 여기서 남긴다. 각 전이가 커밋된 뒤에 부르므로 롤백된 전이의 알림이
 * 남지 않고, 알림 적재 실패는 흡수되므로 생명주기 처리를 막지 않는다.
 */
@Component
class ChatRoomLifecycleScheduler(
    private val chatRoomEndService: ChatRoomEndService,
    private val endedChatReviewOpener: EndedChatReviewOpener,
    private val rematchChatRoomOpener: RematchChatRoomOpener,
    private val reviewRequestNotifier: ReviewRequestNotifier,
    private val rematchNotifier: RematchNotifier,
    private val chatEndingSoonNotifier: ChatEndingSoonNotifier,
    private val chatRoomOpenedNotifier: ChatRoomOpenedNotifier,
    private val chatNoMessageNotifier: ChatNoMessageNotifier,
    private val unformedGroupNotifier: UnformedGroupNotifier,
    private val unansweredGroupInvitationJoiner: UnansweredGroupInvitationJoiner,
    private val serverTimeProvider: ServerTimeProvider,
    private val quizHintService: QuizHintService,
    private val messagingTemplate: SimpMessagingTemplate,
) {

    @Scheduled(cron = "\${chat.lifecycle.scheduler.cron:0 * * * * *}")
    @SchedulerLock(
        name = "chat-room-lifecycle",
        lockAtMostFor = SchedulerLockDurations.EVERY_MINUTE_AT_MOST,
        lockAtLeastFor = SchedulerLockDurations.EVERY_MINUTE_AT_LEAST,
    )
    fun sweep() {
        val serverNow = serverTimeProvider.now()
        // 예약 → 그룹 자동 참여 → 개방 → 마감 순으로 둔다. 예약된 방이 같은 주기에 열릴 수는
        // 있다 — 오버라이드가 예약된 개방 시각 이후를 가리키면 openDue 가 곧바로 집어간다.
        rematchChatRoomOpener.openMissing(now = LocalDateTime.now(), serverNow = serverNow)
        // 자동 참여를 개방 앞에 둔다. 개방을 기다리던 방에 들어간 사람도 같은 주기에 오픈 알림을 받는다.
        // 이미 열린 방에 들어간 사람은 개방 대상이 아니라 따로 넘긴다.
        val autoJoinedOpenRooms = joinUnansweredGroupInvitations(serverNow)
        val opened = chatRoomEndService.openDue(serverNow)
        chatRoomOpenedNotifier.notifyOpened(opened + autoJoinedOpenRooms)
        createHints(serverNow)

        val ended = chatRoomEndService.endExpired(serverNow)
        val endedRoomIds = ended.map { it.id }
        endedChatReviewOpener.openFor(endedRoomIds)
        val recoveredRoomIds = endedChatReviewOpener.openMissing()
        reviewRequestNotifier.notifyFor(endedRoomIds)
        // 복구한 방은 평가 요청을 다시 보내지 않지만, 평가지가 없어 미뤄 둔 재매칭 신청은 보낸다.
        rematchNotifier.notifyWaitingRequestsFor((endedRoomIds + recoveredRoomIds).distinct())

        // 종료 임박 알림은 마감 뒤에 둔다 — 이번 주기에 끝난 방이 "곧 종료" 대상으로 잡히지 않는다.
        chatEndingSoonNotifier.notifyEndingSoon(serverNow)
        chatNoMessageNotifier.notifyNoMessage(serverNow)

        // 자동 참여 뒤에 둔다. 인원이 모자란 그룹의 자동 참여자도 안내를 받는다.
        unformedGroupNotifier.notifyUnformed(serverNow)
    }

    /** 개방 앞에 있어서 여기서 실패해도 같은 주기의 개방·마감은 돌게 한다. */
    private fun joinUnansweredGroupInvitations(serverNow: LocalDateTime): List<ChatRoom> =
        runCatchingExceptions { unansweredGroupInvitationJoiner.joinUnanswered(serverNow) }
            .onFailure { logger.warn(it) { "그룹 미응답 자동 참여 단계 실패, 다음 주기에 다시 한다" } }
            .getOrDefault(emptyList())

    /**
     * 힌트는 부가 기능이라 여기서 실패해도 같은 주기의 마감·평가 개방·알림을 막지 않는다. 남은 방은 다음 주기가 다시 집는다.
     * 브로드캐스트가 실패한 힌트는 저장돼 있어 재접속 조회로 보인다.
     */
    private fun createHints(serverNow: LocalDateTime) {
        runCatchingExceptions {
            quizHintService.createMissing(serverNow).forEach { hint ->
                runCatchingExceptions { messagingTemplate.convertAndSend(ChatStompDestinations.roomTopic(hint.roomId), hint) }
                    .onFailure { logger.warn(it) { "첫 대화 힌트 브로드캐스트 실패 — 저장은 됐다: roomId=${hint.roomId}" } }
            }
        }.onFailure { logger.warn(it) { "첫 대화 힌트 단계 실패 — 다음 주기에 다시 시도한다" } }
    }

    companion object {
        private val logger = KotlinLogging.logger {}
    }
}
