package com.ditto.api.admin.member.dto

import java.util.Locale

/** 받은 평가가 없으면 average 는 null 이다. */
class AverageRating(
    val count: Long,
    average: Double?,
) {
    /** 앱 프로필과 같이 소수 1자리로 반올림(HALF_UP)한다. */
    val text: String? = average?.let { String.format(Locale.ROOT, "%.1f", it) }

    companion object {
        val NONE = AverageRating(count = 0, average = null)

        fun of(ratings: List<Int>): AverageRating =
            if (ratings.isEmpty()) NONE else AverageRating(ratings.size.toLong(), ratings.average())
    }
}
