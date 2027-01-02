package com.ditto.api.review.dto

import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.member.entity.Member
import com.ditto.domain.review.entity.ChatEndType
import com.ditto.domain.review.entity.MemberReview
import com.ditto.domain.review.entity.ReviewAnswer
import com.ditto.domain.review.entity.ReviewProgressStatus
import java.time.LocalDateTime

/**
 * 내 미완료 평가 하나. `matchType`·`matchId`는 엔티티와 같은 이름을 쓴다 — 배경은
 * `docs/domains/review.md` 명명 절 참고.
 *
 * @property questionVersion 이 평가가 묻는 문항 버전. null 이면 기존 문항이고 [endType] 은 무시해도 된다
 * @property endType 1:1 방이 끝난 방식(나 기준). 그룹과 옛 평가는 null
 */
data class MemberReviewResponse(
    val reviewId: Long,
    val matchType: ChatRoomType,
    val matchId: Long,
    val chatRoomId: Long,
    val availableAt: LocalDateTime,
    val status: ReviewProgressStatus,
    val answeredTargetCount: Int,
    val totalTargetCount: Int,
    val targets: List<ReviewTargetResponse>,
    val questionVersion: Int?,
    val endType: ChatEndType?,
) {
    companion object {
        fun of(
            review: MemberReview,
            answers: List<ReviewAnswer>,
            membersById: Map<Long, Member>,
            counterpartWantsByMemberId: Map<Long, Boolean?>,
        ): MemberReviewResponse = MemberReviewResponse(
            reviewId = review.id,
            matchType = review.matchType,
            matchId = review.matchId,
            chatRoomId = review.chatRoomId,
            availableAt = review.availableAt,
            status = review.status,
            answeredTargetCount = answers.count { it.isAnswered },
            totalTargetCount = answers.size,
            targets = answers.map {
                ReviewTargetResponse.of(
                    answer = it,
                    member = membersById[it.reviewedMemberId],
                    counterpartWantsRematch = counterpartWantsByMemberId[it.reviewedMemberId],
                )
            },
            questionVersion = review.questionVersion,
            endType = review.endType,
        )
    }
}
