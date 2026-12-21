package com.ditto.api.quiz

import com.ditto.api.quiz.service.WebQuizService
import com.ditto.api.support.IntegrationTest
import com.ditto.api.support.QuizSeeder
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.quiz.entity.MatchingType
import com.ditto.domain.quiz.repository.QuizAnswerRepository
import com.ditto.domain.quiz.repository.QuizChoiceRepository
import com.ditto.domain.quiz.repository.QuizProgressRepository
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import javax.sql.DataSource

class WebQuizServiceTest(
    private val webQuizService: WebQuizService,
    private val memberRepository: MemberRepository,
    private val quizSetRepository: QuizSetRepository,
    quizRepository: QuizRepository,
    quizChoiceRepository: QuizChoiceRepository,
    quizAnswerRepository: QuizAnswerRepository,
    quizProgressRepository: QuizProgressRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    val seeder = QuizSeeder(quizSetRepository, quizRepository, quizChoiceRepository, quizAnswerRepository, quizProgressRepository)
    var seq = 0

    fun newMemberId() = memberRepository.save(MemberFixture.create(nickname = "회원${seq++}", status = MemberStatus.ACTIVE)).id

    // CLOSED_WEEK(2026-10-26) 다음 주 월요일 00:00 부터 CLOSED_WEEK 셋이 공개 대상이다.
    val nextMonday = QuizSeeder.CLOSED_WEEK.plusWeeks(1).atStartOfDay()

    "지난주 1:1 셋의 문항·선택지를 표시 순서대로, 마감까지 완주한 사람 기준 비율과 함께 준다" {
        val set = seeder.quizSet(questions = 3)
        seeder.answer(newMemberId(), set, listOf(1, 1, 1))
        seeder.answer(newMemberId(), set, listOf(1, 2, 1))
        seeder.answer(newMemberId(), set, listOf(2, 2, 1))
        // 중간에 멈춘 사람과 마감 뒤 완주자는 비율에 들지 않는다.
        seeder.answer(newMemberId(), set, listOf(2), answeredAt = set.responseDeadline)
        seeder.answer(newMemberId(), set, listOf(2, 2, 2), answeredAt = set.responseDeadline.plusHours(1))

        val response = webQuizService.getCurrent(nextMonday)

        response.serverTime shouldBe nextMonday
        val quizSet = response.quizSet.shouldNotBeNull()
        quizSet.weekStartedOn shouldBe QuizSeeder.CLOSED_WEEK
        quizSet.quizzes.map { it.question } shouldContainExactly listOf("Q1", "Q2", "Q3")
        quizSet.quizzes[0].choices.map { it.content } shouldContainExactly listOf("Q1-1", "Q1-2")
        // 완주자 3명: Q1 은 2명·1명, Q2 는 1명·2명, Q3 은 3명·0명
        quizSet.quizzes[0].choices.map { it.ratio } shouldContainExactly listOf(0.6667, 0.3333)
        quizSet.quizzes[1].choices.map { it.ratio } shouldContainExactly listOf(0.3333, 0.6667)
        quizSet.quizzes[2].choices.map { it.ratio } shouldContainExactly listOf(1.0, 0.0)
    }

    "월요일 00:00 에 공개 대상이 지난주 셋으로 넘어가고, 그날 시작한 셋은 주지 않는다" {
        val set = seeder.quizSet(questions = 1)
        seeder.answer(newMemberId(), set, listOf(1))
        val inProgress = seeder.quizSet(weekStartedOn = QuizSeeder.CLOSED_WEEK.plusWeeks(1), questions = 1)
        seeder.answer(newMemberId(), inProgress, listOf(1))
        val lastMicrosecondOfSunday = nextMonday.minusNanos(1_000)

        webQuizService.getCurrent(lastMicrosecondOfSunday).quizSet.shouldBeNull()
        webQuizService.getCurrent(nextMonday).quizSet.shouldNotBeNull().weekStartedOn shouldBe QuizSeeder.CLOSED_WEEK
    }

    "2주 전 셋은 공개하지 않는다" {
        val set = seeder.quizSet(questions = 1)
        seeder.answer(newMemberId(), set, listOf(1))

        webQuizService.getCurrent(nextMonday.plusWeeks(1)).quizSet.shouldBeNull()
    }

    "그룹 셋과 비활성 1:1 셋은 공개하지 않는다" {
        val group = seeder.quizSet(questions = 1, matchingType = MatchingType.GROUP)
        seeder.answer(newMemberId(), group, listOf(1))
        val inactive = seeder.quizSet(questions = 1)
        seeder.answer(newMemberId(), inactive, listOf(1))
        val inactiveSet = quizSetRepository.findById(inactive.quizSetId).get()
        inactiveSet.deactivate()
        quizSetRepository.save(inactiveSet)

        webQuizService.getCurrent(nextMonday).quizSet.shouldBeNull()
    }

    "마감까지 완주한 사람이 없으면 공개하지 않는다" {
        val set = seeder.quizSet(questions = 2)
        seeder.answer(newMemberId(), set, listOf(1))
        seeder.answer(newMemberId(), set, listOf(1, 1), answeredAt = set.responseDeadline.plusHours(1))

        webQuizService.getCurrent(nextMonday).quizSet.shouldBeNull()
    }
})
