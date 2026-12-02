package com.ditto.api.match.service

import com.ditto.api.chat.service.ChatService
import com.ditto.api.match.MatchWeekPolicy
import com.ditto.api.match.canMatchCandidateFrom
import com.ditto.api.match.dto.PersonalMatchListResponse
import com.ditto.api.match.dto.PersonalMatchRequest
import com.ditto.api.match.dto.PersonalMatchResponse
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.ErrorException
import com.ditto.common.exception.WarnException
import com.ditto.domain.match.entity.CandidateOrigin
import com.ditto.domain.match.entity.PersonalMatch
import com.ditto.domain.match.entity.PersonalMatchStatus
import com.ditto.domain.match.repository.MatchCandidateRepository
import com.ditto.domain.match.repository.PersonalMatchRepository
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.quiz.entity.QuizSet
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

private val log = KotlinLogging.logger {}

@Service
@Transactional(readOnly = true)
class PersonalMatchService(
    private val personalMatchRepository: PersonalMatchRepository,
    private val matchCandidateRepository: MatchCandidateRepository,
    private val memberRepository: MemberRepository,
    private val chatService: ChatService,
    private val matchWeekPolicy: MatchWeekPolicy,
    private val oneToOneMatchStateReader: OneToOneMatchStateReader,
) {

    /** 보낸/받은 1:1 매칭 요청 목록 조회 */
    fun getPersonalMatches(memberId: Long, quizSetId: Long): PersonalMatchListResponse {
        val sent = personalMatchRepository.findByRequesterIdAndQuizSetId(memberId, quizSetId)
        val received = findReceivedMatches(memberId, quizSetId)
        return PersonalMatchListResponse(
            sent = sent.map { PersonalMatchResponse.from(it) },
            received = received.map { PersonalMatchResponse.from(it) },
        )
    }

    /**
     * 1:1 매칭 요청 생성.
     *
     * 퀴즈셋을 클라이언트가 보내므로 지난 주 후보에게도 요청이 들어올 수 있다 — 이번 주 퀴즈셋만 받는다.
     * 회원 잠금이 이 트랜잭션의 첫 조회여야 이후 조회가 잠금을 기다리는 동안 커밋된 성사를 본다(ADR 0035).
     */
    @Transactional
    fun requestMatch(requesterId: Long, request: PersonalMatchRequest): PersonalMatchResponse {
        val (receiverId, quizSetId) = request

        if (requesterId == receiverId) {
            throw WarnException(ErrorCode.CANNOT_REQUEST_SELF)
        }
        lockMembersInIdOrder(requesterId, receiverId)
        val quizSet = matchWeekPolicy.requireCurrentWeekQuizSet(quizSetId)
        validateNeitherMatched(selfId = requesterId, counterpartId = receiverId, quizSet = quizSet)
        // 후보를 다시 만들면 성사된 회원은 후보에서 빠져서, 성사 검사보다 먼저 하면 ALREADY_MATCHED 대신 NOT_MATCH_CANDIDATE 가 난다.
        validateCandidatePair(requesterId = requesterId, receiverId = receiverId, quizSetId = quizSetId)

        val memberId1 = minOf(requesterId, receiverId)
        val memberId2 = maxOf(requesterId, receiverId)
        if (personalMatchRepository.existsByMemberId1AndMemberId2AndQuizSetId(memberId1, memberId2, quizSetId)) {
            throw WarnException(ErrorCode.MATCH_REQUEST_ALREADY_EXISTS)
        }

        val match = personalMatchRepository.save(
            PersonalMatch.create(
                requesterId = requesterId,
                receiverId = receiverId,
                quizSetId = quizSetId,
            )
        )
        return PersonalMatchResponse.from(match)
    }

    /**
     * 1:1 매칭 수락. 지난 주 요청을 오늘 수락해 채팅방이 열리지 않도록 주차를 함께 본다.
     *
     * [PersonalMatchFacade]만 부른다. 잠글 두 회원을 트랜잭션 밖에서 미리 받아 회원 잠금을
     * 이 트랜잭션의 첫 조회로 둔다. 그래야 이후 조회가 잠금을 기다리는 동안 커밋된 성사를 본다(ADR 0035).
     */
    @Transactional
    fun acceptMatch(memberId: Long, matchId: Long, pairMemberIds: Pair<Long, Long>): PersonalMatchResponse {
        val (memberId1, memberId2) = pairMemberIds
        lockMembersInIdOrder(memberId1, memberId2)
        val match = findMatchOrThrow(matchId)
        if (match.memberId1 != memberId1 || match.memberId2 != memberId2) {
            throw ErrorException(ErrorCode.INTERNAL_ERROR, "잠근 회원이 매칭과 다릅니다: matchId=$matchId")
        }
        validateReceiver(match, memberId)
        val quizSet = matchWeekPolicy.requireCurrentWeekQuizSet(match.quizSetId)
        validateNeitherMatched(selfId = memberId, counterpartId = match.requesterId, quizSet = quizSet)
        match.accept()
        cancelOtherPendingRequests(match)
        chatService.createPersonalRoom(match.id, match.memberId1, match.memberId2)
        return PersonalMatchResponse.from(match)
    }

    /** 1:1 매칭 거절 */
    @Transactional
    fun rejectMatch(memberId: Long, matchId: Long): PersonalMatchResponse {
        val match = findMatchOrThrow(matchId)
        validateReceiver(match, memberId)
        matchWeekPolicy.requireCurrentWeekQuizSet(match.quizSetId)
        match.reject()
        return PersonalMatchResponse.from(match)
    }

    private fun findMatchOrThrow(matchId: Long): PersonalMatch =
        personalMatchRepository.findById(matchId).orElseThrow { WarnException(ErrorCode.NOT_FOUND) }

    private fun validateReceiver(match: PersonalMatch, memberId: Long) {
        if (match.receiverId() != memberId) {
            throw WarnException(ErrorCode.FORBIDDEN)
        }
    }

    /** 같은 사람이 낀 신청·수락을 줄 세운다. id 순서로 잠가 서로 기다리는 교착을 막는다. */
    private fun lockMembersInIdOrder(vararg memberIds: Long) {
        memberIds.sorted().forEach { memberRepository.findWithLockById(it) }
    }

    /**
     * 끝나지 않은 1:1 성사 방은 한 사람에 하나다. 성사 방이 끝난 사람은 끝난 뒤에 시작한 시크릿 라운드의 후보하고만
     * 다시 성사된다. 이미 받아 둔 후보로 방을 갈아타지 못하게 하려는 것이다.
     */
    private fun validateNeitherMatched(selfId: Long, counterpartId: Long, quizSet: QuizSet) {
        val matchStates = oneToOneMatchStateReader.readAll(quizSet.id, setOf(selfId, counterpartId))
        if (matchStates.isEmpty()) return

        val pairOrigin = findPairCandidateOrigin(selfId, counterpartId, quizSet.id)
        // 후보가 아니면 정규 후보처럼 막는다. 후보 쌍 검사가 성사 검사 뒤라서다.
        val judgedOrigin = pairOrigin ?: CandidateOrigin.REGULAR
        val selfCanMatch = matchStates[selfId].canMatchCandidateFrom(judgedOrigin, quizSet.operationWeek)
        val counterpartCanMatch = matchStates[counterpartId].canMatchCandidateFrom(judgedOrigin, quizSet.operationWeek)
        if (selfCanMatch && counterpartCanMatch) return

        // 방에 있어서인지, 방은 끝났는데 후보의 라운드가 맞지 않아서인지 응답 코드만으로는 알 수 없어 남긴다.
        log.info {
            "1:1 성사 검사 거절: quizSetId=${quizSet.id} selfId=$selfId counterpartId=$counterpartId " +
                "origin=${pairOrigin ?: "후보아님"} self=${matchStates[selfId]} counterpart=${matchStates[counterpartId]}"
        }
        if (!selfCanMatch) throw WarnException(ErrorCode.ALREADY_MATCHED)
        throw WarnException(ErrorCode.COUNTERPART_ALREADY_MATCHED)
    }

    private fun findPairCandidateOrigin(selfId: Long, counterpartId: Long, quizSetId: Long): CandidateOrigin? =
        matchCandidateRepository.findByOwnerMemberIdAndQuizSetId(selfId, quizSetId)
            .firstOrNull { it.otherMemberId == counterpartId }
            ?.candidateOrigin

    private fun validateCandidatePair(requesterId: Long, receiverId: Long, quizSetId: Long) {
        if (!matchCandidateRepository.existsPairByQuizSetId(requesterId, receiverId, quizSetId)) {
            throw WarnException(ErrorCode.NOT_MATCH_CANDIDATE)
        }
    }

    /** 그룹 자동 거절처럼 신청자에게 알리지 않는다. */
    private fun cancelOtherPendingRequests(accepted: PersonalMatch) {
        val pendingRequests = personalMatchRepository.findAllByQuizSetIdAndStatusAndAnyMemberIdIn(
            quizSetId = accepted.quizSetId,
            status = PersonalMatchStatus.PENDING,
            memberIds = listOf(accepted.memberId1, accepted.memberId2),
        )
        pendingRequests
            .filterNot { it.id == accepted.id }
            .forEach { it.cancel() }
    }

    private fun findReceivedMatches(memberId: Long, quizSetId: Long): List<PersonalMatch> {
        val receivedAsMember1 = personalMatchRepository
            .findByMemberId1AndQuizSetIdAndRequesterIdNot(memberId, quizSetId, memberId)
        val receivedAsMember2 = personalMatchRepository
            .findByMemberId2AndQuizSetIdAndRequesterIdNot(memberId, quizSetId, memberId)
        return receivedAsMember1 + receivedAsMember2
    }
}
