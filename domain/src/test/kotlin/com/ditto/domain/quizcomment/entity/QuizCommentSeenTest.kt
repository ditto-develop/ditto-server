package com.ditto.domain.quizcomment.entity

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDateTime

class QuizCommentSeenTest : FreeSpec(
    {
        "확인 시각은 더 늦은 시각으로만 옮긴다" {
            val firstSeenAt = LocalDateTime.of(2026, 12, 26, 10, 0)
            val seen = QuizCommentSeen.of(memberId = 1L, commentId = 10L, seenAt = firstSeenAt)

            seen.markSeen(firstSeenAt.minusHours(1))
            seen.seenAt shouldBe firstSeenAt
            seen.markSeen(firstSeenAt.plusHours(1))
            seen.seenAt shouldBe firstSeenAt.plusHours(1)
        }
    },
)
