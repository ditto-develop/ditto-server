package com.ditto.api.match

import com.ditto.domain.match.entity.CandidateOrigin
import com.ditto.domain.system.OperationWeek
import java.time.LocalDateTime

/** 그 셋에서 1:1 로 성사된 회원이 성사 방에 아직 있는지. 성사가 없는 회원은 상태가 없다. */
sealed interface OneToOneMatchState {

    /** [roundStartsAt]에 시작하는 라운드에서 다시 성사될 수 있는지. 정규는 null 이고, 시크릿 라운드 전에 방이 끝났어야 한다. */
    fun canMatchInRound(roundStartsAt: LocalDateTime?): Boolean

    /** 끝나지 않은 성사 방이 있다. 시크릿 매칭 플래그가 꺼져 있으면 방이 끝나도 이 상태다. */
    data class InRoom(val partnerId: Long) : OneToOneMatchState {
        override fun canMatchInRound(roundStartsAt: LocalDateTime?): Boolean = false
    }

    /** 성사 방이 모두 끝났다. [endedAt]은 가장 늦게 끝난 방의 종료 시각이다. */
    data class RoomEnded(val endedAt: LocalDateTime) : OneToOneMatchState {
        override fun canMatchInRound(roundStartsAt: LocalDateTime?): Boolean =
            roundStartsAt != null && endedAt < roundStartsAt
    }
}

/** [week]의 [origin] 라운드에서 생긴 후보와 성사될 수 있는지. 성사가 없는 회원(null)은 늘 된다. */
fun OneToOneMatchState?.canMatchCandidateFrom(origin: CandidateOrigin, week: OperationWeek): Boolean =
    this == null || canMatchInRound(SecretMatchingSchedule.roundStartsAtOf(origin, week))
