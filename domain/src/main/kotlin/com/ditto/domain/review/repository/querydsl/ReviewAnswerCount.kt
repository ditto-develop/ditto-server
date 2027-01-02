package com.ditto.domain.review.repository.querydsl

import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.review.entity.MeetingStatus

data class ReviewAnswerCount(
    val matchType: ChatRoomType,
    /** 직접 나간 이유로 답한 1:1 평가는 만남 상태가 없어 null 이다. 만남 상태 비율의 분모에서 뺀다. */
    val meetingStatus: MeetingStatus?,
    val rating: Int,
    val count: Long,
)
