package com.ditto.api.quizcomment

import com.ditto.api.admin.dummy.cleanup.DummyMemberDataCleaner
import com.ditto.api.admin.report.AdminReportService
import com.ditto.api.support.IntegrationTest
import com.ditto.api.support.QuizSeeder
import com.ditto.api.support.SeededQuizSet
import com.ditto.api.userreport.dto.CreateUserReportRequest
import com.ditto.api.userreport.service.UserReportService
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberBlockRepository
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.memberreport.repository.MemberReportRepository
import com.ditto.domain.quiz.repository.QuizAnswerRepository
import com.ditto.domain.quiz.repository.QuizChoiceRepository
import com.ditto.domain.quiz.repository.QuizProgressRepository
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.quizcomment.QuizCommentFixture
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.entity.QuizCommentStatus
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime
import javax.sql.DataSource

class QuizCommentReportTest(
    private val userReportService: UserReportService,
    private val adminReportService: AdminReportService,
    private val dummyMemberDataCleaner: DummyMemberDataCleaner,
    private val quizCommentRepository: QuizCommentRepository,
    private val memberRepository: MemberRepository,
    private val memberBlockRepository: MemberBlockRepository,
    private val memberReportRepository: MemberReportRepository,
    private val transactionTemplate: TransactionTemplate,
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

    fun participant(set: SeededQuizSet): Long = member().also { seeder.answer(it, set, List(set.quizIds.size) { 1 }) }

    fun saveComment(memberId: Long, set: SeededQuizSet, content: String = "댓글") =
        quizCommentRepository.save(QuizCommentFixture.create(quizSetId = set.quizSetId, quizId = set.quizIds[0], memberId = memberId, content = content))

    fun reportComment(reporterId: Long, comment: QuizComment) = userReportService.submitReport(
        reporterId,
        CreateUserReportRequest(
            reportedMemberId = comment.memberId,
            reasons = listOf("inappropriate-behavior"),
            source = "quiz-comment",
            quizCommentId = comment.id,
        ),
    )

    fun statusOf(comment: QuizComment) = quizCommentRepository.findById(comment.id).get().status

    "신고 시점 원문을 남기고 작성자를 차단한다" {
        val set = seeder.quizSet()
        val reporter = participant(set)
        val comment = saveComment(participant(set), set, content = "문제의 원문")

        reportComment(reporter, comment)

        val report = memberReportRepository.findAll().single()
        report.quizCommentId shouldBe comment.id
        report.reportedContent shouldBe "문제의 원문"
        memberBlockRepository.existsBetween(reporter, comment.memberId) shouldBe true
    }

    "같은 댓글은 한 번만 신고하고, 같은 사람의 다른 댓글은 검토 대기 중에도 신고할 수 있다" {
        val set = seeder.quizSet()
        val reporter = participant(set)
        val author = participant(set)
        val first = saveComment(author, set)
        val second = saveComment(author, set)
        reportComment(reporter, first)

        shouldThrow<WarnException> { reportComment(reporter, first) }.errorCode shouldBe ErrorCode.QUIZ_COMMENT_ALREADY_REPORTED
        reportComment(reporter, second)
        memberReportRepository.count() shouldBe 2
    }

    "그 회차를 끝까지 풀지 않은 사람은 신고할 수 없다" {
        val set = seeder.quizSet()
        val comment = saveComment(participant(set), set)

        shouldThrow<WarnException> { reportComment(member(), comment) }.errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_PARTICIPANT
    }

    "서로 다른 세 명이 신고하면 바로 가리고, 어드민이 다시 보이게 할 수 있다" {
        val set = seeder.quizSet()
        val comment = saveComment(participant(set), set)
        repeat(2) { reportComment(participant(set), comment) }
        statusOf(comment) shouldBe QuizCommentStatus.NORMAL

        reportComment(participant(set), comment)

        statusOf(comment) shouldBe QuizCommentStatus.HIDDEN
        val reportId = memberReportRepository.findAll().first().id
        adminReportService.getReportDetail(reportId, LocalDateTime.now()).reportedComment?.reportCount shouldBe 3
        adminReportService.changeCommentVisibility(reportId, hidden = false)
        statusOf(comment) shouldBe QuizCommentStatus.NORMAL
    }

    "더미 신고를 지워 남은 신고가 세 명 아래로 내려가면 가린 댓글을 다시 보이게 한다" {
        val set = seeder.quizSet()
        val comment = saveComment(participant(set), set)
        repeat(3) { reportComment(participant(set), comment) }
        statusOf(comment) shouldBe QuizCommentStatus.HIDDEN

        transactionTemplate.executeWithoutResult {
            dummyMemberDataCleaner.deleteReportsAndSanctions(listOf(memberReportRepository.findAll().first().id), emptyList())
        }

        statusOf(comment) shouldBe QuizCommentStatus.NORMAL
    }

    "댓글 신고 위치인데 댓글 ID가 없으면 거부한다" {
        shouldThrow<WarnException> {
            userReportService.submitReport(
                member(),
                CreateUserReportRequest(reportedMemberId = member(), reasons = listOf("inappropriate-behavior"), source = "quiz-comment"),
            )
        }.errorCode shouldBe ErrorCode.BAD_REQUEST
    }
})
