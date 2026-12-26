package com.ditto.api.quizcomment.service

import com.ditto.api.quiz.stat.QuizResultSchedule
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.quiz.entity.QuizProgressStatus
import com.ditto.domain.quiz.repository.QuizProgressRepository
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 댓글은 결과가 공개된 회차를 끝까지 푼 사람끼리만 보고 쓴다. 늦게 끝낸 사람(시크릿 라운드)도 끝냈으면 들어온다.
 * 회차와 유형(1:1·그룹)은 퀴즈셋 하나로 정해져서 퀴즈셋 ID 가 같으면 같은 방이다.
 */
@Component
class QuizCommentAccessGuard(
    private val quizSetRepository: QuizSetRepository,
    private val quizRepository: QuizRepository,
    private val quizProgressRepository: QuizProgressRepository,
) {

    fun validateQuizSetOpenTo(memberId: Long, quizSetId: Long, now: LocalDateTime) {
        val quizSet = quizSetRepository.findById(quizSetId).orElseThrow { WarnException(ErrorCode.NOT_FOUND) }
        if (!QuizResultSchedule.isOpen(quizSet, now)) {
            val opensAt = QuizResultSchedule.opensAt(quizSet).format(OPENS_AT_FORMAT)
            throw WarnException(ErrorCode.QUIZ_COMMENT_NOT_OPEN, "${ErrorCode.QUIZ_COMMENT_NOT_OPEN.message} ($opensAt 공개)")
        }
        if (!hasCompleted(memberId, quizSetId)) {
            throw WarnException(ErrorCode.QUIZ_COMMENT_NOT_PARTICIPANT)
        }
    }

    fun validateQuizOpenTo(memberId: Long, target: QuizCommentTarget, now: LocalDateTime) {
        val quiz = quizRepository.findById(target.quizId).orElseThrow { WarnException(ErrorCode.NOT_FOUND) }
        if (quiz.quizSetId != target.quizSetId) {
            throw WarnException(ErrorCode.NOT_FOUND, "이 퀴즈셋의 문항이 아닙니다.")
        }
        validateQuizSetOpenTo(memberId, target.quizSetId, now)
    }

    private fun hasCompleted(memberId: Long, quizSetId: Long): Boolean =
        quizProgressRepository.findByMemberIdAndQuizSetId(memberId, quizSetId)?.status == QuizProgressStatus.COMPLETED

    companion object {
        private val OPENS_AT_FORMAT = DateTimeFormatter.ofPattern("M/d HH:mm")
    }
}
