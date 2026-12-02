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
 * - 성사 방이 시크릿 라운드 시각 정각이나 그 뒤에 끝난 회원. 정규 매칭에서는 방이 끝났어도 뺀다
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
        val (canMatch, cannotMatch) = oneToOneMatchStateReader.readAll(quizSetId, participantIds)
            .entries
            .partition { it.value.canMatchInRound(secretRoundStartsAt) }
        if (secretRoundStartsAt != null) logMatchedMembersInSecretRound(quizSetId, secretRoundStartsAt, canMatch, cannotMatch)
        val cannotMatchInRound = cannotMatch.map { it.key }.toSet()
        val inactive = memberRepository.findAllById(participantIds)
            .filter { !it.isActive() }
            .map { it.id }
            .toSet()

        return cannotMatchInRound + inactive
    }

    // 라운드 로그에는 풀 인원만 남아서 성사됐던 사람이 왜 들어가고 빠졌는지 따로 남긴다.
    private fun logMatchedMembersInSecretRound(
        quizSetId: Long,
        secretRoundStartsAt: LocalDateTime,
        rejoined: List<Map.Entry<Long, OneToOneMatchState>>,
        excluded: List<Map.Entry<Long, OneToOneMatchState>>,
    ) {
        if (rejoined.isEmpty() && excluded.isEmpty()) return
        val (inRoom, endedAtOrAfterRound) = excluded.partition { it.value is OneToOneMatchState.InRoom }
        log.info {
            "시크릿 라운드 성사 회원: quizSetId=$quizSetId roundStartsAt=$secretRoundStartsAt " +
                "rejoined=${rejoined.map { it.key }} inRoom=${inRoom.map { it.key }} " +
                "endedAtOrAfterRound=${endedAtOrAfterRound.map { it.key }}"
        }
    }
}
