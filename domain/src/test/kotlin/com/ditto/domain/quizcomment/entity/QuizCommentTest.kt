package com.ditto.domain.quizcomment.entity

import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.quizcomment.QuizCommentFixture
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

class QuizCommentTest : FreeSpec(
    {
        "write" - {
            "앞뒤 공백을 지우고 저장한다" {
                QuizCommentFixture.create(content = "  같은 생각이에요  ").content shouldBe "같은 생각이에요"
            }

            "이모지가 섞여도 글자 수로 100자까지 받는다" {
                val content = "🙌".repeat(100)

                QuizCommentFixture.create(content = content).content shouldBe content
            }

            "101자는 거부한다" {
                shouldThrow<WarnException> { QuizCommentFixture.create(content = "가".repeat(101)) }
                    .errorCode shouldBe ErrorCode.BAD_REQUEST
            }

            "공백뿐이거나 줄바꿈이 있으면 거부한다" {
                shouldThrow<WarnException> { QuizCommentFixture.create(content = "   ") }
                    .errorCode shouldBe ErrorCode.BAD_REQUEST
                shouldThrow<WarnException> { QuizCommentFixture.create(content = "첫 줄\n둘째 줄") }
                    .errorCode shouldBe ErrorCode.BAD_REQUEST
            }

            "빈 요청 키는 없는 것으로 저장한다" {
                QuizCommentFixture.create(requestId = " ").requestId shouldBe null
            }

            "답글은 첫 댓글의 대화에 속한다" {
                val root = QuizCommentFixture.create(id = 10L)

                val reply = QuizCommentFixture.create(parent = root, memberId = 2L)

                reply.parentCommentId shouldBe 10L
                reply.rootCommentId shouldBe 10L
                root.rootCommentId shouldBe 10L
            }

            "답글에는 답글을 달 수 없다" {
                val root = QuizCommentFixture.create(id = 10L)
                val reply = QuizCommentFixture.create(parent = root, id = 11L)

                shouldThrow<WarnException> { QuizCommentFixture.create(parent = reply) }
                    .errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_REPLYABLE
            }

            "다른 문항의 댓글에는 답글을 달 수 없다" {
                val root = QuizCommentFixture.create(quizId = 1L, id = 10L)

                shouldThrow<WarnException> { QuizCommentFixture.create(quizId = 2L, parent = root) }
                    .errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_FOUND
            }

            "지웠거나 가린 댓글에는 답글을 달 수 없다" {
                val deleted = QuizCommentFixture.create(id = 10L).apply { erase() }
                val hidden = QuizCommentFixture.create(id = 11L).apply { hide() }

                shouldThrow<WarnException> { QuizCommentFixture.create(parent = deleted) }
                    .errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_SHOWN
                shouldThrow<WarnException> { QuizCommentFixture.create(parent = hidden) }
                    .errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_SHOWN
            }
        }

        "deleteBy" - {
            "작성자가 지우면 원문을 비운다" {
                val comment = QuizCommentFixture.create(memberId = 1L)

                comment.deleteBy(1L)

                comment.status shouldBe QuizCommentStatus.DELETED
                comment.content shouldBe ""
            }

            "남의 댓글은 지울 수 없다" {
                shouldThrow<WarnException> { QuizCommentFixture.create(memberId = 1L).deleteBy(2L) }
                    .errorCode shouldBe ErrorCode.FORBIDDEN
            }
        }

        "hide / unhide" - {
            "가렸다가 풀면 원문 그대로 다시 보인다" {
                val comment = QuizCommentFixture.create(content = "원문")

                comment.hide()
                comment.status shouldBe QuizCommentStatus.HIDDEN
                comment.unhide()

                comment.status shouldBe QuizCommentStatus.NORMAL
                comment.content shouldBe "원문"
            }

            "지운 댓글은 가리거나 풀어도 지운 채로 둔다" {
                val comment = QuizCommentFixture.create().apply { erase() }

                comment.hide()
                comment.unhide()

                comment.status shouldBe QuizCommentStatus.DELETED
            }
        }
    },
)
