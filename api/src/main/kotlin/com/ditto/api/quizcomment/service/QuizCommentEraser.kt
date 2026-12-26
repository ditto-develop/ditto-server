package com.ditto.api.quizcomment.service

import com.ditto.domain.notification.entity.NotificationTarget
import com.ditto.domain.notification.entity.NotificationType
import com.ditto.domain.notification.repository.NotificationRepository
import com.ditto.domain.quizcomment.repository.QuizCommentReactionRepository
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import com.ditto.domain.quizcomment.repository.QuizCommentSeenRepository
import org.springframework.stereotype.Component

/** 회원이나 퀴즈셋이 사라질 때 댓글을 정리한다. 부르는 쪽 트랜잭션 안에서 돈다. 신고 행의 원문은 검토 기록이라 남긴다. */
@Component
class QuizCommentEraser(
    private val quizCommentRepository: QuizCommentRepository,
    private val quizCommentReactionRepository: QuizCommentReactionRepository,
    private val quizCommentSeenRepository: QuizCommentSeenRepository,
    private val notificationRepository: NotificationRepository,
) {

    /** 답글 자리가 남아야 해서 댓글 행은 두고 원문만 지운다. */
    fun eraseByMembers(memberIds: Collection<Long>) {
        memberIds.forEach { memberId ->
            quizCommentRepository.eraseAllByMemberId(memberId)
            quizCommentReactionRepository.deleteAllByMemberId(memberId)
            quizCommentSeenRepository.deleteAllByMemberId(memberId)
        }
    }

    /** 댓글을 가리키는 답글 알림까지 지운다. */
    fun deleteByQuizSet(quizSetId: Long) {
        val commentIds = quizCommentRepository.findByQuizSetId(quizSetId).map { it.id }
        if (commentIds.isEmpty()) {
            return
        }
        val notificationIds = notificationRepository
            .findByTypeInAndTargetIdIn(NotificationType.pointingTo(NotificationTarget.QUIZ_COMMENT), commentIds)
            .map { it.id }
        notificationRepository.deleteAllByIdInBatch(notificationIds)
        quizCommentReactionRepository.deleteAllByIdInBatch(quizCommentReactionRepository.findByCommentIdIn(commentIds).map { it.id })
        quizCommentSeenRepository.deleteAllByIdInBatch(quizCommentSeenRepository.findByCommentIdIn(commentIds).map { it.id })
        quizCommentRepository.deleteAllByIdInBatch(commentIds)
    }
}
