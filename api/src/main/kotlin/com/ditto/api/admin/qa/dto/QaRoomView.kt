package com.ditto.api.admin.qa.dto

import com.ditto.common.exception.ErrorCode
import com.ditto.domain.chat.entity.ChatEndReason
import com.ditto.domain.chat.entity.ChatPeriod
import com.ditto.domain.chat.entity.ChatRoom
import com.ditto.domain.chat.entity.ChatMessageType
import com.ditto.domain.chat.entity.ChatRoomStatus
import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.chat.entity.ChatVoteCloseReason
import java.time.LocalDateTime

/** 콘솔 목록의 한 줄. 인원은 나가지 않은 사람만 센다. */
class QaRoomSummary(
    val roomId: Long,
    val sourceType: ChatRoomType,
    val sourceLabel: String?,
    val status: ChatRoomStatus,
    val opensAt: LocalDateTime,
    val expiresAt: LocalDateTime,
    val realMembers: List<QaMember>,
    val dummyCount: Int,
    val lastMessageAt: LocalDateTime?,
) {
    val memberCount: Int = realMembers.size + dummyCount

    val isEnded: Boolean = status == ChatRoomStatus.ENDED
}

class QaRoomView(
    val now: LocalDateTime,
    val roomId: Long,
    val sourceType: ChatRoomType,
    val status: ChatRoomStatus,
    val opensAt: LocalDateTime,
    val expiresAt: LocalDateTime,
    val endReason: ChatEndReason?,
    /** 시크릿 매칭은 이 시각을 라운드 시각(금·토 20:00)과 비교해 다시 넣을지 정한다. */
    val endedAt: LocalDateTime?,
    val members: List<QaRoomMember>,
    val messages: List<QaRoomMessage>,
    val votes: List<QaVote>,
    /** 두 사람 방은 [채팅 종료], 그룹은 [나가기]. 앱의 [ChatRoom.canEndByUser]를 그대로 받는다. */
    val canEndByUser: Boolean,
    val leaveDissolvesRoom: Boolean,
    /** 재매칭 방이면 그 쌍이 나온 그룹 방. */
    val sourceGroupRoomId: Long?,
    /** 첫 대화 힌트 상태와 이유. */
    val hintState: String,
) {
    /** 앱을 쓸 수 없는 더미는 뒤로 보내 보내기·투표 칸의 기본 선택이 되지 않게 한다. */
    val activeDummies: List<QaMember> = members
        .filter { it.isDummy && !it.hasLeft }
        .map { it.member }
        .sortedBy { it.isUnavailable }

    /** 그룹은 한 명이 나가도 방이 이어지고, 두 사람 방은 나가는 것이 곧 종료다. */
    val isGroup: Boolean = sourceType == ChatRoomType.GROUP

    val isEnded: Boolean = status == ChatRoomStatus.ENDED

    val isScheduled: Boolean = status == ChatRoomStatus.SCHEDULED

    val notOpenedErrorCode: String = ErrorCode.CHAT_ROOM_NOT_OPENED.code

    val endedErrorCode: String = ErrorCode.CHAT_ROOM_ENDED.code

    /** 개방 전 방을 열어 보려고 서버 시각을 옮길 때 쓰는 시각. 스케줄러가 다음 분에 연다. */
    val justAfterOpen: LocalDateTime = opensAt.plusMinutes(1)

    /** 다음 주 이후에 열리는 방(재매칭 등). 그 시각으로 옮기면 이번 주 열린 방이 모두 마감된다. */
    val opensAfterCurrentWeekend: Boolean = opensAt >= ChatPeriod.weekendOf(now).expiresAt

    val openVote: QaVote? = votes.firstOrNull { it.isOpen }

    val closedVotes: List<QaVote> = votes.filterNot { it.isOpen }
}

class QaRoomMember(
    val member: QaMember,
    val isDummy: Boolean,
    val hasLeft: Boolean,
    val lastReadMessageId: Long?,
)

class QaRoomMessage(
    val messageId: Long,
    val sender: QaMember,
    val isFromDummy: Boolean,
    val messageType: ChatMessageType,
    val content: String,
    val systemMeaning: String?,
    val sentAt: LocalDateTime,
    val unreadCount: Int,
    val parentMessageId: Long?,
) {
    // 첫 대화 힌트도 서버가 만든 안내라 SYSTEM 처럼 가운데 줄로 그린다.
    val isSystem: Boolean = messageType.isServerGenerated

    val isImage: Boolean = messageType == ChatMessageType.IMAGE
}

/** 그룹 만남 투표. 투표자는 나가지 않은 멤버만 센다(앱 집계와 같다). */
class QaVote(
    val voteId: Long,
    val isOpen: Boolean,
    val allowMultiple: Boolean,
    val votedCount: Int,
    val totalMembers: Int,
    val closedReason: ChatVoteCloseReason?,
    val placeOptions: List<QaVoteOption>,
    val timeOptions: List<QaVoteOption>,
)

class QaVoteOption(
    val optionId: Long,
    val label: String,
    val voters: List<QaMember>,
)
