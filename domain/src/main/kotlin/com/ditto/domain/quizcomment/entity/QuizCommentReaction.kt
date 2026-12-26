package com.ditto.domain.quizcomment.entity

import com.ditto.domain.BaseEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.Comment

/** 댓글 공감 한 번. 한 사람이 한 댓글에 종류마다 한 번 누르고, 다시 누르면 행을 지운다. 답글에는 누를 수 없다. */
@Entity
@Table(
    name = "quiz_comment_reaction",
    uniqueConstraints = [
        UniqueConstraint(name = "quiz_comment_reaction_uk_1", columnNames = ["comment_id", "member_id", "type"]),
    ],
)
class QuizCommentReaction private constructor(

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    @Comment("댓글 ID")
    @Column(name = "comment_id", nullable = false)
    val commentId: Long,

    @Comment("누른 회원 ID")
    @Column(name = "member_id", nullable = false)
    val memberId: Long,

    @Comment("공감 종류")
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    val type: QuizCommentReactionType,
) : BaseEntity() {

    companion object {
        fun of(commentId: Long, memberId: Long, type: QuizCommentReactionType): QuizCommentReaction =
            QuizCommentReaction(commentId = commentId, memberId = memberId, type = type)
    }
}
