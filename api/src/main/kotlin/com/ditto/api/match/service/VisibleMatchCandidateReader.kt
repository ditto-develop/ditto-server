package com.ditto.api.match.service

import com.ditto.api.match.OneToOneMatchState
import com.ditto.api.match.canMatchCandidateFrom
import com.ditto.domain.match.entity.MatchCandidate
import com.ditto.domain.match.repository.MatchCandidateRepository
import com.ditto.domain.quiz.entity.QuizSet
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.stereotype.Component

private val log = KotlinLogging.logger {}

/**
 * 회원에게 보여 줄 1:1 후보를 고른다. 후보 목록과 시크릿 매칭 홈 카드가 같은 기준을 쓴다.
 * 기준이 어긋나면 "결과가 나왔어요" 카드를 눌렀는데 목록이 빈다.
 */
@Component
class VisibleMatchCandidateReader(
    private val matchCandidateRepository: MatchCandidateRepository,
    private val oneToOneMatchStateReader: OneToOneMatchStateReader,
) {

    /** 지금 성사될 수 없는 후보를 뺀다. 내 성사 상대는 남긴다. 성사 화면이 이 목록에서 상대를 찾는다. */
    fun read(memberId: Long, quizSet: QuizSet): List<MatchCandidate> {
        val matchCandidates = matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(memberId, quizSet.id)
        if (matchCandidates.isEmpty()) return emptyList()

        val memberIds = matchCandidates.map { it.otherMemberId }.toSet() + memberId
        val matchStates = oneToOneMatchStateReader.readAll(quizSet.id, memberIds)
        val (hidden, visible) = matchCandidates.partition { candidate ->
            isInRoomWithSomeoneElse(memberId, matchStates[candidate.otherMemberId]) ||
                listOf(memberId, candidate.otherMemberId).any { id ->
                    isRoomEndedBeforeRoundOf(candidate, matchStates[id], quizSet)
                }
        }
        // 어드민·QA 콘솔은 후보 행을 그대로 보여 줘서, 앱 목록이 더 적은 이유를 남긴다.
        if (hidden.isNotEmpty()) {
            val excluded = hidden.map { "${it.otherMemberId}:${it.candidateOrigin}:${matchStates[it.otherMemberId]}" }
            log.info { "1:1 후보 목록에서 뺌: memberId=$memberId state=${matchStates[memberId]} excluded=$excluded" }
        }
        return visible
    }

    // 신청하면 COUNTERPART_ALREADY_MATCHED(5010)로 거절된다.
    private fun isInRoomWithSomeoneElse(memberId: Long, candidateState: OneToOneMatchState?): Boolean =
        candidateState is OneToOneMatchState.InRoom && candidateState.partnerId != memberId

    // 성사 방이 끝난 사람은 끝난 뒤 시작한 시크릿 라운드의 후보하고만 다시 성사된다(ADR 0059).
    private fun isRoomEndedBeforeRoundOf(
        candidate: MatchCandidate,
        state: OneToOneMatchState?,
        quizSet: QuizSet,
    ): Boolean = state is OneToOneMatchState.RoomEnded &&
        !state.canMatchCandidateFrom(candidate.candidateOrigin, quizSet.operationWeek)
}
