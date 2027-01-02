package com.ditto.api.admin.qa

import com.ditto.api.admin.qa.dto.QaReview
import com.ditto.api.review.dto.ReviewAnswerSubmitRequest
import com.ditto.domain.review.entity.ExitReason
import com.ditto.domain.review.entity.MeetingStatus

/** 더미 남은 평가를 한꺼번에 낼 때의 답. 재매칭 의사는 그룹 평가에만, 나간 이유는 직접 나간 1:1 평가에만 싣는다. */
object QaBulkReviewAnswer {
    private val MEETING_STATUS = MeetingStatus.MET
    private val EXIT_REASON = ExitReason.OTHER
    private const val RATING = 5

    val description: String =
        "${MEETING_STATUS.description} · ${RATING}점, 직접 나간 1:1 평가는 ${EXIT_REASON.description} · ${RATING}점"

    fun request(review: QaReview, wantsRematch: Boolean): ReviewAnswerSubmitRequest =
        ReviewAnswerSubmitRequest(
            meetingStatus = MEETING_STATUS.takeUnless { review.asksExitReason },
            rating = RATING,
            wantsOneToOneRematch = wantsRematch.takeIf { review.canRematch },
            questionVersion = review.questionVersion,
            exitReason = EXIT_REASON.takeIf { review.asksExitReason },
        )
}
