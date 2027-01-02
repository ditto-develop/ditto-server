package com.ditto.api.admin.member

import com.ditto.api.admin.member.dto.AverageRating
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

class AverageRatingTest : FreeSpec({
    "평균은 앱 프로필처럼 소수 1자리로 반올림(HALF_UP)한다" {
        AverageRating.of(listOf(5, 4, 4, 4)).text shouldBe "4.3"
        AverageRating.of(listOf(5, 5)).text shouldBe "5.0"
    }

    "평가가 없으면 평균이 없다" {
        AverageRating.of(emptyList()).count shouldBe 0L
        AverageRating.of(emptyList()).text.shouldBeNull()
    }
})
