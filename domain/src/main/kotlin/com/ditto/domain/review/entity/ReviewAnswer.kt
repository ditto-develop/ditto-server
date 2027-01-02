package com.ditto.domain.review.entity

import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.BaseEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.LocalDateTime
import org.hibernate.annotations.Comment

/**
 * 평가 대상 회원 한 명에 대한 응답. 진행 단위([MemberReview]) 생성 시 빈 행으로 만들어지고 이후 답변이 채워진다.
 *
 * 응답 여부는 [answeredAt] 하나로 표현한다 — 대상별 제출은 최종 확정이라 상태가 미응답/응답완료 둘뿐이고,
 * 별도 상태 컬럼을 두면 같은 사실이 두 곳에 저장돼 어긋날 수 있다.
 */
@Entity
@Table(
    name = "review_answer",
    uniqueConstraints = [
        UniqueConstraint(
            name = "review_answer_uk_1",
            columnNames = ["member_review_id", "reviewed_member_id"],
        ),
    ],
    indexes = [
        Index(name = "review_answer_index_1", columnList = "reviewed_member_id, answered_at"),
    ],
)
class ReviewAnswer private constructor(

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    @Comment("리뷰 진행 단위 ID")
    @Column(name = "member_review_id", nullable = false)
    val memberReviewId: Long,

    @Comment("평가 대상 회원 ID")
    @Column(name = "reviewed_member_id", nullable = false)
    val reviewedMemberId: Long,
) : BaseEntity() {

    @Comment("평가 1번 문항(많이 친해졌나요?) 답 (미응답이거나 나간 이유로 답했으면 NULL)")
    @Enumerated(EnumType.STRING)
    @Column(name = "meeting_status", length = 30)
    var meetingStatus: MeetingStatus? = null
        protected set

    @Comment("별점 1~5 (미응답이면 NULL)")
    @Column
    var rating: Int? = null
        protected set

    @Comment("한줄 코멘트 (선택)")
    @Column(length = ReviewAnswerContent.COMMENT_MAX_LENGTH)
    var comment: String? = null
        protected set

    @Comment("답한 문항 버전 (2=종료 유형별 문항). 기존 문항으로 낸 답이면 NULL")
    @Column(name = "question_version")
    var questionVersion: Int? = null
        protected set

    @Comment("직접 나간 이유 (묻지 않았으면 NULL)")
    @Enumerated(EnumType.STRING)
    @Column(name = "exit_reason", length = 30)
    var exitReason: ExitReason? = null
        protected set

    @Comment("대화를 더 이어가고 싶었는지 (묻지 않았으면 NULL)")
    @Column(name = "wants_to_continue")
    var wantsToContinue: Boolean? = null
        protected set

    @Comment("최종 제출 시각. NULL 이면 미응답")
    @Column(name = "answered_at")
    var answeredAt: LocalDateTime? = null
        protected set

    val isAnswered: Boolean
        get() = answeredAt != null

    /**
     * 이 대상에 대한 답변을 확정한다. 대상별 제출은 최종이라 한 번만 성공하며, 이후 재제출은 거부한다.
     * 같은 내용 재전송의 멱등 처리는 서비스가 [content]를 비교해 수행한다.
     */
    fun answer(content: ReviewAnswerContent, answeredAt: LocalDateTime) {
        if (isAnswered) {
            throw WarnException(ErrorCode.REVIEW_ALREADY_ANSWERED)
        }
        this.meetingStatus = content.meetingStatus
        this.rating = content.rating
        this.comment = content.comment
        this.questionVersion = content.questionVersion
        this.exitReason = content.exitReason
        this.wantsToContinue = content.wantsToContinue
        this.answeredAt = answeredAt
    }

    /** 확정된 답변 내용. 미응답이면 `null`이다. */
    fun content(): ReviewAnswerContent? {
        val rating = rating ?: return null
        return ReviewAnswerContent(
            meetingStatus = meetingStatus,
            rating = rating,
            comment = comment,
            questionVersion = questionVersion,
            exitReason = exitReason,
            wantsToContinue = wantsToContinue,
        )
    }

    companion object {
        fun pending(
            memberReviewId: Long,
            reviewedMemberId: Long,
        ): ReviewAnswer = ReviewAnswer(
            memberReviewId = memberReviewId,
            reviewedMemberId = reviewedMemberId,
        )
    }
}
