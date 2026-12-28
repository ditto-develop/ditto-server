package com.ditto.api.quizcomment

import com.ditto.api.intronote.service.IntroNoteService
import com.ditto.api.quizcomment.dto.CreateQuizCommentRequest
import com.ditto.api.quizcomment.service.QuizCommentAuthorProfileService
import com.ditto.api.quizcomment.service.QuizCommentDisplayStatus
import com.ditto.api.quizcomment.service.QuizCommentPage
import com.ditto.api.quizcomment.service.QuizCommentReactionService
import com.ditto.api.quizcomment.service.QuizCommentService
import com.ditto.api.quizcomment.service.QuizCommentTarget
import com.ditto.api.support.IntegrationTest
import com.ditto.api.support.QuizSeeder
import com.ditto.api.support.SeededQuizSet
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.intronote.entity.IntroQuestion
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.MemberBlock
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.member.repository.MemberBlockRepository
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.quiz.repository.QuizAnswerRepository
import com.ditto.domain.quiz.repository.QuizChoiceRepository
import com.ditto.domain.quiz.repository.QuizProgressRepository
import com.ditto.domain.quiz.repository.QuizRepository
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.quizcomment.QuizCommentFixture
import com.ditto.domain.quizcomment.entity.QuizComment
import com.ditto.domain.quizcomment.entity.QuizCommentReactionType
import com.ditto.domain.quizcomment.entity.QuizCommentStatus
import com.ditto.domain.quizcomment.repository.QuizCommentRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import javax.sql.DataSource

private val NOW = QuizSeeder.AFTER_CLOSE

class QuizCommentServiceTest(
    private val quizCommentService: QuizCommentService,
    private val quizCommentReactionService: QuizCommentReactionService,
    private val quizCommentAuthorProfileService: QuizCommentAuthorProfileService,
    private val introNoteService: IntroNoteService,
    private val quizCommentRepository: QuizCommentRepository,
    private val memberRepository: MemberRepository,
    private val memberBlockRepository: MemberBlockRepository,
    quizSetRepository: QuizSetRepository,
    quizRepository: QuizRepository,
    quizChoiceRepository: QuizChoiceRepository,
    quizAnswerRepository: QuizAnswerRepository,
    quizProgressRepository: QuizProgressRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    val seeder = QuizSeeder(quizSetRepository, quizRepository, quizChoiceRepository, quizAnswerRepository, quizProgressRepository)
    var sequence = 0

    fun member(status: MemberStatus = MemberStatus.ACTIVE) =
        memberRepository.save(MemberFixture.create(nickname = "회원${sequence++}", status = status)).id

    fun participant(set: SeededQuizSet): Long = member().also { seeder.answer(it, set, List(set.quizIds.size) { 1 }) }

    fun write(memberId: Long, set: SeededQuizSet, content: String, parentCommentId: Long? = null, requestId: String? = null) =
        quizCommentService.write(
            memberId = memberId,
            target = QuizCommentTarget(set.quizSetId, set.quizIds[0]),
            request = CreateQuizCommentRequest(content = content, parentCommentId = parentCommentId, requestId = requestId),
            now = NOW,
        )

    // 1분 3개 제한을 피하려고 목록 준비용 댓글은 저장소로 바로 넣는다.
    fun saveComment(memberId: Long, set: SeededQuizSet, parent: QuizComment? = null, content: String = "댓글") =
        quizCommentRepository.save(
            QuizCommentFixture.create(quizSetId = set.quizSetId, quizId = set.quizIds[0], memberId = memberId, parent = parent, content = content),
        )

    fun list(memberId: Long, set: SeededQuizSet, cursor: Long? = null, size: Int = 20) =
        quizCommentService.getComments(memberId, set.quizSetId, set.quizIds[0], QuizCommentPage.of(cursor, size), NOW)

    fun block(blockerId: Long, blockedMemberId: Long) = memberBlockRepository.save(MemberBlock.create(blockerId, blockedMemberId))

    "볼 수 있는 사람" - {
        "결과 공개 전에는 끝까지 푼 사람도 볼 수 없다" {
            val set = seeder.quizSet()
            val me = participant(set)

            shouldThrow<WarnException> {
                quizCommentService.getComments(me, set.quizSetId, set.quizIds[0], QuizCommentPage.of(null, null), set.responseDeadline)
            }.errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_OPEN
        }

        "끝까지 풀지 않았으면 볼 수 없다" {
            val set = seeder.quizSet()
            val halfway = member().also { seeder.answer(it, set, listOf(1)) }

            shouldThrow<WarnException> { list(halfway, set) }.errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_PARTICIPANT
        }

        "마감 뒤에 끝낸 사람도 들어온다" {
            val set = seeder.quizSet()
            val late = member().also { seeder.answer(it, set, List(set.quizIds.size) { 1 }, answeredAt = set.responseDeadline.plusDays(1)) }

            list(late, set).comments.shouldBeEmpty()
        }

        "다른 퀴즈셋의 문항이면 없는 것으로 본다" {
            val set = seeder.quizSet()
            val other = seeder.quizSet(title = "다른 셋")
            val me = participant(set)

            shouldThrow<WarnException> {
                quizCommentService.getComments(me, set.quizSetId, other.quizIds[0], QuizCommentPage.of(null, null), NOW)
            }.errorCode shouldBe ErrorCode.NOT_FOUND
        }
    }

    "작성" - {
        "댓글과 답글을 달면 목록에 첫 댓글 아래 답글로 보인다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val other = participant(set)

            val root = write(me, set, "나는 바다로 갈래요").response
            val reply = write(other, set, "저도요", parentCommentId = root.commentId)

            reply.newReplyId shouldBe reply.response.commentId
            val comments = list(me, set)
            comments.commentCount shouldBe 2
            comments.comments.single().content shouldBe "나는 바다로 갈래요"
            comments.comments.single().isMine shouldBe true
            comments.comments.single().replies.single().content shouldBe "저도요"
            comments.comments.single().replies.single().author?.memberId shouldBe other
        }

        "같은 요청 키로 다시 오면 새로 만들지 않고 알림 대상도 아니다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val root = saveComment(participant(set), set)

            val first = write(me, set, "답글", parentCommentId = root.id, requestId = "req-1")
            val retried = write(me, set, "답글", parentCommentId = root.id, requestId = "req-1")

            retried.response.commentId shouldBe first.response.commentId
            retried.newReplyId shouldBe null
            quizCommentRepository.findByMemberId(me).size shouldBe 1
        }

        "1분에 3개까지만 남길 수 있다" {
            val set = seeder.quizSet()
            val me = participant(set)
            repeat(3) { write(me, set, "댓글 $it") }

            shouldThrow<WarnException> { write(me, set, "네 번째") }.errorCode shouldBe ErrorCode.QUIZ_COMMENT_TOO_FREQUENT
        }

        "차단 관계인 사람의 댓글에는 답글을 달 수 없다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val blocked = participant(set)
            val root = saveComment(blocked, set)
            block(blocked, me)

            shouldThrow<WarnException> { write(me, set, "답글", parentCommentId = root.id) }
                .errorCode shouldBe ErrorCode.QUIZ_COMMENT_UNAVAILABLE
        }

        "작성자가 탈퇴한 댓글에는 답글을 달 수 없다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val left = participant(set)
            val root = saveComment(left, set)
            memberRepository.save(memberRepository.findById(left).get().apply { leave(reason = "etc", now = NOW) })

            shouldThrow<WarnException> { write(me, set, "답글", parentCommentId = root.id) }
                .errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_SHOWN
        }
    }

    "목록" - {
        "첫 댓글 기준으로 잘라 다음 커서를 준다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val author = participant(set)
            val roots = (1..3).map { saveComment(author, set, content = "댓글 $it") }
            saveComment(author, set, parent = roots[2], content = "답글")

            val firstPage = list(me, set, size = 2)
            val secondPage = list(me, set, cursor = firstPage.nextCursor, size = 2)

            firstPage.comments.map { it.commentId } shouldBe listOf(roots[2].id, roots[1].id)
            firstPage.comments[0].replies.single().content shouldBe "답글"
            firstPage.nextCursor shouldBe roots[1].id
            secondPage.comments.map { it.commentId } shouldBe listOf(roots[0].id)
            secondPage.nextCursor shouldBe null
            firstPage.commentCount shouldBe 4
        }

        "지운 첫 댓글은 답글이 있으면 자리만 남고 원문과 작성자는 내보내지 않는다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val author = participant(set)
            val root = saveComment(author, set, content = "곧 지울 말")
            saveComment(me, set, parent = root)
            quizCommentService.delete(author, root.id)

            val placeholder = list(me, set).comments.single()

            placeholder.status shouldBe QuizCommentDisplayStatus.DELETED
            placeholder.content shouldBe null
            placeholder.author shouldBe null
            placeholder.replies.size shouldBe 1
        }

        "차단 관계인 사람의 첫 댓글은 답글이 있으면 볼 수 없는 자리로 남고 숫자에서 빠진다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val blocked = participant(set)
            val root = saveComment(blocked, set)
            saveComment(participant(set), set, parent = root)
            block(me, blocked)

            val comments = list(me, set)

            comments.comments.single().status shouldBe QuizCommentDisplayStatus.UNAVAILABLE
            comments.commentCount shouldBe 1
        }

        "댓글 없는 문항도 0으로 넣어 모든 문항의 댓글 수를 준다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val root = saveComment(participant(set), set)
            saveComment(me, set, parent = root)

            val summaries = quizCommentService.getSummaries(me, set.quizSetId, NOW).summaries

            summaries.map { it.quizId } shouldBe set.quizIds
            summaries.map { it.commentCount } shouldBe listOf(2, 0, 0)
        }
    }

    "고른 답과 공감 요약" - {
        "댓글에 작성자가 그 문항에 고른 답을 붙이고, 가린 댓글에는 붙이지 않는다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val secondChoice = 2
            val author = member().also { seeder.answer(it, set, List(set.quizIds.size) { secondChoice }) }
            val shown = saveComment(author, set)
            val hidden = saveComment(author, set).apply { hide() }.also { quizCommentRepository.save(it) }

            list(me, set).comments.single().authorChoice?.choiceId shouldBe set.choiceIds[0][secondChoice - 1]

            val authorView = list(author, set).comments.associateBy { it.commentId }
            authorView.getValue(shown.id).authorChoice?.choiceId shouldBe set.choiceIds[0][secondChoice - 1]
            authorView.getValue(hidden.id).status shouldBe QuizCommentDisplayStatus.HIDDEN
            authorView.getValue(hidden.id).authorChoice shouldBe null
        }

        "문항별 공감 종류와 합계를 주고, 차단 관계인 사람이 누른 공감은 뺀다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val other = participant(set)
            val blocked = participant(set)
            val root = saveComment(other, set)
            quizCommentReactionService.react(me, root.id, QuizCommentReactionType.ME_TOO, NOW)
            quizCommentReactionService.react(other, root.id, QuizCommentReactionType.FUNNY, NOW)
            quizCommentReactionService.react(blocked, root.id, QuizCommentReactionType.FUNNY, NOW)
            block(me, blocked)

            val summary = quizCommentService.getSummaries(me, set.quizSetId, NOW).summaries.first { it.quizId == set.quizIds[0] }

            summary.reactionCount shouldBe 2
            summary.reactions.map { it.type to it.count } shouldBe listOf("ME_TOO" to 1, "FUNNY" to 1)
            list(me, set).comments.single().reactions.sumOf { it.count } shouldBe 2
        }
    }

    "삭제" - {
        "남의 댓글은 지울 수 없다" {
            val set = seeder.quizSet()
            val root = saveComment(participant(set), set)

            shouldThrow<WarnException> { quizCommentService.delete(participant(set), root.id) }.errorCode shouldBe ErrorCode.FORBIDDEN
            quizCommentRepository.findById(root.id).get().status shouldBe QuizCommentStatus.NORMAL
        }
    }

    "공감" - {
        "같은 공감은 여러 번 눌러도 한 번이고, 끄면 그 종류는 목록에서 빠진다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val root = saveComment(participant(set), set)

            quizCommentReactionService.react(me, root.id, QuizCommentReactionType.FUNNY, NOW)
            val reacted = quizCommentReactionService.react(me, root.id, QuizCommentReactionType.FUNNY, NOW)
            val unreacted = quizCommentReactionService.unreact(me, root.id, QuizCommentReactionType.FUNNY, NOW)

            reacted.single().count shouldBe 1
            reacted.single().reactedByMe shouldBe true
            unreacted.shouldBeEmpty()
        }

        "누른 사람을 종류별로 최근 순으로 주고, 차단 관계인 사람은 빼고 탈퇴한 사람은 이름 없이 남긴다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val first = participant(set)
            val blocked = participant(set)
            val left = participant(set)
            val root = saveComment(participant(set), set)
            quizCommentReactionService.react(first, root.id, QuizCommentReactionType.ME_TOO, NOW)
            quizCommentReactionService.react(me, root.id, QuizCommentReactionType.ME_TOO, NOW)
            quizCommentReactionService.react(blocked, root.id, QuizCommentReactionType.FUNNY, NOW)
            quizCommentReactionService.react(left, root.id, QuizCommentReactionType.CURIOUS, NOW)
            block(blocked, me)
            memberRepository.save(memberRepository.findById(left).get().apply { leave(reason = null, now = NOW) })

            val reactors = quizCommentReactionService.getReactors(me, root.id, NOW)

            reactors.map { it.type } shouldBe listOf("ME_TOO", "CURIOUS")
            reactors[0].reactors.map { it.nickname to it.isMe } shouldBe
                listOf(memberRepository.findById(me).get().nickname to true, memberRepository.findById(first).get().nickname to false)
            reactors[1].reactors.single().nickname shouldBe null
            reactors.sumOf { it.reactors.size } shouldBe quizCommentReactionService.getReactionCounts(me, root.id).sumOf { it.count }
        }

        "지웠거나 가린 댓글이면 누른 사람을 보여 주지 않는다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val root = saveComment(participant(set), set)
            quizCommentReactionService.react(me, root.id, QuizCommentReactionType.ME_TOO, NOW)
            quizCommentRepository.save(root.apply { hide() })

            shouldThrow<WarnException> { quizCommentReactionService.getReactors(me, root.id, NOW) }
                .errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_SHOWN
        }

        "답글에는 공감을 누를 수 없다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val reply = saveComment(me, set, parent = saveComment(participant(set), set))

            shouldThrow<WarnException> { quizCommentReactionService.react(me, reply.id, QuizCommentReactionType.ME_TOO, NOW) }
                .errorCode shouldBe ErrorCode.BAD_REQUEST
        }
    }

    "작성자 프로필" - {
        "보이는 댓글이면 공개 프로필과 자기소개 미리보기를 주고, 미리보기 문항은 누가 봐도 같다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val another = participant(set)
            val author = participant(set)
            IntroQuestion.entries.forEach { introNoteService.saveAnswer(author, it.code, "${it.code} 답") }
            val root = saveComment(author, set)

            val profileSeenByMe = quizCommentAuthorProfileService.getAuthorProfile(me, root.id, NOW)
            val profileSeenByAnother = quizCommentAuthorProfileService.getAuthorProfile(another, root.id, NOW)

            profileSeenByMe.profile.userId shouldBe author
            profileSeenByMe.introNotes.answers.size shouldBe 3
            profileSeenByAnother.introNotes.answers.map { it.questionCode } shouldBe profileSeenByMe.introNotes.answers.map { it.questionCode }
        }

        "차단 관계면 열지 않는다" {
            val set = seeder.quizSet()
            val me = participant(set)
            val author = participant(set)
            val root = saveComment(author, set)
            block(author, me)

            shouldThrow<WarnException> { quizCommentAuthorProfileService.getAuthorProfile(me, root.id, NOW) }
                .errorCode shouldBe ErrorCode.QUIZ_COMMENT_UNAVAILABLE
        }
    }
})
