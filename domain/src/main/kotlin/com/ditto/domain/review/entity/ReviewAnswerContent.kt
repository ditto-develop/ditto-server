package com.ditto.domain.review.entity

import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException

/**
 * 대상 한 명에 대한 답변 내용. **[of]로만 만든다** — 코멘트 정규화와 값 검증이 거기서 일어난다.
 *
 * 값을 묶어 두는 이유는 재제출 판정 때문이다. 확정된 답변과 새 요청이 같은지 비교하려면
 * 양쪽이 같은 정규화를 거쳐야 하는데, 값이 흩어져 있으면 비교하는 쪽마다 정규화를 다시 구현하게 된다.
 *
 * 여기서는 답만 보고 알 수 있는 것을 검증한다. 그 평가가 묻는 문항과 맞는지는 [MemberReview.validateAnswers]가 본다.
 *
 * @property questionVersion 답한 문항 버전. 기존 문항이면 null 이고, 그때는 [exitReason]·[wantsToContinue] 가 없다
 * @property meetingStatus 1번 문항이 만남 상태일 때의 답. [exitReason] 과 둘 중 하나만 있다
 * @property wantsToContinue 대화를 더 이어가고 싶었는지. false 도 답이다
 */
data class ReviewAnswerContent(
    val meetingStatus: MeetingStatus?,
    val rating: Int,
    val comment: String?,
    val questionVersion: Int? = null,
    val exitReason: ExitReason? = null,
    val wantsToContinue: Boolean? = null,
) {
    init {
        if (rating !in RATING_MIN..RATING_MAX) {
            throw invalid("별점은 $RATING_MIN~$RATING_MAX 사이여야 합니다.")
        }
        if (comment != null && comment.length > COMMENT_MAX_LENGTH) {
            throw invalid("코멘트는 최대 ${COMMENT_MAX_LENGTH}자입니다.")
        }
        if (questionVersion == null && (exitReason != null || wantsToContinue != null)) {
            throw invalid("나간 이유와 대화 지속 의향은 문항 버전과 함께 보내야 합니다.")
        }
        if (meetingStatus == null && exitReason == null) {
            throw invalid("1번 문항에 답해야 합니다.")
        }
        if (meetingStatus != null && exitReason != null) {
            throw invalid("친해진 정도와 나간 이유는 함께 보낼 수 없습니다.")
        }
    }

    /** 어드민·QA 화면에 보일 1번 문항 답. 나간 이유는 만남 상태와 헷갈리지 않게 앞에 이름을 붙인다. */
    val firstAnswerDescription: String
        get() = meetingStatus?.description ?: "나간 이유: ${exitReason?.description}"

    /** 어드민·QA 화면에 보일 지속 의향. 묻지 않았으면 null 이다. */
    val wantsToContinueDescription: String?
        get() = wantsToContinue?.let { wants -> if (wants) "더 이어가고 싶음" else "여기까지가 좋음" }

    companion object {
        const val COMMENT_MAX_LENGTH = 50
        const val RATING_MIN = 1
        const val RATING_MAX = 5

        fun of(
            meetingStatus: MeetingStatus?,
            rating: Int,
            comment: String?,
            questionVersion: Int? = null,
            exitReason: ExitReason? = null,
            wantsToContinue: Boolean? = null,
        ): ReviewAnswerContent = ReviewAnswerContent(
            meetingStatus = meetingStatus,
            rating = rating,
            comment = normalizedComment(comment),
            questionVersion = questionVersion,
            exitReason = exitReason,
            wantsToContinue = wantsToContinue,
        )

        /** 공백만 입력한 코멘트는 미입력과 같으므로 `null`로 정규화한다. */
        private fun normalizedComment(comment: String?): String? = comment?.trim()?.ifEmpty { null }

        private fun invalid(message: String) = WarnException(ErrorCode.INVALID_REVIEW_ANSWER, message)
    }
}
