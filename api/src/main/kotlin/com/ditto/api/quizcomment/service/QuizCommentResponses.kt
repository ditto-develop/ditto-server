package com.ditto.api.quizcomment.service

import com.ditto.api.quizcomment.dto.MyQuizCommentResponse
import com.ditto.api.quizcomment.dto.QuizCommentAuthorResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactionCountResponse
import com.ditto.api.quizcomment.dto.QuizCommentResponse
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.entity.QuizCommentReaction
import com.ditto.domain.quizcomment.entity.QuizCommentReactionType

/** NORMAL 이 아닌 댓글은 내용·작성자·공감을 내보내지 않는다. */
object QuizCommentResponses {

    fun threadResponseOf(
        thread: QuizCommentThread,
        viewer: QuizCommentViewer,
        rootReactions: List<QuizCommentReaction>,
    ): QuizCommentResponse =
        commentResponseOf(thread.root, viewer, rootReactions).copy(
            replies = thread.replies.map { commentResponseOf(it, viewer) },
        )

    fun commentResponseOf(
        comment: QuizComment,
        viewer: QuizCommentViewer,
        reactions: List<QuizCommentReaction> = emptyList(),
    ): QuizCommentResponse {
        val status = viewer.statusOf(comment)
        val isNormal = status == QuizCommentDisplayStatus.NORMAL
        return QuizCommentResponse(
            commentId = comment.id,
            parentCommentId = comment.parentCommentId,
            status = status,
            content = comment.content.takeIf { isNormal },
            author = viewer.authorOf(comment)?.takeIf { isNormal }?.let {
                QuizCommentAuthorResponse(memberId = it.id, nickname = it.nickname, profileImageUrl = it.caricature)
            },
            isMine = comment.isWrittenBy(viewer.viewerId) && status != QuizCommentDisplayStatus.DELETED,
            createdAt = comment.createdAt,
            reactions = if (isNormal) reactionCountsOf(reactions, viewer.viewerId) else emptyList(),
        )
    }

    fun myCommentResponseOf(comment: QuizComment, question: String, activity: MyQuizCommentActivity): MyQuizCommentResponse {
        val status = activity.statusOf(comment)
        val isNormal = status == QuizCommentDisplayStatus.NORMAL
        val rootReactions = if (isNormal && !comment.isReply) activity.rootReactionsOf(comment) else emptyList()
        return MyQuizCommentResponse(
            commentId = comment.id,
            parentCommentId = comment.parentCommentId,
            quizSetId = comment.quizSetId,
            quizId = comment.quizId,
            question = question,
            status = status,
            content = comment.content.takeIf { isNormal },
            createdAt = comment.createdAt,
            replyCount = activity.replyCountOf(comment),
            reactions = reactionCountsOf(rootReactions, activity.memberId),
            newReactionCount = activity.newReactionCountOf(comment),
        )
    }

    fun reactionCountsOf(reactions: List<QuizCommentReaction>, viewerId: Long): List<QuizCommentReactionCountResponse> {
        val reactionsByType = reactions.groupBy { it.type }
        return QuizCommentReactionType.entries.mapNotNull { type ->
            val reactionsOfType = reactionsByType[type] ?: return@mapNotNull null
            QuizCommentReactionCountResponse(
                type = type.name,
                emoji = type.emoji,
                label = type.label,
                count = reactionsOfType.size,
                reactedByMe = reactionsOfType.any { it.memberId == viewerId },
            )
        }
    }
}
