package com.ditto.api.quizcomment.dto

/** 결과 화면 문항별 한 줄. 답글까지 세고, 지운·가린·차단 관계 댓글은 뺀다. */
data class QuizCommentSummariesResponse(
    val summaries: List<QuizCommentSummaryResponse>,
)

data class QuizCommentSummaryResponse(
    val quizId: Long,
    val commentCount: Int,
    val reactions: List<QuizCommentReactionCountResponse>,
    val reactionCount: Int,
)
