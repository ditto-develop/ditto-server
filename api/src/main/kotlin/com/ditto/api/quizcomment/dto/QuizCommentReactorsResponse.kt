package com.ditto.api.quizcomment.dto

/** 공감 종류 하나와 그 공감을 누른 사람들. 최근에 누른 순이다. */
data class QuizCommentReactorsResponse(
    val type: String,
    val emoji: String,
    val label: String,
    val reactors: List<QuizCommentReactorResponse>,
)

/** 탈퇴 뒤 보존 기간 중인 회원도 공감 수에 들어가서 자리는 남기고 닉네임·사진은 비운다. */
data class QuizCommentReactorResponse(
    val nickname: String?,
    val profileImageUrl: String?,
    val isMe: Boolean,
)
