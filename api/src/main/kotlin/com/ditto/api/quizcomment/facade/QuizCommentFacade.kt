package com.ditto.api.quizcomment.facade

import com.ditto.api.quizcomment.dto.CreateQuizCommentRequest
import com.ditto.api.quizcomment.dto.QuizCommentReactionCountResponse
import com.ditto.api.quizcomment.dto.QuizCommentResponse
import com.ditto.api.quizcomment.notification.QuizCommentReplyNotifier
import com.ditto.api.quizcomment.service.MyQuizCommentService
import com.ditto.api.quizcomment.service.QuizCommentReactionService
import com.ditto.api.quizcomment.service.QuizCommentService
import com.ditto.api.quizcomment.service.QuizCommentTarget
import com.ditto.domain.quizcomment.entity.QuizCommentReactionType
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/**
 * 트랜잭션을 열지 않는다. 유일키에 막힌 트랜잭션은 rollback-only 라 그 예외를 밖에서 잡아야 따닥 요청을 정상 응답으로 바꿀 수 있고,
 * 답글 알림도 등록이 커밋된 뒤에 보낼 수 있다.
 */
@Component
class QuizCommentFacade(
    private val quizCommentService: QuizCommentService,
    private val quizCommentReactionService: QuizCommentReactionService,
    private val myQuizCommentService: MyQuizCommentService,
    private val quizCommentReplyNotifier: QuizCommentReplyNotifier,
) {

    fun write(memberId: Long, target: QuizCommentTarget, request: CreateQuizCommentRequest, now: LocalDateTime): QuizCommentResponse {
        val writeResult = runCatching { quizCommentService.write(memberId, target, request, now) }
            .getOrElse { failure -> return findWrittenBySameRequest(memberId, request, failure) }
        writeResult.newReplyId?.let { quizCommentReplyNotifier.notifyReply(it, LocalDateTime.now()) }
        return writeResult.response
    }

    fun react(memberId: Long, commentId: Long, type: QuizCommentReactionType, now: LocalDateTime): List<QuizCommentReactionCountResponse> =
        runCatching { quizCommentReactionService.react(memberId, commentId, type, now) }
            .getOrElse { failure ->
                if (failure !is DataIntegrityViolationException) throw failure
                quizCommentReactionService.getReactionCounts(memberId, commentId)
            }

    /** 대화를 열 때와 화면을 떠날 때 확인 시각이 겹쳐 들어오면 먼저 들어온 쪽이 남긴 시각으로 충분하다. */
    fun markSeen(memberId: Long, commentId: Long) {
        runCatching { myQuizCommentService.markSeen(memberId, commentId) }
            .onFailure { failure -> if (failure !is DataIntegrityViolationException) throw failure }
    }

    /** 한 대화라도 겹치면 트랜잭션 전체가 롤백되므로, 겹친 행이 저장된 뒤 한 번 더 돌린다. */
    fun markAllSeen(memberId: Long) {
        runCatching { myQuizCommentService.markAllSeen(memberId) }
            .onFailure { failure ->
                if (failure !is DataIntegrityViolationException) throw failure
                myQuizCommentService.markAllSeen(memberId)
            }
    }

    private fun findWrittenBySameRequest(memberId: Long, request: CreateQuizCommentRequest, failure: Throwable): QuizCommentResponse {
        val requestId = request.requestId
        if (failure !is DataIntegrityViolationException || requestId.isNullOrBlank()) throw failure
        return quizCommentService.findWrittenByRequestId(memberId, requestId) ?: throw failure
    }
}
