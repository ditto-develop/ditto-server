package com.ditto.api.match.service

import com.ditto.api.match.MatchWeekPolicy
import com.ditto.api.match.OneToOneMatchState
import com.ditto.api.match.canMatchCandidateFrom
import com.ditto.api.match.dto.Candidate
import com.ditto.api.match.dto.MatchCandidateResponse
import com.ditto.api.match.matching.MatchScore
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.ErrorException
import com.ditto.common.exception.WarnException
import com.ditto.domain.intronote.entity.IntroQuestion
import com.ditto.domain.intronote.repository.IntroNoteRepository
import com.ditto.domain.match.entity.MatchCandidate
import com.ditto.domain.match.repository.MatchCandidateRepository
import com.ditto.domain.member.entity.Member
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.quiz.entity.MatchingType
import com.ditto.domain.quiz.entity.QuizSet
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

private val log = KotlinLogging.logger {}

@Service
@Transactional(readOnly = true)
class MatchCandidateService(
    private val matchWeekPolicy: MatchWeekPolicy,
    private val matchCandidateRepository: MatchCandidateRepository,
    private val memberRepository: MemberRepository,
    private val introNoteRepository: IntroNoteRepository,
    private val oneToOneMatchStateReader: OneToOneMatchStateReader,
) {

    /**
     * 회원의 1:1 추천 후보 목록 조회.
     * 회원이 **이번 운영 주에** 완주(COMPLETED)한 1:1 퀴즈셋을 기준으로 조회한다. 정규 후보와
     * 시크릿 매칭 라운드가 더한 후보가 한 목록으로 나온다. 이번 주에 1:1 퀴즈를 풀지 않았으면 NOT_FOUND —
     * 지난 주 후보를 내려주면 FE 가 그것을 이번 주 결과로 그린다([MatchWeekPolicy]).
     */
    fun getMatchCandidates(memberId: Long): MatchCandidateResponse {
        val quizSet = matchWeekPolicy.findCompletedQuizSet(memberId, MatchingType.ONE_TO_ONE)
            ?: throw WarnException(ErrorCode.NOT_FOUND)

        val matchCandidates = matchCandidateRepository
            .findByOwnerMemberIdAndQuizSetId(memberId, quizSet.id)
            .let { excludeUnmatchableAfterRoomEnded(memberId, quizSet, it) }
            // 점수 내림차순, 동점이면 otherMemberId 오름차순으로 노출 순서를 결정적으로 고정
            .sortedWith(compareByDescending<MatchCandidate> { it.score }.thenBy { it.otherMemberId })

        return MatchCandidateResponse.of(
            quizSetId = quizSet.id,
            operationWeek = quizSet.operationWeek,
            matchingType = quizSet.matchingType,
            algorithmVersion = ALGORITHM_VERSION,
            candidates = toCandidates(matchCandidates),
        )
    }

    // 성사 방이 끝난 사람은 끝난 뒤 시작한 시크릿 라운드의 후보하고만 성사되므로 나머지 후보를 뺀다.
    // 방에 있는 사람이 끼면 그대로 둔다. 성사 화면이 이 목록에서 상대를 찾는다.
    private fun excludeUnmatchableAfterRoomEnded(
        memberId: Long,
        quizSet: QuizSet,
        matchCandidates: List<MatchCandidate>,
    ): List<MatchCandidate> {
        val memberIds = matchCandidates.map { it.otherMemberId }.toSet() + memberId
        val matchStates = oneToOneMatchStateReader.readAll(quizSet.id, memberIds)
        if (matchStates.values.none { it is OneToOneMatchState.RoomEnded }) return matchCandidates

        val (unmatchable, matchable) = matchCandidates.partition { candidate ->
            listOf(memberId, candidate.otherMemberId).any { id ->
                val state = matchStates[id]
                state is OneToOneMatchState.RoomEnded &&
                    !state.canMatchCandidateFrom(candidate.candidateOrigin, quizSet.operationWeek)
            }
        }
        // 어드민·QA 콘솔은 후보 행을 그대로 보여 줘서, 앱 목록이 더 적은 이유를 남긴다.
        if (unmatchable.isNotEmpty()) {
            val excluded = unmatchable.map { "${it.otherMemberId}:${it.candidateOrigin}:${matchStates[it.otherMemberId]}" }
            log.info { "1:1 후보 목록에서 뺌: memberId=$memberId state=${matchStates[memberId]} excluded=$excluded" }
        }
        return matchable
    }

    private fun toCandidates(matchCandidates: List<MatchCandidate>): List<Candidate> {
        if (matchCandidates.isEmpty()) return emptyList()

        val otherMemberIds = matchCandidates.map { it.otherMemberId }
        val membersById = memberRepository.findAllById(otherMemberIds).associateBy { it.id }
        val introductionsByMemberId = loadOneWordIntroductions(otherMemberIds)

        return matchCandidates.mapNotNull { matchCandidate ->
            val member = membersById[matchCandidate.otherMemberId] ?: return@mapNotNull null
            toCandidate(matchCandidate, member, introductionsByMemberId[matchCandidate.otherMemberId])
        }
    }

    /** 후보들의 소개노트 ONE_WORD 답변을 한 번에 조회해 회원ID로 매핑한다. 공백 답변은 제외. */
    private fun loadOneWordIntroductions(memberIds: List<Long>): Map<Long, String> =
        introNoteRepository
            .findByMemberIdInAndQuestion(memberIds, IntroQuestion.ONE_WORD)
            .mapNotNull { note -> note.answer.ifBlank { null }?.let { note.memberId to it } }
            .toMap()

    private fun toCandidate(
        matchCandidate: MatchCandidate,
        member: Member,
        introduction: String?,
    ): Candidate = Candidate.of(
        member = member,
        introduction = introduction,
        matchScore = MatchScore(
            score = matchCandidate.score,
            matchedQuestionCount = matchCandidate.matchedQuestionCount,
            totalQuestionCount = matchCandidate.totalQuestionCount,
        ),
        candidateOrigin = matchCandidate.candidateOrigin,
    )

    companion object {
        // TODO: 알고리즘 버전이 match_candidate 에 영속화되면 그 값을 사용한다. 현재는 고정 상수.
        private const val ALGORITHM_VERSION = "1.0"
    }
}
