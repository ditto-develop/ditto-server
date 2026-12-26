package com.ditto.api.quizcomment.service

import com.ditto.api.quizcomment.dto.MyQuizCommentsResponse
import com.ditto.api.quizcomment.dto.QuizCommentNewActivityCountResponse
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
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
    private val quizSetRepository: QuizSetRepository,
    private val viewerLoader: QuizCommentViewerLoader,
    private val choiceLoader: QuizCommentChoiceLoader,
) {

    @Transactional(readOnly = true)
    fun getMyComments(memberId: Long, page: Int, size: Int): MyQuizCommentsResponse {
        val activity = loadActivity(memberId)
        val sorted = activity.myComments.sortedWith(
            compareBy<QuizComment, LocalDateTime?>(nullsLast(reverseOrder())) { activity.newActivityOf(it).lastActivityAt }
                .thenByDescending { it.id },
        )
        val offset = (page.toLong() * size).coerceAtMost(sorted.size.toLong()).toInt()
        val pageComments = sorted.drop(offset).take(size)
        val contextByCommentId = loadContextByCommentId(pageComments)
        return MyQuizCommentsResponse(
            comments = pageComments.mapNotNull { comment ->
                contextByCommentId[comment.id]?.let { QuizCommentResponses.myCommentResponseOf(comment, it, activity) }
            },
            hasNext = sorted.size > offset + size,
        )
    }

    @Transactional(readOnly = true)
    fun countNewActivities(memberId: Long): QuizCommentNewActivityCountResponse =
        QuizCommentNewActivityCountResponse(loadActivity(memberId).totalNewActivityCount())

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
            rootById = roots.associateBy { it.id },
            repliesByRootId = replies.groupBy { it.rootCommentId },
            reactionsByRootId = quizCommentReactionRepository.findByCommentIdIn(rootIds).groupBy { it.commentId },
            seenAtByRootId = quizCommentSeenRepository.findByMemberIdAndCommentIdIn(memberId, rootIds)
                .associate { it.commentId to it.seenAt },
        )
    }

    /** 퀴즈셋을 지울 때 댓글도 함께 지우므로 퀴즈셋·문항이 없는 댓글은 보통 없다. 있으면 그 칸만 뺀다. */
    private fun loadContextByCommentId(comments: List<QuizComment>): Map<Long, MyQuizCommentContext> {
        val quizSetById = quizSetRepository.findAllById(comments.map { it.quizSetId }.toSet()).associateBy { it.id }
        val quizById = quizRepository.findAllById(comments.map { it.quizId }.toSet()).associateBy { it.id }
        val choices = choiceLoader.load(comments)
        return comments.mapNotNull { comment ->
            val quizSet = quizSetById[comment.quizSetId] ?: return@mapNotNull null
            val quiz = quizById[comment.quizId] ?: return@mapNotNull null
            comment.id to MyQuizCommentContext(quizSet, quiz, choices.of(comment))
        }.toMap()
    }
}
