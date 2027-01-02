package com.ditto.domain.review.repository.querydsl

data class ReceivedRatingSummary(
    val memberId: Long,
    val count: Long,
    val averageRating: Double,
)
