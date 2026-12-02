package com.ditto.api.match.exclusion

import com.ditto.api.match.service.OneToOneMatchStateReader
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.quiz.entity.MatchingType
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/**
 * 1:1 매칭 제외 정책.
 * - 끝나지 않은 1:1 성사 방이 있는 회원
 * - 성사 방이 끝났어도 시크릿 라운드 시각 전에 끝나지 않은 회원. 정규 매칭에서는 성사가 있으면 모두 뺀다
 * - ACTIVE 가 아닌 회원
 *
 * (차단/신고/정지 등은 해당 기능이 생기면 여기에 함께 추가한다.)
 */
@Component
class OneToOneExclusionPolicy(
    private val oneToOneMatchStateReader: OneToOneMatchStateReader,
    private val memberRepository: MemberRepository,
) : MatchExclusionPolicy {

    override val matchingType: MatchingType = MatchingType.ONE_TO_ONE

    override fun excludedMemberIds(
        quizSetId: Long,
        participantIds: Set<Long>,
        secretRoundStartsAt: LocalDateTime?,
    ): Set<Long> {
        val cannotMatchInRound = oneToOneMatchStateReader.readAll(quizSetId, participantIds)
            .filterValues { !it.canMatchInRound(secretRoundStartsAt) }
            .keys
        val inactive = memberRepository.findAllById(participantIds)
            .filter { !it.isActive() }
            .map { it.id }
            .toSet()

        return cannotMatchInRound + inactive
    }
}
