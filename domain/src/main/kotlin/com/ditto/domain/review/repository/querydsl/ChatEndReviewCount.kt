package com.ditto.domain.review.repository.querydsl

import com.ditto.domain.review.entity.ChatEndType
import com.ditto.domain.review.entity.ExitReason

/**
 * 종료 유형별 문항(1월 실험 B)으로 열린 1:1 평가 수.
 *
 * @property isAnswered 종료 유형별 문항으로 답했는지. 옛 앱이 기존 문항으로 낸 답은 false 다
 * @property exitReason 직접 나간 사람이 고른 이유. 답했어도 다른 종료 유형이면 null 이다
 */
data class ChatEndReviewCount(
    val endType: ChatEndType,
    val isAnswered: Boolean,
    val exitReason: ExitReason?,
    val count: Long,
)
