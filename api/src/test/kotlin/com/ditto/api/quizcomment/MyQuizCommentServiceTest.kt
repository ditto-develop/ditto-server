package com.ditto.api.quizcomment

import com.ditto.api.quizcomment.service.MyQuizCommentService
import com.ditto.api.quizcomment.service.QuizCommentDisplayStatus
import com.ditto.api.support.IntegrationTest
import com.ditto.api.support.QuizSeeder
import com.ditto.api.support.SeededQuizSet
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.quiz.repository.QuizAnswerRepository
import com.ditto.domain.quiz.repository.QuizChoiceRepository
import com.ditto.domain.quiz.repository.QuizProgressRepository
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.quizcomment.QuizCommentFixture
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.repository.QuizCommentReactionRepository
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import com.ditto.domain.quizcomment.repository.QuizCommentSeenRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import javax.sql.DataSource

private const val SEEDED_FIRST_QUESTION = "Q1"

class MyQuizCommentServiceTest(
    private val myQuizCommentService: MyQuizCommentService,
    private val quizCommentRepository: QuizCommentRepository,
    private val quizCommentReactionRepository: QuizCommentReactionRepository,
    private val memberRepository: MemberRepository,
    private val quizCommentSeenRepository: QuizCommentSeenRepository,
    quizSetRepository: QuizSetRepository,
    quizRepository: QuizRepository,
    quizChoiceRepository: QuizChoiceRepository,
    quizAnswerRepository: QuizAnswerRepository,
    quizProgressRepository: QuizProgressRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    val seeder = QuizSeeder(quizSetRepository, quizRepository, quizChoiceRepository, quizAnswerRepository, quizProgressRepository)
    var sequence = 0

    fun participant(set: SeededQuizSet): Long =
        memberRepository.save(MemberFixture.create(nickname = "회원${sequence++}", status = MemberStatus.ACTIVE)).id
            .also { seeder.answer(it, set, List(set.quizIds.size) { 1 }) }

    fun saveComment(memberId: Long, set: SeededQuizSet, parent: QuizComment? = null) =
        quizCommentRepository.save(QuizCommentFixture.create(quizSetId = set.quizSetId, quizId = set.quizIds[0], memberId = memberId, parent = parent))

    // 생성 시각이 같은 밀리초에 찍히지 않게 띄운다.
    fun letClockTick() = Thread.sleep(5)

    "확인한 뒤에 다른 사람이 단 답글과 내 첫 댓글에 눌린 공감을 새 반응으로 센다" {
        val set = seeder.quizSet()
        val me = participant(set)
        val other = participant(set)
        val root = saveComment(me, set)
        myQuizCommentService.markAllSeen(me)
        letClockTick()
        saveComment(other, set, parent = root)
        quizCommentReactionRepository.save(QuizCommentFixture.reaction(commentId = root.id, memberId = other))
        quizCommentReactionRepository.save(QuizCommentFixture.reaction(commentId = root.id, memberId = me))

        val comment = myQuizCommentService.getMyComments(me, page = 0, size = 20).comments.single()

        comment.newReactionCount shouldBe 2
        comment.replyCount shouldBe 1
        comment.question shouldBe SEEDED_FIRST_QUESTION
        myQuizCommentService.countNewReactions(me).count shouldBe 2
    }

    "새 반응이 있는 댓글을 먼저, 그 안에서는 최근에 쓴 순으로 준다" {
        val set = seeder.quizSet()
        val me = participant(set)
        val other = participant(set)
        val quietRoot = saveComment(me, set)
        val busyRoot = saveComment(me, set)
        val latestRoot = saveComment(me, set)
        myQuizCommentService.markAllSeen(me)
        letClockTick()
        saveComment(other, set, parent = busyRoot)

        val commentIds = myQuizCommentService.getMyComments(me, page = 0, size = 20).comments.map { it.commentId }

        commentIds shouldBe listOf(busyRoot.id, latestRoot.id, quietRoot.id)
    }

    "전부 확인하면 새 반응 합계가 0이 된다" {
        val set = seeder.quizSet()
        val me = participant(set)
        val root = saveComment(me, set)
        letClockTick()
        saveComment(participant(set), set, parent = root)
        myQuizCommentService.countNewReactions(me).count shouldBe 1

        myQuizCommentService.markAllSeen(me)

        myQuizCommentService.countNewReactions(me).count shouldBe 0
    }

    "페이지 번호가 아주 커도 빈 목록을 준다" {
        val set = seeder.quizSet()
        val me = participant(set)
        saveComment(me, set)

        val response = myQuizCommentService.getMyComments(me, page = Int.MAX_VALUE, size = 50)

        response.comments.shouldBeEmpty()
        response.hasNext shouldBe false
    }

    "가린 내 댓글은 내용 없이 가림으로 보인다" {
        val set = seeder.quizSet()
        val me = participant(set)
        quizCommentRepository.save(saveComment(me, set).apply { hide() })

        val comment = myQuizCommentService.getMyComments(me, page = 0, size = 20).comments.single()

        comment.status shouldBe QuizCommentDisplayStatus.HIDDEN
        comment.content shouldBe null
    }

    "참여하지 않은 대화는 확인 처리할 수 없다" {
        val set = seeder.quizSet()
        val root = saveComment(participant(set), set)

        shouldThrow<WarnException> { myQuizCommentService.markSeen(participant(set), root.id) }.errorCode shouldBe ErrorCode.FORBIDDEN
    }

    "답글만 단 대화도 확인 처리할 수 있다" {
        val set = seeder.quizSet()
        val me = participant(set)
        val root = saveComment(participant(set), set)
        val myReply = saveComment(me, set, parent = root)

        myQuizCommentService.markSeen(me, myReply.id)

        quizCommentSeenRepository.findByMemberIdAndCommentIdIn(me, listOf(root.id)).single().commentId shouldBe root.id
    }
})
