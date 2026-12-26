package com.ditto.api.quizcomment

import com.ditto.api.quizcomment.dto.CreateQuizCommentRequest
import com.ditto.api.quizcomment.dto.QuizCommentResponse
import com.ditto.api.quizcomment.facade.QuizCommentFacade
import com.ditto.api.quizcomment.notification.QuizCommentReplyNotifier
import com.ditto.api.quizcomment.service.MyQuizCommentService
import com.ditto.api.quizcomment.service.QuizCommentDisplayStatus
import com.ditto.api.quizcomment.service.QuizCommentReactionService
import com.ditto.api.quizcomment.service.QuizCommentService
import com.ditto.api.quizcomment.service.QuizCommentTarget
import com.ditto.api.quizcomment.service.QuizCommentWriteResult
import com.ditto.domain.quizcomment.entity.QuizCommentReactionType
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.dao.DataIntegrityViolationException
import java.time.LocalDateTime

class QuizCommentFacadeTest : FreeSpec(
    {
        val quizCommentService = mockk<QuizCommentService>()
        val reactionService = mockk<QuizCommentReactionService>()
        val myQuizCommentService = mockk<MyQuizCommentService>()
        val notifier = mockk<QuizCommentReplyNotifier>(relaxed = true)
        val facade = QuizCommentFacade(quizCommentService, reactionService, myQuizCommentService, notifier)
        val now = LocalDateTime.of(2026, 12, 26, 12, 0)
        val target = QuizCommentTarget(quizSetId = 1L, quizId = 2L)
        val written = QuizCommentResponse(
            commentId = 10L,
            parentCommentId = null,
            status = QuizCommentDisplayStatus.NORMAL,
            content = "댓글",
            author = null,
            authorChoice = null,
            isMine = true,
            createdAt = now,
        )

        "새 답글이면 등록 뒤 답글 알림을 보낸다" {
            val request = CreateQuizCommentRequest(content = "답글", parentCommentId = 9L)
            every { quizCommentService.write(1L, target, request, now) } returns QuizCommentWriteResult(written, newReplyId = 10L)

            facade.write(1L, target, request, now) shouldBe written

            verify { notifier.notifyReply(10L, any()) }
        }

        "같은 요청 키가 동시에 와 유일키에 막히면 먼저 저장된 댓글을 돌려준다" {
            val request = CreateQuizCommentRequest(content = "댓글", requestId = "key-1")
            every { quizCommentService.write(1L, target, request, now) } throws DataIntegrityViolationException("uk")
            every { quizCommentService.findWrittenByRequestId(1L, "key-1") } returns written

            facade.write(1L, target, request, now) shouldBe written
        }

        "요청 키가 없으면 유일키 예외를 그대로 던진다" {
            val request = CreateQuizCommentRequest(content = "댓글")
            every { quizCommentService.write(1L, target, request, now) } throws DataIntegrityViolationException("uk")

            shouldThrow<DataIntegrityViolationException> { facade.write(1L, target, request, now) }
        }

        "같은 공감을 따닥 눌러 유일키에 막히면 지금 공감 수를 돌려준다" {
            every { reactionService.react(1L, 10L, QuizCommentReactionType.ME_TOO, now) } throws DataIntegrityViolationException("uk")
            every { reactionService.getReactionCounts(1L, 10L) } returns emptyList()

            facade.react(1L, 10L, QuizCommentReactionType.ME_TOO, now) shouldBe emptyList()
        }

        "대화 하나의 확인 시각이 겹쳐 유일키에 막히면 확인 처리를 한 번 더 돌린다" {
            every { myQuizCommentService.markAllSeen(2L) } throws DataIntegrityViolationException("uk") andThen Unit

            shouldNotThrowAny { facade.markAllSeen(2L) }

            verify(exactly = 2) { myQuizCommentService.markAllSeen(2L) }
        }

        "대화를 열 때 확인 시각이 겹쳐 유일키에 막혀도 성공으로 본다" {
            every { myQuizCommentService.markSeen(1L, 10L) } throws DataIntegrityViolationException("uk")

            shouldNotThrowAny { facade.markSeen(1L, 10L) }
        }
    },
)
