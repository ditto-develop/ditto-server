package com.ditto.api.quiz.service

import com.ditto.api.quiz.dto.WebQuizChoiceResponse
import com.ditto.api.quiz.dto.WebQuizQuestionResponse
import com.ditto.api.quiz.dto.WebQuizResponse
import com.ditto.api.quiz.dto.WebQuizSetResponse
import com.ditto.api.quiz.stat.QuizAnswerSheetLoader
import com.ditto.api.quiz.stat.QuizStatSnapshot
import com.ditto.api.quiz.stat.QuizStatSnapshotService
import com.ditto.domain.quiz.entity.MatchingType
import com.ditto.domain.quiz.entity.QuizSet
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.system.OperationWeek
import org.springframework.stereotype.Service
import java.time.LocalDateTime

/** 트랜잭션을 열지 않는다. 스냅샷 지연 생성이 자기 트랜잭션에서 커밋돼야 같은 요청이 읽는다. */
@Service
class WebQuizService(
    private val quizSetRepository: QuizSetRepository,
    private val quizStatSnapshotService: QuizStatSnapshotService,
    private val quizAnswerSheetLoader: QuizAnswerSheetLoader,
) {

    fun getCurrent(now: LocalDateTime): WebQuizResponse =
        WebQuizResponse(serverTime = now, quizSet = findPublishedQuizSet(now))

    private fun findPublishedQuizSet(now: LocalDateTime): WebQuizSetResponse? {
        val quizSet = findLastWeekOneToOneSet(now) ?: return null
        val snapshot = quizStatSnapshotService.findIfClosed(quizSet, now) ?: return null
        if (snapshot.participantCount == 0) return null
        return composeQuizSetResponse(quizSet, snapshot)
    }

    // 활성 셋은 주차·타입당 하나지만, 그 강제 전에 생긴 중복이 있으면 매칭과 같이 id 가 큰 쪽을 고른다.
    private fun findLastWeekOneToOneSet(now: LocalDateTime): QuizSet? {
        val lastWeek = OperationWeek.containing(now.toLocalDate()).minusWeeks(1).startedOn
        return quizSetRepository.findByWeekStartedOn(lastWeek)
            .filter { it.isActive && it.matchingType == MatchingType.ONE_TO_ONE }
            .maxByOrNull { it.id }
    }

    private fun composeQuizSetResponse(quizSet: QuizSet, snapshot: QuizStatSnapshot): WebQuizSetResponse {
        val sheet = quizAnswerSheetLoader.load(quizSet.id, memberIds = emptyList())
        val quizzes = sheet.quizzes.map { quiz ->
            val choices = sheet.choicesOf(quiz.id).map { choice ->
                WebQuizChoiceResponse(id = choice.id, content = choice.content, ratio = snapshot.ratioOf(choice.id))
            }
            WebQuizQuestionResponse(id = quiz.id, question = quiz.question, choices = choices)
        }
        return WebQuizSetResponse(weekStartedOn = quizSet.weekStartedOn, quizzes = quizzes)
    }
}
