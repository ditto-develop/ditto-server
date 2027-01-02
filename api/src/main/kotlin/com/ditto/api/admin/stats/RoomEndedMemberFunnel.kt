package com.ditto.api.admin.stats

import com.ditto.api.match.SecretMatchingSchedule
import com.ditto.domain.match.entity.PersonalMatchStatus
import com.ditto.domain.match.repository.querydsl.SecretCandidateOutcome
import com.ditto.domain.match.repository.querydsl.UserEndedRoomMember
import com.ditto.domain.system.OperationWeek

/**
 * 1:1 방이 중간에 끝난 회원이 그 주 시크릿 매칭에서 어디까지 갔는지(1월 실험 A-2). 회원 단위로 한 번씩 센다.
 *
 * 라운드 참여는 자동이라 단계가 아니다. 회원이 직접 하는 일은 새 후보에게 신청하거나 받은 신청을 수락하는 것이다.
 *
 * @property endedMemberCount 마지막 라운드 전에 방이 끝나 다시 라운드에 드는 회원
 * @property candidateMemberCount 그중 방이 끝난 뒤의 라운드에서 새 후보를 받은 회원
 * @property requestedOrAcceptedMemberCount 그중 새 후보에게 신청했거나 받은 신청을 수락한 회원
 * @property rematchedMemberCount 그중 새 후보와 성사된 회원
 */
data class RoomEndedMemberFunnel(
    val endedMemberCount: Int,
    val candidateMemberCount: Int,
    val requestedOrAcceptedMemberCount: Int,
    val rematchedMemberCount: Int,
) {
    companion object {
        fun of(
            roomMembers: List<UserEndedRoomMember>,
            secretOutcomes: List<SecretCandidateOutcome>,
            week: OperationWeek,
        ): RoomEndedMemberFunnel {
            // 한 주에 방이 두 번 끝난 회원은 처음 끝난 때부터 본다. 두 번째 방 자체가 다시 성사된 결과다.
            val firstEndedByMember = roomMembers
                .groupBy { it.memberId to it.quizSetId }
                .mapValues { (_, rows) -> rows.minOf { it.endedAt } }
                .filterValues { SecretMatchingSchedule.nextRoundAfter(week, it) != null }

            val newOutcomes = secretOutcomes.filter { outcome ->
                val endedAt = firstEndedByMember[outcome.ownerMemberId to outcome.quizSetId]
                endedAt != null && SecretMatchingSchedule.roundStartsAt(outcome.candidateOrigin, week) > endedAt
            }
            return RoomEndedMemberFunnel(
                endedMemberCount = firstEndedByMember.keys.distinctBy { (memberId, _) -> memberId }.size,
                candidateMemberCount = newOutcomes.countOwners { true },
                requestedOrAcceptedMemberCount = newOutcomes.countOwners { it.isRequestedByOwner || it.isMatched },
                rematchedMemberCount = newOutcomes.countOwners { it.isMatched },
            )
        }

        private fun List<SecretCandidateOutcome>.countOwners(predicate: (SecretCandidateOutcome) -> Boolean): Int =
            filter(predicate).distinctBy { it.ownerMemberId }.size

        private val SecretCandidateOutcome.isRequestedByOwner: Boolean get() = requesterId == ownerMemberId

        private val SecretCandidateOutcome.isMatched: Boolean get() = status == PersonalMatchStatus.ACCEPTED
    }
}
