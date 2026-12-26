package com.ditto.api.quizcomment.service

import java.time.LocalDateTime

/** 한 대화의 새 반응. 새 답글과 새 공감을 따로 센다. */
data class QuizCommentNewActivity(
    val replyCount: Int,
    val reactionCount: Int,
    val lastReplyAt: LocalDateTime?,
    val lastActivityAt: LocalDateTime?,
) {
    val totalCount: Int
        get() = replyCount + reactionCount

    /** 답글 칸에는 공감을 보이지 않으므로 새 답글만 남긴다. */
    fun withoutReactions(): QuizCommentNewActivity = copy(reactionCount = 0, lastActivityAt = lastReplyAt)

    companion object {
        val NONE = QuizCommentNewActivity(replyCount = 0, reactionCount = 0, lastReplyAt = null, lastActivityAt = null)
    }
}
