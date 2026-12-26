package com.ditto.api.quizcomment

import com.ditto.api.quizcomment.service.QuizCommentDisplayStatus
import com.ditto.api.quizcomment.service.QuizCommentViewer
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.quizcomment.QuizCommentFixture
import com.ditto.domain.quizcomment.entity.QuizComment
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

private const val ME = 1L
private const val OTHER = 2L
private const val BLOCKED = 3L
private const val LEFT = 4L
private const val PURGED = 999L

class QuizCommentViewerTest : FreeSpec(
    {
        val viewer = QuizCommentViewer(
            viewerId = ME,
            blockedMemberIds = setOf(BLOCKED),
            authorById = listOf(
                MemberFixture.create(id = ME, status = MemberStatus.ACTIVE),
                MemberFixture.create(id = OTHER, status = MemberStatus.ACTIVE),
                MemberFixture.create(id = BLOCKED, status = MemberStatus.ACTIVE),
                MemberFixture.create(id = LEFT, status = MemberStatus.LEFT),
            ).associateBy { it.id },
        )
        var sequence = 100L
        fun root(memberId: Long = OTHER) = QuizCommentFixture.create(memberId = memberId, id = ++sequence)
        fun reply(parent: QuizComment, memberId: Long = OTHER) =
            QuizCommentFixture.create(memberId = memberId, parent = parent, id = ++sequence)

        "statusOf" - {
            "탈퇴했거나 행이 지워진 사람의 댓글은 삭제로 본다" {
                viewer.statusOf(root(LEFT)) shouldBe QuizCommentDisplayStatus.DELETED
                viewer.statusOf(root(memberId = PURGED)) shouldBe QuizCommentDisplayStatus.DELETED
            }

            "차단 관계인 사람의 댓글은 볼 수 없다" {
                viewer.statusOf(root(BLOCKED)) shouldBe QuizCommentDisplayStatus.UNAVAILABLE
            }

            "가린 댓글은 HIDDEN 으로 보인다" {
                viewer.statusOf(root().apply { hide() }) shouldBe QuizCommentDisplayStatus.HIDDEN
            }
        }

        "composeThreads" - {
            "첫 댓글은 최신순, 답글은 등록순이다" {
                val older = root()
                val newer = root()
                val firstReply = reply(older)
                val secondReply = reply(older)

                val threads = viewer.composeThreads(listOf(older, secondReply, newer, firstReply))

                threads.map { it.root.id } shouldBe listOf(newer.id, older.id)
                threads[1].replies.map { it.id } shouldBe listOf(firstReply.id, secondReply.id)
            }

            "지운 첫 댓글은 보이는 답글이 있을 때만 자리로 남는다" {
                val withReply = root()
                val alone = root().apply { erase() }
                val visibleReply = reply(withReply)
                withReply.erase()

                val threads = viewer.composeThreads(listOf(withReply, alone, visibleReply))

                threads.map { it.root.id } shouldBe listOf(withReply.id)
            }

            "차단한 사람의 답글은 자리 없이 빠지고, 그 때문에 답글이 없어진 지운 첫 댓글도 빠진다" {
                val deletedRoot = root()
                val blockedReply = reply(deletedRoot, memberId = BLOCKED)
                deletedRoot.erase()

                viewer.composeThreads(listOf(deletedRoot, blockedReply)).shouldBeEmpty()
            }

            "가린 댓글은 쓴 사람에게만 보인다" {
                val mineHidden = root(ME).apply { hide() }
                val othersHidden = root(OTHER).apply { hide() }

                viewer.composeThreads(listOf(mineHidden, othersHidden)).map { it.root.id } shouldBe listOf(mineHidden.id)
            }
        }

        "isCounted" - {
            "보이는 댓글만 세고 내 가린 댓글은 세지 않는다" {
                val comments = listOf(root(), root(BLOCKED), root(LEFT), root(ME).apply { hide() }, root().apply { erase() })

                comments.count(viewer::isCounted) shouldBe 1
            }
        }

        "validateNormal" - {
            "차단 관계면 볼 수 없다고 거부한다" {
                shouldThrow<WarnException> { viewer.validateNormal(root(BLOCKED)) }
                    .errorCode shouldBe ErrorCode.QUIZ_COMMENT_UNAVAILABLE
            }

            "지웠거나 가렸으면 보이지 않는 댓글이라고 거부한다" {
                shouldThrow<WarnException> { viewer.validateNormal(root().apply { hide() }) }
                    .errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_SHOWN
                shouldThrow<WarnException> { viewer.validateNormal(root().apply { erase() }) }
                    .errorCode shouldBe ErrorCode.QUIZ_COMMENT_NOT_SHOWN
            }

            "보이는 댓글이면 통과한다" {
                shouldNotThrowAny { viewer.validateNormal(root()) }
            }
        }
    },
)
