package com.ditto.domain.review.repository.querydsl

import com.ditto.domain.chat.entity.ChatRoomStatus
import com.ditto.domain.chat.entity.ChatRoomType
import com.ditto.domain.chat.entity.QChatRoom.chatRoom
import com.ditto.domain.match.entity.QGroupMatch.groupMatch
import com.ditto.domain.match.entity.QMatchCandidate.matchCandidate
import com.ditto.domain.member.entity.QMember.member
import com.ditto.domain.member.repository.querydsl.MemberFilter
import com.ditto.domain.member.repository.querydsl.matchesFilter
import com.ditto.domain.quiz.entity.QQuizProgress.quizProgress
import com.ditto.domain.quiz.entity.QQuizSet.quizSet
import com.ditto.domain.quiz.entity.QuizProgressStatus
import com.ditto.domain.quiz.repository.querydsl.isCompletedOnTime
import com.ditto.domain.review.entity.ChatEndType
import com.ditto.domain.review.entity.MeetingStatus
import com.ditto.domain.review.entity.MemberReview
import com.ditto.domain.review.entity.QMemberReview
import com.ditto.domain.review.entity.QMemberReview.memberReview
import com.ditto.domain.review.entity.QReviewAnswer
import com.ditto.domain.review.entity.QReviewAnswer.reviewAnswer
import com.ditto.domain.review.entity.ReviewAnswer
import com.querydsl.core.types.dsl.BooleanExpression
import com.querydsl.jpa.impl.JPAQueryFactory
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Transactional(readOnly = true)
class ReviewAnswerRepositoryImpl(
    private val queryFactory: JPAQueryFactory,
) : ReviewAnswerRepositoryCustom {

    override fun findAllAnsweredInEndedRoomsByReviewedMemberId(reviewedMemberId: Long): List<ReviewAnswer> =
        queryFactory
            .selectFrom(reviewAnswer)
            .join(memberReview).on(memberReview.id.eq(reviewAnswer.memberReviewId))
            .join(chatRoom).on(chatRoom.id.eq(memberReview.chatRoomId))
            .where(
                reviewAnswer.reviewedMemberId.eq(reviewedMemberId),
                reviewAnswer.answeredAt.isNotNull,
                chatRoom.status.eq(ChatRoomStatus.ENDED),
            )
            .orderBy(reviewAnswer.answeredAt.desc())
            .fetch()

    override fun countAnsweredInEndedRoomsByReviewedMemberIdAndMeetingStatus(
        reviewedMemberId: Long,
        meetingStatus: MeetingStatus,
    ): Long = queryFactory
        .select(reviewAnswer.count())
        .from(reviewAnswer)
        .join(memberReview).on(memberReview.id.eq(reviewAnswer.memberReviewId))
        .join(chatRoom).on(chatRoom.id.eq(memberReview.chatRoomId))
        .where(
            reviewAnswer.reviewedMemberId.eq(reviewedMemberId),
            reviewAnswer.meetingStatus.eq(meetingStatus),
            reviewAnswer.answeredAt.isNotNull,
            chatRoom.status.eq(ChatRoomStatus.ENDED),
        )
        .fetchOne() ?: 0L

    override fun summarizeReceivedRatings(reviewedMemberIds: Collection<Long>): List<ReceivedRatingSummary> {
        val countExpression = reviewAnswer.count()
        val averageExpression = reviewAnswer.rating.avg()
        return queryFactory
            .select(reviewAnswer.reviewedMemberId, countExpression, averageExpression)
            .from(reviewAnswer)
            .where(
                reviewAnswer.reviewedMemberId.`in`(reviewedMemberIds),
                reviewAnswer.answeredAt.isNotNull,
            )
            .groupBy(reviewAnswer.reviewedMemberId)
            .fetch()
            .map { row ->
                ReceivedRatingSummary(
                    memberId = row.get(reviewAnswer.reviewedMemberId)
                        ?: throw IllegalStateException("group by 키 reviewedMemberId 가 비었다"),
                    count = row.get(countExpression) ?: 0L,
                    averageRating = row.get(averageExpression)
                        ?: throw IllegalStateException("확정된 답인데 rating 이 비었다"),
                )
            }
    }

    override fun countAnsweredInWeek(
        weekStartedOn: LocalDate,
        matchType: ChatRoomType?,
        filter: MemberFilter,
    ): List<ReviewAnswerCount> {
        val countExpression = reviewAnswer.count()
        return queryFactory
            .select(memberReview.matchType, reviewAnswer.meetingStatus, reviewAnswer.rating, countExpression)
            .from(reviewAnswer)
            .join(memberReview).on(memberReview.id.eq(reviewAnswer.memberReviewId))
            .join(member).on(member.id.eq(memberReview.authorMemberId))
            .where(
                memberReview.weekStartedOn.eq(weekStartedOn),
                matchType?.let { memberReview.matchType.eq(it) },
                reviewAnswer.answeredAt.isNotNull,
                member.matchesFilter(filter),
            )
            .groupBy(memberReview.matchType, reviewAnswer.meetingStatus, reviewAnswer.rating)
            .fetch()
            .map { row ->
                ReviewAnswerCount(
                    matchType = row.get(memberReview.matchType)
                        ?: throw IllegalStateException("group by 키 matchType 이 비었다"),
                    meetingStatus = row.get(reviewAnswer.meetingStatus),
                    rating = row.get(reviewAnswer.rating) ?: throw IllegalStateException("확정된 답인데 rating 이 비었다"),
                    count = row.get(countExpression) ?: 0L,
                )
            }
    }

    override fun countChatEndReviewsInWeek(weekStartedOn: LocalDate, filter: MemberFilter): List<ChatEndReviewCount> {
        val countExpression = memberReview.count()
        val answeredVersion = reviewAnswer.questionVersion
        return queryFactory
            .select(memberReview.endType, answeredVersion, reviewAnswer.exitReason, countExpression)
            .from(memberReview)
            .join(reviewAnswer).on(reviewAnswer.memberReviewId.eq(memberReview.id))
            .join(member).on(member.id.eq(memberReview.authorMemberId))
            .where(
                memberReview.weekStartedOn.eq(weekStartedOn),
                memberReview.questionVersion.eq(MemberReview.CHAT_END_QUESTION_VERSION),
                member.matchesFilter(filter),
            )
            .groupBy(memberReview.endType, answeredVersion, reviewAnswer.exitReason)
            .fetch()
            .map { row ->
                ChatEndReviewCount(
                    endType = row.get(memberReview.endType)
                        ?: throw IllegalStateException("종료 유형별 문항 평가인데 endType 이 비었다"),
                    isAnswered = row.get(answeredVersion) == MemberReview.CHAT_END_QUESTION_VERSION,
                    exitReason = row.get(reviewAnswer.exitReason),
                    count = row.get(countExpression) ?: 0L,
                )
            }
            // 옛 앱이 기존 문항으로 낸 답과 미응답은 둘 다 "이 문항에 답하지 않음"이라 한 줄로 합친다.
            .groupBy { Triple(it.endType, it.isAnswered, it.exitReason) }
            .map { (_, sameRows) -> sameRows.first().copy(count = sameRows.sumOf { it.count }) }
    }

    override fun countExpiredRoomIntentsInWeek(weekStartedOn: LocalDate): List<ExpiredRoomIntentCount> =
        queryFactory
            .select(memberReview.chatRoomId, reviewAnswer.wantsToContinue)
            .from(memberReview)
            .join(reviewAnswer).on(reviewAnswer.memberReviewId.eq(memberReview.id))
            .where(
                memberReview.weekStartedOn.eq(weekStartedOn),
                memberReview.questionVersion.eq(MemberReview.CHAT_END_QUESTION_VERSION),
                memberReview.endType.eq(ChatEndType.EXPIRED),
            )
            .fetch()
            .groupBy({ it.get(memberReview.chatRoomId) }, { it.get(reviewAnswer.wantsToContinue) })
            .values
            .groupingBy { intents -> intents.count { it != null } to intents.count { it == true } }
            .eachCount()
            .map { (intent, roomCount) ->
                val (answeredCount, wantsCount) = intent
                ExpiredRoomIntentCount(answeredCount = answeredCount, wantsCount = wantsCount, count = roomCount.toLong())
            }

    override fun countMutualRatingsInWeek(weekStartedOn: LocalDate, matchType: ChatRoomType?): List<MutualRatingCount> {
        val counterpartReview = QMemberReview("counterpartReview")
        val counterpartAnswer = QReviewAnswer("counterpartAnswer")
        val countExpression = reviewAnswer.count()
        return queryFactory
            .select(memberReview.matchType, reviewAnswer.rating, counterpartAnswer.rating, countExpression)
            .from(reviewAnswer)
            .join(memberReview).on(memberReview.id.eq(reviewAnswer.memberReviewId))
            .join(counterpartReview).on(
                counterpartReview.chatRoomId.eq(memberReview.chatRoomId),
                counterpartReview.authorMemberId.eq(reviewAnswer.reviewedMemberId),
            )
            .join(counterpartAnswer).on(
                counterpartAnswer.memberReviewId.eq(counterpartReview.id),
                counterpartAnswer.reviewedMemberId.eq(memberReview.authorMemberId),
                counterpartAnswer.answeredAt.isNotNull,
            )
            .where(
                memberReview.weekStartedOn.eq(weekStartedOn),
                matchType?.let { memberReview.matchType.eq(it) },
                reviewAnswer.answeredAt.isNotNull,
                memberReview.authorMemberId.lt(reviewAnswer.reviewedMemberId),
            )
            .groupBy(memberReview.matchType, reviewAnswer.rating, counterpartAnswer.rating)
            .fetch()
            .map { row ->
                MutualRatingCount(
                    matchType = row.get(memberReview.matchType)
                        ?: throw IllegalStateException("group by 키 matchType 이 비었다"),
                    rating = row.get(reviewAnswer.rating) ?: throw IllegalStateException("확정된 답인데 rating 이 비었다"),
                    counterpartRating = row.get(counterpartAnswer.rating)
                        ?: throw IllegalStateException("확정된 답인데 상대 rating 이 비었다"),
                    count = row.get(countExpression) ?: 0L,
                )
            }
    }

    override fun findRatingsWithMatchScoreInWeek(
        weekStartedOn: LocalDate,
        matchType: ChatRoomType?,
    ): List<RatingWithMatchScore> =
        queryFactory
            .select(memberReview.matchType, reviewAnswer.rating, matchCandidate.score, groupMatch.score)
            .from(reviewAnswer)
            .join(memberReview).on(memberReview.id.eq(reviewAnswer.memberReviewId))
            .leftJoin(matchCandidate).on(
                memberReview.matchType.eq(ChatRoomType.PERSONAL),
                matchCandidate.quizSetId.eq(memberReview.quizSetId),
                matchCandidate.ownerMemberId.eq(memberReview.authorMemberId),
                matchCandidate.otherMemberId.eq(reviewAnswer.reviewedMemberId),
            )
            .leftJoin(groupMatch).on(
                memberReview.matchType.eq(ChatRoomType.GROUP),
                groupMatch.id.eq(memberReview.matchId),
            )
            .where(
                memberReview.weekStartedOn.eq(weekStartedOn),
                matchType?.let { memberReview.matchType.eq(it) },
                reviewAnswer.answeredAt.isNotNull,
            )
            .fetch()
            .map { row ->
                RatingWithMatchScore(
                    matchType = row.get(memberReview.matchType)
                        ?: throw IllegalStateException("matchType 이 비었다"),
                    rating = row.get(reviewAnswer.rating) ?: throw IllegalStateException("확정된 답인데 rating 이 비었다"),
                    score = row.get(matchCandidate.score) ?: row.get(groupMatch.score),
                )
            }

    override fun findAverageGivenRatingsInWeek(
        weekStartedOn: LocalDate,
        matchType: ChatRoomType?,
        filter: MemberFilter,
    ): List<Double> = findAverageGivenRatings(weekStartedOn, matchType, filter, authorCondition = null)

    override fun findAverageGivenRatingsOfMembersCompletedAgain(
        previousWeekStartedOn: LocalDate,
        weekStartedOn: LocalDate,
        matchType: ChatRoomType?,
        filter: MemberFilter,
    ): List<Double> = findAverageGivenRatings(
        previousWeekStartedOn,
        matchType,
        filter,
        authorCondition = authorCompletedAnyQuizInWeek(weekStartedOn),
    )

    private fun findAverageGivenRatings(
        weekStartedOn: LocalDate,
        matchType: ChatRoomType?,
        filter: MemberFilter,
        authorCondition: BooleanExpression?,
    ): List<Double> =
        queryFactory
            .select(reviewAnswer.rating.avg())
            .from(reviewAnswer)
            .join(memberReview).on(memberReview.id.eq(reviewAnswer.memberReviewId))
            .join(member).on(member.id.eq(memberReview.authorMemberId))
            .where(
                memberReview.weekStartedOn.eq(weekStartedOn),
                matchType?.let { memberReview.matchType.eq(it) },
                reviewAnswer.answeredAt.isNotNull,
                member.matchesFilter(filter),
                authorCondition,
            )
            .groupBy(memberReview.authorMemberId)
            .fetch()
            .filterNotNull()

    private fun authorCompletedAnyQuizInWeek(weekStartedOn: LocalDate): BooleanExpression =
        queryFactory.selectOne()
            .from(quizProgress)
            .join(quizSet).on(quizSet.id.eq(quizProgress.quizSetId), quizSet.isActive.isTrue)
            .where(
                quizProgress.memberId.eq(memberReview.authorMemberId),
                quizProgress.status.eq(QuizProgressStatus.COMPLETED),
                quizProgress.isCompletedOnTime(quizSet),
                quizSet.weekStartedOn.eq(weekStartedOn),
            )
            .exists()
}
