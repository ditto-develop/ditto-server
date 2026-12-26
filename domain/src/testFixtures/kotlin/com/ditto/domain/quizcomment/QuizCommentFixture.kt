package com.ditto.domain.quizcomment

import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.entity.QuizCommentReaction
import com.ditto.domain.quizcomment.entity.QuizCommentReactionType
import com.ditto.domain.withId

object QuizCommentFixture {

    fun create(
        quizSetId: Long = 1L,
        quizId: Long = 1L,
        memberId: Long = 1L,
        content: String = "아무도 나를 찾지 않는 시간이라 좋아요",
        parent: QuizComment? = null,
        requestId: String? = null,
        id: Long = 0L,
    ): QuizComment = QuizComment.write(
        quizSetId = quizSetId,
        quizId = quizId,
        memberId = memberId,
        content = content,
        parent = parent,
        requestId = requestId,
    ).withId(id)

    fun reaction(
        commentId: Long,
        memberId: Long,
        type: QuizCommentReactionType = QuizCommentReactionType.ME_TOO,
    ): QuizCommentReaction = QuizCommentReaction.of(commentId, memberId, type)
}
