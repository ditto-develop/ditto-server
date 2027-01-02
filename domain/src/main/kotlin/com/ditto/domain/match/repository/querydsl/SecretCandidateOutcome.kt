package com.ditto.domain.match.repository.querydsl

import com.ditto.domain.match.entity.CandidateOrigin
import com.ditto.domain.match.entity.PersonalMatchStatus

/**
 * 시크릿 매칭 라운드가 준 후보 하나와 그 쌍의 신청. 후보 행은 양방향이라 쌍마다 두 줄이다.
 *
 * @property requesterId 신청한 회원. 아무도 신청하지 않았으면 [status] 와 함께 null 이다
 */
data class SecretCandidateOutcome(
    val ownerMemberId: Long,
    val quizSetId: Long,
    val candidateOrigin: CandidateOrigin,
    val requesterId: Long?,
    val status: PersonalMatchStatus?,
)
