package com.ditto.api.quizcomment.service

import com.ditto.api.quizcomment.dto.MyQuizCommentResponse
import com.ditto.api.quizcomment.dto.QuizCommentAuthorResponse
import com.ditto.api.quizcomment.dto.QuizCommentChoiceResponse
import com.ditto.api.quizcomment.dto.QuizCommentLatestReplyResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactionCountResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactorResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactorGroupResponse
import com.ditto.api.quizcomment.dto.QuizCommentResponse
import com.ditto.domain.member.entity.Member
import com.ditto.domain.quiz.entity.QuizChoice
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.entity.QuizCommentReaction
import com.ditto.domain.quizcomment.entity.QuizCommentReactionType

/** NORMAL 이 아닌 댓글은 내용·작성자·고른 답·공감을 내보내지 않는다. */
object QuizCommentResponses {

    fun threadResponseOf(
        thread: QuizCommentThread,
        viewer: QuizCommentViewer,
        choices: QuizCommentChoices,
        rootReactions: List<QuizCommentReaction>,
    ): QuizCommentResponse =
        commentResponseOf(thread.root, viewer, choices, rootReactions).copy(
            replies = thread.replies.map { commentResponseOf(it, viewer, choices) },
        )

    fun commentResponseOf(
        comment: QuizComment,
        viewer: QuizCommentViewer,
        choices: QuizCommentChoices,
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
            authorChoice = choices.of(comment)?.takeIf { isNormal }?.let(::choiceResponseOf),
            isMine = comment.isWrittenBy(viewer.viewerId) && status != QuizCommentDisplayStatus.DELETED,
            createdAt = comment.createdAt,
            reactions = if (isNormal) {
                reactionCountsOf(viewer.unblockedReactions(reactions), viewer.viewerId)
            } else {
                emptyList()
            },
        )
    }

    fun myCommentResponseOf(
        comment: QuizComment,
        context: MyQuizCommentContext,
        activity: MyQuizCommentActivity,
    ): MyQuizCommentResponse {
        val status = activity.statusOf(comment)
        val isNormal = status == QuizCommentDisplayStatus.NORMAL
        val rootReactions = if (isNormal && !comment.isReply) activity.rootReactionsOf(comment) else emptyList()
        val newActivity = activity.newActivityOf(comment)
        val operationWeek = context.quizSet.operationWeek
        return MyQuizCommentResponse(
            commentId = comment.id,
            parentCommentId = comment.parentCommentId,
            parentAuthorNickname = activity.parentAuthorOf(comment)?.nickname,
            quizSetId = comment.quizSetId,
            year = operationWeek.year,
            month = operationWeek.month,
            week = operationWeek.weekOfMonth,
            matchingType = context.quizSet.matchingType,
            quizId = comment.quizId,
            question = context.quiz.question,
            myChoice = context.myChoice?.let(::choiceResponseOf),
            status = status,
            content = comment.content.takeIf { isNormal },
            createdAt = comment.createdAt,
            replyCount = activity.replyCountOf(comment),
            latestReply = activity.latestReplyOf(comment)?.let { latestReplyResponseOf(it, activity) },
            reactions = reactionCountsOf(rootReactions, activity.memberId),
            newReplyCount = newActivity.replyCount,
            newReactionCount = newActivity.reactionCount,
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

    fun reactorsOf(
        reactions: List<QuizCommentReaction>,
        reactorById: Map<Long, Member>,
        viewerId: Long,
    ): List<QuizCommentReactorGroupResponse> {
        val reactionsByType = reactions.groupBy { it.type }
        return QuizCommentReactionType.entries.mapNotNull { type ->
            val reactionsOfType = reactionsByType[type] ?: return@mapNotNull null
            QuizCommentReactorGroupResponse(
                type = type.name,
                emoji = type.emoji,
                label = type.label,
                reactors = reactionsOfType
                    .sortedByDescending { it.id }
                    .map { reactorResponseOf(reactorById[it.memberId], isMe = it.memberId == viewerId) },
            )
        }
    }

    // 탈퇴 보존 기간 중인 회원도 공감 수에 들어가서 자리는 남기고 닉네임·사진만 비운다.
    private fun reactorResponseOf(reactor: Member?, isMe: Boolean): QuizCommentReactorResponse {
        val activeReactor = reactor?.takeUnless { it.isLeft() }
        return QuizCommentReactorResponse(
            nickname = activeReactor?.nickname,
            profileImageUrl = activeReactor?.caricature,
            isMe = isMe,
        )
    }

    private fun choiceResponseOf(choice: QuizChoice): QuizCommentChoiceResponse =
        QuizCommentChoiceResponse(choiceId = choice.id, content = choice.content)

    private fun latestReplyResponseOf(reply: QuizComment, activity: MyQuizCommentActivity): QuizCommentLatestReplyResponse? {
        val author = activity.authorOf(reply) ?: return null
        return QuizCommentLatestReplyResponse(
            commentId = reply.id,
            nickname = author.nickname,
            content = reply.content,
            createdAt = reply.createdAt,
        )
    }
}
