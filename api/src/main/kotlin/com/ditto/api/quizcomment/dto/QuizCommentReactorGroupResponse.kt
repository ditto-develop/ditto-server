package com.ditto.api.quizcomment.dto

data class QuizCommentReactorGroupResponse(
    val type: String,
    val emoji: String,
    val label: String,
    val reactors: List<QuizCommentReactorResponse>,
)

data class QuizCommentReactorResponse(
    val nickname: String?,
    val profileImageUrl: String?,
    val isMe: Boolean,
)
