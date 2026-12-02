package com.ditto.api.match

import com.ditto.domain.match.entity.CandidateOrigin
import com.ditto.domain.system.OperationWeek
import java.time.LocalDateTime

/** 퀴즈셋에서 1:1 로 성사된 회원이 성사 방에 아직 있는지. */
sealed interface OneToOneMatchState {

    /** [secretRoundStartsAt]에 시작하는 라운드에서 다시 성사될 수 있는지. 정규 매칭이면 null 을 넘긴다. */
    fun canMatchInRound(secretRoundStartsAt: LocalDateTime?): Boolean

    /**
     * 끝나지 않은 성사 방이 있다. [partnerId]는 그 방의 상대다.
     * 시크릿 매칭 플래그가 꺼져 있으면 방이 끝났는지 보지 않아서 방이 끝나도 이 상태다.
     */
    data class InRoom(val partnerId: Long) : OneToOneMatchState {
        override fun canMatchInRound(secretRoundStartsAt: LocalDateTime?): Boolean = false
    }

    /** 성사 방이 모두 끝났다. [endedAt]은 가장 늦게 끝난 방의 종료 시각이다. */
    data class RoomEnded(val endedAt: LocalDateTime) : OneToOneMatchState {
        override fun canMatchInRound(secretRoundStartsAt: LocalDateTime?): Boolean =
            secretRoundStartsAt != null && endedAt < secretRoundStartsAt
    }
}

/** [week]의 [origin] 라운드에서 생긴 후보와 성사될 수 있는지. 성사가 없는 회원(null)은 늘 된다. */
fun OneToOneMatchState?.canMatchCandidateFrom(origin: CandidateOrigin, week: OperationWeek): Boolean =
    this == null || canMatchInRound(SecretMatchingSchedule.roundStartsAtOrNull(origin, week))
