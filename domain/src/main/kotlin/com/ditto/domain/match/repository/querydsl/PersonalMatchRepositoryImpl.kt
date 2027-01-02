package com.ditto.domain.match.repository.querydsl

import com.ditto.domain.chat.entity.ChatEndReason
import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.chat.entity.QChatRoom.chatRoom
import com.ditto.domain.match.entity.PersonalMatch
import com.ditto.domain.match.entity.PersonalMatchStatus
import com.ditto.domain.match.entity.QPersonalMatch.personalMatch
import com.ditto.domain.member.entity.QMember.member
import com.ditto.domain.member.repository.querydsl.MemberFilter
import com.ditto.domain.member.repository.querydsl.matchesFilter
import com.ditto.domain.quiz.entity.QQuizSet.quizSet
import com.querydsl.core.types.dsl.BooleanExpression
import com.querydsl.jpa.impl.JPAQueryFactory
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Transactional(readOnly = true)
class PersonalMatchRepositoryImpl(
    private val queryFactory: JPAQueryFactory,
) : PersonalMatchRepositoryCustom {

    override fun findPairMemberIdsById(id: Long): Pair<Long, Long>? {
        val row = queryFactory
            .select(personalMatch.memberId1, personalMatch.memberId2)
            .from(personalMatch)
            .where(personalMatch.id.eq(id))
            .fetchOne()
            ?: return null
        val memberId1 = row.get(personalMatch.memberId1) ?: error("member_id_1 이 비어 있습니다: id=$id")
        val memberId2 = row.get(personalMatch.memberId2) ?: error("member_id_2 가 비어 있습니다: id=$id")
        return memberId1 to memberId2
    }

    override fun findAllByQuizSetIdAndStatusAndAnyMemberIdIn(
        quizSetId: Long,
        status: PersonalMatchStatus,
        memberIds: Collection<Long>,
    ): List<PersonalMatch> = queryFactory
        .selectFrom(personalMatch)
        .where(
            personalMatch.quizSetId.eq(quizSetId),
            personalMatch.status.eq(status),
            personalMatch.memberId1.`in`(memberIds).or(personalMatch.memberId2.`in`(memberIds)),
        )
        .fetch()

    override fun existsPendingOfMemberInWeek(memberId: Long, weekStartedOn: LocalDate): Boolean =
        queryFactory
            .selectOne()
            .from(personalMatch)
            .join(quizSet).on(personalMatch.quizSetId.eq(quizSet.id))
            .where(
                personalMatch.memberId1.eq(memberId).or(personalMatch.memberId2.eq(memberId)),
                personalMatch.status.eq(PersonalMatchStatus.PENDING),
                quizSet.weekStartedOn.eq(weekStartedOn),
            )
            .fetchFirst() != null

    // 한 행에 회원이 둘이라 두 쪽을 따로 센다. 성별로 더하는 건 화면이 한다.
    override fun countAcceptedMembersInWeek(
        weekStartedOn: LocalDate,
        filter: MemberFilter,
    ): List<PersonalMatchMemberCount> =
        countAcceptedMembersJoinedOn(member.id.eq(personalMatch.memberId1), weekStartedOn, filter) +
            countAcceptedMembersJoinedOn(member.id.eq(personalMatch.memberId2), weekStartedOn, filter)

    private fun countAcceptedMembersJoinedOn(
        memberJoinCondition: BooleanExpression,
        weekStartedOn: LocalDate,
        filter: MemberFilter,
    ): List<PersonalMatchMemberCount> {
        val countExpression = personalMatch.count()
        return queryFactory
            .select(member.gender, countExpression)
            .from(personalMatch)
            .join(quizSet).on(quizSet.id.eq(personalMatch.quizSetId), quizSet.isActive.isTrue)
            .join(member).on(memberJoinCondition)
            .where(
                personalMatch.status.eq(PersonalMatchStatus.ACCEPTED),
                quizSet.weekStartedOn.eq(weekStartedOn),
                isSecretRoundPersonalMatch().not(),
                member.matchesFilter(filter),
            )
            .groupBy(member.gender)
            .fetch()
            .map { row ->
                PersonalMatchMemberCount(gender = row.get(member.gender), count = row.get(countExpression) ?: 0L)
            }
    }

    override fun countRequestersInWeek(weekStartedOn: LocalDate, filter: MemberFilter): List<PersonalMatchMemberCount> =
        countDistinctMembersJoinedOn(member.id.eq(personalMatch.requesterId), weekStartedOn, filter)

    override fun countReceiversInWeek(weekStartedOn: LocalDate, filter: MemberFilter): List<PersonalMatchMemberCount> =
        countDistinctMembersJoinedOn(receiverJoinCondition(), weekStartedOn, filter)

    override fun countReceiversWhoAcceptedInWeek(
        weekStartedOn: LocalDate,
        filter: MemberFilter,
    ): List<PersonalMatchMemberCount> = countDistinctMembersJoinedOn(
        receiverJoinCondition(),
        weekStartedOn,
        filter,
        personalMatch.status.eq(PersonalMatchStatus.ACCEPTED),
    )

    override fun countRequestsPerStatusInWeek(
        weekStartedOn: LocalDate,
        filter: MemberFilter,
    ): List<PersonalMatchStatusCount> {
        val countExpression = personalMatch.count()
        return queryFactory
            .select(member.gender, personalMatch.status, countExpression)
            .from(personalMatch)
            .join(quizSet).on(quizSet.id.eq(personalMatch.quizSetId), quizSet.isActive.isTrue)
            .join(member).on(member.id.eq(personalMatch.requesterId))
            .where(
                quizSet.weekStartedOn.eq(weekStartedOn),
                isSecretRoundPersonalMatch().not(),
                member.matchesFilter(filter),
            )
            .groupBy(member.gender, personalMatch.status)
            .fetch()
            .map { row ->
                PersonalMatchStatusCount(
                    gender = row.get(member.gender),
                    status = row.get(personalMatch.status) ?: error("personal_match.status 가 비어 있습니다"),
                    count = row.get(countExpression) ?: 0L,
                )
            }
    }

    override fun countSecretRoundAcceptedPairsInWeek(weekStartedOn: LocalDate): Long =
        queryFactory
            .select(personalMatch.count())
            .from(personalMatch)
            .join(quizSet).on(quizSet.id.eq(personalMatch.quizSetId), quizSet.isActive.isTrue)
            .where(
                quizSet.weekStartedOn.eq(weekStartedOn),
                personalMatch.status.eq(PersonalMatchStatus.ACCEPTED),
                isSecretRoundPersonalMatch(),
            )
            .fetchOne() ?: 0L

    override fun findMembersOfUserEndedRoomsInWeek(
        weekStartedOn: LocalDate,
        filter: MemberFilter,
    ): List<UserEndedRoomMember> =
        queryFactory
            .select(member.id, personalMatch.quizSetId, chatRoom.endedAt)
            .from(chatRoom)
            .join(personalMatch).on(personalMatch.id.eq(chatRoom.sourceId))
            .join(quizSet).on(quizSet.id.eq(personalMatch.quizSetId), quizSet.isActive.isTrue)
            .join(member).on(member.id.`in`(personalMatch.memberId1, personalMatch.memberId2))
            .where(
                chatRoom.sourceType.eq(ChatRoomType.PERSONAL),
                chatRoom.endReason.eq(ChatEndReason.USER_ENDED),
                quizSet.weekStartedOn.eq(weekStartedOn),
                member.matchesFilter(filter),
            )
            .fetch()
            .map { row ->
                UserEndedRoomMember(
                    memberId = row.get(member.id) ?: throw IllegalStateException("회원 id 가 비었다"),
                    quizSetId = row.get(personalMatch.quizSetId) ?: throw IllegalStateException("quizSetId 가 비었다"),
                    endedAt = row.get(chatRoom.endedAt) ?: throw IllegalStateException("끝난 방인데 endedAt 이 비었다"),
                )
            }

    // 받는 사람 컬럼이 없어 두 회원 중 신청자가 아닌 쪽으로 잇는다. 양쪽을 따로 세면 한 사람이 두 번 세진다.
    private fun receiverJoinCondition(): BooleanExpression =
        member.id.`in`(personalMatch.memberId1, personalMatch.memberId2)
            .and(member.id.ne(personalMatch.requesterId))

    private fun countDistinctMembersJoinedOn(
        memberJoinCondition: BooleanExpression,
        weekStartedOn: LocalDate,
        filter: MemberFilter,
        statusCondition: BooleanExpression? = null,
    ): List<PersonalMatchMemberCount> {
        val countExpression = member.id.countDistinct()
        return queryFactory
            .select(member.gender, countExpression)
            .from(personalMatch)
            .join(quizSet).on(quizSet.id.eq(personalMatch.quizSetId), quizSet.isActive.isTrue)
            .join(member).on(memberJoinCondition)
            .where(
                quizSet.weekStartedOn.eq(weekStartedOn),
                isSecretRoundPersonalMatch().not(),
                member.matchesFilter(filter),
                statusCondition,
            )
            .groupBy(member.gender)
            .fetch()
            .map { row ->
                PersonalMatchMemberCount(gender = row.get(member.gender), count = row.get(countExpression) ?: 0L)
            }
    }
}
