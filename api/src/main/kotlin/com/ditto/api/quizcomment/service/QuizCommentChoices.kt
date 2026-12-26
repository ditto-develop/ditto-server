package com.ditto.api.quizcomment.service

import com.ditto.domain.quiz.entity.QuizChoice
import com.ditto.domain.quizcomment.entity.QuizComment

/** 댓글 쓴 사람이 그 댓글을 단 문항에 고른 답. 다른 문항의 답은 꺼낼 수 없다. */
class QuizCommentChoices(
    private val choiceByQuizIdByMemberId: Map<Long, Map<Long, QuizChoice>>,
) {
    fun of(comment: QuizComment): QuizChoice? = choiceByQuizIdByMemberId[comment.memberId]?.get(comment.quizId)

    companion object {
        val NONE = QuizCommentChoices(emptyMap())
    }
}
