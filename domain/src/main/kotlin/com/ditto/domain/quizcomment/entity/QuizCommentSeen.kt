package com.ditto.domain.quizcomment.entity

import com.ditto.domain.BaseEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.Comment
import java.time.LocalDateTime

/** 회원이 한 댓글 대화(댓글과 그 답글)의 새 반응을 마지막으로 확인한 시각. 이 뒤에 온 답글·공감이 새 반응이다. */
@Entity
@Table(
    name = "quiz_comment_seen",
    uniqueConstraints = [
        UniqueConstraint(name = "quiz_comment_seen_uk_1", columnNames = ["member_id", "comment_id"]),
    ],
)
class QuizCommentSeen private constructor(

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    @Comment("회원 ID")
    @Column(name = "member_id", nullable = false)
    val memberId: Long,

    @Comment("댓글 ID (답글이 아닌 첫 댓글)")
    @Column(name = "comment_id", nullable = false)
    val commentId: Long,

    seenAt: LocalDateTime,
) : BaseEntity() {

    @Comment("마지막 확인 시각")
    @Column(name = "seen_at", nullable = false)
    var seenAt: LocalDateTime = seenAt
        protected set

    fun markSeen(now: LocalDateTime) {
        if (now > seenAt) {
            seenAt = now
        }
    }

    companion object {
        fun of(memberId: Long, commentId: Long, seenAt: LocalDateTime): QuizCommentSeen =
            QuizCommentSeen(memberId = memberId, commentId = commentId, seenAt = seenAt)
    }
}
