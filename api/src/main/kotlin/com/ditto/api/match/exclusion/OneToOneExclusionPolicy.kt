package com.ditto.api.match.exclusion

import com.ditto.api.match.OneToOneMatchState
import com.ditto.api.match.service.OneToOneMatchStateReader
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.quiz.entity.MatchingType
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.stereotype.Component
import java.time.LocalDateTime

private val log = KotlinLogging.logger {}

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
        val matchStates = oneToOneMatchStateReader.readAll(quizSetId, participantIds)
        if (secretRoundStartsAt != null) logMatchedMembersInSecretRound(quizSetId, matchStates, secretRoundStartsAt)
        val cannotMatchInRound = matchStates.filterValues { !it.canMatchInRound(secretRoundStartsAt) }.keys
        val inactive = memberRepository.findAllById(participantIds)
            .filter { !it.isActive() }
            .map { it.id }
            .toSet()

        return cannotMatchInRound + inactive
    }

    // 라운드 로그에는 풀 인원만 남아서 성사됐던 사람이 왜 들어가고 빠졌는지 따로 남긴다.
    private fun logMatchedMembersInSecretRound(
        quizSetId: Long,
        matchStates: Map<Long, OneToOneMatchState>,
        secretRoundStartsAt: LocalDateTime,
    ) {
        if (matchStates.isEmpty()) return
        val (rejoined, excluded) = matchStates.entries.partition { it.value.canMatchInRound(secretRoundStartsAt) }
        val (inRoom, endedAfterRound) = excluded.partition { it.value is OneToOneMatchState.InRoom }
        log.info {
            "시크릿 라운드 성사 회원: quizSetId=$quizSetId 다시넣음=${rejoined.map { it.key }} " +
                "방에있어뺌=${inRoom.map { it.key }} 라운드뒤종료로뺌=${endedAfterRound.map { it.key }}"
        }
    }
}
