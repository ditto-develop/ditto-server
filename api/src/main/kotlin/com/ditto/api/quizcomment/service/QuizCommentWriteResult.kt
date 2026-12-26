package com.ditto.api.quizcomment.service

import com.ditto.api.quizcomment.dto.QuizCommentResponse

/** newReplyId 는 새로 단 답글일 때만 있고, 커밋 뒤 답글 알림을 보낼 때 쓴다. */
data class QuizCommentWriteResult(
    val response: QuizCommentResponse,
    val newReplyId: Long?,
)
