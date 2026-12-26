package com.ditto.api.quizcomment.notification

import com.ditto.api.notification.message.NotificationMessages
import com.ditto.api.notification.service.NotificationAppender
import com.ditto.api.support.runCatchingExceptions
import com.ditto.domain.member.entity.MemberBlock
import com.ditto.domain.member.repository.MemberBlockRepository
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.notification.entity.NotificationType
import com.ditto.domain.notification.repository.NotificationRepository
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime

/**
 * 답글이 달리면 첫 댓글 작성자와 앞서 답글을 단 사람들에게 알린다. 답글 쓴 사람과 그와 차단 관계인 사람은 뺀다.
 * 같은 대화에 한 시간 안에 받은 안 읽은 알림이 있으면 "외 N명"으로 묶고 푸시는 하지 않는다. 밤에는 알림함에만 남긴다.
 */
@Component
class QuizCommentReplyNotifier(
    private val quizCommentRepository: QuizCommentRepository,
    private val memberRepository: MemberRepository,
    private val memberBlockRepository: MemberBlockRepository,
    private val notificationRepository: NotificationRepository,
    private val notificationAppender: NotificationAppender,
) {

    /** 알림 행 생성 시각과 견주므로 실제 시각을 받는다. 실패는 삼킨다. */
    fun notifyReply(replyId: Long, realNow: LocalDateTime) {
        runCatchingExceptions { sendReplyNotifications(replyId, realNow) }
            .onFailure { logger.warn(it) { "답글 알림 실패, 무시: replyId=$replyId" } }
    }

    private fun sendReplyNotifications(replyId: Long, realNow: LocalDateTime) {
        val reply = quizCommentRepository.findByIdOrNull(replyId) ?: return
        val rootId = reply.parentCommentId ?: return
        val root = quizCommentRepository.findByIdOrNull(rootId) ?: return
        val replier = memberRepository.findByIdOrNull(reply.memberId) ?: return
        val replies = quizCommentRepository.findByParentCommentIdIn(listOf(rootId))
        val quiet = QuizCommentQuietHours.contains(realNow)
        val candidates = candidatesOf(root, replies, reply)
        val blocks = if (candidates.isEmpty()) emptyList() else memberBlockRepository.findAllInvolving(candidates + reply.memberId)
        val recipients = candidates - blocks.counterpartsOf(reply.memberId)
        if (recipients.isEmpty()) {
            logger.info { "답글 알림 대상 없음: replyId=$replyId" }
            return
        }

        recipients.forEach { recipientId ->
            val bundled = hasRecentUnreadNotification(recipientId, rootId, realNow)
            val notCountedAsOthers = setOf(recipientId, reply.memberId) + blocks.counterpartsOf(recipientId)
            val otherReplierCount = if (bundled) countOtherRecentRepliers(replies, notCountedAsOthers, realNow) else 0
            val content = NotificationMessages.quizCommentReply(replier.nickname, otherReplierCount)
            if (bundled || quiet) {
                notificationAppender.appendWithoutPush(recipientId, content, rootId)
            } else {
                notificationAppender.append(recipientId, content, rootId)
            }
            logger.info { "답글 알림: replyId=$replyId, recipientId=$recipientId, bundled=$bundled, quiet=$quiet" }
        }
    }

    private fun candidatesOf(root: QuizComment, replies: List<QuizComment>, reply: QuizComment): Set<Long> {
        val earlierRepliers = replies.filter { it.id < reply.id && !it.isDeleted }.map { it.memberId }
        val rootAuthor = if (root.isDeleted) emptyList() else listOf(root.memberId)
        return (rootAuthor + earlierRepliers).toSet() - reply.memberId
    }

    private fun List<MemberBlock>.counterpartsOf(memberId: Long): Set<Long> = mapNotNull { it.counterpartOf(memberId) }.toSet()

    private fun countOtherRecentRepliers(replies: List<QuizComment>, notCountedAsOthers: Set<Long>, realNow: LocalDateTime): Int =
        replies
            .filter { it.createdAt >= realNow.minus(BUNDLE_WINDOW) && !it.isDeleted }
            .map { it.memberId }
            .filterNot { it in notCountedAsOthers }
            .toSet()
            .size

    private fun hasRecentUnreadNotification(recipientId: Long, rootId: Long, realNow: LocalDateTime): Boolean =
        notificationRepository.existsUnreadSince(
            memberId = recipientId,
            type = NotificationType.QUIZ_COMMENT_REPLY,
            targetId = rootId,
            since = realNow.minus(BUNDLE_WINDOW),
        )

    companion object {
        private val BUNDLE_WINDOW = Duration.ofHours(1)
        private val logger = KotlinLogging.logger {}
    }
}
