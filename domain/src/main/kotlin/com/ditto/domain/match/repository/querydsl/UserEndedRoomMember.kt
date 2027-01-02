package com.ditto.domain.match.repository.querydsl

import java.time.LocalDateTime

/** 사용자가 끝낸 1:1 방에 있던 회원. 나간 사람과 남은 사람 둘 다 한 줄씩 나온다. */
data class UserEndedRoomMember(
    val memberId: Long,
    val quizSetId: Long,
    val endedAt: LocalDateTime,
)
