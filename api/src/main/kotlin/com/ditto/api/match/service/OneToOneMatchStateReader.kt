package com.ditto.api.match.service

import com.ditto.api.match.OneToOneMatchState
import com.ditto.api.system.featureflag.FeatureFlags
import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.match.entity.PersonalMatch
import com.ditto.domain.match.entity.PersonalMatchStatus
import com.ditto.domain.match.repository.PersonalMatchRepository
import com.ditto.domain.system.entity.FeatureFlagKey
import org.springframework.stereotype.Component
import java.time.LocalDateTime

@Component
class OneToOneMatchStateReader(
    private val personalMatchRepository: PersonalMatchRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val featureFlags: FeatureFlags,
) {

    /** 성사가 없는 회원은 결과에 없다. */
    fun readAll(quizSetId: Long, memberIds: Set<Long>): Map<Long, OneToOneMatchState> {
        if (memberIds.isEmpty()) return emptyMap()
        val acceptedMatches = personalMatchRepository.findAllByQuizSetIdAndStatusAndAnyMemberIdIn(
            quizSetId = quizSetId,
            status = PersonalMatchStatus.ACCEPTED,
            memberIds = memberIds,
        )
        if (acceptedMatches.isEmpty()) return emptyMap()

        val endedAtByMatchId = chatRoomRepository
            .findBySourceTypeAndSourceIdIn(ChatRoomType.PERSONAL, acceptedMatches.map { it.id })
            .mapNotNull { room -> room.endedAt?.let { room.sourceId to it } }
            .toMap()
        val canRejoin = featureFlags.isEnabled(FeatureFlagKey.SECRET_MATCHING)
        return memberIds.mapNotNull { memberId ->
            val matches = acceptedMatches.filter { memberId == it.memberId1 || memberId == it.memberId2 }
            if (matches.isEmpty()) return@mapNotNull null
            memberId to stateOf(memberId, matches, endedAtByMatchId, canRejoin)
        }.toMap()
    }

    // 방이 아직 없는 성사도 끝나지 않은 것으로 본다. 플래그가 꺼져 있으면 지금처럼 마지막 성사 상대를 본다.
    private fun stateOf(
        memberId: Long,
        matches: List<PersonalMatch>,
        endedAtByMatchId: Map<Long, LocalDateTime>,
        canRejoin: Boolean,
    ): OneToOneMatchState {
        val openMatch = matches.firstOrNull { it.id !in endedAtByMatchId }
        if (openMatch != null) return OneToOneMatchState.InRoom(openMatch.counterpartOf(memberId))
        if (!canRejoin) return OneToOneMatchState.InRoom(matches.maxBy { it.id }.counterpartOf(memberId))
        return OneToOneMatchState.RoomEnded(matches.maxOf { endedAtByMatchId.getValue(it.id) })
    }
}
