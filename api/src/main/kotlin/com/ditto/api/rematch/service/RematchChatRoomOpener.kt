package com.ditto.api.rematch.service

import com.ditto.api.chat.service.ChatService
import com.ditto.api.notification.message.NotificationMessages
import com.ditto.api.notification.service.NotificationAppender
import com.ditto.api.support.runCatchingExceptions
import com.ditto.domain.chat.entity.ChatPeriod
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.rematch.entity.Rematch
import com.ditto.domain.rematch.repository.RematchRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import org.springframework.stereotype.Component

/**
 * 성사된 재매칭에 채팅방을 예약한다 — 재매칭 트랙과 채팅 트랙을 잇는 어댑터.
 *
 * **성사 트랜잭션은 방을 만들지 않는다.** 성사는 평가 제출 중에 확정되므로(`RematchSubmitter`), 방 생성을
 * 그 트랜잭션에 묶으면 방 생성 실패가 평가 제출을 되돌린다. 대신 "성사됐는데 방이 없다"를 정상 상태로
 * 두고 이 어댑터가 맞춘다. 방이 곧 처리 완료 기록이라 별도 표시나 이벤트 전달 장치가 필요 없다.
 *
 * 성사 직후 즉시 만드는 경로는 두지 않는다. 월~수 성사는 곧바로 열리지만(#401) 스케줄러 한 주기(1분) 안에
 * 만들어지므로 성사 트랜잭션에 묶을 만큼 급하지 않다.
 *
 * 성사된 쌍마다 방을 하나씩 만들며 **"같은 쌍의 방이 이미 있는지"는 보지 않는다**(ADR 0017).
 * 같은 두 사람이 서로 다른 주의 그룹에서 각각 성사되고 두 제출이 같은 주에 몰리면 방이 둘 열린다 —
 * 막지 않는 쪽을 택했고, 막으면 건너뛴 쌍에 처리 기록이 남지 않아 예약 조회에 영구 잔류한다.
 * 같은 `rematch` 하나에 방이 둘 생기는 것은 `chat_room_uk_1`이 막는다.
 */
@Component
class RematchChatRoomOpener(
    private val rematchRepository: RematchRepository,
    private val chatService: ChatService,
    private val memberRepository: MemberRepository,
    private val notificationAppender: NotificationAppender,
) {
    /**
     * 방이 없는 성사분에 방을 예약한다. 스케줄러가 주기적으로 부른다.
     *
     * 쌍마다 격리한다 — `createRematchRoom`이 다른 빈이라 호출마다 자기 트랜잭션을 얻으므로 한 쌍이
     * 실패해도 그 쌍만 롤백된다. 배치 전체를 한 트랜잭션으로 묶으면 뒤쪽 한 건 때문에 앞서 성공한
     * 것까지 폐기되고, 조회가 그 쌍을 매 주기 다시 집어오므로 한 쌍이 예약을 영구히 막는다.
     *
     * 개방 구간은 실제 시각 [now]로 잡고(`opens_at`에 가짜 시각이 박히면 오버라이드를 끈 뒤 방이 미래에 갇힌다),
     * 바로 열지와 성사 알림 문구는 서버 시각 [serverNow]로 정한다. 같은 주기의 개방(`openDue`)이 서버 시각을 따르므로,
     * 둘을 다른 시계로 정하면 QA 시각 오버라이드에서 "월요일에 열려요"와 '채팅방 오픈' 알림이 함께 나간다.
     *
     * @return 이번 호출로 새로 만들어진 방 수
     */
    fun openMissing(now: LocalDateTime, serverNow: LocalDateTime = now): Int {
        val matched = rematchRepository.findMatchedWithoutChatRoom(RESERVE_BATCH_SIZE)
        if (matched.isEmpty()) {
            return 0
        }

        val opened = matched.count { rematch ->
            runCatchingExceptions { reserve(rematch, now, serverNow) }
                .onFailure { logger.warn(it) { "재매칭 방 예약 실패 — 다음 주기로 넘긴다: rematchId=${rematch.id}" } }
                .getOrDefault(false)
        }
        logger.info { "재매칭 방 예약: 대상 ${matched.size}건 중 ${opened}건 생성" }
        return opened
    }

    /**
     * 재매칭 대화 구간(월 00:00 ~ 목 00:00, [ChatPeriod.rematchFrom])에 방을 예약한다(#401).
     * 월~수에 성사되면 그 자리에서 열고, 목~일에 성사되면 다음 월요일에 연다.
     *
     * 기준을 `max(성사 시각, 예약 시점)`으로 두는 이유는 예약이 밀린 경우다 — 성사 주의 목요일이 이미
     * 지났다면 그 구간에는 열 수 없고, 열 수 있는 가장 이른 구간이 답이다. 그 덕에 이미 닫힌 구간이 계산되지 않는다.
     *
     * @return 방을 예약했으면 `true`. 건너뛴 것을 성공으로 세지 않으려고 돌려준다.
     */
    private fun reserve(rematch: Rematch, now: LocalDateTime, serverNow: LocalDateTime): Boolean {
        val matchedAt = rematch.matchedAt()
            ?: error("성사되지 않은 재매칭에는 방을 만들 수 없습니다: rematchId=${rematch.id}")

        // 탈퇴자가 섞인 쌍은 건너뛴다. 탈퇴는 미성사 쌍을 취소해 이 경로를 막지만
        // (`LeftMemberRematchCanceller`), 탈퇴 가드가 읽은 뒤 상대가 제출해 성사시키는 좁은 창이 남는다.
        // 방을 만들면 남은 한쪽이 아무도 없는 방에 들어가므로, 여기서 한 번 더 확인한다.
        if (hasLeftMember(rematch)) {
            logger.warn { "탈퇴자가 섞인 재매칭은 방을 만들지 않는다: rematchId=${rematch.id}" }
            return false
        }

        val memberIds = listOf(rematch.memberId1, rematch.memberId2)
        // 월~수 성사면 이 값이 그대로 `opens_at`이 된다. DB 정밀도(마이크로초)에 맞춰 둔다.
        val period = ChatPeriod.rematchFrom(maxOf(matchedAt, now).truncatedTo(ChronoUnit.MICROS))
        val chatRoomId = chatService.createRematchRoom(
            rematchId = rematch.id,
            memberIds = memberIds,
            period = period,
            now = serverNow,
        )
        val opensNow = period.isOpenedAt(serverNow)
        // 방은 이미 커밋됐다. 알림 실패를 여기서 올리면 [openMissing]이 "다음 주기로 넘긴다"고 세는데,
        // 예약 조회가 방 없는 쌍만 집으므로(`findMatchedWithoutChatRoom`) 그 쌍은 다시 오지 않는다.
        runCatchingExceptions { notifyMatched(rematch.memberId1, rematch.memberId2, chatRoomId, opensNow) }
            .onFailure { logger.warn(it) { "재매칭 성사 알림 실패 — 방은 예약됐다: rematchId=${rematch.id}" } }
        return true
    }

    /**
     * 성사 사실을 양쪽에 알린다. 방이 커밋된 뒤에 부르므로 방 없는 알림이 생기지 않는다.
     *
     * 알림은 방마다 한 번이다(`REMATCH_MATCHED`의 `target_id` = 방 ID) — 예약이 멱등해 같은 방을
     * 다시 만들려 해도 알림은 하나다. 문구에 상대 닉네임이 들어가므로 사람마다 따로 남긴다.
     *
     * [opensNow]가 거짓이면(목~일 성사) 방은 월요일에 열리고, 그때 '채팅방 오픈' 알림이 따로 나간다.
     */
    private fun notifyMatched(memberId1: Long, memberId2: Long, chatRoomId: Long, opensNow: Boolean) {
        val nicknamesById = memberRepository.findAllById(listOf(memberId1, memberId2))
            .associate { it.id to it.nickname }

        listOf(memberId1 to memberId2, memberId2 to memberId1).forEach { (receiverId, counterpartId) ->
            val counterpartNickname = nicknamesById[counterpartId] ?: return@forEach
            notificationAppender.append(
                memberId = receiverId,
                content = NotificationMessages.rematchMatched(counterpartNickname, opensNow),
                targetId = chatRoomId,
            )
        }
    }

    private fun hasLeftMember(rematch: Rematch): Boolean =
        memberRepository.countByIdInAndStatus(
            listOf(rematch.memberId1, rematch.memberId2),
            MemberStatus.LEFT,
        ) > 0

    companion object {
        private val logger = KotlinLogging.logger {}

        /** 한 번의 예약이 떠안을 최대 쌍 수. 장애 후 밀린 물량이 한 호출을 오래 잡지 않게 끊는다. */
        private const val RESERVE_BATCH_SIZE = 100
    }
}
