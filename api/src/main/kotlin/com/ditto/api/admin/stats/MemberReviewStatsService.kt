package com.ditto.api.admin.stats

import com.ditto.api.admin.stats.dto.MemberReviewStatsData
import com.ditto.api.admin.stats.dto.StatsFilter
import com.ditto.domain.review.repository.MemberReviewRepository
import com.ditto.domain.review.repository.ReviewAnswerRepository
import com.ditto.domain.system.OperationWeek
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Service
class MemberReviewStatsService(
    private val memberReviewRepository: MemberReviewRepository,
    private val reviewAnswerRepository: ReviewAnswerRepository,
) {

    @Transactional(readOnly = true)
    fun findStats(filter: StatsFilter, week: OperationWeek, today: LocalDate): MemberReviewStatsData {
        val memberFilter = filter.toMemberFilter(today)
        val chatRoomType = filter.matchingType.chatRoomType
        return MemberReviewStatsData(
            memberReviewCounts = memberReviewRepository.countMemberReviewsInWeek(
                week.startedOn,
                chatRoomType,
                memberFilter,
            ),
            reviewAnswerCounts = reviewAnswerRepository.countAnsweredInWeek(week.startedOn, chatRoomType, memberFilter),
            mutualRatingCounts = reviewAnswerRepository.countMutualRatingsInWeek(week.startedOn, chatRoomType),
            ratingsWithMatchScore =
                reviewAnswerRepository.findRatingsWithMatchScoreInWeek(week.startedOn, chatRoomType),
            // 1:1 평가에만 있는 문항이라 유형을 쿼리로 거르지 않고 그룹만 고르면 화면이 숨긴다.
            chatEndReviewCounts = reviewAnswerRepository.countChatEndReviewsInWeek(week.startedOn, memberFilter),
            expiredRoomIntentCounts = reviewAnswerRepository.countExpiredRoomIntentsInWeek(week.startedOn),
        )
    }
}
