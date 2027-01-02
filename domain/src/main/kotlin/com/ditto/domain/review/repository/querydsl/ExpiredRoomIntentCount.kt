package com.ditto.domain.review.repository.querydsl

/**
 * 시간 만료로 끝난 방을 대화 지속 의향으로 묶은 방 수. 둘 다 2면 두 사람 모두 이어가고 싶어 한 방이다.
 *
 * @property answeredCount 지속 의향에 답한 사람 수(0~2)
 * @property wantsCount 그중 이어가고 싶다고 한 사람 수
 */
data class ExpiredRoomIntentCount(
    val answeredCount: Int,
    val wantsCount: Int,
    val count: Long,
)
