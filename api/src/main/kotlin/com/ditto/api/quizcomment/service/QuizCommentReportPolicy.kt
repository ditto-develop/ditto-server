package com.ditto.api.quizcomment.service

import com.ditto.api.system.ServerTimeProvider
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.memberreport.entity.ReportedQuizComment
import com.ditto.domain.memberreport.repository.MemberReportRepository
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component

/** 같은 댓글은 한 사람이 한 번만 신고하고, 서로 다른 세 명이 신고하면 검토 전에 바로 가린다. */
@Component
class QuizCommentReportPolicy(
    private val quizCommentRepository: QuizCommentRepository,
    private val memberReportRepository: MemberReportRepository,
    private val accessGuard: QuizCommentAccessGuard,
    private val serverTimeProvider: ServerTimeProvider,
) {

    /** 신고 트랜잭션의 첫 조회여야 한다. 댓글 행을 잠근 뒤에 읽어야 앞선 신고가 보인다. */
    fun requireReportableComment(reporterId: Long, reportedMemberId: Long, commentId: Long): ReportedQuizComment {
        val comment = quizCommentRepository.findWithLockById(commentId) ?: throw WarnException(ErrorCode.QUIZ_COMMENT_NOT_FOUND)
        accessGuard.validateQuizSetOpenTo(reporterId, comment.quizSetId, serverTimeProvider.now())
        if (comment.memberId != reportedMemberId) {
            throw WarnException(ErrorCode.BAD_REQUEST, "신고 대상 회원과 댓글 #$commentId 의 작성자가 다릅니다.")
        }
        if (!comment.isNormal) {
            throw WarnException(ErrorCode.QUIZ_COMMENT_NOT_SHOWN)
        }
        if (memberReportRepository.existsByReporterIdAndQuizCommentId(reporterId, commentId)) {
            throw WarnException(ErrorCode.QUIZ_COMMENT_ALREADY_REPORTED)
        }
        return ReportedQuizComment(commentId = comment.id, content = comment.content)
    }

    /** 신고 행을 저장한 뒤 부른다. 이번 신고까지 세서 기준을 넘으면 가린다. */
    fun hideIfReachedAutoHideCount(commentId: Long) {
        if (memberReportRepository.countByQuizCommentId(commentId) >= AUTO_HIDE_REPORTER_COUNT) {
            findComment(commentId).hide()
        }
    }

    /**
     * QA 더미 정리에서 신고 행을 지운 뒤 부른다. 남은 신고가 기준 아래면 다시 보인다.
     * 가림이 자동인지 어드민이 했는지 구분하지 않아 어드민이 가린 것도 풀린다.
     */
    fun unhideIfBelowAutoHideCount(commentIds: Collection<Long>) {
        quizCommentRepository.findAllById(commentIds)
            .filter { it.isHidden && memberReportRepository.countByQuizCommentId(it.id) < AUTO_HIDE_REPORTER_COUNT }
            .forEach { it.unhide() }
    }

    private fun findComment(commentId: Long): QuizComment =
        quizCommentRepository.findByIdOrNull(commentId) ?: throw WarnException(ErrorCode.QUIZ_COMMENT_NOT_FOUND)

    companion object {
        private const val AUTO_HIDE_REPORTER_COUNT = 3L
    }
}
