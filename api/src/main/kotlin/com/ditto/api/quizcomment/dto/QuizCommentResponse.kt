package com.ditto.api.quizcomment.dto

import com.ditto.api.quizcomment.service.QuizCommentDisplayStatus
import java.time.LocalDateTime

/**
 * 첫 댓글이면 공감과 답글이 붙고, 답글이면 둘 다 빈 목록이다.
 * status 가 NORMAL 이 아니면 content·author·authorChoice 는 null 이다.
 */
data class QuizCommentResponse(
    val commentId: Long,
    val parentCommentId: Long?,
    val status: QuizCommentDisplayStatus,
    val content: String?,
    val author: QuizCommentAuthorResponse?,
    val authorChoice: QuizCommentChoiceResponse?,
    val isMine: Boolean,
    val createdAt: LocalDateTime,
    val reactions: List<QuizCommentReactionCountResponse> = emptyList(),
    val replies: List<QuizCommentResponse> = emptyList(),
)

data class QuizCommentAuthorResponse(
    val memberId: Long,
    val nickname: String,
    val profileImageUrl: String?,
)

data class QuizCommentChoiceResponse(
    val choiceId: Long,
    val content: String,
)

/** 한 번 이상 눌린 공감만 화면 순서대로 담는다. */
data class QuizCommentReactionCountResponse(
    val type: String,
    val emoji: String,
    val label: String,
    val count: Int,
    val reactedByMe: Boolean,
)

data class QuizCommentsResponse(
    val comments: List<QuizCommentResponse>,
    val commentCount: Int,
    val nextCursor: Long?,
)
