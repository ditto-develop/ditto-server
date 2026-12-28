package com.ditto.api.quizcomment.service

import com.ditto.api.quizcomment.dto.QuizCommentReactionCountResponse
import com.ditto.api.quizcomment.dto.QuizCommentReactorsResponse
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.entity.QuizCommentReaction
import com.ditto.domain.quizcomment.entity.QuizCommentReactionType
import com.ditto.domain.quizcomment.repository.QuizCommentReactionRepository
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 공감 켜기·끄기와 누른 사람 조회. 켜기·끄기는 여러 번 불러도 결과가 같고, 바뀐 뒤 그 댓글의 공감 수를 돌려준다. */
@Service
class QuizCommentReactionService(
    private val quizCommentRepository: QuizCommentRepository,
    private val quizCommentReactionRepository: QuizCommentReactionRepository,
    private val accessGuard: QuizCommentAccessGuard,
    private val viewerLoader: QuizCommentViewerLoader,
    private val memberRepository: MemberRepository,
) {

    @Transactional
    fun react(memberId: Long, commentId: Long, type: QuizCommentReactionType, now: LocalDateTime): List<QuizCommentReactionCountResponse> {
        val comment = findReactable(memberId, commentId, now)
        if (!quizCommentReactionRepository.existsByCommentIdAndMemberIdAndType(commentId, memberId, type)) {
            quizCommentReactionRepository.saveAndFlush(QuizCommentReaction.of(comment.id, memberId, type))
        }
        return reactionCountsOf(memberId, commentId)
    }

    @Transactional
    fun unreact(memberId: Long, commentId: Long, type: QuizCommentReactionType, now: LocalDateTime): List<QuizCommentReactionCountResponse> {
        findReactable(memberId, commentId, now)
        quizCommentReactionRepository.deleteOne(commentId, memberId, type)
        return reactionCountsOf(memberId, commentId)
    }

    /** 공감을 누를 수 있는 사람이면 누가 눌렀는지도 본다. 숫자와 맞게 차단 관계인 사람만 뺀다. */
    @Transactional(readOnly = true)
    fun getReactors(memberId: Long, commentId: Long, now: LocalDateTime): List<QuizCommentReactorsResponse> {
        findReactable(memberId, commentId, now)
        val viewer = viewerLoader.load(memberId, emptyList())
        val reactions = viewer.unblockedReactions(quizCommentReactionRepository.findByCommentIdIn(listOf(commentId)))
        val reactorById = memberRepository.findAllById(reactions.map { it.memberId }.toSet()).associateBy { it.id }
        return QuizCommentResponses.reactorsOf(reactions, reactorById, memberId)
    }

    private fun findReactable(memberId: Long, commentId: Long, now: LocalDateTime): QuizComment {
        val comment = quizCommentRepository.findById(commentId).orElseThrow { WarnException(ErrorCode.QUIZ_COMMENT_NOT_FOUND) }
        accessGuard.validateQuizSetOpenTo(memberId, comment.quizSetId, now)
        if (comment.isReply) {
            throw WarnException(ErrorCode.BAD_REQUEST, "답글에는 공감을 누를 수 없어요.")
        }
        viewerLoader.load(memberId, listOf(comment)).validateNormal(comment)
        return comment
    }

    @Transactional(readOnly = true)
    fun getReactionCounts(memberId: Long, commentId: Long): List<QuizCommentReactionCountResponse> = reactionCountsOf(memberId, commentId)

    private fun reactionCountsOf(memberId: Long, commentId: Long): List<QuizCommentReactionCountResponse> {
        val viewer = viewerLoader.load(memberId, emptyList())
        val reactions = viewer.unblockedReactions(quizCommentReactionRepository.findByCommentIdIn(listOf(commentId)))
        return QuizCommentResponses.reactionCountsOf(reactions, memberId)
    }
}
