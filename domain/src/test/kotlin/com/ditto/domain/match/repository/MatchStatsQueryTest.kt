package com.ditto.domain.match.repository

import com.ditto.domain.chat.ChatRoomFixture
import com.ditto.domain.chat.entity.ChatRoom
import com.ditto.domain.chat.repository.ChatRoomRepository
import com.ditto.domain.match.GroupMatchFixture
import com.ditto.domain.match.MatchCandidateFixture
import com.ditto.domain.match.PersonalMatchFixture
import com.ditto.domain.match.entity.CandidateOrigin
import com.ditto.domain.match.entity.GroupMatchMember
import com.ditto.domain.match.entity.InvitationStatus
import com.ditto.domain.match.entity.PersonalMatchStatus
import com.ditto.domain.match.repository.querydsl.ActiveGroupMemberCount
import com.ditto.domain.match.repository.querydsl.GroupMatchMemberCount
import com.ditto.domain.match.repository.querydsl.GroupMatchScore
import com.ditto.domain.match.repository.querydsl.MatchCandidateCount
import com.ditto.domain.match.repository.querydsl.PersonalMatchMemberCount
import com.ditto.domain.match.repository.querydsl.PersonalMatchStatusCount
import com.ditto.domain.match.repository.querydsl.SecretCandidateOutcome
import com.ditto.domain.match.repository.querydsl.SecretCandidateOwnerCount
import com.ditto.domain.match.repository.querydsl.UserEndedRoomMember
import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.Gender
import com.ditto.domain.member.entity.MemberRole
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.member.repository.querydsl.MemberFilter
import com.ditto.domain.quiz.QuizSetFixture
import com.ditto.domain.quiz.entity.MatchingType
import com.ditto.domain.quiz.entity.QuizSet
import com.ditto.domain.quiz.repository.QuizSetRepository
import com.ditto.domain.support.IntegrationTest
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import java.time.LocalDate
import java.time.LocalDateTime
import javax.sql.DataSource

private val WEEK = LocalDate.of(2026, 10, 19)

class MatchStatsQueryTest(
    private val matchCandidateRepository: MatchCandidateRepository,
    private val personalMatchRepository: PersonalMatchRepository,
    private val groupMatchRepository: GroupMatchRepository,
    private val groupMatchMemberRepository: GroupMatchMemberRepository,
    private val quizSetRepository: QuizSetRepository,
    private val memberRepository: MemberRepository,
    private val chatRoomRepository: ChatRoomRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    var memberIndex = 0

    fun saveMember(gender: Gender? = Gender.MALE, role: MemberRole = MemberRole.USER): Long {
        memberIndex += 1
        val nickname = "m$memberIndex"
        return memberRepository.save(
            MemberFixture.create(nickname = nickname, email = "$nickname@ditto.pics", gender = gender, role = role),
        ).id
    }

    fun saveQuizSet(
        weekStartedOn: LocalDate = WEEK,
        matchingType: MatchingType = MatchingType.ONE_TO_ONE,
        isActive: Boolean = true,
    ): QuizSet = quizSetRepository.save(
        QuizSetFixture.create(
            startDate = weekStartedOn.atStartOfDay(),
            endDate = weekStartedOn.plusDays(2).atTime(23, 59, 59),
            matchingType = matchingType,
            isActive = isActive,
        ),
    )

    // 후보 행은 두 방향으로 저장된다.
    fun saveCandidatePair(
        quizSet: QuizSet,
        oneMemberId: Long,
        otherMemberId: Long,
        score: Double = 80.0,
        candidateOrigin: CandidateOrigin = CandidateOrigin.REGULAR,
    ) {
        listOf(oneMemberId to otherMemberId, otherMemberId to oneMemberId).forEach { (ownerId, otherId) ->
            matchCandidateRepository.save(
                MatchCandidateFixture.create(ownerId, otherId, quizSet.id, score, candidateOrigin = candidateOrigin),
            )
        }
    }

    fun saveGroup(quizSet: QuizSet, acceptedCount: Int = 0, score: Double = 80.0): Long =
        groupMatchRepository.save(
            GroupMatchFixture.create(quizSetId = quizSet.id, score = score, acceptedCount = acceptedCount),
        ).id

    fun saveInvitation(groupMatchId: Long, memberId: Long, status: InvitationStatus = InvitationStatus.PENDING) {
        val invitation = GroupMatchMember.candidate(groupMatchId, memberId)
        when (status) {
            InvitationStatus.ACCEPTED -> invitation.accept()
            InvitationStatus.DECLINED -> invitation.decline()
            InvitationStatus.PENDING -> Unit
        }
        groupMatchMemberRepository.save(invitation)
    }

    "시크릿 매칭 라운드 쌍" - {
        // 정규 쌍(70점)과 시크릿 1차 쌍(90점)이 하나씩 있고 둘 다 성사됐다.
        fun saveRegularAndSecretAcceptedPairs() {
            val quizSet = saveQuizSet()
            val (regularA, regularB, secretA, secretB) = List(4) { saveMember() }
            saveCandidatePair(quizSet, regularA, regularB, score = 70.0)
            saveCandidatePair(quizSet, secretA, secretB, score = 90.0, candidateOrigin = CandidateOrigin.SECRET_FIRST)
            listOf(regularA to regularB, secretA to secretB).forEach { (one, other) ->
                personalMatchRepository.save(
                    PersonalMatchFixture.create(one, other, quizSet.id, PersonalMatchStatus.ACCEPTED),
                )
            }
        }

        "정규 매칭 지표는 시크릿 쌍과 그 쌍의 신청을 뺀다" {
            saveRegularAndSecretAcceptedPairs()

            matchCandidateRepository.countCandidateOwnersInWeek(WEEK, MemberFilter.NONE) shouldContainExactlyInAnyOrder
                listOf(MatchCandidateCount(Gender.MALE, 2L))
            matchCandidateRepository.countCandidatesPerOwnerInWeek(WEEK, MemberFilter.NONE) shouldContainExactlyInAnyOrder
                listOf(1L, 1L)
            matchCandidateRepository.findPairScoresInWeek(WEEK) shouldContainExactlyInAnyOrder listOf(70.0)
            matchCandidateRepository.findAcceptedPairScoresInWeek(WEEK) shouldContainExactlyInAnyOrder listOf(70.0)
            personalMatchRepository.countAcceptedMembersInWeek(WEEK, MemberFilter.NONE).sumOf { it.count } shouldBe 2L
            personalMatchRepository.countRequestersInWeek(WEEK, MemberFilter.NONE).sumOf { it.count } shouldBe 1L
            personalMatchRepository.countRequestsPerStatusInWeek(WEEK, MemberFilter.NONE).sumOf { it.count } shouldBe 1L
        }

        "시크릿 매칭 카드는 시크릿 쌍만 센다" {
            saveRegularAndSecretAcceptedPairs()

            matchCandidateRepository.countSecretCandidateOwnersInWeek(WEEK, MemberFilter.NONE) shouldContainExactlyInAnyOrder
                listOf(SecretCandidateOwnerCount(CandidateOrigin.SECRET_FIRST, 2L))
            personalMatchRepository.countSecretRoundAcceptedPairsInWeek(WEEK) shouldBe 1L
        }
    }

    "대화가 중간에 끝난 회원의 시크릿 매칭" - {
        val leftAt = LocalDateTime.of(2026, 10, 23, 15, 0)

        fun saveMatchedRoom(quizSet: QuizSet, one: Long, other: Long, end: ChatRoom.() -> Unit) {
            val match = personalMatchRepository.save(
                PersonalMatchFixture.create(one, other, quizSet.id, PersonalMatchStatus.ACCEPTED),
            )
            chatRoomRepository.save(ChatRoomFixture.personal(sourceId = match.id).apply(end))
        }

        "사용자가 끝낸 1:1 방의 두 사람만 나오고 만료된 방과 관리자는 빠진다" {
            val quizSet = saveQuizSet()
            val (leaver, stayer) = List(2) { saveMember() }
            val withAdmin = saveMember()
            saveMatchedRoom(quizSet, leaver, stayer) { endByUser(leftAt) }
            saveMatchedRoom(quizSet, withAdmin, saveMember(role = MemberRole.ADMIN)) { endByUser(leftAt) }
            saveMatchedRoom(quizSet, saveMember(), saveMember()) { expire(leftAt) }

            personalMatchRepository.findMembersOfUserEndedRoomsInWeek(WEEK, MemberFilter.NONE) shouldContainExactlyInAnyOrder
                listOf(leaver, stayer, withAdmin).map { UserEndedRoomMember(it, quizSet.id, leftAt) }
        }

        "시크릿 후보마다 그 쌍의 신청을 양쪽에 붙이고, 신청이 없으면 비운다" {
            val quizSet = saveQuizSet()
            val (requester, receiver, lonely, lonelyPartner) = List(4) { saveMember() }
            saveCandidatePair(quizSet, requester, receiver, candidateOrigin = CandidateOrigin.SECRET_FIRST)
            saveCandidatePair(quizSet, lonely, lonelyPartner, candidateOrigin = CandidateOrigin.SECRET_SECOND)
            saveCandidatePair(quizSet, requester, lonely)
            // 신청한 사람의 id 가 더 커도 쌍을 찾는다
            personalMatchRepository.save(
                PersonalMatchFixture.create(receiver, requester, quizSet.id, PersonalMatchStatus.PENDING),
            )

            matchCandidateRepository.findSecretCandidateOutcomesInWeek(WEEK) shouldContainExactlyInAnyOrder
                listOf(requester, receiver).map {
                    SecretCandidateOutcome(it, quizSet.id, CandidateOrigin.SECRET_FIRST, receiver, PersonalMatchStatus.PENDING)
                } + listOf(lonely, lonelyPartner).map {
                    SecretCandidateOutcome(it, quizSet.id, CandidateOrigin.SECRET_SECOND, null, null)
                }
        }
    }

    "countCandidateOwnersInWeek" - {
        "그 주 활성 퀴즈셋에서 후보를 받은 회원을 성별로 한 번씩 센다" {
            val quizSet = saveQuizSet()
            val man = saveMember(Gender.MALE)
            val woman = saveMember(Gender.FEMALE)
            val otherWoman = saveMember(Gender.FEMALE)
            saveCandidatePair(quizSet, man, woman)
            saveCandidatePair(quizSet, man, otherWoman)
            saveCandidatePair(saveQuizSet(isActive = false), saveMember(), saveMember(Gender.FEMALE))
            saveCandidatePair(saveQuizSet(weekStartedOn = WEEK.minusWeeks(1)), saveMember(), saveMember(Gender.FEMALE))

            val counts = matchCandidateRepository.countCandidateOwnersInWeek(WEEK, MemberFilter.NONE)

            counts shouldContainExactlyInAnyOrder listOf(
                MatchCandidateCount(Gender.MALE, 1L),
                MatchCandidateCount(Gender.FEMALE, 2L),
            )
        }

        "관리자는 빼고 회원 조건을 건다" {
            val quizSet = saveQuizSet()
            saveCandidatePair(quizSet, saveMember(Gender.MALE), saveMember(Gender.FEMALE))
            saveCandidatePair(quizSet, saveMember(Gender.FEMALE, MemberRole.ADMIN), saveMember(Gender.MALE))

            val counts = matchCandidateRepository.countCandidateOwnersInWeek(WEEK, MemberFilter(gender = Gender.FEMALE))

            counts shouldContainExactlyInAnyOrder listOf(MatchCandidateCount(Gender.FEMALE, 1L))
        }
    }

    "countCandidatesPerOwnerInWeek" - {
        "그 주 활성 퀴즈셋에서 후보를 받은 회원마다 받은 후보 수를 낸다" {
            val quizSet = saveQuizSet()
            val popular = saveMember(Gender.FEMALE)
            val men = (1..3).map { saveMember(Gender.MALE) }
            men.forEach { man -> saveCandidatePair(quizSet, popular, man) }
            saveCandidatePair(saveQuizSet(isActive = false), popular, saveMember())
            saveCandidatePair(saveQuizSet(weekStartedOn = WEEK.minusWeeks(1)), popular, saveMember())

            val counts = matchCandidateRepository.countCandidatesPerOwnerInWeek(WEEK, MemberFilter.NONE)

            counts shouldContainExactlyInAnyOrder listOf(3L, 1L, 1L, 1L)
        }

        "관리자는 빼고 회원 조건을 받은 회원에게 건다" {
            val quizSet = saveQuizSet()
            val woman = saveMember(Gender.FEMALE)
            val admin = saveMember(Gender.FEMALE, MemberRole.ADMIN)
            saveCandidatePair(quizSet, woman, saveMember(Gender.MALE))
            saveCandidatePair(quizSet, admin, saveMember(Gender.MALE))

            val counts = matchCandidateRepository.countCandidatesPerOwnerInWeek(
                WEEK,
                MemberFilter(gender = Gender.FEMALE),
            )

            counts shouldContainExactlyInAnyOrder listOf(1L)
        }
    }

    "countAcceptedMembersInWeek" - {
        "성사된 매칭의 두 사람을 각각 성별로 센다" {
            val quizSet = saveQuizSet()
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(Gender.MALE),
                    saveMember(Gender.FEMALE),
                    quizSet.id,
                    PersonalMatchStatus.ACCEPTED,
                ),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(Gender.FEMALE),
                    saveMember(Gender.FEMALE),
                    quizSet.id,
                    PersonalMatchStatus.ACCEPTED,
                ),
            )
            personalMatchRepository.save(PersonalMatchFixture.create(saveMember(), saveMember(), quizSet.id))
            personalMatchRepository.save(
                PersonalMatchFixture.create(saveMember(), saveMember(), quizSet.id, PersonalMatchStatus.CANCELLED),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(),
                    saveMember(),
                    saveQuizSet(weekStartedOn = WEEK.minusWeeks(1)).id,
                    PersonalMatchStatus.ACCEPTED,
                ),
            )

            val counts = personalMatchRepository.countAcceptedMembersInWeek(WEEK, MemberFilter.NONE)

            // 같은 성별이 두 행으로 올 수 있다.
            counts shouldContainExactlyInAnyOrder listOf(
                PersonalMatchMemberCount(Gender.MALE, 1L),
                PersonalMatchMemberCount(Gender.FEMALE, 1L),
                PersonalMatchMemberCount(Gender.FEMALE, 2L),
            )
        }

        "회원 조건은 두 사람에게 따로 건다" {
            val quizSet = saveQuizSet()
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(Gender.MALE),
                    saveMember(Gender.FEMALE),
                    quizSet.id,
                    PersonalMatchStatus.ACCEPTED,
                ),
            )

            val counts = personalMatchRepository.countAcceptedMembersInWeek(WEEK, MemberFilter(gender = Gender.FEMALE))

            counts shouldContainExactlyInAnyOrder listOf(PersonalMatchMemberCount(Gender.FEMALE, 1L))
        }
    }

    "countRequestersInWeek" - {
        "그 주 활성 퀴즈셋에서 신청을 보낸 회원을 상태와 상관없이 한 번씩 센다" {
            val quizSet = saveQuizSet()
            val man = saveMember(Gender.MALE)
            personalMatchRepository.save(PersonalMatchFixture.create(man, saveMember(Gender.FEMALE), quizSet.id))
            personalMatchRepository.save(
                PersonalMatchFixture.create(man, saveMember(Gender.FEMALE), quizSet.id, PersonalMatchStatus.REJECTED),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(Gender.FEMALE),
                    saveMember(Gender.MALE),
                    quizSet.id,
                    PersonalMatchStatus.CANCELLED,
                ),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(saveMember(), saveMember(), saveQuizSet(isActive = false).id),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(),
                    saveMember(),
                    saveQuizSet(weekStartedOn = WEEK.minusWeeks(1)).id,
                ),
            )

            val counts = personalMatchRepository.countRequestersInWeek(WEEK, MemberFilter.NONE)

            counts shouldContainExactlyInAnyOrder listOf(
                PersonalMatchMemberCount(Gender.MALE, 1L),
                PersonalMatchMemberCount(Gender.FEMALE, 1L),
            )
        }

        "관리자는 빼고 회원 조건을 보낸 회원에게 건다" {
            val quizSet = saveQuizSet()
            personalMatchRepository.save(
                PersonalMatchFixture.create(saveMember(Gender.FEMALE), saveMember(Gender.MALE), quizSet.id),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(Gender.FEMALE, MemberRole.ADMIN),
                    saveMember(Gender.MALE),
                    quizSet.id,
                ),
            )

            val counts = personalMatchRepository.countRequestersInWeek(WEEK, MemberFilter(gender = Gender.FEMALE))

            counts shouldContainExactlyInAnyOrder listOf(PersonalMatchMemberCount(Gender.FEMALE, 1L))
        }
    }

    "countReceiversInWeek" - {
        "받은 회원이 member_id_1 쪽이든 member_id_2 쪽이든 한 번만 센다" {
            val quizSet = saveQuizSet()
            val smallerIdSender = saveMember(Gender.MALE)
            val receiver = saveMember(Gender.FEMALE)
            val largerIdSender = saveMember(Gender.MALE)
            personalMatchRepository.save(PersonalMatchFixture.create(smallerIdSender, receiver, quizSet.id))
            personalMatchRepository.save(
                PersonalMatchFixture.create(largerIdSender, receiver, quizSet.id, PersonalMatchStatus.CANCELLED),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(),
                    saveMember(),
                    saveQuizSet(weekStartedOn = WEEK.minusWeeks(1)).id,
                ),
            )

            val counts = personalMatchRepository.countReceiversInWeek(WEEK, MemberFilter.NONE)

            counts shouldContainExactlyInAnyOrder listOf(PersonalMatchMemberCount(Gender.FEMALE, 1L))
        }

        "관리자는 빼고 회원 조건을 받은 회원에게 건다" {
            val quizSet = saveQuizSet()
            personalMatchRepository.save(
                PersonalMatchFixture.create(saveMember(Gender.FEMALE), saveMember(Gender.MALE), quizSet.id),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(Gender.FEMALE),
                    saveMember(Gender.MALE, MemberRole.ADMIN),
                    quizSet.id,
                ),
            )

            val counts = personalMatchRepository.countReceiversInWeek(WEEK, MemberFilter(gender = Gender.MALE))

            counts shouldContainExactlyInAnyOrder listOf(PersonalMatchMemberCount(Gender.MALE, 1L))
        }
    }

    "countReceiversWhoAcceptedInWeek" - {
        "받은 신청을 수락한 회원만 세고 수락된 신청을 보낸 회원은 세지 않는다" {
            val quizSet = saveQuizSet()
            val accepter = saveMember(Gender.FEMALE)
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(Gender.MALE),
                    accepter,
                    quizSet.id,
                    PersonalMatchStatus.ACCEPTED,
                ),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(Gender.MALE),
                    accepter,
                    quizSet.id,
                    PersonalMatchStatus.CANCELLED,
                ),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(saveMember(Gender.MALE), saveMember(Gender.FEMALE), quizSet.id),
            )

            val counts = personalMatchRepository.countReceiversWhoAcceptedInWeek(WEEK, MemberFilter.NONE)

            counts shouldContainExactlyInAnyOrder listOf(PersonalMatchMemberCount(Gender.FEMALE, 1L))
        }
    }

    "countRequestsPerStatusInWeek" - {
        "그 주 신청을 보낸 회원의 성별과 상태로 묶어 건수를 센다" {
            val quizSet = saveQuizSet()
            val man = saveMember(Gender.MALE)
            personalMatchRepository.save(PersonalMatchFixture.create(man, saveMember(Gender.FEMALE), quizSet.id))
            personalMatchRepository.save(PersonalMatchFixture.create(man, saveMember(Gender.FEMALE), quizSet.id))
            personalMatchRepository.save(
                PersonalMatchFixture.create(man, saveMember(Gender.FEMALE), quizSet.id, PersonalMatchStatus.REJECTED),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(Gender.FEMALE),
                    saveMember(Gender.MALE),
                    quizSet.id,
                    PersonalMatchStatus.ACCEPTED,
                ),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(saveMember(), saveMember(), saveQuizSet(isActive = false).id),
            )

            val counts = personalMatchRepository.countRequestsPerStatusInWeek(WEEK, MemberFilter.NONE)

            counts shouldContainExactlyInAnyOrder listOf(
                PersonalMatchStatusCount(Gender.MALE, PersonalMatchStatus.PENDING, 2L),
                PersonalMatchStatusCount(Gender.MALE, PersonalMatchStatus.REJECTED, 1L),
                PersonalMatchStatusCount(Gender.FEMALE, PersonalMatchStatus.ACCEPTED, 1L),
            )
        }

        "관리자가 보낸 신청은 빼고 회원 조건을 보낸 회원에게 건다" {
            val quizSet = saveQuizSet()
            personalMatchRepository.save(
                PersonalMatchFixture.create(saveMember(Gender.FEMALE), saveMember(Gender.MALE), quizSet.id),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(saveMember(Gender.MALE), saveMember(Gender.FEMALE), quizSet.id),
            )
            personalMatchRepository.save(
                PersonalMatchFixture.create(
                    saveMember(Gender.FEMALE, MemberRole.ADMIN),
                    saveMember(Gender.MALE),
                    quizSet.id,
                ),
            )

            val counts = personalMatchRepository.countRequestsPerStatusInWeek(
                WEEK,
                MemberFilter(gender = Gender.FEMALE),
            )

            counts shouldContainExactlyInAnyOrder listOf(
                PersonalMatchStatusCount(Gender.FEMALE, PersonalMatchStatus.PENDING, 1L),
            )
        }
    }

    "countInvitedMembersInWeek" - {
        "그 주 그룹 초대를 그룹 성사 여부·상태·성별로 묶는다" {
            val quizSet = saveQuizSet(matchingType = MatchingType.GROUP)
            val formedGroupId = saveGroup(quizSet, acceptedCount = 3)
            repeat(3) { saveInvitation(formedGroupId, saveMember(), InvitationStatus.ACCEPTED) }
            saveInvitation(formedGroupId, saveMember(Gender.FEMALE), InvitationStatus.DECLINED)
            val unformedGroupId = saveGroup(quizSet, acceptedCount = 1)
            saveInvitation(unformedGroupId, saveMember(Gender.FEMALE), InvitationStatus.ACCEPTED)
            saveInvitation(unformedGroupId, saveMember(Gender.FEMALE, MemberRole.ADMIN), InvitationStatus.ACCEPTED)
            saveInvitation(saveGroup(saveQuizSet(weekStartedOn = WEEK.minusWeeks(1))), saveMember())

            val counts = groupMatchMemberRepository.countInvitedMembersInWeek(WEEK, MemberFilter.NONE)

            counts shouldContainExactlyInAnyOrder listOf(
                GroupMatchMemberCount(true, InvitationStatus.ACCEPTED, Gender.MALE, 3L),
                GroupMatchMemberCount(true, InvitationStatus.DECLINED, Gender.FEMALE, 1L),
                GroupMatchMemberCount(false, InvitationStatus.ACCEPTED, Gender.FEMALE, 1L),
            )
        }
    }

    "findPairScoresInWeek" - {
        "두 방향 행 중 한 번만 세고 비활성 셋과 다른 주는 뺀다" {
            val quizSet = saveQuizSet()
            saveCandidatePair(quizSet, saveMember(), saveMember(), score = 70.0)
            saveCandidatePair(quizSet, saveMember(), saveMember(), score = 55.5)
            saveCandidatePair(saveQuizSet(isActive = false), saveMember(), saveMember())
            saveCandidatePair(saveQuizSet(weekStartedOn = WEEK.minusWeeks(1)), saveMember(), saveMember())

            matchCandidateRepository.findPairScoresInWeek(WEEK) shouldContainExactlyInAnyOrder listOf(70.0, 55.5)
        }
    }

    "findAcceptedPairScoresInWeek" - {
        "성사된 1:1 쌍의 후보 점수만 준다" {
            val quizSet = saveQuizSet()
            val (one, other) = saveMember() to saveMember()
            saveCandidatePair(quizSet, one, other, score = 91.0)
            personalMatchRepository.save(
                PersonalMatchFixture.create(other, one, quizSet.id, PersonalMatchStatus.ACCEPTED),
            )
            val (pending, partner) = saveMember() to saveMember()
            saveCandidatePair(quizSet, pending, partner, score = 40.0)
            personalMatchRepository.save(PersonalMatchFixture.create(pending, partner, quizSet.id))

            matchCandidateRepository.findAcceptedPairScoresInWeek(WEEK) shouldContainExactlyInAnyOrder listOf(91.0)
        }

        "후보를 다시 만들어 후보 행이 없는 성사 쌍은 null 로 준다" {
            val quizSet = saveQuizSet()
            personalMatchRepository.save(
                PersonalMatchFixture.create(saveMember(), saveMember(), quizSet.id, PersonalMatchStatus.ACCEPTED),
            )

            matchCandidateRepository.findAcceptedPairScoresInWeek(WEEK) shouldContainExactlyInAnyOrder listOf(null)
        }
    }

    "findGroupScoresInWeek" - {
        "후보 그룹마다 점수와 성사 여부를 준다" {
            val quizSet = saveQuizSet(matchingType = MatchingType.GROUP)
            saveGroup(quizSet, acceptedCount = 3, score = 66.0)
            saveGroup(quizSet, score = 61.0)
            saveGroup(saveQuizSet(matchingType = MatchingType.GROUP, isActive = false))

            groupMatchRepository.findGroupScoresInWeek(WEEK) shouldContainExactlyInAnyOrder listOf(
                GroupMatchScore(isActive = true, score = 66.0),
                GroupMatchScore(isActive = false, score = 61.0),
            )
        }
    }

    "countAcceptedMembersPerActiveGroupInWeek" - {
        "성사된 그룹의 수락자만 그룹·성별로 세고 관리자도 센다" {
            val quizSet = saveQuizSet(matchingType = MatchingType.GROUP)
            val active = saveGroup(quizSet, acceptedCount = 3)
            saveInvitation(active, saveMember(Gender.MALE), InvitationStatus.ACCEPTED)
            saveInvitation(active, saveMember(Gender.FEMALE), InvitationStatus.ACCEPTED)
            saveInvitation(active, saveMember(Gender.FEMALE, MemberRole.ADMIN), InvitationStatus.ACCEPTED)
            saveInvitation(active, saveMember(Gender.MALE), InvitationStatus.DECLINED)
            val unformed = saveGroup(quizSet)
            saveInvitation(unformed, saveMember(Gender.MALE), InvitationStatus.ACCEPTED)

            groupMatchMemberRepository.countAcceptedMembersPerActiveGroupInWeek(WEEK) shouldContainExactlyInAnyOrder
                listOf(
                    ActiveGroupMemberCount(active, Gender.MALE, 1L),
                    ActiveGroupMemberCount(active, Gender.FEMALE, 2L),
                )
        }
    }
})
