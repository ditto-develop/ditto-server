package com.ditto.api.admin.stats

import com.ditto.domain.match.entity.CandidateOrigin
import com.ditto.domain.match.entity.PersonalMatchStatus
import com.ditto.domain.match.repository.querydsl.SecretCandidateOutcome
import com.ditto.domain.match.repository.querydsl.UserEndedRoomMember
import com.ditto.domain.system.OperationWeek
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDate
import java.time.LocalDateTime

private const val QUIZ_SET = 10L

class RoomEndedMemberFunnelTest : FreeSpec({
    // 1차 라운드 금 11/20 20:00, 2차 라운드 토 11/21 20:00
    val week = OperationWeek(LocalDate.of(2026, 11, 16))
    val fridayNoon = LocalDateTime.of(2026, 11, 20, 12, 0)
    val fridayNight = LocalDateTime.of(2026, 11, 20, 22, 0)
    val saturdayNight = LocalDateTime.of(2026, 11, 21, 21, 0)

    fun ended(memberId: Long, endedAt: LocalDateTime) = UserEndedRoomMember(memberId, QUIZ_SET, endedAt)

    fun outcome(
        ownerId: Long,
        origin: CandidateOrigin = CandidateOrigin.SECRET_FIRST,
        requesterId: Long? = null,
        status: PersonalMatchStatus? = null,
    ) = SecretCandidateOutcome(ownerId, QUIZ_SET, origin, requesterId, status)

    "신청한 사람과 수락해 성사된 사람을 함께 세고, 답하지 않은 사람은 후보 받음까지만 센다" {
        val members = (1L..4L).map { ended(it, fridayNoon) }
        val outcomes = listOf(
            outcome(1L, requesterId = 1L, status = PersonalMatchStatus.PENDING),
            // 상대(9)가 신청했고 2가 수락했다
            outcome(2L, requesterId = 9L, status = PersonalMatchStatus.ACCEPTED),
            // 상대가 신청했지만 3은 아직 답하지 않았다
            outcome(3L, requesterId = 9L, status = PersonalMatchStatus.PENDING),
        )

        RoomEndedMemberFunnel.of(members, outcomes, week) shouldBe RoomEndedMemberFunnel(
            endedMemberCount = 4,
            candidateMemberCount = 3,
            requestedOrAcceptedMemberCount = 2,
            rematchedMemberCount = 1,
        )
    }

    "방이 끝나기 전 라운드의 후보는 새 후보가 아니다" {
        val outcomes = listOf(outcome(1L, CandidateOrigin.SECRET_FIRST), outcome(2L, CandidateOrigin.SECRET_SECOND))

        RoomEndedMemberFunnel.of(listOf(ended(1L, fridayNight), ended(2L, fridayNight)), outcomes, week) shouldBe
            RoomEndedMemberFunnel(2, 1, 0, 0)
    }

    "마지막 라운드 뒤에 방이 끝난 회원은 다시 들 라운드가 없어 세지 않는다" {
        RoomEndedMemberFunnel.of(listOf(ended(1L, saturdayNight)), emptyList(), week) shouldBe
            RoomEndedMemberFunnel(0, 0, 0, 0)
    }

    "다시 성사된 방까지 끝난 회원도 처음 끝난 때부터 한 번만 센다" {
        val members = listOf(ended(1L, fridayNoon), ended(1L, saturdayNight))
        val outcomes = listOf(outcome(1L, requesterId = 1L, status = PersonalMatchStatus.ACCEPTED))

        RoomEndedMemberFunnel.of(members, outcomes, week) shouldBe RoomEndedMemberFunnel(1, 1, 1, 1)
    }

    "후보를 여럿 받고 여럿에게 신청해도 회원은 한 번만 센다" {
        val outcomes = List(3) { outcome(1L, requesterId = 1L, status = PersonalMatchStatus.PENDING) }

        RoomEndedMemberFunnel.of(listOf(ended(1L, fridayNoon)), outcomes, week) shouldBe
            RoomEndedMemberFunnel(1, 1, 1, 0)
    }
})
