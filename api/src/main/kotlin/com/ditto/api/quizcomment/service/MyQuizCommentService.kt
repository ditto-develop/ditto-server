package com.ditto.api.quizcomment.service

import com.ditto.api.quizcomment.dto.MyQuizCommentsResponse
import com.ditto.api.quizcomment.dto.QuizCommentNewReactionCountResponse
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.entity.QuizCommentSeen
import com.ditto.domain.quizcomment.repository.QuizCommentReactionRepository
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import com.ditto.domain.quizcomment.repository.QuizCommentSeenRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 내 댓글 화면과 기록 탭의 새 반응 점. 답글·공감 시각이 실제 시각이라 확인 시각도 실제 시각으로 남긴다. */
@Service
class MyQuizCommentService(
    private val quizCommentRepository: QuizCommentRepository,
    private val quizCommentReactionRepository: QuizCommentReactionRepository,
    private val quizCommentSeenRepository: QuizCommentSeenRepository,
    private val quizRepository: QuizRepository,
    private val viewerLoader: QuizCommentViewerLoader,
) {

    @Transactional(readOnly = true)
    fun getMyComments(memberId: Long, page: Int, size: Int): MyQuizCommentsResponse {
        val activity = loadActivity(memberId)
        val sorted = activity.myComments.sortedWith(
            compareByDescending<QuizComment> { activity.newReactionCountOf(it) > 0 }.thenByDescending { it.id },
        )
        val offset = (page.toLong() * size).coerceAtMost(sorted.size.toLong()).toInt()
        val pageComments = sorted.drop(offset).take(size)
        val questionByQuizId = quizRepository.findAllById(pageComments.map { it.quizId }.toSet())
            .associate { it.id to it.question }
        return MyQuizCommentsResponse(
            comments = pageComments.map {
                QuizCommentResponses.myCommentResponseOf(it, questionByQuizId[it.quizId].orEmpty(), activity)
            },
            hasNext = sorted.size > offset + size,
        )
    }

    @Transactional(readOnly = true)
    fun countNewReactions(memberId: Long): QuizCommentNewReactionCountResponse =
        QuizCommentNewReactionCountResponse(loadActivity(memberId).totalNewReactionCount())

    /** 답글을 넘겨도 그 대화의 첫 댓글 기준으로 남긴다. 내가 참여하지 않은 대화면 거부한다. */
    @Transactional
    fun markSeen(memberId: Long, commentId: Long) {
        val comment = quizCommentRepository.findById(commentId).orElseThrow { WarnException(ErrorCode.QUIZ_COMMENT_NOT_FOUND) }
        val rootCommentId = comment.rootCommentId
        val participated = quizCommentRepository.existsByIdAndMemberId(rootCommentId, memberId) ||
            quizCommentRepository.existsByParentCommentIdAndMemberId(rootCommentId, memberId)
        if (!participated) {
            throw WarnException(ErrorCode.FORBIDDEN)
        }
        upsertSeen(memberId, listOf(rootCommentId), LocalDateTime.now())
    }

    @Transactional
    fun markAllSeen(memberId: Long) {
        val rootCommentIds = quizCommentRepository.findByMemberId(memberId).map { it.rootCommentId }.distinct()
        upsertSeen(memberId, rootCommentIds, LocalDateTime.now())
    }

    private fun upsertSeen(memberId: Long, rootCommentIds: List<Long>, now: LocalDateTime) {
        if (rootCommentIds.isEmpty()) {
            return
        }
        val seenByCommentId = quizCommentSeenRepository.findByMemberIdAndCommentIdIn(memberId, rootCommentIds)
            .associateBy { it.commentId }
        rootCommentIds.forEach { rootCommentId ->
            seenByCommentId[rootCommentId]?.markSeen(now)
                ?: quizCommentSeenRepository.saveAndFlush(QuizCommentSeen.of(memberId, rootCommentId, now))
        }
    }

    private fun loadActivity(memberId: Long): MyQuizCommentActivity {
        val myComments = quizCommentRepository.findByMemberId(memberId).filterNot { it.isDeleted }
        val rootIds = myComments.map { it.rootCommentId }.toSet()
        val roots = quizCommentRepository.findAllById(rootIds)
        val replies = quizCommentRepository.findByParentCommentIdIn(rootIds)
        val conversations = roots + replies
        return MyQuizCommentActivity(
            myComments = myComments,
            viewer = viewerLoader.load(memberId, conversations),
            repliesByRootId = replies.groupBy { it.rootCommentId },
            reactionsByRootId = quizCommentReactionRepository.findByCommentIdIn(rootIds).groupBy { it.commentId },
            seenAtByRootId = quizCommentSeenRepository.findByMemberIdAndCommentIdIn(memberId, rootIds)
                .associate { it.commentId to it.seenAt },
        )
    }
}
