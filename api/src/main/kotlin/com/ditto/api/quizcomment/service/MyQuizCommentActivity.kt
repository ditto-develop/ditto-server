package com.ditto.api.quizcomment.service

import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.entity.QuizCommentReaction
import java.time.LocalDateTime

/**
 * 한 사람이 참여한 댓글 대화들과 그 반응. 대화마다 마지막 확인 시각(없으면 내가 처음 쓴 시각) 뒤에
 * 다른 사람이 단 답글과, 첫 댓글이 내 것이면 다른 사람이 누른 공감을 새 반응으로 센다.
 */
class MyQuizCommentActivity(
    val myComments: List<QuizComment>,
    private val viewer: QuizCommentViewer,
    private val repliesByRootId: Map<Long, List<QuizComment>>,
    private val reactionsByRootId: Map<Long, List<QuizCommentReaction>>,
    private val seenAtByRootId: Map<Long, LocalDateTime>,
) {
    private val newReactionCountByRootId: Map<Long, Int> = myComments
        .groupBy { it.rootCommentId }
        .mapValues { (rootId, myCommentsInConversation) -> countNewReactionsIn(rootId, myCommentsInConversation) }

    val memberId: Long get() = viewer.viewerId

    fun statusOf(comment: QuizComment): QuizCommentDisplayStatus = viewer.statusOf(comment)

    fun newReactionCountOf(comment: QuizComment): Int = newReactionCountByRootId[comment.rootCommentId] ?: 0

    fun totalNewReactionCount(): Int = newReactionCountByRootId.values.sum()

    fun replyCountOf(comment: QuizComment): Int = repliesByRootId[comment.rootCommentId].orEmpty().count(viewer::isCounted)

    fun rootReactionsOf(comment: QuizComment): List<QuizCommentReaction> = reactionsByRootId[comment.id].orEmpty()

    private fun countNewReactionsIn(rootId: Long, myCommentsInConversation: List<QuizComment>): Int {
        val firstWrittenAt = myCommentsInConversation.minOf { it.createdAt }
        val countFrom = listOfNotNull(seenAtByRootId[rootId], firstWrittenAt).max()
        val newReplies = repliesByRootId[rootId].orEmpty()
            .count { it.memberId != memberId && it.createdAt > countFrom && viewer.isCounted(it) }
        val ownsRoot = myCommentsInConversation.any { it.id == rootId }
        if (!ownsRoot) {
            return newReplies
        }
        val newReactions = reactionsByRootId[rootId].orEmpty()
            .count { it.memberId != memberId && it.createdAt > countFrom && !viewer.isBlocked(it.memberId) }
        return newReplies + newReactions
    }
}
