package com.ditto.domain.review.entity

import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.WarnException
import com.ditto.domain.review.MemberReviewFixture
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

private const val VERSION = MemberReview.CHAT_END_QUESTION_VERSION

class ReviewQuestionValidationTest : FreeSpec({

    fun review(endType: ChatEndType?, questionVersion: Int? = VERSION) =
        MemberReviewFixture.create(endType = endType, questionVersion = questionVersion)

    fun answer(
        meetingStatus: MeetingStatus? = null,
        exitReason: ExitReason? = null,
        wantsToContinue: Boolean? = null,
        questionVersion: Int? = VERSION,
    ) = ReviewAnswerContent.of(meetingStatus, 4, null, questionVersion, exitReason, wantsToContinue)

    fun shouldReject(block: () -> Unit) {
        shouldThrow<WarnException>(block).errorCode shouldBe ErrorCode.INVALID_REVIEW_ANSWER
    }

    "직접 나갔으면 나간 이유만 받는다" {
        shouldNotThrowAny { review(ChatEndType.SELF_LEFT).validateAnswers(answer(exitReason = ExitReason.NO_TOPIC)) }
        shouldReject { review(ChatEndType.SELF_LEFT).validateAnswers(answer(MeetingStatus.MET)) }
        shouldReject {
            review(ChatEndType.SELF_LEFT).validateAnswers(answer(exitReason = ExitReason.OTHER, wantsToContinue = true))
        }
    }

    "시간 만료이고 채팅만 했으면 지속 의향이 필수이고, 아니요도 답이다" {
        val review = review(ChatEndType.EXPIRED)
        shouldNotThrowAny { review.validateAnswers(answer(MeetingStatus.CHAT_ONLY, wantsToContinue = true)) }
        shouldNotThrowAny { review.validateAnswers(answer(MeetingStatus.CHAT_ONLY, wantsToContinue = false)) }
        shouldReject { review.validateAnswers(answer(MeetingStatus.CHAT_ONLY)) }
    }

    "시간 만료라도 채팅만 한 것이 아니면 지속 의향을 받지 않는다" {
        val review = review(ChatEndType.EXPIRED)
        shouldNotThrowAny { review.validateAnswers(answer(MeetingStatus.MET)) }
        shouldReject { review.validateAnswers(answer(MeetingStatus.MET, wantsToContinue = true)) }
        shouldReject { review.validateAnswers(answer(exitReason = ExitReason.OTHER)) }
    }

    "상대가 나갔거나 확인할 수 없으면 만남 상태만 받는다" {
        listOf(ChatEndType.PARTNER_LEFT, ChatEndType.UNKNOWN).forEach { endType ->
            shouldNotThrowAny { review(endType).validateAnswers(answer(MeetingStatus.CHAT_ONLY)) }
            shouldReject { review(endType).validateAnswers(answer(MeetingStatus.CHAT_ONLY, wantsToContinue = true)) }
            shouldReject { review(endType).validateAnswers(answer(exitReason = ExitReason.OTHER)) }
        }
    }

    "버전 없이 만남 상태만 보낸 옛 앱의 답은 어느 평가든 받는다" {
        ChatEndType.entries.forEach { endType ->
            shouldNotThrowAny {
                review(endType).validateAnswers(answer(MeetingStatus.CHAT_ONLY, questionVersion = null))
            }
        }
    }

    "평가가 묻지 않는 문항 버전은 거부한다" {
        shouldReject { review(ChatEndType.EXPIRED, questionVersion = null).validateAnswers(answer(MeetingStatus.MET)) }
        shouldReject { review(ChatEndType.EXPIRED).validateAnswers(answer(MeetingStatus.MET, questionVersion = 3)) }
    }

    "답만 보고 알 수 있는 모순은 답을 만들 때 거부한다" {
        // 1번 문항이 비었다
        shouldReject { answer() }
        // 1번 문항에 두 가지로 답했다
        shouldReject { answer(MeetingStatus.MET, ExitReason.OTHER) }
        // 새 문항의 답인데 버전이 없다
        shouldReject { answer(exitReason = ExitReason.OTHER, questionVersion = null) }
        shouldReject { answer(MeetingStatus.CHAT_ONLY, wantsToContinue = false, questionVersion = null) }
    }
})
