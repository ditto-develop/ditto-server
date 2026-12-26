package com.ditto.domain.quizcomment.entity

import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

class QuizCommentReactionTest : FreeSpec(
    {
        "누른 사람과 종류를 남긴다" {
            val reaction = QuizCommentReaction.of(commentId = 10L, memberId = 2L, type = QuizCommentReactionType.TOUCHING)

            reaction.commentId shouldBe 10L
            reaction.memberId shouldBe 2L
            reaction.type shouldBe QuizCommentReactionType.TOUCHING
        }
    },
)
