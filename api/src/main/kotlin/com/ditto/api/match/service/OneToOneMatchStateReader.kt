package com.ditto.api.match.service

import com.ditto.api.match.OneToOneMatchState
import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.match.entity.PersonalMatch
import com.ditto.domain.match.entity.PersonalMatchStatus
import com.ditto.domain.match.repository.PersonalMatchRepository
import org.springframework.stereotype.Component
import java.time.LocalDateTime

@Component
class OneToOneMatchStateReader(
    private val personalMatchRepository: PersonalMatchRepository,
    private val chatRoomRepository: ChatRoomRepository,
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

        val endedAtByMatchId = findRoomEndedAtByMatchId(acceptedMatches)
        return memberIds.mapNotNull { memberId ->
            val matches = acceptedMatches.filter { memberId == it.memberId1 || memberId == it.memberId2 }
            if (matches.isEmpty()) return@mapNotNull null
            memberId to stateOf(memberId, matches, endedAtByMatchId)
        }.toMap()
    }

    /** 성사가 없으면 null 이다. */
    fun read(quizSetId: Long, memberId: Long): OneToOneMatchState? = readAll(quizSetId, setOf(memberId))[memberId]

    private fun findRoomEndedAtByMatchId(matches: List<PersonalMatch>): Map<Long, LocalDateTime> =
        chatRoomRepository
            .findBySourceTypeAndSourceIdIn(ChatRoomType.PERSONAL, matches.map { it.id })
            .mapNotNull { room -> room.endedAt?.let { room.sourceId to it } }
            .toMap()

    // 방이 아직 없는 성사도 끝나지 않은 것으로 본다. 끝나지 않은 성사가 여럿이면 가장 최근 것을 본다.
    private fun stateOf(
        memberId: Long,
        matches: List<PersonalMatch>,
        endedAtByMatchId: Map<Long, LocalDateTime>,
    ): OneToOneMatchState {
        val latestOpenMatch = matches.filter { it.id !in endedAtByMatchId }.maxByOrNull { it.id }
        if (latestOpenMatch != null) return OneToOneMatchState.InRoom(latestOpenMatch.counterpartOf(memberId))
        return OneToOneMatchState.RoomEnded(matches.maxOf { endedAtByMatchId.getValue(it.id) })
    }
}
