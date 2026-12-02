package com.ditto.api.match.service

import com.ditto.api.match.GroupMatchingStatus
import com.ditto.api.match.OneToOneMatchState
import com.ditto.api.match.dto.MatchingStatusResponse
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class MatchingStatusService(
    private val personalMatchService: PersonalMatchService,
    private val oneToOneMatchStateReader: OneToOneMatchStateReader,
    private val groupMatchingStatusReader: GroupMatchingStatusReader,
) {

    fun getMatchingStatus(memberId: Long, quizSetId: Long): MatchingStatusResponse {
        val personalMatches = personalMatchService.getPersonalMatches(memberId, quizSetId)
        val acceptedMatchUserId = findAcceptedMatchUserId(memberId, quizSetId)
        val group = groupFlags(memberId, quizSetId)

        return MatchingStatusResponse(
            quizSetId = quizSetId,
            sentRequests = personalMatches.sent,
            receivedRequests = personalMatches.received,
            hasAcceptedMatch = acceptedMatchUserId != null,
            acceptedMatchUserId = acceptedMatchUserId,
            groupDeclined = group.declined,
            groupJoined = group.joined,
            groupJoinPending = group.pending,
        )
    }

    // 방이 끝난 성사는 보지 않는다. 방을 나온 사람에게 후보 화면을 다시 보여 주려는 것이다.
    private fun findAcceptedMatchUserId(memberId: Long, quizSetId: Long): Long? {
        val matchState = oneToOneMatchStateReader.readAll(quizSetId, setOf(memberId))[memberId]
        return (matchState as? OneToOneMatchState.InRoom)?.partnerId
    }

    // 시크릿 매칭 1:1 응시 판단과 같은 상태를 써서 그룹 화면과 1:1 제출이 어긋나지 않게 한다.
    // 방을 나온 사람도 그룹 화면은 성사로 보여 준다.
    private fun groupFlags(memberId: Long, quizSetId: Long): GroupFlags {
        val status = groupMatchingStatusReader.read(memberId, quizSetId)
        return GroupFlags(
            declined = status == GroupMatchingStatus.DECLINED,
            joined = status == GroupMatchingStatus.JOINED_GROUP || status == GroupMatchingStatus.LEFT_GROUP,
            pending = status == GroupMatchingStatus.WAITING_FOR_GROUP,
        )
    }

    private data class GroupFlags(
        val declined: Boolean,
        val joined: Boolean,
        val pending: Boolean,
    )
}
