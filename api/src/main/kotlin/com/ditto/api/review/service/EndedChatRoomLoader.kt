package com.ditto.api.review.service

import com.ditto.api.review.dto.EndedChatRoom
import com.ditto.domain.chat.entity.ChatEndReason
import com.ditto.domain.chat.entity.ChatMessageType
import com.ditto.domain.chat.entity.ChatRoom
import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.chat.repository.ChatMessageRepository
import com.ditto.domain.chat.repository.ChatRoomMemberRepository
import com.ditto.domain.match.repository.GroupMatchRepository
import com.ditto.domain.match.repository.PersonalMatchRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.review.entity.MemberReview
import io.github.oshai.kotlinlogging.KotlinLogging
import java.time.LocalDate
import java.time.LocalDateTime
import org.springframework.stereotype.Component

/**
 * 끝난 방, 또는 열린 방에서 나간 사람 한 명분으로 평가 입력 계약([EndedChatRoom])을 만든다.
 *
 * `chat_room`에 없는 값을 원본 매칭에서 읽어 채우므로 순수 변환이 아니다 — `quizSetId`는 원본 매칭에,
 * `weekStartedOn`은 그 퀴즈셋에 있다. 원본이 유형별로 다른 테이블이라는 사실도 여기서 흡수해,
 * 평가를 여는 쪽([EndedChatReviewOpener])은 유형을 신경 쓰지 않는다.
 * 1:1 방을 누가 끝냈는지도 방에 없어 나갈 때 남긴 SYSTEM 메시지의 보낸 사람으로 채운다(`ChatEndReason`).
 */
@Component
class EndedChatRoomLoader(
    private val chatRoomMemberRepository: ChatRoomMemberRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val personalMatchRepository: PersonalMatchRepository,
    private val groupMatchRepository: GroupMatchRepository,
    private val quizSetRepository: QuizSetRepository,
) {
    /**
     * 방 수만큼 조회하지 않도록 필요한 것을 먼저 일괄로 읽은 뒤 방마다 짝지운다.
     *
     * 평가를 열지 않는 유형([MemberReview.REVIEWABLE_MATCH_TYPES])은 조용히 빠진다 — 실패가 아니라
     * 정책이므로 로그를 남기지 않는다. 값이 빠진 방은 [toEndedChatRoom]이 건너뛰며 그때는 WARN 을 남긴다.
     * 그래서 돌려주는 목록이 입력보다 짧을 수 있다.
     */
    fun load(rooms: List<ChatRoom>): List<EndedChatRoom> = loadOpenedAt(rooms) { room -> room.endedAt }

    /**
     * 아직 열려 있는 방에서 나간 사람 한 명의 평가 입력값. 평가 가능 시각은 나간 시각이고,
     * 명단은 방 종료 때와 같은 최초 멤버 전원이다.
     */
    fun loadForLeaver(room: ChatRoom, leftAt: LocalDateTime): EndedChatRoom? =
        loadOpenedAt(listOf(room)) { _ -> leftAt }.singleOrNull()

    /** 평가 가능 시각만 부르는 쪽이 정한다. 방이 끝난 시각이거나, 그 사람이 나간 시각이다. */
    private fun loadOpenedAt(
        rooms: List<ChatRoom>,
        reviewAvailableAtOf: (ChatRoom) -> LocalDateTime?,
    ): List<EndedChatRoom> {
        val reviewableRooms = rooms.filter { it.sourceType in MemberReview.REVIEWABLE_MATCH_TYPES }
        if (reviewableRooms.isEmpty()) {
            return emptyList()
        }

        val quizSetIdByRoomId = findQuizSetIdByRoomId(reviewableRooms)
        val weekStartedOnByQuizSetId = findWeekStartedOnByQuizSetId(quizSetIdByRoomId.values)
        val participantIdsByRoomId = findParticipantIdsByRoomId(reviewableRooms)
        val leaverIdByRoomId = findPersonalRoomLeaverIdByRoomId(reviewableRooms)

        return reviewableRooms.mapNotNull { room ->
            toEndedChatRoom(
                room = room,
                quizSetId = quizSetIdByRoomId[room.id],
                weekStartedOnByQuizSetId = weekStartedOnByQuizSetId,
                participantIds = participantIdsByRoomId[room.id].orEmpty(),
                reviewAvailableAt = reviewAvailableAtOf(room),
                leaverId = leaverIdByRoomId[room.id],
            )
        }
    }

    /**
     * 방마다 원본 매칭을 타고 `quizSetId`를 찾는다. 원본이 없는 방은 map 에 담기지 않는다.
     *
     * 유형별로 한 번씩만 조회하며, 어느 테이블을 볼지는 `when`으로 정한다 — **유형이 늘면 컴파일 에러로
     * 결정을 강제한다.** 유형 비교로 두 갈래를 나누면(`partition`) 새 유형이 조용히 한쪽으로 흡수돼
     * 엉뚱한 테이블에서 원본을 찾다 실패한다.
     */
    private fun findQuizSetIdByRoomId(rooms: List<ChatRoom>): Map<Long, Long> {
        val quizSetIdByMatchId = rooms.groupBy { it.sourceType }
            .mapValues { (sourceType, sameTypeRooms) -> findQuizSetIdByMatchId(sourceType, sameTypeRooms) }

        return rooms.mapNotNull { room ->
            quizSetIdByMatchId[room.sourceType]?.get(room.sourceId)?.let { room.id to it }
        }.toMap()
    }

    private fun findQuizSetIdByMatchId(sourceType: ChatRoomType, rooms: List<ChatRoom>): Map<Long, Long> {
        val matchIds = rooms.map { it.sourceId }
        return when (sourceType) {
            ChatRoomType.PERSONAL -> personalMatchRepository.findAllById(matchIds).associate { it.id to it.quizSetId }
            ChatRoomType.GROUP -> groupMatchRepository.findAllById(matchIds).associate { it.id to it.quizSetId }
            // 평가를 열지 않는 유형이라 [load]가 이미 걸러낸다. 그 필터가 무너져도 여기서 배치를 깨뜨리지
            // 않도록 빈 map 을 돌려준다 — 그 방은 [toEndedChatRoom]이 WARN 과 함께 건너뛴다.
            ChatRoomType.REMATCH -> emptyMap()
        }
    }

    private fun findWeekStartedOnByQuizSetId(quizSetIds: Collection<Long>): Map<Long, LocalDate> =
        quizSetRepository.findAllById(quizSetIds).associate { it.id to it.weekStartedOn }

    // 나간 사람도 넣는다. 평가 대상과 재매칭 쌍이 모두 이 명단에서 나온다.
    private fun findParticipantIdsByRoomId(rooms: List<ChatRoom>): Map<Long, List<Long>> =
        chatRoomMemberRepository.findByRoomIdIn(rooms.map { it.id })
            .groupBy({ it.roomId }, { it.memberId })

    /**
     * 사용자가 끝낸 1:1 방마다 나간 사람. 1:1 방의 SYSTEM 메시지는 나갈 때 한 번 남는 것뿐이라 내용(암호문)은 보지 않는다.
     * 기록이 없는 방은 map 에 담기지 않는다.
     */
    private fun findPersonalRoomLeaverIdByRoomId(rooms: List<ChatRoom>): Map<Long, Long> {
        val leftRoomIds = rooms
            .filter { it.sourceType == ChatRoomType.PERSONAL && it.endReason == ChatEndReason.USER_ENDED }
            .map { it.id }
        if (leftRoomIds.isEmpty()) return emptyMap()

        return chatMessageRepository.findByRoomIdInAndMessageTypeOrderByIdAsc(leftRoomIds, ChatMessageType.SYSTEM)
            .mapNotNull { message -> message.senderId?.let { message.roomId to it } }
            .toMap()
    }

    /**
     * 조립에 필요한 값이 하나라도 없으면 그 방은 건너뛴다.
     *
     * 원본이 사라졌거나(탈퇴 hard delete 등) 종료 시각이 없는 방이 그렇다. 여기서 터뜨리면
     * 같은 배치의 정상 방들까지 막히므로, 건너뛰고 로그로만 남겨 다음 복구 주기에 다시 시도한다.
     */
    private fun toEndedChatRoom(
        room: ChatRoom,
        quizSetId: Long?,
        weekStartedOnByQuizSetId: Map<Long, LocalDate>,
        participantIds: List<Long>,
        reviewAvailableAt: LocalDateTime?,
        leaverId: Long?,
    ): EndedChatRoom? {
        val weekStartedOn = quizSetId?.let { weekStartedOnByQuizSetId[it] }

        if (quizSetId == null || weekStartedOn == null || reviewAvailableAt == null) {
            logger.warn {
                "평가를 열 수 없어 건너뜀: roomId=${room.id}, sourceType=${room.sourceType}, " +
                    "sourceId=${room.sourceId}, quizSetId=$quizSetId, " +
                    "weekStartedOn=${weekStartedOn != null}, reviewAvailableAt=$reviewAvailableAt"
            }
            return null
        }

        return EndedChatRoom(
            chatRoomId = room.id,
            matchType = room.sourceType,
            matchId = room.sourceId,
            quizSetId = quizSetId,
            weekStartedOn = weekStartedOn,
            participantIds = participantIds,
            reviewAvailableAt = reviewAvailableAt,
            endReason = room.endReason,
            leaverId = leaverId,
        )
    }

    companion object {
        private val logger = KotlinLogging.logger {}
    }
}
