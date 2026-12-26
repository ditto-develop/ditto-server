package com.ditto.api.quizcomment.service

import com.ditto.domain.quiz.repository.QuizAnswerRepository
import com.ditto.domain.quiz.repository.QuizChoiceRepository
import com.ditto.domain.quizcomment.entity.QuizComment
import org.springframework.stereotype.Component

@Component
class QuizCommentChoiceLoader(
    private val quizAnswerRepository: QuizAnswerRepository,
    private val quizChoiceRepository: QuizChoiceRepository,
) {

    fun load(comments: Collection<QuizComment>): QuizCommentChoices {
        if (comments.isEmpty()) {
            return QuizCommentChoices.NONE
        }
        val answers = quizAnswerRepository.findByMemberIdInAndQuizIdIn(
            comments.map { it.memberId }.distinct(),
            comments.map { it.quizId }.distinct(),
        )
        val choiceById = quizChoiceRepository.findAllById(answers.map { it.choiceId }.toSet()).associateBy { it.id }
        val choiceByQuizIdByMemberId = answers
            .filter { it.choiceId in choiceById }
            .groupBy { it.memberId }
            .mapValues { (_, memberAnswers) ->
                memberAnswers.associate { it.quizId to choiceById.getValue(it.choiceId) }
            }
        return QuizCommentChoices(choiceByQuizIdByMemberId)
    }
}
