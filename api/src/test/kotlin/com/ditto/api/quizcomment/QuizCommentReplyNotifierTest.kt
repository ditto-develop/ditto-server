package com.ditto.api.quizcomment

import com.ditto.api.admin.quiz.QuizSetDeleter
import com.ditto.api.quizcomment.notification.QuizCommentReplyMorningPushScheduler
import com.ditto.api.quizcomment.notification.QuizCommentReplyNotifier
import com.ditto.api.support.IntegrationTest
import com.ditto.api.support.QuizSeeder
import com.ditto.api.support.SeededQuizSet
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.MemberBlock
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberBlockRepository
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.notification.entity.NotificationType
import com.ditto.domain.notification.repository.NotificationRepository
import com.ditto.domain.notification.repository.PushSendHistoryRepository
import com.ditto.domain.quiz.repository.QuizAnswerRepository
import com.ditto.domain.quiz.repository.QuizChoiceRepository
import com.ditto.domain.quiz.repository.QuizProgressRepository
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.quizcomment.QuizCommentFixture
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.repository.QuizCommentReactionRepository
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import java.time.LocalDateTime
import javax.sql.DataSource

class QuizCommentReplyNotifierTest(
    private val quizCommentReplyNotifier: QuizCommentReplyNotifier,
    private val morningPushScheduler: QuizCommentReplyMorningPushScheduler,
    private val quizSetDeleter: QuizSetDeleter,
    private val quizCommentRepository: QuizCommentRepository,
    private val quizCommentReactionRepository: QuizCommentReactionRepository,
    private val memberRepository: MemberRepository,
    private val memberBlockRepository: MemberBlockRepository,
    private val notificationRepository: NotificationRepository,
    private val pushSendHistoryRepository: PushSendHistoryRepository,
    private val transactionTemplate: TransactionTemplate,
    private val jdbcTemplate: JdbcTemplate,
    quizSetRepository: QuizSetRepository,
    quizRepository: QuizRepository,
    quizChoiceRepository: QuizChoiceRepository,
    quizAnswerRepository: QuizAnswerRepository,
    quizProgressRepository: QuizProgressRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    val seeder = QuizSeeder(quizSetRepository, quizRepository, quizChoiceRepository, quizAnswerRepository, quizProgressRepository)
    var sequence = 0

    fun member() = memberRepository.save(MemberFixture.create(nickname = "회원${sequence++}", status = MemberStatus.ACTIVE)).id

    fun saveComment(memberId: Long, set: SeededQuizSet, parent: QuizComment? = null) =
        quizCommentRepository.save(QuizCommentFixture.create(quizSetId = set.quizSetId, quizId = set.quizIds[0], memberId = memberId, parent = parent))

    fun nicknameOf(memberId: Long) = memberRepository.findById(memberId).get().nickname

    fun replyNotificationsOf(memberId: Long) =
        notificationRepository.findByMemberIdIn(listOf(memberId)).filter { it.type == NotificationType.QUIZ_COMMENT_REPLY }

    fun pushedTo(memberId: Long) = pushSendHistoryRepository.findByMemberIdIn(listOf(memberId)).isNotEmpty()

    // 알림 행의 생성 시각이 실제 시각이라 같은 날 낮과 밤으로 시각을 넘긴다.
    val daytime = LocalDateTime.now().withHour(12)
    val night = LocalDateTime.now().withHour(22)

    // 묶음은 답글·알림의 실제 생성 시각과 비교해서 시각을 옮기면 한 시간 밖으로 밀린다.
    fun realNow() = LocalDateTime.now()

    "첫 댓글 작성자와 앞서 답글 단 사람에게 보내고, 답글 쓴 사람과 그와 차단 관계인 사람은 뺀다" {
        val set = seeder.quizSet()
        val rootAuthor = member()
        val earlierReplier = member()
        val blockedReplier = member()
        val replier = member()
        val root = saveComment(rootAuthor, set)
        saveComment(earlierReplier, set, parent = root)
        saveComment(blockedReplier, set, parent = root)
        memberBlockRepository.save(MemberBlock.create(blockedReplier, replier))
        val reply = saveComment(replier, set, parent = root)

        quizCommentReplyNotifier.notifyReply(reply.id, daytime)

        val recipients = notificationRepository.findAll().filter { it.type == NotificationType.QUIZ_COMMENT_REPLY }.map { it.memberId }
        recipients shouldContainExactlyInAnyOrder listOf(rootAuthor, earlierReplier)
        val notification = replyNotificationsOf(rootAuthor).single()
        notification.targetId shouldBe root.id
        notification.title shouldBe "${nicknameOf(replier)}님이 답글을 남겼어요"
        pushedTo(rootAuthor) shouldBe true
    }

    "한 시간 안에 안 읽은 알림이 있으면 '외 N명'으로 묶고 푸시는 다시 보내지 않는다" {
        val set = seeder.quizSet()
        val rootAuthor = member()
        val firstReplier = member()
        val secondReplier = member()
        val root = saveComment(rootAuthor, set)
        quizCommentReplyNotifier.notifyReply(saveComment(firstReplier, set, parent = root).id, realNow())
        pushSendHistoryRepository.deleteAll()

        quizCommentReplyNotifier.notifyReply(saveComment(secondReplier, set, parent = root).id, realNow())

        replyNotificationsOf(rootAuthor).single().title shouldBe "${nicknameOf(secondReplier)}님 외 1명이 답글을 남겼어요"
        pushedTo(rootAuthor) shouldBe false
    }

    "외 N명에는 받는 사람과 차단 관계인 사람을 세지 않는다" {
        val set = seeder.quizSet()
        val rootAuthor = member()
        val blockedByAuthor = member()
        val secondReplier = member()
        val root = saveComment(rootAuthor, set)
        val firstReplier = member()
        memberBlockRepository.save(MemberBlock.create(rootAuthor, blockedByAuthor))
        quizCommentReplyNotifier.notifyReply(saveComment(firstReplier, set, parent = root).id, realNow())
        saveComment(blockedByAuthor, set, parent = root)

        quizCommentReplyNotifier.notifyReply(saveComment(secondReplier, set, parent = root).id, realNow())

        replyNotificationsOf(rootAuthor).single().title shouldBe "${nicknameOf(secondReplier)}님 외 1명이 답글을 남겼어요"
    }

    "밤에는 알림함에만 남기고 아침 스케줄러가 안읽은 것만 푸시한다" {
        val set = seeder.quizSet()
        val unreadAuthor = member()
        val readAuthor = member()
        val replier = member()
        val unreadRoot = saveComment(unreadAuthor, set)
        val readRoot = saveComment(readAuthor, set)

        quizCommentReplyNotifier.notifyReply(saveComment(replier, set, parent = unreadRoot).id, night)
        quizCommentReplyNotifier.notifyReply(saveComment(replier, set, parent = readRoot).id, night)
        replyNotificationsOf(unreadAuthor).size shouldBe 1
        pushedTo(unreadAuthor) shouldBe false
        transactionTemplate.executeWithoutResult {
            replyNotificationsOf(readAuthor).single().let { notificationRepository.findById(it.id).get().markRead(LocalDateTime.now()) }
        }
        // 알림 행 생성 시각은 실제 시각이라 어젯밤으로 옮겨 둔다.
        val morning = LocalDate.now().atTime(9, 0)
        jdbcTemplate.update("update notification set created_at = ?", morning.minusHours(10))

        morningPushScheduler.pushOvernightReplies(morning)

        pushedTo(unreadAuthor) shouldBe true
        pushedTo(readAuthor) shouldBe false
    }

    "아침 스케줄러는 낮에 이미 푸시한 알림을 다시 보내지 않는다" {
        val set = seeder.quizSet()
        val rootAuthor = member()
        val root = saveComment(rootAuthor, set)
        quizCommentReplyNotifier.notifyReply(saveComment(member(), set, parent = root).id, daytime)
        pushSendHistoryRepository.deleteAll()
        val morning = LocalDate.now().atTime(9, 0)
        jdbcTemplate.update("update notification set created_at = ?", morning.plusSeconds(1))

        morningPushScheduler.pushOvernightReplies(morning.plusMinutes(1))

        pushedTo(rootAuthor) shouldBe false
    }

    "퀴즈셋을 지우면 댓글·공감·답글 알림이 함께 지워진다" {
        val set = seeder.quizSet()
        val rootAuthor = member()
        val root = saveComment(rootAuthor, set)
        quizCommentReactionRepository.save(QuizCommentFixture.reaction(commentId = root.id, memberId = member()))
        quizCommentReplyNotifier.notifyReply(saveComment(member(), set, parent = root).id, daytime)
        // 퀴즈셋 삭제는 참여자가 있으면 막혀서 시드한 참여 기록이 없는 상태로 지운다.
        quizProgressRepository.deleteAll()

        quizSetDeleter.delete(set.quizSetId)

        quizCommentRepository.findAll().shouldBeEmpty()
        quizCommentReactionRepository.findAll().shouldBeEmpty()
        replyNotificationsOf(rootAuthor).shouldBeEmpty()
    }
})
