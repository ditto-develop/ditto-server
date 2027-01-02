package com.ditto.api.admin.qa.dto

import com.ditto.api.admin.qa.QaRematchOutcome
import com.ditto.domain.review.entity.ChatEndType
import com.ditto.domain.review.entity.ReviewAnswerContent
import java.time.LocalDateTime

/**
 * 방에 열린 더미 한 명의 평가. 재매칭 의사는 그룹 평가에만 있다.
 * [questionVersion]이 있으면 1:1 방이 끝난 방식([endType])에 따라 앱과 같은 문항을 낸다.
 */
class QaReview(
    val reviewId: Long,
    val author: QaMember,
    val canRematch: Boolean,
    val targets: List<QaReviewTarget>,
    val questionVersion: Int? = null,
    val endType: ChatEndType? = null,
) {
    val pendingTargets: List<QaReviewTarget> = targets.filterNot { it.isAnswered }

    val hasPendingTargets: Boolean = pendingTargets.isNotEmpty()

    val answeredCount: Int = targets.size - pendingTargets.size

    val asksExitReason: Boolean = questionVersion != null && endType == ChatEndType.SELF_LEFT

    val asksWantsToContinue: Boolean = questionVersion != null && endType == ChatEndType.EXPIRED
}

class QaReviewTarget(
    val member: QaMember,
    val isDummy: Boolean,
    val isAnswered: Boolean,
    answer: ReviewAnswerContent?,
    val rematch: QaRematchPair?,
) {
    val answerSummary: String? = answer?.let {
        listOfNotNull(
            it.meetingStatus?.description ?: it.exitReason?.description,
            it.wantsToContinue?.let { wants -> if (wants) "더 이어가고 싶음" else "여기까지가 좋음" },
            "${it.rating}점",
            it.comment,
        ).joinToString(" · ")
    }
}

/** 평가 작성자 쪽에서 본 재매칭 쌍. 결과가 없으면 아직 한쪽 이상이 의사를 내지 않은 것이다. */
class QaRematchPair(
    val rematchId: Long,
    val outcome: QaRematchOutcome?,
    val authorWants: Boolean?,
    val counterpartWants: Boolean?,
    val room: QaRematchRoom?,
) {
    val isMatched: Boolean = outcome == QaRematchOutcome.MATCHED

    val isCancelledByMemberLeave: Boolean = outcome == QaRematchOutcome.CANCELLED_BY_MEMBER_LEAVE
}

class QaRematchRoom(
    val roomId: Long,
    val opensAt: LocalDateTime,
)
