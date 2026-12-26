package com.ditto.api.quizcomment.service

import com.ditto.api.quizcomment.dto.CreateQuizCommentRequest
import com.ditto.api.quizcomment.dto.QuizCommentResponse
import com.ditto.api.quizcomment.dto.QuizCommentSummariesResponse
import com.ditto.api.quizcomment.dto.QuizCommentSummaryResponse
import com.ditto.api.quizcomment.dto.QuizCommentsResponse
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.entity.QuizCommentReaction
import com.ditto.domain.quizcomment.repository.QuizCommentReactionRepository
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 문항 하나의 댓글 목록·작성·삭제. 한 문항 댓글은 많아야 수백 개라 한 번에 읽어 거른 뒤 자른다. */
@Service
class QuizCommentService(
    private val quizCommentRepository: QuizCommentRepository,
    private val quizCommentReactionRepository: QuizCommentReactionRepository,
    private val quizRepository: QuizRepository,
    private val accessGuard: QuizCommentAccessGuard,
    private val viewerLoader: QuizCommentViewerLoader,
    private val choiceLoader: QuizCommentChoiceLoader,
) {

    @Transactional(readOnly = true)
    fun getSummaries(memberId: Long, quizSetId: Long, now: LocalDateTime): QuizCommentSummariesResponse {
        accessGuard.validateQuizSetOpenTo(memberId, quizSetId, now)
        val comments = quizCommentRepository.findByQuizSetId(quizSetId)
        val viewer = viewerLoader.load(memberId, comments)
        val countedComments = comments.filter(viewer::isCounted)
        val countByQuizId = countedComments.groupingBy { it.quizId }.eachCount()
        val reactionsByQuizId = reactionsOnCountedRootsByQuizId(countedComments, viewer)
        val summaries = quizRepository.findByQuizSetIdOrderByDisplayOrderAsc(quizSetId).map { quiz ->
            val reactions = reactionsByQuizId[quiz.id].orEmpty()
            QuizCommentSummaryResponse(
                quizId = quiz.id,
                commentCount = countByQuizId[quiz.id] ?: 0,
                reactions = QuizCommentResponses.reactionCountsOf(reactions, memberId),
                reactionCount = reactions.size,
            )
        }
        return QuizCommentSummariesResponse(summaries)
    }

    @Transactional(readOnly = true)
    fun getComments(memberId: Long, quizSetId: Long, quizId: Long, page: QuizCommentPage, now: LocalDateTime): QuizCommentsResponse {
        accessGuard.validateQuizOpenTo(memberId, QuizCommentTarget(quizSetId, quizId), now)
        val comments = quizCommentRepository.findByQuizSetIdAndQuizId(quizSetId, quizId)
        val viewer = viewerLoader.load(memberId, comments)
        val threads = viewer.composeThreads(comments)
        val slice = page.slice(threads)
        val reactionsByRootId = quizCommentReactionRepository
            .findByCommentIdIn(slice.threads.map { it.root.id })
            .groupBy { it.commentId }
        val choices = choiceLoader.load(slice.threads.flatMap { listOf(it.root) + it.replies })
        return QuizCommentsResponse(
            comments = slice.threads.map {
                QuizCommentResponses.threadResponseOf(it, viewer, choices, reactionsByRootId[it.root.id].orEmpty())
            },
            commentCount = comments.count(viewer::isCounted),
            nextCursor = slice.nextCursor,
        )
    }

    /** 같은 requestId 로 다시 오면 처음 만든 댓글을 돌려주고 알림은 다시 보내지 않는다. */
    @Transactional
    fun write(
        memberId: Long,
        target: QuizCommentTarget,
        request: CreateQuizCommentRequest,
        now: LocalDateTime,
    ): QuizCommentWriteResult {
        accessGuard.validateQuizOpenTo(memberId, target, now)
        val alreadyWritten = findAlreadyWritten(memberId, request.requestId)
        if (alreadyWritten != null) {
            return QuizCommentWriteResult(toResponse(memberId, alreadyWritten), newReplyId = null)
        }
        validateNotTooFrequent(memberId)

        val parent = request.parentCommentId?.let { findParent(memberId, it) }
        val comment = quizCommentRepository.saveAndFlush(
            QuizComment.write(
                quizSetId = target.quizSetId,
                quizId = target.quizId,
                memberId = memberId,
                content = request.content,
                parent = parent,
                requestId = request.requestId,
            ),
        )
        return QuizCommentWriteResult(toResponse(memberId, comment), newReplyId = comment.id.takeIf { comment.isReply })
    }

    /** 같은 requestId 로 동시에 들어와 유일키에 막힌 쪽이 먼저 저장된 댓글을 돌려줄 때 쓴다. */
    @Transactional(readOnly = true)
    fun findWrittenByRequestId(memberId: Long, requestId: String): QuizCommentResponse? =
        findAlreadyWritten(memberId, requestId)?.let { toResponse(memberId, it) }

    @Transactional
    fun delete(memberId: Long, commentId: Long) {
        val comment = quizCommentRepository.findById(commentId).orElseThrow { WarnException(ErrorCode.QUIZ_COMMENT_NOT_FOUND) }
        comment.deleteBy(memberId)
    }

    private fun findAlreadyWritten(memberId: Long, requestId: String?): QuizComment? =
        requestId?.let { quizCommentRepository.findByMemberIdAndRequestId(memberId, it) }

    /** 작성 시각을 JPA Auditing 이 실제 시각으로 찍으므로 서버 시각 오버라이드와 상관없이 지금 시각으로 센다. */
    private fun validateNotTooFrequent(memberId: Long) {
        val since = LocalDateTime.now().minusSeconds(RATE_LIMIT_WINDOW_SECONDS)
        if (quizCommentRepository.countByMemberIdAndCreatedAtGreaterThanEqual(memberId, since) >= RATE_LIMIT_COUNT) {
            throw WarnException(ErrorCode.QUIZ_COMMENT_TOO_FREQUENT)
        }
    }

    private fun findParent(memberId: Long, parentCommentId: Long): QuizComment {
        val parent = quizCommentRepository.findById(parentCommentId).orElseThrow { WarnException(ErrorCode.QUIZ_COMMENT_NOT_FOUND) }
        viewerLoader.load(memberId, listOf(parent)).validateNormal(parent)
        return parent
    }

    private fun toResponse(memberId: Long, comment: QuizComment): QuizCommentResponse =
        QuizCommentResponses.commentResponseOf(
            comment,
            viewerLoader.load(memberId, listOf(comment)),
            choiceLoader.load(listOf(comment)),
        )

    private fun reactionsOnCountedRootsByQuizId(
        countedComments: List<QuizComment>,
        viewer: QuizCommentViewer,
    ): Map<Long, List<QuizCommentReaction>> {
        val quizIdByRootId = countedComments.filterNot { it.isReply }.associate { it.id to it.quizId }
        if (quizIdByRootId.isEmpty()) {
            return emptyMap()
        }
        return viewer.unblockedReactions(quizCommentReactionRepository.findByCommentIdIn(quizIdByRootId.keys.toList()))
            .groupBy { quizIdByRootId.getValue(it.commentId) }
    }

    companion object {
        private const val RATE_LIMIT_WINDOW_SECONDS = 60L
        private const val RATE_LIMIT_COUNT = 3L
    }
}
