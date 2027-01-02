package com.ditto.domain.match.repository.querydsl

import com.ditto.domain.match.entity.CandidateOrigin
import com.ditto.domain.match.entity.PersonalMatchStatus
import com.ditto.domain.match.entity.QMatchCandidate.matchCandidate
import com.ditto.domain.match.entity.QPersonalMatch.personalMatch
import com.ditto.domain.member.entity.QMember.member
import com.ditto.domain.member.repository.querydsl.MemberFilter
import com.ditto.domain.member.repository.querydsl.matchesFilter
import com.ditto.domain.quiz.entity.QQuizSet.quizSet
import com.querydsl.core.types.dsl.Expressions
import com.querydsl.jpa.impl.JPAQueryFactory
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Transactional(readOnly = true)
class MatchCandidateRepositoryImpl(
    private val queryFactory: JPAQueryFactory,
) : MatchCandidateRepositoryCustom {

    override fun findRegularOwnerMemberIdsByQuizSetId(quizSetId: Long): List<Long> =
        queryFactory
            .select(matchCandidate.ownerMemberId)
            .distinct()
            .from(matchCandidate)
            .where(
                matchCandidate.quizSetId.eq(quizSetId),
                matchCandidate.candidateOrigin.eq(CandidateOrigin.REGULAR),
            )
            .fetch()

    override fun findOwnerMemberIdsByQuizSetId(quizSetId: Long): List<Long> =
        queryFactory
            .select(matchCandidate.ownerMemberId)
            .distinct()
            .from(matchCandidate)
            .where(matchCandidate.quizSetId.eq(quizSetId))
            .fetch()

    override fun existsPairByQuizSetId(oneMemberId: Long, otherMemberId: Long, quizSetId: Long): Boolean =
        queryFactory
            .selectOne()
            .from(matchCandidate)
            .where(
                matchCandidate.quizSetId.eq(quizSetId),
                pairInEitherDirection(oneMemberId, otherMemberId),
            )
            .fetchFirst() != null

    override fun countCandidateOwnersInWeek(weekStartedOn: LocalDate, filter: MemberFilter): List<MatchCandidateCount> {
        val countExpression = matchCandidate.ownerMemberId.countDistinct()
        return queryFactory
            .select(member.gender, countExpression)
            .from(matchCandidate)
            .join(quizSet).on(quizSet.id.eq(matchCandidate.quizSetId), quizSet.isActive.isTrue)
            .join(member).on(member.id.eq(matchCandidate.ownerMemberId))
            .where(
                quizSet.weekStartedOn.eq(weekStartedOn),
                matchCandidate.candidateOrigin.eq(CandidateOrigin.REGULAR),
                member.matchesFilter(filter),
            )
            .groupBy(member.gender)
            .fetch()
            .map { row -> MatchCandidateCount(gender = row.get(member.gender), count = row.get(countExpression) ?: 0L) }
    }

    override fun findSecretCandidateOutcomesInWeek(weekStartedOn: LocalDate): List<SecretCandidateOutcome> =
        queryFactory
            .select(
                matchCandidate.ownerMemberId,
                matchCandidate.quizSetId,
                matchCandidate.candidateOrigin,
                personalMatch.requesterId,
                personalMatch.status,
            )
            .from(matchCandidate)
            .join(quizSet).on(quizSet.id.eq(matchCandidate.quizSetId), quizSet.isActive.isTrue)
            // 신청은 작은 회원 id 가 먼저 오게 저장된다. 후보는 양방향이라 두 순서를 다 본다.
            .leftJoin(personalMatch).on(
                personalMatch.quizSetId.eq(matchCandidate.quizSetId),
                Expressions.anyOf(
                    personalMatch.memberId1.eq(matchCandidate.ownerMemberId)
                        .and(personalMatch.memberId2.eq(matchCandidate.otherMemberId)),
                    personalMatch.memberId1.eq(matchCandidate.otherMemberId)
                        .and(personalMatch.memberId2.eq(matchCandidate.ownerMemberId)),
                ),
            )
            .where(
                quizSet.weekStartedOn.eq(weekStartedOn),
                matchCandidate.candidateOrigin.ne(CandidateOrigin.REGULAR),
            )
            .fetch()
            .map { row ->
                SecretCandidateOutcome(
                    ownerMemberId = row.get(matchCandidate.ownerMemberId)
                        ?: throw IllegalStateException("후보 행의 ownerMemberId 가 비었다"),
                    quizSetId = row.get(matchCandidate.quizSetId)
                        ?: throw IllegalStateException("후보 행의 quizSetId 가 비었다"),
                    candidateOrigin = row.get(matchCandidate.candidateOrigin)
                        ?: throw IllegalStateException("후보 행의 candidateOrigin 이 비었다"),
                    requesterId = row.get(personalMatch.requesterId),
                    status = row.get(personalMatch.status),
                )
            }

    override fun countSecretCandidateOwnersInWeek(
        weekStartedOn: LocalDate,
        filter: MemberFilter,
    ): List<SecretCandidateOwnerCount> {
        val countExpression = matchCandidate.ownerMemberId.countDistinct()
        return queryFactory
            .select(matchCandidate.candidateOrigin, countExpression)
            .from(matchCandidate)
            .join(quizSet).on(quizSet.id.eq(matchCandidate.quizSetId), quizSet.isActive.isTrue)
            .join(member).on(member.id.eq(matchCandidate.ownerMemberId))
            .where(
                quizSet.weekStartedOn.eq(weekStartedOn),
                matchCandidate.candidateOrigin.ne(CandidateOrigin.REGULAR),
                member.matchesFilter(filter),
            )
            .groupBy(matchCandidate.candidateOrigin)
            .fetch()
            .map { row ->
                SecretCandidateOwnerCount(
                    candidateOrigin = row.get(matchCandidate.candidateOrigin)
                        ?: throw IllegalStateException("group by 키 candidateOrigin 이 비었다"),
                    count = row.get(countExpression) ?: 0L,
                )
            }
    }

    override fun countCandidatesPerOwnerInWeek(weekStartedOn: LocalDate, filter: MemberFilter): List<Long> =
        queryFactory
            .select(matchCandidate.count())
            .from(matchCandidate)
            .join(quizSet).on(quizSet.id.eq(matchCandidate.quizSetId), quizSet.isActive.isTrue)
            .join(member).on(member.id.eq(matchCandidate.ownerMemberId))
            .where(
                quizSet.weekStartedOn.eq(weekStartedOn),
                matchCandidate.candidateOrigin.eq(CandidateOrigin.REGULAR),
                member.matchesFilter(filter),
            )
            .groupBy(matchCandidate.ownerMemberId)
            .fetch()

    override fun findPairScoresInWeek(weekStartedOn: LocalDate): List<Double> =
        queryFactory
            .select(matchCandidate.score)
            .from(matchCandidate)
            .join(quizSet).on(quizSet.id.eq(matchCandidate.quizSetId), quizSet.isActive.isTrue)
            .where(
                quizSet.weekStartedOn.eq(weekStartedOn),
                matchCandidate.candidateOrigin.eq(CandidateOrigin.REGULAR),
                matchCandidate.ownerMemberId.lt(matchCandidate.otherMemberId),
            )
            .fetch()
            .filterNotNull()

    override fun findAcceptedPairScoresInWeek(weekStartedOn: LocalDate): List<Double?> =
        queryFactory
            .select(matchCandidate.score)
            .from(personalMatch)
            .join(quizSet).on(quizSet.id.eq(personalMatch.quizSetId), quizSet.isActive.isTrue)
            .leftJoin(matchCandidate).on(
                matchCandidate.quizSetId.eq(personalMatch.quizSetId),
                matchCandidate.ownerMemberId.eq(personalMatch.memberId1),
                matchCandidate.otherMemberId.eq(personalMatch.memberId2),
            )
            .where(
                quizSet.weekStartedOn.eq(weekStartedOn),
                personalMatch.status.eq(PersonalMatchStatus.ACCEPTED),
                isSecretRoundPersonalMatch().not(),
            )
            .fetch()

    /** (owner=one, other=other) 또는 그 반대 — 방향 무관 페어 조건 */
    private fun pairInEitherDirection(oneMemberId: Long, otherMemberId: Long) =
        Expressions.anyOf(
            matchCandidate.ownerMemberId.eq(oneMemberId).and(matchCandidate.otherMemberId.eq(otherMemberId)),
            matchCandidate.ownerMemberId.eq(otherMemberId).and(matchCandidate.otherMemberId.eq(oneMemberId)),
        )
}
