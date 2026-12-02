package com.ditto.api.match.exclusion

import com.ditto.domain.quiz.entity.MatchingType
import java.time.LocalDateTime

/**
 * 매칭 타입(1:1 / 그룹)별 제외 대상 회원을 결정하는 정책.
 */
interface MatchExclusionPolicy {

    val matchingType: MatchingType

    /** [participantIds] 중 제외해야 할 회원 ID 집합. [secretRoundStartsAt]은 시크릿 라운드일 때 그 시각이고 정규면 null 이다. */
    fun excludedMemberIds(quizSetId: Long, participantIds: Set<Long>, secretRoundStartsAt: LocalDateTime?): Set<Long>
}
