package com.ditto.api.quizcomment.dto

import com.ditto.api.quizcomment.service.QuizCommentDisplayStatus
import java.time.LocalDateTime

/** 내가 쓴 댓글·답글. 새 반응이 있는 것을 먼저, 그 안에서는 최근에 쓴 순이다. */
data class MyQuizCommentsResponse(
    val comments: List<MyQuizCommentResponse>,
    val hasNext: Boolean,
)

/** 같은 대화에 내 댓글이 여러 개면 newReactionCount 는 모두 같은 수를 보인다. */
data class MyQuizCommentResponse(
    val commentId: Long,
    val parentCommentId: Long?,
    val quizSetId: Long,
    val quizId: Long,
    val question: String,
    val status: QuizCommentDisplayStatus,
    val content: String?,
    val createdAt: LocalDateTime,
    val replyCount: Int,
    val reactions: List<QuizCommentReactionCountResponse>,
    val newReactionCount: Int,
)

data class QuizCommentNewReactionCountResponse(
    val count: Int,
)
