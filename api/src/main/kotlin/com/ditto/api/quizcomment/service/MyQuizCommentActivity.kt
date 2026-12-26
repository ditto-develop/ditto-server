package com.ditto.api.quizcomment.service

import com.ditto.domain.member.entity.Member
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
    private val rootById: Map<Long, QuizComment>,
    private val repliesByRootId: Map<Long, List<QuizComment>>,
    private val reactionsByRootId: Map<Long, List<QuizCommentReaction>>,
    private val seenAtByRootId: Map<Long, LocalDateTime>,
) {
    private val newActivityByRootId: Map<Long, QuizCommentNewActivity> = myComments
        .groupBy { it.rootCommentId }
        .mapValues { (rootId, myCommentsInConversation) -> composeNewActivity(rootId, myCommentsInConversation) }

    val memberId: Long get() = viewer.viewerId

    fun statusOf(comment: QuizComment): QuizCommentDisplayStatus = viewer.statusOf(comment)

    /** 같은 대화의 칸은 같은 새 답글 수를 갖고, 새 공감은 첫 댓글 칸에만 붙는다. */
    fun newActivityOf(comment: QuizComment): QuizCommentNewActivity {
        val conversationActivity = newActivityByRootId[comment.rootCommentId] ?: return QuizCommentNewActivity.NONE
        return if (comment.isReply) conversationActivity.withoutReactions() else conversationActivity
    }

    fun totalNewActivityCount(): Int = newActivityByRootId.values.sumOf { it.totalCount }

    fun replyCountOf(comment: QuizComment): Int = shownRepliesOf(comment.rootCommentId).size

    fun latestReplyOf(comment: QuizComment): QuizComment? = shownRepliesOf(comment.rootCommentId).maxByOrNull { it.id }

    fun authorOf(comment: QuizComment): Member? = viewer.authorOf(comment)

    /** 답글이면 원 댓글 작성자. 원 댓글이 보이지 않으면 null. */
    fun parentAuthorOf(comment: QuizComment): Member? {
        val parentId = comment.parentCommentId ?: return null
        val parent = rootById[parentId] ?: return null
        if (viewer.statusOf(parent) != QuizCommentDisplayStatus.NORMAL) {
            return null
        }
        return viewer.authorOf(parent)
    }

    fun rootReactionsOf(comment: QuizComment): List<QuizCommentReaction> = unblockedReactionsOn(comment.id)

    private fun shownRepliesOf(rootId: Long): List<QuizComment> = repliesByRootId[rootId].orEmpty().filter(viewer::isCounted)

    private fun unblockedReactionsOn(rootId: Long): List<QuizCommentReaction> =
        viewer.unblockedReactions(reactionsByRootId[rootId].orEmpty())

    private fun composeNewActivity(rootId: Long, myCommentsInConversation: List<QuizComment>): QuizCommentNewActivity {
        val firstWrittenAt = myCommentsInConversation.minOf { it.createdAt }
        val countFrom = listOfNotNull(seenAtByRootId[rootId], firstWrittenAt).max()
        val newReplies = newRepliesAfter(rootId, countFrom)
        val ownsRoot = myCommentsInConversation.any { it.id == rootId }
        val newReactions = if (ownsRoot) newReactionsAfter(rootId, countFrom) else emptyList()
        val lastReplyAt = newReplies.maxOfOrNull { it.createdAt }
        return QuizCommentNewActivity(
            replyCount = newReplies.size,
            reactionCount = newReactions.size,
            lastReplyAt = lastReplyAt,
            lastActivityAt = listOfNotNull(lastReplyAt, newReactions.maxOfOrNull { it.createdAt }).maxOrNull(),
        )
    }

    private fun newRepliesAfter(rootId: Long, countFrom: LocalDateTime): List<QuizComment> =
        shownRepliesOf(rootId).filter { it.memberId != memberId && it.createdAt > countFrom }

    private fun newReactionsAfter(rootId: Long, countFrom: LocalDateTime): List<QuizCommentReaction> =
        unblockedReactionsOn(rootId).filter { it.memberId != memberId && it.createdAt > countFrom }
}
