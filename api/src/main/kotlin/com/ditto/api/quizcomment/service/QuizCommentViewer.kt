package com.ditto.api.quizcomment.service

import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.member.entity.Member
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.entity.QuizCommentReaction

/** 보는 사람 기준 표시 규칙은 여기에만 둔다. 규칙 표는 docs/domains/quizcomment.md 에 있다. */
class QuizCommentViewer(
    val viewerId: Long,
    private val blockedMemberIds: Set<Long>,
    private val authorById: Map<Long, Member>,
) {

    fun authorOf(comment: QuizComment): Member? = authorById[comment.memberId]

    fun statusOf(comment: QuizComment): QuizCommentDisplayStatus {
        val author = authorOf(comment)
        return when {
            comment.isDeleted || author == null || author.isLeft() ->
                QuizCommentDisplayStatus.DELETED
            comment.memberId in blockedMemberIds -> QuizCommentDisplayStatus.UNAVAILABLE
            comment.isHidden -> QuizCommentDisplayStatus.HIDDEN
            else -> QuizCommentDisplayStatus.NORMAL
        }
    }

    fun isBlocked(otherMemberId: Long): Boolean = otherMemberId in blockedMemberIds

    fun unblockedReactions(reactions: List<QuizCommentReaction>): List<QuizCommentReaction> =
        reactions.filterNot { isBlocked(it.memberId) }

    /** 답글·공감·프로필처럼 내용이 보여야 할 수 있는 일 앞에서 부른다. */
    fun validateNormal(comment: QuizComment) {
        when (statusOf(comment)) {
            QuizCommentDisplayStatus.NORMAL -> Unit
            QuizCommentDisplayStatus.UNAVAILABLE -> throw WarnException(ErrorCode.QUIZ_COMMENT_UNAVAILABLE)
            QuizCommentDisplayStatus.DELETED, QuizCommentDisplayStatus.HIDDEN -> throw WarnException(ErrorCode.QUIZ_COMMENT_NOT_SHOWN)
        }
    }

    /** 답글도 센다. 내가 쓴 가린 댓글도 빼서 쓴 사람과 다른 사람이 보는 숫자가 같다. */
    fun isCounted(comment: QuizComment): Boolean = statusOf(comment) == QuizCommentDisplayStatus.NORMAL

    fun composeThreads(comments: List<QuizComment>): List<QuizCommentThread> {
        val repliesByRootId = comments.filter { it.isReply }.groupBy { it.rootCommentId }
        return comments
            .filterNot { it.isReply }
            .sortedByDescending { it.id }
            .mapNotNull { root -> composeThread(root, repliesByRootId[root.id].orEmpty()) }
    }

    private fun composeThread(root: QuizComment, replies: List<QuizComment>): QuizCommentThread? {
        val listedReplies = replies.sortedBy { it.id }.filter(::staysInList)
        if (!staysInList(root) && listedReplies.isEmpty()) {
            return null
        }
        return QuizCommentThread(root, listedReplies)
    }

    private fun staysInList(comment: QuizComment): Boolean = when (statusOf(comment)) {
        QuizCommentDisplayStatus.NORMAL -> true
        QuizCommentDisplayStatus.HIDDEN -> comment.isWrittenBy(viewerId)
        QuizCommentDisplayStatus.DELETED, QuizCommentDisplayStatus.UNAVAILABLE -> false
    }
}
