package com.ditto.api.admin.member.dto

import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.review.entity.ReviewAnswerContent
import java.time.LocalDate
import java.time.LocalDateTime

/** 회원 한 명이 받은 평가와 쓴 평가. */
class MemberReviewsView(
    val member: MemberSummary,
    val received: MemberReviewList,
    val written: MemberReviewList,
)

/** 행은 낸 평가만 최근에 낸 순으로 담고, 아직 내지 않은 평가는 수만 센다. */
class MemberReviewList(
    val rows: List<MemberReviewRow>,
    val pendingCount: Int,
) {
    val rating: AverageRating = AverageRating.of(rows.map { it.content.rating })
}

/** 상대는 받은 평가면 쓴 사람, 쓴 평가면 대상이다. 회원 행이 지워졌으면 닉네임이 null 이다. */
class MemberReviewRow(
    val counterpartId: Long,
    val counterpartNickname: String?,
    val matchType: ChatRoomType,
    val weekStartedOn: LocalDate,
    val isRoomEnded: Boolean,
    val content: ReviewAnswerContent,
    val answeredAt: LocalDateTime,
)
