package com.ditto.api.quizcomment.service

import com.ditto.domain.quizcomment.entity.QuizComment

/** 첫 댓글과 목록에 남는 답글(등록 순). */
data class QuizCommentThread(
    val root: QuizComment,
    val replies: List<QuizComment>,
)
