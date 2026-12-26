package com.ditto.api.quizcomment.notification

import com.ditto.api.config.SchedulerLockDurations
import com.ditto.api.notification.push.PushNotifier
import com.ditto.domain.notification.entity.NotificationType
import com.ditto.domain.notification.repository.NotificationRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/** 밤사이 알림함에만 남긴 답글 알림 중 안 읽은 것을 아침에 푸시한다. 묶음 알림이라 대화마다 안 읽은 알림이 하나뿐이어서 한 번씩만 나간다. */
@Component
class QuizCommentReplyMorningPushScheduler(
    private val notificationRepository: NotificationRepository,
    private val pushNotifier: PushNotifier,
) {

    @Scheduled(cron = "\${notification.quiz-comment-reply-morning.cron:0 0 9 * * *}")
    @SchedulerLock(
        name = "quiz-comment-reply-morning-push",
        lockAtMostFor = SchedulerLockDurations.DEFAULT_AT_MOST,
        lockAtLeastFor = SchedulerLockDurations.AT_LEAST,
    )
    fun pushOvernightReplies() {
        pushOvernightReplies(LocalDateTime.now())
    }

    fun pushOvernightReplies(now: LocalDateTime) {
        // cron 을 앞당겨 돌려도 낮에 이미 푸시한 알림은 다시 보내지 않게 밤 시간 것만 남긴다.
        val notifications = notificationRepository
            .findUnreadCreatedBetween(
                type = NotificationType.QUIZ_COMMENT_REPLY,
                from = QuizCommentQuietHours.previousNightStart(now),
                to = now,
            )
            .filter { QuizCommentQuietHours.contains(it.createdAt) }
        // 대화마다 이동할 위치가 달라서 한 건씩 넘긴다.
        notifications.forEach { pushNotifier.pushAll(listOf(it)) }
        logger.info { "밤사이 답글 알림 푸시: ${notifications.size}건" }
    }

    companion object {
        private val logger = KotlinLogging.logger {}
    }
}
