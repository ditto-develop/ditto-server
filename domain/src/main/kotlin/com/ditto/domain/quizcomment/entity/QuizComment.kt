package com.ditto.domain.quizcomment.entity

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
import org.hibernate.annotations.Comment

/**
 * 퀴즈 결과 한 문항에 단 댓글. 상위 댓글이 있으면 답글이고, 답글에는 다시 답글을 달 수 없다.
 * 같은 회차를 끝까지 푼 사람끼리만 보고 쓴다. 공개·권한 규칙은 docs/domains/quizcomment.md.
 */
@Entity
@Table(
    name = "quiz_comment",
    uniqueConstraints = [
        UniqueConstraint(name = "quiz_comment_uk_1", columnNames = ["member_id", "request_id"]),
    ],
    indexes = [
        Index(name = "quiz_comment_index_1", columnList = "quiz_set_id, quiz_id"),
        Index(name = "quiz_comment_index_2", columnList = "parent_comment_id"),
        Index(name = "quiz_comment_index_3", columnList = "member_id, created_at"),
    ],
)
class QuizComment private constructor(

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    @Comment("퀴즈셋 ID")
    @Column(name = "quiz_set_id", nullable = false)
    val quizSetId: Long,

    @Comment("문항 ID")
    @Column(name = "quiz_id", nullable = false)
    val quizId: Long,

    @Comment("작성 회원 ID")
    @Column(name = "member_id", nullable = false)
    val memberId: Long,

    @Comment("답글이 달린 댓글 ID (댓글이면 NULL)")
    @Column(name = "parent_comment_id")
    val parentCommentId: Long?,

    content: String,

    @Comment("중복 등록을 막는 앱 요청 키")
    @Column(name = "request_id", length = REQUEST_ID_MAX_LENGTH)
    val requestId: String?,
) : BaseEntity() {

    @Comment("내용 (지우면 빈 문자열)")
    @Column(nullable = false, length = CONTENT_COLUMN_LENGTH)
    var content: String = content
        protected set

    @Comment("상태 (NORMAL, DELETED, HIDDEN)")
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: QuizCommentStatus = QuizCommentStatus.NORMAL
        protected set

    val isReply: Boolean
        get() = parentCommentId != null

    val isNormal: Boolean
        get() = status == QuizCommentStatus.NORMAL

    val isDeleted: Boolean
        get() = status == QuizCommentStatus.DELETED

    val isHidden: Boolean
        get() = status == QuizCommentStatus.HIDDEN

    /** 답글까지 포함한 대화의 첫 댓글. 확인 시각과 알림은 이 단위로 센다. */
    val rootCommentId: Long
        get() = parentCommentId ?: id

    fun isWrittenBy(memberId: Long): Boolean = this.memberId == memberId

    /** 작성자만 지울 수 있다. 이미 지웠으면 그대로 둔다. */
    fun deleteBy(memberId: Long) {
        if (!isWrittenBy(memberId)) {
            throw WarnException(ErrorCode.FORBIDDEN)
        }
        erase()
    }

    /** 신고된 원문은 신고 행에 따로 남으므로 여기서는 지운다. */
    fun erase() {
        status = QuizCommentStatus.DELETED
        content = ""
    }

    fun hide() {
        if (status == QuizCommentStatus.NORMAL) {
            status = QuizCommentStatus.HIDDEN
        }
    }

    fun unhide() {
        if (status == QuizCommentStatus.HIDDEN) {
            status = QuizCommentStatus.NORMAL
        }
    }

    companion object {
        const val CONTENT_MAX_LENGTH = 100
        const val REQUEST_ID_MAX_LENGTH = 64

        // 이모지는 Java 문자 두 개라 코드 포인트 100개가 들어가도록 넉넉히 둔다.
        private const val CONTENT_COLUMN_LENGTH = 200

        fun write(
            quizSetId: Long,
            quizId: Long,
            memberId: Long,
            content: String,
            parent: QuizComment? = null,
            requestId: String? = null,
        ): QuizComment {
            val trimmed = content.trim()
            validateContent(trimmed)
            parent?.let { validateReplyable(it, quizId) }
            return QuizComment(
                quizSetId = quizSetId,
                quizId = quizId,
                memberId = memberId,
                parentCommentId = parent?.id,
                content = trimmed,
                requestId = requestId?.takeIf { it.isNotBlank() },
            )
        }

        private fun validateContent(content: String) {
            if (content.isEmpty()) {
                throw WarnException(ErrorCode.BAD_REQUEST, "댓글 내용을 입력해 주세요.")
            }
            if (content.codePointCount(0, content.length) > CONTENT_MAX_LENGTH) {
                throw WarnException(ErrorCode.BAD_REQUEST, "댓글은 ${CONTENT_MAX_LENGTH}자까지 남길 수 있어요.")
            }
            if (content.contains('\n') || content.contains('\r')) {
                throw WarnException(ErrorCode.BAD_REQUEST, "댓글에는 줄바꿈을 넣을 수 없어요.")
            }
        }

        private fun validateReplyable(parent: QuizComment, quizId: Long) {
            if (parent.quizId != quizId) {
                throw WarnException(ErrorCode.QUIZ_COMMENT_NOT_FOUND)
            }
            if (parent.isReply) {
                throw WarnException(ErrorCode.QUIZ_COMMENT_NOT_REPLYABLE)
            }
            if (!parent.isNormal) {
                throw WarnException(ErrorCode.QUIZ_COMMENT_NOT_SHOWN)
            }
        }
    }
}
